package com.frameflow.studio.core.autoedit.ai

import com.frameflow.studio.core.autoedit.music.MusicTrack
import com.frameflow.studio.core.autoedit.plan.AutoEditStyle
import com.frameflow.studio.core.model.AspectChoice
import com.frameflow.studio.core.model.EffectKind
import com.frameflow.studio.core.model.TransitionKind
import kotlin.math.roundToLong

enum class PhotoMotion { ZOOM_IN, ZOOM_OUT }

/** One segment the checks kept: everything the builder needs, every value within range. */
data class CheckedSegment(
    /** The clip's [EditClip.number]. */
    val clip: Int,
    /** The source range; a photo's is 0 until its time on screen. */
    val startUs: Long,
    val endUs: Long,
    /** 1 for photos. */
    val speed: Float,
    /** Into this segment; null is a cut. */
    val transition: TransitionKind?,
    val sound: Boolean,
    val text: String?,
    val focusX: Float,
    val focusY: Float,
    val effect: EffectKind?,
    /** Photos only. */
    val motion: PhotoMotion?,
) {
    val playedUs: Long get() = ((endUs - startUs) / speed.toDouble()).roundToLong()
}

/** An answer after every check (design §7): only what can be built. */
data class CheckedEdit(
    val summary: String,
    val style: AutoEditStyle,
    /** The person's choice, else the AI's valid one, else null. */
    val aspect: AspectChoice?,
    val look: String?,
    /** The AI's track, used only when the person left the music to the AI. */
    val music: MusicTrack?,
    val title: String?,
    val segments: List<CheckedSegment>,
    /** Readable clips in no segment. */
    val unusedClips: Int,
)
