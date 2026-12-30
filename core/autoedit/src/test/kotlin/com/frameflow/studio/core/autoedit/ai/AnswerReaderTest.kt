package com.frameflow.studio.core.autoedit.ai

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class AnswerReaderTest {
    private val full = """
        {
          "summary": "A sunny day at the beach.",
          "style": "travel",
          "aspect": "9:16",
          "look": "warm",
          "music": "open-road",
          "title": "Pantai",
          "segments": [
            {"clip": 1, "start": 2.0, "end": 5.5, "speed": "1", "transition": "cut", "sound": true,
             "text": "Hello", "focus_x": 0.3, "focus_y": 0.6, "effect": "none", "motion": "none"},
            {"clip": 2, "seconds": 3, "transition": "dissolve", "sound": false, "focusX": 0.5, "focusY": 0.4,
             "effect": "film", "motion": "zoom_in", "extra": "ignored"}
          ]
        }
    """.trimIndent()

    @Test
    fun readsAPlainAnswer() {
        val answer = assertNotNull(AnswerReader.read(full))

        assertEquals("A sunny day at the beach.", answer.summary)
        assertEquals("travel", answer.style)
        assertEquals("9:16", answer.aspect)
        assertEquals("warm", answer.look)
        assertEquals("open-road", answer.music)
        assertEquals("Pantai", answer.title)
        assertEquals(
            AnswerSegment(
                clip = 1, startS = 2.0, endS = 5.5, seconds = null, speed = "1", transition = "cut", sound = true,
                text = "Hello", focusX = 0.3, focusY = 0.6, effect = "none", motion = "none",
            ),
            answer.segments[0],
        )
        assertEquals(
            AnswerSegment(
                clip = 2, startS = null, endS = null, seconds = 3.0, speed = null, transition = "dissolve", sound = false,
                text = null, focusX = 0.5, focusY = 0.4, effect = "film", motion = "zoom_in",
            ),
            answer.segments[1],
        )
    }

    @Test
    fun fencedJsonIsRead() {
        assertEquals(AnswerReader.read(full), AnswerReader.read("```json\n$full\n```"))
        assertEquals(AnswerReader.read(full), AnswerReader.read("Here is your edit:\n$full\nEnjoy!"))
        assertEquals(2, AnswerReader.read("Here is your edit: $full Enjoy!")?.segments?.size)
    }

    @Test
    fun numbersWrittenAsTextAreRead() {
        val answer = assertNotNull(
            AnswerReader.read("""{"segments": [{"clip": "clip 3", "start": "1.5", "end": "4s", "speed": "0.5x", "sound": "true"}]}"""),
        )
        val segment = answer.segments.single()
        assertEquals(3, segment.clip)
        assertEquals(1.5, segment.startS)
        assertEquals(4.0, segment.endS)
        assertEquals("0.5", segment.speed)
        assertEquals(true, segment.sound)

        assertEquals(true, AnswerReader.read("""{"segments": [{"clip": 1, "sound": "yes"}]}""")?.segments?.single()?.sound)
        assertEquals("2", AnswerReader.read("""{"segments": [{"clip": 1, "speed": "x2"}]}""")?.segments?.single()?.speed)
        assertEquals("0.75", AnswerReader.read("""{"segments": [{"clip": 1, "speed": 0.75}]}""")?.segments?.single()?.speed)
        assertEquals("1", AnswerReader.read("""{"segments": [{"clip": "1", "speed": 1.0, "start": "0:12.5"}]}""")?.segments?.single()?.speed)
        assertEquals(12.5, AnswerReader.read("""{"segments": [{"clip": 1, "start": "0:12.5"}]}""")?.segments?.single()?.startS)
    }

    @Test
    fun missingValuesStayNull() {
        val answer = assertNotNull(AnswerReader.read("""{"summary": "x", "segments": [{"clip": 1}, "not a segment", 7]}"""))

        assertEquals(listOf(AnswerSegment(1, null, null, null, null, null, null, null, null, null, null, null)), answer.segments)
        assertNull(answer.title)
        assertNull(answer.style)
    }

    @Test
    fun noSegmentsIsNoAnswer() {
        assertNull(AnswerReader.read("""{"summary": "x"}"""))
        assertNull(AnswerReader.read("not json"))
        assertNull(AnswerReader.read("""{"summary": "cut short", "segments": [{"clip": 1, "start": 0"""))
    }

    @Test
    fun idsMatchWhateverTheirCase() {
        assertEquals(idKey("dip_black"), idKey("Dip Black"))
        assertEquals(idKey("dip_black"), idKey("DIP-BLACK"))
        assertEquals("dipblack", idKey("dip_black"))
        assertEquals("9:16", idKey("9 : 16"))
    }
}
