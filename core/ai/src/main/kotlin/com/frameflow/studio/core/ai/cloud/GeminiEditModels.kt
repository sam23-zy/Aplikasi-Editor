package com.frameflow.studio.core.ai.cloud

import kotlinx.serialization.Serializable

/**
 * A Gemini model Auto Edit may use: [name] like "models/gemini-3.0-flash", and the most it may
 * write in one answer when the model list says.
 */
@Serializable
data class GeminiModel(val name: String, val displayName: String, val outputTokenLimit: Int? = null)

/** Which of the key's models can make an edit, and which one Auto Edit uses unless the person picks. */
object GeminiEditModels {
    private const val GENERATE = "generateContent"
    private val VERSION = Regex("gemini-(\\d+)(?:\\.(\\d+))?")

    /** Words in a model's name that mark one made for something other than reading pictures and sound into text. */
    private val OTHER_USES = listOf("image", "tts", "audio", "live", "embedding", "aqa", "computer-use", "robotics")

    /** The models that can answer generateContent and are named models/gemini-…, for none of the other uses. */
    fun eligible(models: List<ListedModel>): List<GeminiModel> = models
        .filter { model ->
            val name = model.name.lowercase()
            GENERATE in model.methods && name.startsWith("models/gemini-") && OTHER_USES.none { it in name }
        }
        .map { GeminiModel(it.name, it.displayName, it.outputTokenLimit) }

    /**
     * The model Auto Edit uses unless the person picks: one named …-flash-latest; else the highest
     * Flash that is not Lite, a stable one before any preview; else the highest version, stable first.
     */
    fun default(models: List<GeminiModel>): GeminiModel? =
        models.firstOrNull { it.name.lowercase().endsWith("-flash-latest") }
            ?: models.filter { "flash" in it.name.lowercase() && "lite" !in it.name.lowercase() }.minWithOrNull(ORDER)
            ?: models.minWithOrNull(ORDER)

    /** The [saved] choice while [models] still lists it, else the default. */
    fun resolve(models: List<GeminiModel>, saved: String?): GeminiModel? =
        models.firstOrNull { it.name == saved } ?: default(models)

    /** Stable before preview, then the highest version, then by name. */
    private val ORDER: Comparator<GeminiModel> = compareBy<GeminiModel> { isPreview(it) }
        .thenByDescending { version(it).first }
        .thenByDescending { version(it).second }
        .thenBy { it.name }

    private fun isPreview(model: GeminiModel): Boolean = model.name.lowercase().let { "preview" in it || "exp" in it }

    /** (major, minor) from the name; a name without a version sorts below every version. */
    private fun version(model: GeminiModel): Pair<Int, Int> {
        val match = VERSION.find(model.name.lowercase()) ?: return -1 to -1
        val major = match.groupValues[1].toIntOrNull() ?: return -1 to -1
        val minor = match.groupValues[2].takeIf { it.isNotEmpty() }?.toIntOrNull() ?: 0
        return major to minor
    }
}
