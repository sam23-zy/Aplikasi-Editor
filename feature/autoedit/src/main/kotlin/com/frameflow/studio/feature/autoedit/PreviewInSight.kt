package com.frameflow.studio.feature.autoedit

import com.frameflow.studio.core.media.preview.PreviewPlayer

/**
 * Starts a screen's [preview] only while the screen is in sight. A preview made ready while the
 * screen is out of sight (the person moved on, or left the app, while it was being made) waits,
 * and starts when the screen is back in sight; one paused by the screen going out of sight stays
 * paused. A screen is in sight when its view model is made.
 */
internal class PreviewInSight(private val preview: PreviewPlayer) {
    private var inSight = true
    private var waiting = false

    /** The screen is in sight again: a start that waited for it happens now. */
    fun onStart() {
        inSight = true
        if (waiting) {
            waiting = false
            preview.play()
        }
    }

    /** The screen went out of sight: the preview pauses. */
    fun onStop() {
        inSight = false
        preview.pause()
    }

    /** Starts the preview now if the screen is in sight, or else when it is back. */
    fun start() {
        if (inSight) preview.play() else waiting = true
    }

    /** A start still waiting for the screen is called off: there is nothing to play. */
    fun cancel() {
        waiting = false
    }
}
