package com.frameflow.studio.core.media.files

import java.io.File

/**
 * Where the app keeps media it makes: each project's folder (with its `media/`), the built-in
 * sounds, imported fonts, two caches that can always be made again (waveforms, and the analyses of
 * media and music that Auto Edit and Scenes measure), the built-in music once rendered, the
 * pictures the app draws (stickers, shapes, background cards and frames), the templates the person
 * saves, the numbered placeholders a template plays before it is filled (a cache), and the cloud
 * results waiting to be saved or used (`files/ai-results`, never backed up).
 */
data class MediaDirectories(
    val projects: File,
    val sounds: File,
    val fonts: File,
    val waveforms: File,
    val analysis: File,
    val music: File,
    val art: File,
    val templates: File,
    val placeholders: File,
    val aiResults: File = File(projects.parentFile ?: projects, AI_RESULTS),
) {
    companion object {
        const val AI_RESULTS = "ai-results"
    }
}

/** The file of a built-in sound; [VERSION] changes when the sounds are made differently, so old files are not reused. */
object SoundFiles {
    const val VERSION = 1

    fun file(dir: File, id: String) = File(dir, "$id-v$VERSION.wav")
}
