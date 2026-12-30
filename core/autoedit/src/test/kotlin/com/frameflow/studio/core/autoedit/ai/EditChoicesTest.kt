package com.frameflow.studio.core.autoedit.ai

import com.frameflow.studio.core.autoedit.plan.AutoEditStyle
import com.frameflow.studio.core.autoedit.plan.MusicChoice
import com.frameflow.studio.core.model.AspectChoice
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.serialization.json.Json

class EditChoicesTest {
    @Test
    fun descriptionIsCleanedAndCut() {
        assertEquals("holiday vlog cheerful", cleanDescription("  holiday\u0007vlog\n\ncheerful  "))
        assertEquals("a".repeat(300), cleanDescription("a".repeat(400)))
        // The 300th character is the first half of an emoji, which is never split.
        val emojiAtTheEdge = "a".repeat(299) + "\uD83D\uDE00" + "b"
        assertEquals("a".repeat(299), cleanDescription(emojiAtTheEdge))
    }

    @Test
    fun choicesSurviveSavedState() {
        val choices = EditChoices(
            style = AutoEditStyle.TRAVEL,
            aspect = AspectChoice.R9_16,
            lengthS = 30,
            music = MusicChoice.None,
            engine = EditEngine.NANO,
        )

        val saved = Json.encodeToString(EditChoices.serializer(), choices)

        assertEquals(choices, Json.decodeFromString(EditChoices.serializer(), saved))
    }
}
