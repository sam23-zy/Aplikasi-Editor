package com.frameflow.studio.core.model

import kotlinx.serialization.Serializable

/** A look drawn over a clip's or photo's picture. [forPhotos] when it needs no time to show. */
@Serializable
enum class EffectKind(val forPhotos: Boolean) {
    BLUR(true),
    GLOW(true),
    GLITCH(false),
    VHS(true),
    FILM(true),
    RETRO(true),
    LIGHT_LEAK(true),
    SHAKE(false),
    WAVE(false),
    NOISE_REDUCTION(true),
}

/** An effect and how strongly it shows, 0 (not at all) to 1. */
@Serializable
data class EffectChoice(
    val kind: EffectKind,
    val intensity: Float = DEFAULT_INTENSITY,
) {
    val isValid: Boolean get() = intensity.isFinite() && intensity in 0f..1f

    companion object {
        const val DEFAULT_INTENSITY = 0.5f
    }
}

/** Effects a clip or a photo may hold. */
const val MAX_EFFECTS = 3

/** At most [MAX_EFFECTS], of distinct kinds, each valid; on a photo, only kinds that are forPhotos. */
fun List<EffectChoice>.areValidEffects(forPhoto: Boolean): Boolean =
    size <= MAX_EFFECTS &&
        all { it.isValid && (!forPhoto || it.kind.forPhotos) } &&
        map { it.kind }.distinct().size == size
