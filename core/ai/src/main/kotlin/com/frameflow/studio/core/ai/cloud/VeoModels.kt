package com.frameflow.studio.core.ai.cloud

import kotlinx.serialization.Serializable

/** A Veo model the Gemini API offers: [name] like "models/veo-3.1-generate-preview". */
@Serializable
data class VeoModel(val name: String, val displayName: String)

object VeoModels {
    private val VERSION = Regex("veo-(\\d+)(?:\\.(\\d+))?")

    /**
     * The newest of [models]: the highest Veo version; on a tie a full model before a fast one,
     * then a release before a preview, then the first by name.
     */
    fun newest(models: List<VeoModel>): VeoModel? = models.minWithOrNull(
        compareByDescending<VeoModel> { version(it).first }
            .thenByDescending { version(it).second }
            .thenBy { "fast" in it.name.lowercase() }
            .thenBy { "preview" in it.name.lowercase() }
            .thenBy { it.name },
    )

    /** (major, minor) from the name; a name without a version sorts below every version. */
    private fun version(model: VeoModel): Pair<Int, Int> {
        val match = VERSION.find(model.name.lowercase()) ?: return -1 to -1
        val major = match.groupValues[1].toIntOrNull() ?: return -1 to -1
        val minor = match.groupValues[2].takeIf { it.isNotEmpty() }?.toIntOrNull() ?: 0
        return major to minor
    }
}
