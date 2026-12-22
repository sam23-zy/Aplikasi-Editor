package com.frameflow.studio.core.media.render

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import kotlin.math.roundToLong

/**
 * The first sequence of a layered composition. Media3's compositor takes the output's frame times
 * from its first input and draws it on top, so this is a transparent picture lasting the whole
 * project at the frame rate: the output keeps a steady rate whatever the layers hold, and the
 * compositor settings hide it.
 */
@OptIn(UnstableApi::class)
object ClockSequence {
    /** A 16×16 PNG, every pixel transparent. */
    private const val TRANSPARENT_PNG =
        "iVBORw0KGgoAAAANSUhEUgAAABAAAAAQCAYAAAAf8/9hAAAAEklEQVR42mNgGAWjYBSMAggAAAQQAAGvRYgsAAAAAElFTkSuQmCC"

    fun of(lengthUs: Long, frameRate: Int): EditedMediaItemSequence {
        val picture = MediaItem.Builder()
            .setUri("data:image/png;base64,$TRANSPARENT_PNG")
            .setMimeType(MimeTypes.IMAGE_PNG)
            .setImageDurationMs((lengthUs / 1_000.0).roundToLong().coerceAtLeast(1))
            .build()
        val clock = EditedMediaItem.Builder(picture).setFrameRate(frameRate).build()
        return EditedMediaItemSequence.Builder(setOf(C.TRACK_TYPE_VIDEO)).addItem(clock).build()
    }
}
