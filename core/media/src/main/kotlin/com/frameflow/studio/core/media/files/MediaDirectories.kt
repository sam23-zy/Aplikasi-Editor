package com.frameflow.studio.core.media.files

import java.io.File

/**
 * Where the app keeps media it makes: each project's folder (with its `media/`), the built-in
 * sounds, imported fonts, two caches that can always be made again (waveforms, and the analyses of
 * media and music that Auto Edit and Scenes measure), and the built-in music once rendered.
 */
data class MediaDirectories(
    val projects: File,
    val sounds: File,
    val fonts: File,
    val waveforms: File,
    val analysis: File,
    val music: File,
)

/** The file of a built-in sound; [VERSION] changes when the sounds are made differently, so old files are not reused. */
object SoundFiles {
    const val VERSION = 1

    fun file(dir: File, id: String) = File(dir, "$id-v$VERSION.wav")
}
