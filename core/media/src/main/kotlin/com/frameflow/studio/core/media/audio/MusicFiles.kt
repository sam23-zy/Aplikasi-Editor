package com.frameflow.studio.core.media.audio

import com.frameflow.studio.core.autoedit.music.MusicTrack
import java.io.File
import java.io.IOException

/**
 * The files of the built-in music: `<id>-v<version>.m4a` in the music folder. A file is written
 * under a `.part` name and renamed once whole, so one that is there is always whole. Before a
 * track is written again, a `.part` left by a process that died and the track's files of other
 * versions are removed.
 */
object MusicFiles {
    private const val EXTENSION = ".m4a"
    private const val PART = ".part"

    fun file(dir: File, track: MusicTrack): File = File(dir, "${track.id}-v${track.version}$EXTENSION")

    /** Removes [track]'s leftover `.part` files and its files of other versions; every other file stays. */
    fun prepare(dir: File, track: MusicTrack) {
        val current = file(dir, track).name
        val own = Regex("^${Regex.escape(track.id)}-v\\d+${Regex.escape(EXTENSION)}(${Regex.escape(PART)})?$")
        dir.listFiles()?.filter { it.isFile && it.name != current && own.matches(it.name) }?.forEach { it.delete() }
    }

    /**
     * Writes [track]'s file: [render] fills a `.part` file, which is renamed once it returns. Throws
     * [IOException] when the file cannot be stored; whatever [render] throws leaves nothing behind.
     */
    fun write(dir: File, track: MusicTrack, render: (part: File) -> Unit): File {
        if (!dir.isDirectory && !dir.mkdirs()) throw IOException("Cannot make $dir")
        prepare(dir, track)
        val file = file(dir, track)
        val part = File(dir, file.name + PART)
        try {
            render(part)
            if (part.length() == 0L) throw IOException("Nothing was rendered for ${track.id}")
            if (!part.renameTo(file)) throw IOException("Cannot store ${track.id}")
            return file
        } finally {
            part.delete()
        }
    }
}
