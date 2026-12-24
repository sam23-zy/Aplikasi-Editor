package com.frameflow.studio.feature.editor.work

/** What the editor waits for while it makes new media; the timeline, tools and transport wait with it. */
sealed interface EditorWork {
    /** A frame is being saved as a picture for Freeze. */
    data object Freezing : EditorWork

    /** A clip is being rendered backwards, [progress] of the way (0..1, in whole percent); it can be cancelled. */
    data class Reversing(val progress: Float) : EditorWork
}
