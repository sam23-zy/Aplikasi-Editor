package com.frameflow.studio.core.media.render

import com.frameflow.studio.core.model.TransitionKind
import org.junit.Assert.assertEquals
import org.junit.Test

class TransitionMotionTest {
    @Test
    fun everyKindIsFullyInAtTheEndAndUntouchedAtTheStart() {
        TransitionKind.entries.forEach { kind ->
            assertEquals("$kind incoming at the end", LayerLook(), TransitionMotion.incoming(kind, 1f))
            assertEquals("$kind outgoing at the start", LayerLook(), TransitionMotion.outgoing(kind, 0f))
        }
    }

    @Test
    fun dissolveIsHalfwayAtHalfTime() {
        assertEquals(LayerLook(alpha = 0.5f), TransitionMotion.incoming(TransitionKind.DISSOLVE, 0.5f))
        assertEquals(LayerLook(alpha = 0f), TransitionMotion.incoming(TransitionKind.DISSOLVE, 0f))
        assertEquals(LayerLook(), TransitionMotion.outgoing(TransitionKind.DISSOLVE, 0.5f))
    }

    @Test
    fun slideLeftEntersFromTheRight() {
        assertEquals(LayerLook(offsetX = 1f), TransitionMotion.incoming(TransitionKind.SLIDE_LEFT, 0f))
        assertEquals(LayerLook(offsetX = 0.5f), TransitionMotion.incoming(TransitionKind.SLIDE_LEFT, 0.5f))
        assertEquals(LayerLook(offsetX = -1f), TransitionMotion.incoming(TransitionKind.SLIDE_RIGHT, 0f))
        assertEquals(LayerLook(offsetY = 1f), TransitionMotion.incoming(TransitionKind.SLIDE_UP, 0f))
        assertEquals(LayerLook(offsetY = -1f), TransitionMotion.incoming(TransitionKind.SLIDE_DOWN, 0f))
        assertEquals(LayerLook(), TransitionMotion.outgoing(TransitionKind.SLIDE_LEFT, 0.5f))
    }

    @Test
    fun pushMovesBothClips() {
        assertEquals(LayerLook(offsetX = 0.5f), TransitionMotion.incoming(TransitionKind.PUSH_LEFT, 0.5f))
        assertEquals(LayerLook(offsetX = -0.5f), TransitionMotion.outgoing(TransitionKind.PUSH_LEFT, 0.5f))
        assertEquals(LayerLook(offsetX = 1f), TransitionMotion.outgoing(TransitionKind.PUSH_RIGHT, 1f))
        assertEquals(LayerLook(offsetY = -1f), TransitionMotion.outgoing(TransitionKind.PUSH_UP, 1f))
        assertEquals(LayerLook(offsetY = 1f), TransitionMotion.outgoing(TransitionKind.PUSH_DOWN, 1f))
    }

    @Test
    fun dipToBlackIsBlackInTheMiddle() {
        val black = 0xFF000000.toInt()
        assertEquals(LayerLook(dipArgb = black, dip = 1f), TransitionMotion.incoming(TransitionKind.DIP_BLACK, 0.5f))
        assertEquals(LayerLook(dipArgb = black, dip = 1f), TransitionMotion.outgoing(TransitionKind.DIP_BLACK, 0.5f))
        assertEquals(LayerLook(alpha = 0f), TransitionMotion.incoming(TransitionKind.DIP_BLACK, 0.25f).copy(dipArgb = 0, dip = 0f))
        assertEquals(0xFFFFFFFF.toInt(), TransitionMotion.outgoing(TransitionKind.DIP_WHITE, 0.25f).dipArgb)
        assertEquals(1f, TransitionMotion.outgoing(TransitionKind.DIP_WHITE, 0.75f).dip)
    }

    @Test
    fun wipeEdgeSweeps() {
        assertEquals(LayerLook(wipe = Wipe(WipeDirection.LEFT, 0.5f)), TransitionMotion.incoming(TransitionKind.WIPE_LEFT, 0.5f))
        assertEquals(LayerLook(wipe = Wipe(WipeDirection.DOWN, 0f)), TransitionMotion.incoming(TransitionKind.WIPE_DOWN, 0f))
        assertEquals(LayerLook(circle = 0.5f), TransitionMotion.incoming(TransitionKind.CIRCLE, 0.5f))
    }

    @Test
    fun progressIsClampedOutsideTheWindow() {
        val window = TransitionWindow(TransitionKind.DISSOLVE, startUs = 2_000_000, durationUs = 1_000_000, incoming = true)

        assertEquals(0f, TransitionMotion.progress(window, 1_000_000), 0f)
        assertEquals(0.25f, TransitionMotion.progress(window, 2_250_000), 1e-6f)
        assertEquals(1f, TransitionMotion.progress(window, 9_000_000), 0f)
    }
}
