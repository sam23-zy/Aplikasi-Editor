package com.frameflow.studio.core.media.effects

import com.frameflow.studio.core.model.EffectKind

/** Where each effect's shaders are, in the module's assets. */
object EffectShaders {
    const val VERTEX = "shaders/frameflow_layer.vert"

    /** "shaders/frameflow_effect_<kind in lower case>.frag" */
    fun fragmentOf(kind: EffectKind): String = "shaders/frameflow_effect_${kind.name.lowercase()}.frag"
}
