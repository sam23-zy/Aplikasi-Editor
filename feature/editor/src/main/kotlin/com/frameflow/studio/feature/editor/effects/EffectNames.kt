package com.frameflow.studio.feature.editor.effects

import androidx.annotation.StringRes
import com.frameflow.studio.core.model.EffectKind
import com.frameflow.studio.feature.editor.R

/** The name an effect goes by. */
@StringRes
internal fun EffectKind.label(): Int = when (this) {
    EffectKind.BLUR -> R.string.editor_effect_blur
    EffectKind.GLOW -> R.string.editor_effect_glow
    EffectKind.GLITCH -> R.string.editor_effect_glitch
    EffectKind.VHS -> R.string.editor_effect_vhs
    EffectKind.FILM -> R.string.editor_effect_film
    EffectKind.RETRO -> R.string.editor_effect_retro
    EffectKind.LIGHT_LEAK -> R.string.editor_effect_light_leak
    EffectKind.SHAKE -> R.string.editor_effect_shake
    EffectKind.WAVE -> R.string.editor_effect_wave
    EffectKind.NOISE_REDUCTION -> R.string.editor_effect_noise_reduction
}
