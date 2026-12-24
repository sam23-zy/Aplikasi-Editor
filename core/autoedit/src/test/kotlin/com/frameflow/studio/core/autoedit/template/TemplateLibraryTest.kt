package com.frameflow.studio.core.autoedit.template

import com.frameflow.studio.core.autoedit.music.MusicTrack
import com.frameflow.studio.core.model.ArtSizes
import com.frameflow.studio.core.model.AspectRatio
import com.frameflow.studio.core.model.LayerPlacement
import com.frameflow.studio.core.model.OwnedMedia
import com.frameflow.studio.core.model.Template
import com.frameflow.studio.core.model.TemplateCategory
import com.frameflow.studio.core.model.TemplateCodec
import com.frameflow.studio.core.model.TemplateColors
import com.frameflow.studio.core.model.TextEnter
import com.frameflow.studio.core.model.isValid
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Test

class TemplateLibraryTest {
    private val all = TemplateLibrary.all
    private val intros = all.filter { it.category == TemplateCategory.INTRO_OUTRO }
    private val others = all.filter { it.category != TemplateCategory.INTRO_OUTRO }

    @Test
    fun thereAreThirtyTemplatesThreeInEachCategory() {
        assertEquals(
            listOf(
                "beat-drop", "glow-up", "rapid-fire", "widescreen", "night-drive", "epic-reveal",
                "level-up", "pixel-rush", "victory-lap", "passport", "road-trip", "island-days",
                "daily-dump", "story-time", "loop-it", "launch-day", "spotlight", "team-update",
                "portfolio", "contact-sheet", "golden-light", "party-time", "make-a-wish", "birthday-burst",
                "memory-lane", "seasons", "family-album", "bold-intro", "neon-title", "the-end",
            ),
            all.map { it.id },
        )
        TemplateCategory.entries.forEach { category ->
            assertEquals(3, all.count { it.category == category }, category.name)
        }
        assertEquals(TemplateCategory.entries, all.map { it.category }.distinct(), "listed category by category")
    }

    @Test
    fun idsAndNamesAreUnique() {
        assertEquals(all.size, all.map { it.id }.toSet().size)
        assertEquals(all.size, all.map { it.name }.toSet().size)
        assertEquals("Beat Drop", TemplateLibrary.byId("beat-drop")?.name)
        assertEquals("The End", TemplateLibrary.byId("the-end")?.name)
        assertNull(TemplateLibrary.byId("nothing"))
    }

    @Test
    fun everyTemplateIsValid() {
        all.forEach { assertTrue(it.isValid, it.id) }
    }

    @Test
    fun everyTemplateSurvivesItsJson() {
        all.forEach { assertEquals(it, TemplateCodec.decode(TemplateCodec.encode(it)), it.id) }
    }

    @Test
    fun everyTemplateHasItsOwnPosterColours() {
        assertEquals(all.size, all.map { it.colors.top }.toSet().size, "no two posters share a top colour")
        assertEquals(all.size, all.map { it.colors.bottom }.toSet().size, "no two posters share a bottom colour")
        all.forEach {
            assertNotEquals(TemplateColors(0xFF2A2A33, 0xFF0E0E12), it.colors, it.id)
            assertNotEquals(it.colors.top, it.colors.bottom, it.id)
            assertEquals(0xFF000000, it.colors.top and 0xFF000000, "${it.id} is opaque")
            assertEquals(0xFF000000, it.colors.bottom and 0xFF000000, "${it.id} is opaque")
        }
    }

    @Test
    fun aspectsFollowTheirCategory() {
        val wide = setOf(TemplateCategory.CINEMATIC, TemplateCategory.BUSINESS, TemplateCategory.SLIDESHOW, TemplateCategory.INTRO_OUTRO)
        all.forEach {
            val expected = when (it.category) {
                in wide -> AspectRatio.Landscape16x9
                TemplateCategory.PHOTOGRAPHY -> AspectRatio.Portrait4x5
                else -> AspectRatio.Portrait9x16
            }
            assertEquals(expected, it.aspect, it.id)
        }
    }

    @Test
    fun everyTemplateHasLibraryMusicAtItsTempo() {
        all.forEach {
            val track = assertNotNull(MusicTrack.byId(assertNotNull(it.music, it.id).trackId), it.id)
            assertEquals(track.bpm.toFloat(), it.tempoBpm, it.id)
        }
    }

    @Test
    fun lengthsSuitTheirKind() {
        intros.forEach { assertTrue(it.lengthUs() in 3_000_000L..8_000_000L, "${it.id} lasts ${it.lengthUs()} µs") }
        others.forEach { assertTrue(it.lengthUs() in 8_000_000L..30_000_000L, "${it.id} lasts ${it.lengthUs()} µs") }
    }

    @Test
    fun introsHaveOneOrTwoMediaSlotsABigTitleAndASound() {
        assertEquals(3, intros.size)
        intros.forEach {
            assertTrue(it.mediaSlots in 1..2, "${it.id} has ${it.mediaSlots} media slots")
            assertTrue(it.texts.any { text -> text.style.size >= 0.12f && text.animation.enter != TextEnter.NONE }, "${it.id} has a big animated title")
            assertTrue(it.sounds.isNotEmpty(), "${it.id} has a sound")
        }
    }

    @Test
    fun everyOtherTemplateHasATitleAndFourSlotsOrMore() {
        others.forEach {
            assertTrue(it.mediaSlots >= 4, "${it.id} has ${it.mediaSlots} media slots")
            assertTrue(it.texts.isNotEmpty(), "${it.id} has a title")
        }
    }

    @Test
    fun slotCountsFollowTheTable() {
        val media = listOf(10, 8, 12, 6, 8, 6, 10, 8, 8, 8, 10, 8, 12, 6, 6, 6, 8, 6, 8, 8, 6, 8, 6, 10, 10, 8, 8, 1, 2, 1)
        assertEquals(media, all.map { it.mediaSlots })
        assertEquals(listOf("bold-intro", "the-end"), all.filter { it.slots.size > it.mediaSlots }.map { it.id })
        assertEquals(1, TemplateLibrary.byId("bold-intro")!!.slots.count { it.art != null })
        assertEquals(1, TemplateLibrary.byId("the-end")!!.slots.count { it.art != null })
    }

    @Test
    fun picturesAreDrawnForTheTemplatesShape() {
        all.forEach { template ->
            val size = ArtSizes.forAspect(template.aspect)
            template.slots.mapNotNull { it.art }.forEach { card ->
                val art = assertNotNull(OwnedMedia.background(card), card)
                assertEquals(size.width to size.height, art.width to art.height, "${template.id}: $card")
            }
            template.overlays.filter { OwnedMedia.frame(it.uri) != null }.forEach { frame ->
                val art = OwnedMedia.frame(frame.uri)!!
                assertEquals(size.width to size.height, art.width to art.height, "${template.id}: ${frame.uri}")
                assertEquals(LayerPlacement(), frame.placement, "${template.id}: a frame covers the whole picture")
            }
        }
    }

    @Test
    fun overlaysLieWithinTheTemplate() {
        all.forEach { template ->
            template.overlays.forEach {
                assertTrue(it.startBeat + it.beats <= template.beats + 1e-3f, "${template.id}: ${it.uri} ends past the end")
            }
        }
    }

    @Test
    fun transitionsFitTheirSlots() {
        all.forEach { template ->
            template.slots.zipWithNext().forEach { (before, after) ->
                val transition = after.transition ?: return@forEach
                assertTrue(transition.beats <= minOf(before.beats, after.beats) / 2, "${template.id}: a ${transition.beats}-beat transition")
            }
        }
    }

    @Test
    fun placeholdersAreShortDisplayWords() {
        all.flatMap { it.texts }.forEach {
            assertTrue(it.text.length in 2..28, "\"${it.text}\" is short display words")
            assertEquals(it.text.trim(), it.text)
        }
    }

    @Test
    fun everyBundledFontTitlesATemplateAndNoneTitlesMoreThanThree() {
        val titleFonts = all.map { template -> template.texts.first().style.fontId }
        titleFonts.groupingBy { it }.eachCount().forEach { (font, count) -> assertTrue(count <= 3, "$font titles $count templates") }
        val bundled = listOf("bebas", "anton", "archivo-black", "abril", "pacifico", "great-vibes", "bangers", "press-start", "audiowide", "monoton")
        assertEquals(bundled.map { "builtin:$it" }.toSet(), titleFonts.filter { it.startsWith("builtin:") }.toSet())
    }
}
