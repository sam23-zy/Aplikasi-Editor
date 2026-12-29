package com.frameflow.studio

import androidx.navigationevent.NavigationEvent
import androidx.navigationevent.NavigationEventDispatcher
import androidx.navigationevent.NavigationEventInput
import org.junit.Test

/**
 * Android 14 goes on animating a back gesture's progress after the window that took it has let go
 * of its input, as when a swipe closes a sheet. The app must ignore that late progress, not stop
 * (the release monkey found it: "This input is not added to any dispatcher").
 */
class BackGestureTest {
    @Test
    fun progressAfterTheInputIsRemovedIsIgnored() {
        val dispatcher = NavigationEventDispatcher()
        val input = WindowInput()
        dispatcher.addInput(input)
        input.started()

        dispatcher.removeInput(input)
        input.progressed()
    }

    @Test
    fun progressAfterTheDispatcherIsDisposedIsIgnored() {
        val dispatcher = NavigationEventDispatcher()
        val input = WindowInput()
        dispatcher.addInput(input)
        input.started()

        dispatcher.dispose()
        input.progressed()
    }

    /** Stands in for the window's back input, which the platform keeps calling. */
    private class WindowInput : NavigationEventInput() {
        fun started() = dispatchOnBackStarted(NavigationEvent(touchX = 0f, touchY = 400f, progress = 0f))

        fun progressed() = dispatchOnBackProgressed(NavigationEvent(touchX = 40f, touchY = 400f, progress = 0.3f))
    }
}
