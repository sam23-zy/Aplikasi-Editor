package com.frameflow.studio.core.autoedit.plan

import com.frameflow.studio.core.autoedit.music.MusicTrack
import com.frameflow.studio.core.model.EffectKind
import com.frameflow.studio.core.model.TextStyle
import com.frameflow.studio.core.model.TransitionKind
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Test

class StylesTest {

    @Test
    fun everyStyleKeepsItsTable() {
        val gaming = AutoEditStyle.GAMING
        assertEquals(1_200_000L, gaming.clipUs)
        assertEquals(listOf(2), gaming.beatsPerCut)
        assertEquals(0.6f, gaming.transitionChance)
        assertEquals(listOf(TransitionKind.GLITCH, TransitionKind.ZOOM_IN, TransitionKind.SPIN, TransitionKind.PUSH_UP), gaming.palette)
        assertEquals(250_000L, gaming.transitionUs)
        assertEquals("vivid", gaming.look)
        assertEquals(0.6f, gaming.lookStrength)
        assertEquals(StyleEffect(EffectKind.GLITCH, 0.35f, accentsOnly = true), gaming.effect)
        assertEquals(0.8f, gaming.motionTarget)
        assertEquals(0.3f, gaming.soundWeight)
        assertEquals(MusicTrack.NEON_RUSH, gaming.defaultTrack)
        assertTrue(gaming.originalSound)
        assertEquals(30_000_000L, gaming.autoCapUs)

        assertEquals(listOf(AutoEditStyle.CINEMATIC), AutoEditStyle.entries.filter { it.slowMotion })
        assertEquals(listOf(AutoEditStyle.MINIMAL), AutoEditStyle.entries.filter { it.stillPhotos })
        assertEquals(listOf(AutoEditStyle.MUSIC_SYNC), AutoEditStyle.entries.filter { it.downbeatsOnly })
        assertEquals(500_000L, AutoEditStyle.MUSIC_SYNC.clipUs)
        assertEquals(listOf(2, 1), AutoEditStyle.MUSIC_SYNC.beatsPerCut)
        assertEquals(listOf(4, 8), AutoEditStyle.CINEMATIC.beatsPerCut)
    }

    @Test
    fun capsSoundAndTracksFollowTheDesign() {
        val caps = AutoEditStyle.entries.groupBy({ it.autoCapUs }, { it })
        assertEquals(
            setOf(AutoEditStyle.SOCIAL_MEDIA, AutoEditStyle.FAST_MONTAGE, AutoEditStyle.GAMING, AutoEditStyle.MUSIC_SYNC),
            caps.getValue(30_000_000L).toSet(),
        )
        assertEquals(
            setOf(AutoEditStyle.TRAVEL, AutoEditStyle.LIFESTYLE, AutoEditStyle.BIRTHDAY, AutoEditStyle.PROFESSIONAL),
            caps.getValue(45_000_000L).toSet(),
        )
        assertEquals(setOf(AutoEditStyle.CINEMATIC, AutoEditStyle.MEMORIES, AutoEditStyle.MINIMAL), caps.getValue(60_000_000L).toSet())
        assertEquals(
            setOf(AutoEditStyle.GAMING, AutoEditStyle.BIRTHDAY, AutoEditStyle.SOCIAL_MEDIA, AutoEditStyle.PROFESSIONAL),
            AutoEditStyle.entries.filter { it.originalSound }.toSet(),
        )
        assertEquals(11, AutoEditStyle.entries.map { it.defaultTrack }.toSet().size)
        assertTrue(AutoEditStyle.entries.none { it.defaultTrack == MusicTrack.LATE_TAPE })
    }

    @Test
    fun everyTitleLookIsValidAndUsesTheSystemFonts() {
        for (style in AutoEditStyle.entries) {
            val title = style.title
            assertTrue(title.style.isValid && title.placement.isValid && title.animation.isValid, style.name)
            assertTrue(title.style.fontId.removePrefix("system:") in TextStyle.SYSTEM_FONTS, "${style.name} uses ${title.style.fontId}")
        }
    }

    @Test
    fun intensityScales() {
        assertEquals(0.9f, Intensity.HIGH.chance(AutoEditStyle.MEMORIES))
        assertEquals(0.455f, Intensity.HIGH.strength(StyleEffect(EffectKind.GLITCH, 0.35f, accentsOnly = true)), 1e-6f)
        assertEquals(1f, Intensity.HIGH.strength(StyleEffect(EffectKind.FILM, 0.9f, accentsOnly = false)))
        assertEquals(1.35f, Intensity.LOW.clipScale)
        assertEquals(0.3f, Intensity.LOW.chance(AutoEditStyle.LIFESTYLE), 1e-6f)
        assertEquals(1.12f, Intensity.MEDIUM.photoZoom)
    }
}
