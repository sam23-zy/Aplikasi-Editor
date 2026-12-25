package com.frameflow.studio.core.ai.cloud.photo

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ColorSpace
import androidx.core.graphics.scale
import com.frameflow.studio.core.ai.cloud.CloudOutcome
import com.frameflow.studio.core.ai.cloud.CloudOutput
import com.frameflow.studio.core.ai.cloud.CloudWork
import com.frameflow.studio.core.ai.cloud.StabilityClient
import com.frameflow.studio.core.ai.cutout.GreyPng
import com.frameflow.studio.core.common.IoDispatcher
import com.frameflow.studio.core.media.files.MediaLocator
import com.frameflow.studio.core.media.photo.UprightPictures
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.ai.CloudError
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import javax.inject.Inject
import kotlin.math.max
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

/**
 * Stability AI's photo services. Erase sends only a tile of the upright photo around the brush (at
 * most 9.4 MP, between 1 : 2.5 and 2.5 : 1) with its mask, and blends the answer into the
 * full-size photo inside the brush alone, so every other pixel keeps its value. Upscale and
 * Enhance send the whole upright photo as a PNG, for photos [UpscaleRules] allows.
 */
class StabilityPhotoCloud @Inject constructor(
    private val stability: StabilityClient,
    private val pictures: UprightPictures,
    private val locator: MediaLocator,
    @param:IoDispatcher private val io: CoroutineDispatcher,
) : PhotoCloud {

    override suspend fun erase(projectId: String, photo: MediaAsset, strokes: List<BrushStroke>, work: CloudWork): CloudOutcome<CloudOutput> =
        withContext(io) {
            if (photo.kind != MediaKind.IMAGE) return@withContext CloudOutcome.Failed(CloudError.Unreadable)
            try {
                val upright = pictures.decode(locator.uriOf(photo, projectId), photo.rotationDegrees, Int.MAX_VALUE)
                    ?: return@withContext CloudOutcome.Failed(CloudError.Unreadable)
                try {
                    erase(upright, strokes, work)
                } finally {
                    upright.recycle()
                }
            } catch (e: OutOfMemoryError) {
                CloudOutcome.Failed(CloudError.NotEnoughMemory)
            }
        }

    /**
     * The fast upscaler's answer, four times the size; for a [factor] of 2 that answer read at half
     * its size, so 2× is the 4× result scaled down. Any other factor is taken as 4.
     */
    override suspend fun upscale(projectId: String, photo: MediaAsset, factor: Int, work: CloudWork): CloudOutcome<CloudOutput> =
        sendWhole(projectId, photo, UpscaleRules::canUpscale) { png ->
            val answer = work.newFile(PNG_EXTENSION)
            when (val sent = stability.upscaleFast(png, PNG_TYPE, answer)) {
                is CloudOutcome.Failed -> sent
                is CloudOutcome.Ok -> if (factor == 2) halved(sent.value, work) else CloudOutcome.Ok(CloudOutput.FileResult(sent.value, PNG_TYPE))
            }
        }

    /** The conservative upscaler's answer, sent [description] trimmed, or [UpscaleRules.DEFAULT_DESCRIPTION] when it is blank. */
    override suspend fun enhance(projectId: String, photo: MediaAsset, description: String?, work: CloudWork): CloudOutcome<CloudOutput> =
        sendWhole(projectId, photo, UpscaleRules::canEnhance) { png ->
            val prompt = description?.trim()?.take(UpscaleRules.MAX_DESCRIPTION)?.ifEmpty { null } ?: UpscaleRules.DEFAULT_DESCRIPTION
            when (val sent = stability.upscaleConservative(png, PNG_TYPE, prompt, work.newFile(PNG_EXTENSION))) {
                is CloudOutcome.Failed -> sent
                is CloudOutcome.Ok -> CloudOutcome.Ok(CloudOutput.FileResult(sent.value, PNG_TYPE))
            }
        }

    /**
     * Reads [photo] upright and hands it to [send] as a PNG, unless [allows] refuses its size
     * ([CloudError.TooLarge]) or it cannot be read ([CloudError.Unreadable]); nothing is sent then.
     */
    private suspend fun sendWhole(
        projectId: String,
        photo: MediaAsset,
        allows: (Int, Int) -> Boolean,
        send: suspend (ByteArray) -> CloudOutcome<CloudOutput>,
    ): CloudOutcome<CloudOutput> = withContext(io) {
        if (photo.kind != MediaKind.IMAGE) return@withContext CloudOutcome.Failed(CloudError.Unreadable)
        val png = try {
            val upright = pictures.decode(locator.uriOf(photo, projectId), photo.rotationDegrees, Int.MAX_VALUE)
                ?: return@withContext CloudOutcome.Failed(CloudError.Unreadable)
            try {
                if (!allows(upright.width, upright.height)) return@withContext CloudOutcome.Failed(CloudError.TooLarge)
                val out = ByteArrayOutputStream()
                if (!upright.compress(Bitmap.CompressFormat.PNG, PNG_QUALITY, out)) return@withContext CloudOutcome.Failed(CloudError.Unreadable)
                out.toByteArray()
            } finally {
                upright.recycle()
            }
        } catch (e: OutOfMemoryError) {
            return@withContext CloudOutcome.Failed(CloudError.NotEnoughMemory)
        }
        send(png)
    }

    /** [answer] read at half its size into a new PNG of the job's; [answer] goes either way. */
    private fun halved(answer: File, work: CloudWork): CloudOutcome<CloudOutput> {
        try {
            val options = BitmapFactory.Options().apply {
                inSampleSize = 2
                inPreferredConfig = Bitmap.Config.ARGB_8888
                inPreferredColorSpace = ColorSpace.get(ColorSpace.Named.SRGB)
            }
            val half = try {
                BitmapFactory.decodeFile(answer.path, options)
            } catch (e: OutOfMemoryError) {
                return CloudOutcome.Failed(CloudError.NotEnoughMemory)
            } ?: return CloudOutcome.Failed(CloudError.UnexpectedAnswer)
            try {
                return written(half, work)
            } finally {
                half.recycle()
            }
        } finally {
            answer.delete()
        }
    }

    /** [picture] as a new PNG of the job's. */
    private fun written(picture: Bitmap, work: CloudWork): CloudOutcome<CloudOutput> {
        var file: File? = null
        try {
            file = work.newFile(PNG_EXTENSION)
            val encoded = file.outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, PNG_QUALITY, it) }
            if (!encoded) throw IOException("The picture was not written")
        } catch (e: IOException) {
            file?.delete()
            return CloudOutcome.Failed(CloudError.NoSpace)
        }
        return CloudOutcome.Ok(CloudOutput.FileResult(file, PNG_TYPE))
    }

    private suspend fun erase(photo: Bitmap, strokes: List<BrushStroke>, work: CloudWork): CloudOutcome<CloudOutput> {
        val width = photo.width
        val height = photo.height
        val plan: TilePlan
        val tileMask: ByteArray
        run {
            val mask = BrushMask.render(strokes, width, height)
            val brushed = BrushMask.bounds(mask, width, height) ?: return CloudOutcome.Failed(CloudError.Unreadable)
            plan = EraseTile.plan(width, height, brushed) ?: return CloudOutcome.Failed(CloudError.Unreadable)
            tileMask = crop(mask, width, plan.rect)
        }
        val rect = plan.rect
        val upload = upload(photo, plan, tileMask) ?: return CloudOutcome.Failed(CloudError.TooLarge)

        val answerFile = work.newFile(PNG_EXTENSION)
        val sent = stability.erase(upload.tile, JPEG_TYPE, upload.mask, answerFile)
        val answer = try {
            when (sent) {
                is CloudOutcome.Failed -> return sent
                is CloudOutcome.Ok -> answerPixels(sent.value, rect.width, rect.height) ?: return CloudOutcome.Failed(CloudError.UnexpectedAnswer)
            }
        } finally {
            answerFile.delete()
        }

        val original = IntArray(rect.width * rect.height)
        photo.getPixels(original, 0, rect.width, rect.left, rect.top, rect.width, rect.height)
        val blended = EraseBlend.blend(original, answer, tileMask, rect.width, rect.height, EraseBlend.featherOf(max(rect.width, rect.height)))
        return written(photo, rect, blended, work)
    }

    private class Upload(val tile: ByteArray, val mask: ByteArray)

    /** The tile as a JPEG and its mask as an 8-bit PNG, both at the plan's sent size; null when the JPEG cannot be made small enough. */
    private fun upload(photo: Bitmap, plan: TilePlan, tileMask: ByteArray): Upload? {
        val rect = plan.rect
        val scaled = plan.sentWidth != rect.width || plan.sentHeight != rect.height
        val tile = Bitmap.createBitmap(photo, rect.left, rect.top, rect.width, rect.height)
        try {
            val sent = if (scaled) tile.scale(plan.sentWidth, plan.sentHeight) else tile
            try {
                val jpeg = jpeg(sent) ?: return null
                val mask = if (scaled) shrunk(tileMask, rect.width, rect.height, plan.sentWidth, plan.sentHeight) else tileMask
                return Upload(jpeg, GreyPng.encode(plan.sentWidth, plan.sentHeight, mask))
            } finally {
                if (sent !== tile) sent.recycle()
            }
        } finally {
            if (tile !== photo) tile.recycle()
        }
    }

    /** [bitmap] as a JPEG at quality 90, encoded again at three quarters of the quality while over 9 MiB. */
    private fun jpeg(bitmap: Bitmap): ByteArray? {
        var quality = JPEG_QUALITY
        while (true) {
            val out = ByteArrayOutputStream()
            if (!bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)) return null
            if (out.size() <= MAX_UPLOAD_BYTES) return out.toByteArray()
            quality = (quality * SMALLER).toInt()
            if (quality < MIN_JPEG_QUALITY) return null
        }
    }

    /** The answer's pixels at the tile's size; null when it is not a picture. */
    private fun answerPixels(file: File, width: Int, height: Int): IntArray? {
        val options = BitmapFactory.Options().apply {
            inPreferredConfig = Bitmap.Config.ARGB_8888
            inPreferredColorSpace = ColorSpace.get(ColorSpace.Named.SRGB)
        }
        val decoded = BitmapFactory.decodeFile(file.path, options) ?: return null
        try {
            val sized = if (decoded.width == width && decoded.height == height) decoded else decoded.scale(width, height)
            try {
                val pixels = IntArray(width * height)
                sized.getPixels(pixels, 0, width, 0, 0, width, height)
                return pixels
            } finally {
                if (sized !== decoded) sized.recycle()
            }
        } finally {
            decoded.recycle()
        }
    }

    /** The photo with [pixels] in [rect], as a new PNG of the job's. */
    private fun written(photo: Bitmap, rect: PixelRect, pixels: IntArray, work: CloudWork): CloudOutcome<CloudOutput> {
        val result = if (photo.isMutable) photo else photo.copy(Bitmap.Config.ARGB_8888, true) ?: return CloudOutcome.Failed(CloudError.NotEnoughMemory)
        try {
            result.setPixels(pixels, 0, rect.width, rect.left, rect.top, rect.width, rect.height)
            return written(result, work)
        } finally {
            if (result !== photo) result.recycle()
        }
    }

    private companion object {
        const val JPEG_TYPE = "image/jpeg"
        const val PNG_TYPE = "image/png"
        const val PNG_EXTENSION = "png"
        const val JPEG_QUALITY = 90
        const val MIN_JPEG_QUALITY = 20
        const val SMALLER = 0.75
        const val PNG_QUALITY = 100
        const val MAX_UPLOAD_BYTES = 9 * 1024 * 1024

        /** The part of [mask], a [width]-wide picture's, inside [rect]. */
        fun crop(mask: ByteArray, width: Int, rect: PixelRect): ByteArray {
            val out = ByteArray(rect.width * rect.height)
            for (y in 0 until rect.height) System.arraycopy(mask, (rect.top + y) * width + rect.left, out, y * rect.width, rect.width)
            return out
        }

        /** [mask] shrunk to [toWidth] × [toHeight]: a pixel is brushed when any pixel it covers is. */
        fun shrunk(mask: ByteArray, width: Int, height: Int, toWidth: Int, toHeight: Int): ByteArray {
            val out = ByteArray(toWidth * toHeight)
            for (ty in 0 until toHeight) {
                val y0 = (ty.toLong() * height / toHeight).toInt()
                val y1 = max(y0 + 1, ((ty + 1).toLong() * height / toHeight).toInt())
                for (tx in 0 until toWidth) {
                    val x0 = (tx.toLong() * width / toWidth).toInt()
                    val x1 = max(x0 + 1, ((tx + 1).toLong() * width / toWidth).toInt())
                    if (anyBrushed(mask, width, x0, y0, x1, y1)) out[ty * toWidth + tx] = -1
                }
            }
            return out
        }

        private fun anyBrushed(mask: ByteArray, width: Int, x0: Int, y0: Int, x1: Int, y1: Int): Boolean {
            for (y in y0 until y1) for (x in x0 until x1) if (mask[y * width + x] != 0.toByte()) return true
            return false
        }
    }
}
