package com.frameflow.studio.core.media.export

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.AudioEncoderSettings
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import com.frameflow.studio.core.media.capabilities.EncoderCatalog
import com.frameflow.studio.core.media.capabilities.forHardware
import com.frameflow.studio.core.media.preview.CompositionFactory
import com.frameflow.studio.core.media.render.RenderPlanner
import com.frameflow.studio.core.model.ProjectDocument
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch

/** Renders video projects into MP4 files with Media3 Transformer, at the settings chosen for them. */
@OptIn(UnstableApi::class)
class VideoExporter @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val factory: CompositionFactory,
    private val catalog: EncoderCatalog,
) {
    /**
     * Writes [document], without the clips whose asset is in [offlineAssetIds], into [output] at
     * [settings], and emits how far it has got: 0, then higher percents, then 100 once the file is complete.
     * Cancelling the collection stops the export and deletes [output]. A failure deletes it too
     * and is thrown as an [ExportFailure].
     */
    fun export(document: ProjectDocument, offlineAssetIds: Set<String>, settings: VideoExportSettings, output: File): Flow<Int> = callbackFlow {
        output.delete()
        val target = ExportRules.target(document.canvas.aspectRatio, settings)
        val plan = RenderPlanner.plan(document, offlineAssetIds)
        factory.warm(plan)
        // Imported looks are files: read on the I/O dispatcher before building, not by it on this thread.
        val luts = factory.readLuts(plan)
        val composition = factory.build(plan, document.canvas, document.id, target, luts) ?: throw ExportFailure(ExportFailure.Reason.MEDIA_MISSING)
        var ended = false
        val transformer = Transformer.Builder(context)
            .setVideoMimeType(settings.codec.mimeType)
            .setAudioMimeType(MimeTypes.AUDIO_AAC)
            .setEncoderFactory(encoders(settings, plan.hasSound))
            .addListener(object : Transformer.Listener {
                override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                    ended = true
                    trySend(DONE)
                    channel.close()
                }

                override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                    ended = true
                    output.delete()
                    channel.close(ExportFailure.from(exportException))
                }
            })
            .build()
        try {
            transformer.start(composition, output.absolutePath)
        } catch (e: RuntimeException) {
            transformer.cancel()
            output.delete()
            throw ExportFailure.from(e)
        }
        send(0)
        val progress = ProgressHolder()
        var reached = 0
        val polling = launch {
            while (true) {
                delay(POLL_MS)
                if (transformer.getProgress(progress) == Transformer.PROGRESS_STATE_AVAILABLE) {
                    val percent = progress.progress.coerceIn(0, DONE - 1)
                    if (percent > reached) {
                        reached = percent
                        send(percent)
                    }
                }
            }
        }
        awaitClose {
            polling.cancel()
            if (!ended) {
                transformer.cancel()
                output.delete()
            }
        }
    }
        // Each percent is sent once and only upwards, so at most 101 values wait for a slow collector.
        .buffer(Channel.UNLIMITED)
        // Transformer runs on, and calls back on, the main thread's looper.
        .flowOn(Dispatchers.Main.immediate)

    /**
     * Encoders asked for the bitrates the settings call for; Media3 falls back to the nearest an
     * encoder takes. With hardware encoding off, the video goes to a software encoder.
     */
    private fun encoders(settings: VideoExportSettings, hasSound: Boolean): DefaultEncoderFactory {
        val videoBps = ExportRules.videoBitrate(settings, catalog.forHardware(!settings.softwareEncoders))
        return DefaultEncoderFactory.Builder(context)
            .setRequestedVideoEncoderSettings(VideoEncoderSettings.Builder().setBitrate(videoBps).build())
            .setRequestedAudioEncoderSettings(AudioEncoderSettings.Builder().setBitrate(ExportRules.audioBitrate(settings, hasSound)).build())
            .apply { if (settings.softwareEncoders) setVideoEncoderSelector(softwareEncoderSelector()) }
            .build()
    }

    private companion object {
        const val DONE = 100
        const val POLL_MS = 250L
    }
}
