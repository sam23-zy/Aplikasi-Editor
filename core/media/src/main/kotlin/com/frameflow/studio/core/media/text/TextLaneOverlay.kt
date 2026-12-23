package com.frameflow.studio.core.media.text

import android.graphics.Bitmap
import android.util.Pair
import androidx.annotation.OptIn
import androidx.core.graphics.createBitmap
import androidx.media3.common.C
import androidx.media3.common.OverlaySettings
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BitmapOverlay
import com.frameflow.studio.core.media.render.TextLane
import com.frameflow.studio.core.model.CaptionStyle
import com.frameflow.studio.core.model.LayerPlacement
import com.frameflow.studio.core.model.TextClip
import com.frameflow.studio.core.model.placementAt

/**
 * Draws one text lane over the video: at each composition time, the lane's item showing then (its
 * items never overlap), placed, turned and moved as its keyframes (or placement) and motion say. A title is drawn
 * once at the largest scale its motion reaches and only shrunk, so it stays sharp; a caption cue
 * is drawn in the lane's caption style where [CaptionLayout] puts it. With nothing to show, a
 * clear pixel is drawn instead.
 */
@OptIn(UnstableApi::class)
class TextLaneOverlay(
    private val lane: TextLane,
    frameWidth: Int,
    frameHeight: Int,
    private val renderer: TextRenderer,
    private val graphemes: GraphemeCounter = GraphemeCounter.Icu,
) : BitmapOverlay() {
    private var width = frameWidth
    private var height = frameHeight

    // Media3 asks for the bitmap and then the settings of the same frame: they are worked out once.
    private var shownAtUs = C.TIME_UNSET
    private var shown: Shown? = null

    override fun configure(videoSize: Size) {
        super.configure(videoSize)
        if (videoSize.width > 0 && videoSize.height > 0 && (videoSize.width != width || videoSize.height != height)) {
            width = videoSize.width
            height = videoSize.height
            shownAtUs = C.TIME_UNSET
        }
    }

    override fun getBitmap(presentationTimeUs: Long): Bitmap = at(presentationTimeUs).bitmap

    override fun getOverlaySettings(presentationTimeUs: Long): OverlaySettings = at(presentationTimeUs).settings

    private fun at(timeUs: Long): Shown {
        shown?.takeIf { timeUs == shownAtUs }?.let { return it }
        return work(timeUs).also {
            shown = it
            shownAtUs = timeUs
        }
    }

    private fun work(timeUs: Long): Shown {
        val item = itemAt(timeUs) ?: return Shown.nothing
        val captions = lane.captions
        return if (captions != null) cue(item, captions) else title(item, timeUs)
    }

    private fun title(item: TextClip, timeUs: Long): Shown {
        val frame = TextMotion.at(item, timeUs, graphemes)
        // The animation goes on top of where the keyframes have put it.
        val placement = item.placementAt(timeUs)
        // Nothing to see, and a scale of 0 would leave Media3 nothing to invert.
        if (placement.opacity * frame.alpha <= INVISIBLE || placement.scale * frame.scale <= INVISIBLE) return Shown.nothing
        val drawn = renderer.render(
            item.text,
            item.style,
            width,
            height,
            scale = item.largestScale() * TextMotion.maxScale(item.animation),
            visibleGraphemes = frame.visibleGraphemes,
        ) ?: return Shown.nothing
        return Shown(drawn.bitmap, settings(placement, frame, drawn.scale))
    }

    private fun cue(cue: TextClip, captions: CaptionStyle): Shown {
        val drawn = renderer.render(cue.text, captions.style, width, height, scale = 1f, visibleGraphemes = null) ?: return Shown.nothing
        val placement = CaptionLayout.center(captions, blockHeightFraction = drawn.blockHeight / drawn.scale / height)
        return Shown(drawn.bitmap, settings(placement, STILL, drawn.scale))
    }

    /** The largest scale the title's keyframes reach, or its own: it is drawn once at that size and only shrunk. */
    private fun TextClip.largestScale(): Float = if (keyframes.isEmpty()) placement.scale else keyframes.maxOf { it.placement.scale }

    /** The lane's item showing at [timeUs], found by its start: the items are in order and never overlap. */
    private fun itemAt(timeUs: Long): TextClip? {
        val items = lane.items
        var low = 0
        var high = items.lastIndex
        var found = -1
        while (low <= high) {
            val middle = (low + high) ushr 1
            if (items[middle].startUs <= timeUs) {
                found = middle
                low = middle + 1
            } else {
                high = middle - 1
            }
        }
        return items.getOrNull(found)?.takeIf { timeUs < it.endUs }
    }

    /**
     * Media3's settings for a bitmap drawn at [drawnScale]: its anchor in the frame's coordinates
     * (−1 to 1, y up), its scale back from the drawing's to the one showing, and its turn, which
     * Media3 takes counter-clockwise.
     */
    private fun settings(placement: LayerPlacement, frame: TextFrame, drawnScale: Float): OverlaySettings = TextSettings(
        alphaScale = (placement.opacity * frame.alpha).coerceIn(0f, 1f),
        scale = placement.scale * frame.scale / drawnScale,
        rotationDegrees = -(placement.rotationDegrees + frame.rotationDegrees),
        anchorX = 2 * (placement.centerX + frame.offsetX) - 1,
        anchorY = 1 - 2 * (placement.centerY + frame.offsetY),
    )

    /** What one frame shows. */
    private class Shown(val bitmap: Bitmap, val settings: OverlaySettings) {
        companion object {
            /** A clear pixel at no opacity, shared by every lane. */
            val nothing: Shown by lazy {
                Shown(createBitmap(1, 1), TextSettings(0f, 1f, 0f, 0f, 0f))
            }
        }
    }

    /**
     * Settings made directly, as Media3's builder refuses anchors outside the frame, where a title
     * may be placed or slide.
     */
    private class TextSettings(
        private val alphaScale: Float,
        scale: Float,
        private val rotationDegrees: Float,
        anchorX: Float,
        anchorY: Float,
    ) : OverlaySettings {
        private val scale = Pair.create(scale, scale)
        private val anchor = Pair.create(anchorX, anchorY)

        override fun getAlphaScale(): Float = alphaScale

        override fun getBackgroundFrameAnchor(): Pair<Float, Float> = anchor

        override fun getScale(): Pair<Float, Float> = scale

        override fun getRotationDegrees(): Float = rotationDegrees
    }

    private companion object {
        const val INVISIBLE = 0.001f

        /** A caption does not move. */
        val STILL = TextFrame(alpha = 1f, offsetX = 0f, offsetY = 0f, scale = 1f, rotationDegrees = 0f, visibleGraphemes = null)
    }
}
