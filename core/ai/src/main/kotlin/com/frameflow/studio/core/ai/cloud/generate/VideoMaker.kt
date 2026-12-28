package com.frameflow.studio.core.ai.cloud.generate

import android.graphics.Bitmap
import com.frameflow.studio.core.ai.cloud.CloudJobRecord
import com.frameflow.studio.core.ai.cloud.CloudOutcome
import com.frameflow.studio.core.ai.cloud.CloudOutput
import com.frameflow.studio.core.ai.cloud.CloudWork
import com.frameflow.studio.core.ai.cloud.GeminiVideoClient
import com.frameflow.studio.core.ai.cloud.VeoCheck
import com.frameflow.studio.core.ai.cloud.VeoModel
import com.frameflow.studio.core.ai.cloud.VeoModelStore
import com.frameflow.studio.core.common.Clock
import com.frameflow.studio.core.common.IoDispatcher
import com.frameflow.studio.core.media.photo.UprightPictures
import com.frameflow.studio.core.model.ai.CloudError
import com.frameflow.studio.core.model.ai.VideoAspect
import java.io.ByteArrayOutputStream
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Video from words, or from a photo and words, made by a cloud provider with the person's own key. */
interface VideoMaker {
    /** The models that can make video: the list read within the last day, else read again. */
    suspend fun models(): CloudOutcome<List<VeoModel>>

    /**
     * A [seconds]-long video in [aspect] as [prompt] describes it, starting from the photo at
     * [photoUri] when there is one, made by [model]: an MP4 (`video/mp4`) in [work]'s own file. The
     * operation is remembered through [work] as soon as it starts, so the job can be picked up
     * again after the app is closed.
     */
    suspend fun make(model: String, prompt: String, photoUri: String?, aspect: VideoAspect, seconds: Int, work: CloudWork): CloudOutcome<CloudOutput>

    /** Waits again for the operation [record] remembered, after the app was closed. */
    suspend fun resume(work: CloudWork, record: CloudJobRecord): CloudOutcome<CloudOutput>
}

/**
 * Veo through the Gemini API: the request is sent, then the operation is checked every
 * [pollMillis] for up to [maxWaitMillis] from when the job started, through moments without an
 * answer, and the finished video is downloaded.
 */
class GeminiVideoMaker internal constructor(
    private val client: GeminiVideoClient,
    private val store: VeoModelStore,
    private val pictures: UprightPictures,
    private val clock: Clock,
    private val io: CoroutineDispatcher,
    private val pollMillis: Long,
    private val maxWaitMillis: Long,
) : VideoMaker {
    @Inject
    constructor(
        client: GeminiVideoClient,
        store: VeoModelStore,
        pictures: UprightPictures,
        clock: Clock,
        @IoDispatcher io: CoroutineDispatcher,
    ) : this(client, store, pictures, clock, io, POLL_MILLIS, MAX_WAIT_MILLIS)

    override suspend fun models(): CloudOutcome<List<VeoModel>> {
        // An empty list is read again: a key that had no Veo model may have one now.
        store.fresh()?.takeIf { it.isNotEmpty() }?.let { return CloudOutcome.Ok(it) }
        val read = client.models()
        if (read is CloudOutcome.Ok) {
            try {
                store.save(read.value)
            } catch (_: IOException) {
                // Not kept: the list is read again next time.
            }
        }
        return read
    }

    override suspend fun make(
        model: String,
        prompt: String,
        photoUri: String?,
        aspect: VideoAspect,
        seconds: Int,
        work: CloudWork,
    ): CloudOutcome<CloudOutput> {
        val startedAt = clock.nowMillis()
        val image = photoUri?.let { uri ->
            when (val photo = jpegOf(uri)) {
                is CloudOutcome.Ok -> photo.value
                is CloudOutcome.Failed -> return photo
            }
        }
        val operation = when (val started = client.start(model, prompt, image, aspect, seconds)) {
            is CloudOutcome.Ok -> started.value
            is CloudOutcome.Failed -> return started
        }
        work.remember(operation, model)
        delay(pollMillis)
        return waitFor(operation, startedAt, work)
    }

    override suspend fun resume(work: CloudWork, record: CloudJobRecord): CloudOutcome<CloudOutput> {
        val operation = record.operation ?: return CloudOutcome.Failed(CloudError.UnexpectedAnswer)
        return waitFor(operation, record.startedAtMillis, work)
    }

    /** Checks [operation] until it ends or the time since [startedAt] runs out; checked at least once. */
    private suspend fun waitFor(operation: String, startedAt: Long, work: CloudWork): CloudOutcome<CloudOutput> {
        while (true) {
            when (val checked = client.check(operation)) {
                is CloudOutcome.Ok -> when (val state = checked.value) {
                    VeoCheck.Running -> Unit
                    is VeoCheck.Done -> return fetch(state.videoUri, startedAt, work)
                    VeoCheck.Filtered -> return CloudOutcome.Failed(CloudError.ContentFiltered)
                    is VeoCheck.Failed -> return CloudOutcome.Failed(
                        state.message.takeIf { it.isNotBlank() }?.let { CloudError.ProviderMessage(it) } ?: CloudError.UnexpectedAnswer,
                    )
                }
                is CloudOutcome.Failed -> if (!passing(checked.error)) return checked
            }
            if (clock.nowMillis() - startedAt >= maxWaitMillis) return CloudOutcome.Failed(CloudError.TimedOut)
            delay(pollMillis)
        }
    }

    /** Downloads the finished video into the job's own file, again after a moment without an answer while time is left. */
    private suspend fun fetch(videoUri: String, startedAt: Long, work: CloudWork): CloudOutcome<CloudOutput> {
        val target = work.newFile(MP4)
        while (true) {
            when (val got = client.download(videoUri, target)) {
                is CloudOutcome.Ok -> return CloudOutcome.Ok(CloudOutput.FileResult(got.value, VIDEO_MP4))
                is CloudOutcome.Failed -> if (!passing(got.error) || clock.nowMillis() - startedAt >= maxWaitMillis) return got
            }
            delay(pollMillis)
        }
    }

    /** The photo at [uri], upright, its long side at most [PHOTO_LONG_SIDE], as a JPEG. */
    private suspend fun jpegOf(uri: String): CloudOutcome<ByteArray> = withContext(io) {
        val bitmap = try {
            pictures.decode(uri, pictures.rotationOf(uri), PHOTO_LONG_SIDE)
        } catch (_: OutOfMemoryError) {
            return@withContext CloudOutcome.Failed(CloudError.NotEnoughMemory)
        } ?: return@withContext CloudOutcome.Failed(CloudError.Unreadable)
        try {
            val out = ByteArrayOutputStream()
            if (bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)) {
                CloudOutcome.Ok(out.toByteArray())
            } else {
                CloudOutcome.Failed(CloudError.Unreadable)
            }
        } finally {
            bitmap.recycle()
        }
    }

    private companion object {
        const val POLL_MILLIS = 10_000L
        const val MAX_WAIT_MILLIS = 15 * 60 * 1_000L
        const val PHOTO_LONG_SIDE = 2048
        const val JPEG_QUALITY = 90
        const val MP4 = "mp4"
        const val VIDEO_MP4 = "video/mp4"

        /** A moment without an answer, not a refusal: waiting goes on. */
        fun passing(error: CloudError): Boolean =
            error == CloudError.NoInternet || error == CloudError.TimedOut || error == CloudError.ProviderTrouble || error is CloudError.TooManyRequests
    }
}
