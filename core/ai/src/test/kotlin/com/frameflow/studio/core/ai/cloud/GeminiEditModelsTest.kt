package com.frameflow.studio.core.ai.cloud

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GeminiEditModelsTest {
    private fun listed(id: String, vararg methods: String = arrayOf("generateContent", "countTokens"), limit: Int? = 65_536) =
        ListedModel("models/$id", id.uppercase(), methods.toList(), limit)

    private fun model(id: String) = GeminiModel("models/$id", id)

    @Test
    fun eligibleKeepsGenerateContentGeminiModelsOnly() {
        val all = listOf(
            listed("gemini-2.5-flash", limit = 65_536),
            listed("gemini-2.5-flash-image"),
            listed("gemini-2.5-flash-preview-tts"),
            listed("gemini-embedding-001", "embedContent"),
            listed("veo-3.0-generate-001", "predictLongRunning"),
            listed("gemini-live-2.5-flash"),
            listed("gemma-3-27b-it"),
            listed("gemini-2.5-pro", "countTokens"),
            listed("aqa", "generateAnswer"),
            listed("gemini-2.5-computer-use-preview"),
            listed("gemini-robotics-er-1.5-preview"),
            listed("gemini-2.5-flash-native-audio-preview"),
        )

        assertEquals(listOf(GeminiModel("models/gemini-2.5-flash", "GEMINI-2.5-FLASH", 65_536)), GeminiEditModels.eligible(all))
    }

    @Test
    fun flashLatestAliasIsTheDefault() {
        val models = listOf(model("gemini-2.5-pro"), model("gemini-flash-latest"), model("gemini-3.8-flash"))

        assertEquals(model("gemini-flash-latest"), GeminiEditModels.default(models))
    }

    @Test
    fun highestStableFlashWithoutAnAlias() {
        val models = listOf(
            model("gemini-2.5-flash"),
            model("gemini-3.8-flash-preview-05-20"),
            model("gemini-3.0-flash"),
            model("gemini-3.8-flash-lite"),
            model("gemini-flash-lite-latest"),
        )

        assertEquals(model("gemini-3.0-flash"), GeminiEditModels.default(models))
    }

    @Test
    fun previewFlashWhenThereIsNoStableOne() {
        val models = listOf(model("gemini-3.8-flash-preview"), model("gemini-2.5-pro"))

        assertEquals(model("gemini-3.8-flash-preview"), GeminiEditModels.default(models))
    }

    @Test
    fun highestVersionWithoutAFlash() {
        assertEquals(model("gemini-3.0-pro"), GeminiEditModels.default(listOf(model("gemini-2.5-pro"), model("gemini-3.0-pro"))))
        assertEquals(model("gemini-2.5-pro"), GeminiEditModels.default(listOf(model("gemini-3.0-pro-exp"), model("gemini-2.5-pro"))))
        assertEquals(model("gemini-10.0-pro"), GeminiEditModels.default(listOf(model("gemini-9.5-pro"), model("gemini-10.0-pro"))))
        assertNull(GeminiEditModels.default(emptyList()))
    }

    @Test
    fun aSavedModelThatLeftTheListGivesWayToTheDefault() {
        val models = listOf(model("gemini-2.5-pro"), model("gemini-3.0-flash"))

        assertEquals(model("gemini-3.0-flash"), GeminiEditModels.resolve(models, saved = "models/gemini-old"))
        assertEquals(model("gemini-3.0-flash"), GeminiEditModels.resolve(models, saved = null))
        assertEquals(model("gemini-2.5-pro"), GeminiEditModels.resolve(models, saved = "models/gemini-2.5-pro"))
        assertNull(GeminiEditModels.resolve(emptyList(), saved = "models/gemini-2.5-pro"))
    }
}
