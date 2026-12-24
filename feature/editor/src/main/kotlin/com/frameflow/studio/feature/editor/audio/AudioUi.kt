package com.frameflow.studio.feature.editor.audio

import androidx.annotation.StringRes
import com.frameflow.studio.core.media.audio.Sound
import com.frameflow.studio.core.model.ProjectDocument
import com.frameflow.studio.core.model.TrackKind
import com.frameflow.studio.core.model.fits
import com.frameflow.studio.core.model.maxTracks
import com.frameflow.studio.feature.editor.R

/** A voice-over being recorded: how long so far, and how loud the microphone is now, 0 to 1. */
data class RecordingUi(val elapsedUs: Long, val level: Float)

/** Whether the app may use the microphone, as the Record panel shows it. */
enum class MicAccess {
    ALLOWED,

    /** Not asked yet: Record asks first. */
    NOT_ASKED,

    /** Refused, and it can be asked again. */
    REFUSED,

    /** Refused for good: only the system's settings can allow it. */
    BLOCKED,
}

/** A built-in sound's name in the app's language. */
@get:StringRes
internal val Sound.label: Int
    get() = when (this) {
        Sound.WHOOSH -> R.string.sound_whoosh
        Sound.SWISH -> R.string.sound_swish
        Sound.POP -> R.string.sound_pop
        Sound.CLICK -> R.string.sound_click
        Sound.TAP -> R.string.sound_tap
        Sound.DING -> R.string.sound_ding
        Sound.CHIME -> R.string.sound_chime
        Sound.RISE -> R.string.sound_rise
        Sound.DROP -> R.string.sound_drop
        Sound.BOOM -> R.string.sound_boom
        Sound.SHUTTER -> R.string.sound_shutter
        Sound.SPARKLE -> R.string.sound_sparkle
        Sound.GLITCH -> R.string.sound_glitch
        Sound.HEARTBEAT -> R.string.sound_heartbeat
        Sound.TYPEWRITER -> R.string.sound_typewriter
        Sound.BASS_DROP -> R.string.sound_bass_drop
        Sound.NOTIFICATION -> R.string.sound_notification
        Sound.APPLAUSE -> R.string.sound_applause
    }

/**
 * The longest stretch from [atUs] that is free on one lane of [kind]: [Long.MAX_VALUE] while a
 * new lane can still be made, zero when every lane has an item at [atUs].
 */
internal fun ProjectDocument.roomAt(kind: TrackKind, atUs: Long): Long {
    val lanes = timeline.tracks.filter { it.kind == kind }
    if (lanes.size < kind.maxTracks) return Long.MAX_VALUE
    return lanes.maxOfOrNull { lane ->
        if (!lane.fits(atUs, 1)) {
            0L
        } else {
            val next = (lane.clips.map { it.startUs } + lane.texts.map { it.startUs }).filter { it > atUs }.minOrNull()
            if (next == null) Long.MAX_VALUE else next - atUs
        }
    } ?: 0L
}
