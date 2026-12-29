package com.frameflow.studio.feature.autoedit

import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.Composition
import com.frameflow.studio.core.media.preview.PreviewPlayer

/**
 * Hands a screen's [preview] its compositions only while the screen is in sight. One made while
 * the screen is out of sight (the person moved on, or left the app, while it was being made)
 * waits here, so that a screen nobody sees prepares no decoders beside the screen in front; it is
 * handed over, and starts, when the screen is back in sight. A preview paused by the screen going
 * out of sight stays paused. A screen is in sight when its view model is made.
 */
@OptIn(UnstableApi::class)
internal class PreviewInSight(private val preview: PreviewPlayer) {
    private var inSight = true
    private var waiting: Composition? = null

    /** The screen is in sight again: a preview that waited for it is handed over and starts now. */
    fun onStart() {
        inSight = true
        waiting?.let {
            waiting = null
            show(it)
        }
    }

    /** The screen went out of sight: the preview pauses. */
    fun onStop() {
        inSight = false
        preview.pause()
    }

    /**
     * Plays [composition] from its start: now if the screen is in sight, or else once it is back.
     * Null clears the preview at once, in sight or not.
     */
    fun show(composition: Composition?) {
        if (composition == null) {
            waiting = null
            preview.setComposition(null, 0)
        } else if (inSight) {
            preview.setComposition(composition, 0)
            preview.play()
        } else {
            waiting = composition
        }
    }

    /** A preview still waiting for the screen is dropped: there is nothing to play. */
    fun cancel() {
        waiting = null
    }
}
