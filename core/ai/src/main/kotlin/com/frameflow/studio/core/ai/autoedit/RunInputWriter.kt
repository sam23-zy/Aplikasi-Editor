package com.frameflow.studio.core.ai.autoedit

import android.os.SystemClock
import android.util.Log
import com.frameflow.studio.core.autoedit.ai.EditClip
import com.frameflow.studio.core.autoedit.ai.MediaKey
import com.frameflow.studio.core.media.autoedit.PictureWriter
import java.io.File
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** What a run's inputs came to: each written picture or sound by its key, and those that could not be written. */
data class WrittenInputs(val files: Map<MediaKey, File>, val missing: Set<MediaKey>, val pictureBytes: Long, val soundBytes: Long)

/** Writes the pictures and sound one AI Auto Edit run sends, on the phone. */
interface InputWriter {
    /**
     * [pictures] of [clips], each fitted in a [side]-pixel square, and the sound of the clips
     * numbered in [sound], written into [folder]. [onWritten] hears after each one, written or not,
     * how many of them have been tried. A picture or sound that cannot be written is listed in
     * [WrittenInputs.missing]; the run goes on without it.
     */
    suspend fun write(
        clips: List<EditClip>,
        pictures: List<MediaKey>,
        sound: Set<Int>,
        side: Int,
        folder: File,
        onWritten: (done: Int, total: Int) -> Unit,
    ): WrittenInputs
}

/**
 * The phone's [InputWriter]: pictures from [PictureWriter] at JPEG quality 70, each video's through
 * one frame reader, then sound from [ClipSoundWriter]. Files are named `c<clip>-<µs>.jpg`,
 * `c<clip>-photo.jpg` and `c<clip>.aac`. Its log holds counts, bytes and milliseconds only.
 */
class RunInputWriter @Inject constructor(
    private val pictures: PictureWriter,
    private val sound: ClipSoundWriter,
) : InputWriter {
    override suspend fun write(
        clips: List<EditClip>,
        pictures: List<MediaKey>,
        sound: Set<Int>,
        side: Int,
        folder: File,
        onWritten: (done: Int, total: Int) -> Unit,
    ): WrittenInputs {
        val started = SystemClock.elapsedRealtime()
        if (!folder.isDirectory && !folder.mkdirs()) throw IOException("Cannot make the run's folder")
        val byNumber = clips.associateBy { it.number }
        val total = pictures.size + sound.size
        val files = linkedMapOf<MediaKey, File>()
        val missing = linkedSetOf<MediaKey>()
        var done = 0
        fun tried() = onWritten(++done, total)

        for ((number, keys) in pictures.groupBy { it.clip }) {
            val clip = byNumber[number]
            if (clip == null) {
                keys.forEach { missing += it; tried() }
                continue
            }
            val written = this.pictures.write(clip.item.asset, keys.map { it.atUs }, side, QUALITY, onEach = { tried() }) { atUs ->
                File(folder, pictureName(number, atUs))
            }
            for (key in keys) if (key.atUs in written) files[key] = File(folder, pictureName(number, key.atUs)) else missing += key
        }
        for (number in sound) {
            currentCoroutineContext().ensureActive()
            val key = MediaKey(number, null, sound = true)
            val clip = byNumber[number]
            val file = File(folder, "c$number.aac")
            if (clip != null && !clip.isPhoto && this.sound.write(clip.item.asset, file)) files[key] = file else missing += key
            tried()
        }

        val pictureBytes = files.filterKeys { !it.sound }.values.sumOf { it.length() }
        val soundBytes = files.filterKeys { it.sound }.values.sumOf { it.length() }
        Log.i(
            TAG,
            "inputs: ${files.keys.count { !it.sound }} pictures ($pictureBytes B), ${files.keys.count { it.sound }} sounds ($soundBytes B), " +
                "${missing.size} missing, ${SystemClock.elapsedRealtime() - started} ms",
        )
        return WrittenInputs(files, missing, pictureBytes, soundBytes)
    }

    private fun pictureName(clip: Int, atUs: Long?): String = if (atUs == null) "c$clip-photo.jpg" else "c$clip-$atUs.jpg"

    private companion object {
        const val TAG = "FfAutoEdit"
        const val QUALITY = 70
    }
}
