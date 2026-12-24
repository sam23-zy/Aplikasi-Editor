package com.frameflow.studio.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class TemplateCodecTest {
    private val full = testTemplate.copy(
        overlays = listOf(TemplateOverlay("ff-sticker:heart", startBeat = 2f, beats = 4f)),
        music = TemplateMusic("neon-rush", startBar = 1),
        sounds = listOf(TemplateSound("boom", beat = 8f, volume = 0.8f)),
        colors = TemplateColors(0xFF3A1C71, 0xFF0B0B10),
        canvasArgb = 0xFF101014,
        slots = testTemplate.slots.mapIndexed { index, slot ->
            if (index == 3) slot.copy(art = OwnedMedia.backgroundUri("ink", 1080, 1920), motion = SlotMotion.ZOOM_IN) else slot
        },
    )

    @Test
    fun codecRoundTrips() {
        assertEquals(full, TemplateCodec.decode(TemplateCodec.encode(full)))
        assertEquals(testTemplate, TemplateCodec.decode(TemplateCodec.encode(testTemplate)))
    }

    @Test
    fun codecRefusesNewerVersions() {
        val newer = TemplateCodec.encode(full).replaceFirst("\"version\":1", "\"version\":2")

        assertNull(TemplateCodec.decode(newer))
    }

    @Test
    fun codecRefusesInvalidTemplates() {
        assertNull(TemplateCodec.decode(TemplateCodec.encode(full.copy(tempoBpm = 500f))))
        assertNull(TemplateCodec.decode(TemplateCodec.encode(full.copy(slots = emptyList(), texts = emptyList()))))
    }

    @Test
    fun codecIgnoresUnknownKeys() {
        val extra = TemplateCodec.encode(full).replaceFirst("{", "{\"colour\":\"x\",")

        assertEquals(full, TemplateCodec.decode(extra))
    }

    @Test
    fun codecRefusesGarbage() {
        assertNull(TemplateCodec.decode("{"))
        assertNull(TemplateCodec.decode(""))
        assertNull(TemplateCodec.decode("[]"))
        assertNull(TemplateCodec.decode("""{"id":"x"}"""))
        assertNull(TemplateCodec.decode(TemplateCodec.encode(full).replace("\"width\":9", "\"width\":0")))
    }
}
