package com.frameflow.studio.core.autoedit.ai

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

class AnswerSchemaTest {
    private fun JsonObject.obj(name: String) = getValue(name).jsonObject
    private fun JsonObject.strings(name: String) = getValue(name).jsonArray.map { it.jsonPrimitive.content }

    @Test
    fun schemaListsEveryBuildingBlock() {
        val schema = AnswerSchema.schema()
        val top = schema.obj("properties")
        val segments = top.obj("segments")
        val segment = segments.obj("items")
        val each = segment.obj("properties")

        val sizes = mapOf(
            "transition" to each.obj("transition").strings("enum").size,
            "look" to top.obj("look").strings("enum").size,
            "style" to top.obj("style").strings("enum").size,
            "music" to top.obj("music").strings("enum").size,
            "effect" to each.obj("effect").strings("enum").size,
            "aspect" to top.obj("aspect").strings("enum").size,
            "speed" to each.obj("speed").strings("enum").size,
            "motion" to each.obj("motion").strings("enum").size,
        )
        assertEquals(
            mapOf("transition" to 22, "look" to 13, "style" to 11, "music" to 13, "effect" to 8, "aspect" to 5, "speed" to 5, "motion" to 3),
            sizes,
        )
        assertTrue("cut" in each.obj("transition").strings("enum"))
        for (name in listOf("look", "music")) assertTrue("none" in top.obj(name).strings("enum"), name)
        assertTrue("none" in each.obj("effect").strings("enum"))
        assertEquals(1, segments.getValue("minItems").jsonPrimitive.int)
        assertEquals(80, segments.getValue("maxItems").jsonPrimitive.int)
        assertEquals(40, top.obj("title").getValue("maxLength").jsonPrimitive.int)
        assertEquals(40, each.obj("text").getValue("maxLength").jsonPrimitive.int)
        assertEquals(setOf("summary", "segments"), schema.strings("required").toSet())
        assertEquals(listOf("clip"), segment.strings("required"))
        assertEquals("integer", each.obj("clip").getValue("type").jsonPrimitive.content)
        assertEquals("boolean", each.obj("sound").getValue("type").jsonPrimitive.content)
    }
}
