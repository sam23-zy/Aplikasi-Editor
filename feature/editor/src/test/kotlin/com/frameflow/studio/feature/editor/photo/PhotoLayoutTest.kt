package com.frameflow.studio.feature.editor.photo

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import kotlin.test.assertEquals
import org.junit.Test

class PhotoLayoutTest {
    private fun assertNear(expected: Rect, actual: Rect, tolerance: Float = 1e-3f) {
        val pairs = listOf(expected.left to actual.left, expected.top to actual.top, expected.right to actual.right, expected.bottom to actual.bottom)
        for ((e, a) in pairs) assertEquals(e, a, tolerance, "expected $expected, was $actual")
    }

    @Test
    fun aWidePhotoFitsTheWidth_aTallOneTheHeight() {
        assertNear(Rect(10f, 225f, 390f, 415f), fittedFrame(aspect = 2f, width = 400f, height = 640f, inset = 10f))
        assertNear(Rect(110f, 10f, 290f, 370f), fittedFrame(aspect = 0.5f, width = 400f, height = 380f, inset = 10f))
    }

    @Test
    fun aCanvasSmallerThanItsInsetFitsNothing() {
        assertEquals(Rect.Zero, fittedFrame(aspect = 1f, width = 16f, height = 400f, inset = 10f))
    }

    @Test
    fun atScaleOneThePhotoIsTheFittedFrame_andTheViewReachesPastIt() {
        val fitted = Rect(0f, 100f, 400f, 300f)
        val zoom = PhotoZoom()

        assertNear(fitted, zoom.displayed(fitted))
        // The 400×400 surface shows the frame's width and half its height again above and below.
        assertNear(Rect(0f, -0.5f, 1f, 1.5f), viewOf(zoom.displayed(fitted), width = 400f, height = 400f))
    }

    @Test
    fun zoomKeepsThePointUnderTheFingers() {
        val fitted = Rect(0f, 0f, 400f, 200f)
        val focus = Offset(100f, 50f)

        val zoomed = PhotoZoom().zoomedBy(2f, focus, fitted)

        val shown = zoomed.displayed(fitted)
        assertEquals(800f, shown.width, 1e-3f)
        // The frame point under the fingers (a quarter across, a quarter down) is still there.
        assertEquals(focus.x, shown.left + 0.25f * shown.width, 1e-3f)
        assertEquals(focus.y, shown.top + 0.25f * shown.height, 1e-3f)
    }

    @Test
    fun zoomStopsAtOneAndAtFive() {
        val fitted = Rect(0f, 0f, 400f, 200f)

        assertEquals(PhotoZoom(), PhotoZoom().zoomedBy(0.5f, Offset(10f, 10f), fitted))
        assertEquals(PhotoZoom.MAX_SCALE, PhotoZoom().zoomedBy(9f, fitted.center, fitted).scale)
    }

    @Test
    fun panningStopsAtThePhotosEdge() {
        val fitted = Rect(0f, 0f, 400f, 200f)
        val zoomed = PhotoZoom(scale = 2f)

        val far = zoomed.pannedBy(Offset(10_000f, -10_000f), fitted)

        // Dragged right as far as it goes: the photo's left edge sits on the frame's left edge.
        val shown = far.displayed(fitted)
        assertEquals(fitted.left, shown.left, 1e-3f)
        assertEquals(fitted.bottom, shown.bottom, 1e-3f)
    }

    @Test
    fun atScaleOneNothingPans() {
        val fitted = Rect(0f, 0f, 400f, 200f)
        assertEquals(PhotoZoom(), PhotoZoom().pannedBy(Offset(50f, 50f), fitted))
    }

    @Test
    fun doubleTapZoomsInWhereTapped_andBackOut() {
        val fitted = Rect(0f, 0f, 400f, 200f)

        val zoomed = PhotoZoom().toggled(Offset(100f, 100f), fitted)
        assertEquals(PhotoZoom.DOUBLE_TAP_SCALE, zoomed.scale)
        assertEquals(PhotoZoom(), zoomed.toggled(Offset(100f, 100f), fitted))
    }
}
