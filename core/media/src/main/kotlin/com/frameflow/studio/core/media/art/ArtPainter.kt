package com.frameflow.studio.core.media.art

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.core.graphics.createBitmap
import com.frameflow.studio.core.model.ArtSize
import com.frameflow.studio.core.model.ArtSizes
import com.frameflow.studio.core.model.OwnedMedia
import kotlin.math.max
import kotlin.math.roundToInt

/** Draws the picture an art URI names (see [OwnedMedia]): from its name alone, the same every time. */
object ArtPainter {
    /** The size the picture is drawn at; null for a URI that names no picture the app draws. */
    fun size(uri: String): ArtSize? {
        OwnedMedia.stickerId(uri)?.let(StickerArt::byId)?.let { return ArtSize(ArtSizes.STICKER_PX, ArtSizes.STICKER_PX) }
        OwnedMedia.shapeSpec(uri)?.let { return ArtSize(ArtSizes.STICKER_PX, ArtSizes.STICKER_PX) }
        OwnedMedia.background(uri)?.takeIf { Backdrop.byId(it.id) != null }?.let { return ArtSize(it.width, it.height) }
        OwnedMedia.frame(uri)?.takeIf { FrameArt.byId(it.id) != null }?.let { return ArtSize(it.width, it.height) }
        return null
    }

    /** The full picture; null for a URI that names no picture the app draws. */
    fun draw(uri: String): Bitmap? {
        val size = size(uri) ?: return null
        return render(uri, size.width, size.height)
    }

    /** The picture drawn small for a panel, [px] on its long side. */
    fun preview(uri: String, px: Int): Bitmap? {
        val size = size(uri) ?: return null
        val scale = px.toFloat() / max(size.width, size.height)
        return render(uri, max(1, (size.width * scale).roundToInt()), max(1, (size.height * scale).roundToInt()))
    }

    private fun render(uri: String, width: Int, height: Int): Bitmap {
        val bitmap = createBitmap(width, height)
        val canvas = Canvas(bitmap)
        OwnedMedia.stickerId(uri)?.let(StickerArt::byId)?.draw(canvas, width.toFloat())
        OwnedMedia.shapeSpec(uri)?.let { ShapeArt.draw(canvas, it, width) }
        OwnedMedia.background(uri)?.let { Backdrop.byId(it.id) }?.let { BackdropArt.draw(canvas, it, width, height) }
        OwnedMedia.frame(uri)?.let { FrameArt.byId(it.id) }?.let { FrameDrawing.draw(canvas, it, width, height) }
        return bitmap
    }
}
