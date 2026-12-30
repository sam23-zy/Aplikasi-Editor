package com.frameflow.studio.core.autoedit.plan

import com.frameflow.studio.core.autoedit.music.MusicTrack
import com.frameflow.studio.core.model.TextStyle
import java.lang.reflect.Modifier
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Test

class StylesTest {

    @Test
    fun stylesKeepTheirTracksAndTitleLooks() {
        assertEquals(
            listOf(
                AutoEditStyle.CINEMATIC to MusicTrack.WIDE_HORIZONS,
                AutoEditStyle.TRAVEL to MusicTrack.OPEN_ROAD,
                AutoEditStyle.GAMING to MusicTrack.NEON_RUSH,
                AutoEditStyle.LIFESTYLE to MusicTrack.GOLDEN_HOUR,
                AutoEditStyle.BIRTHDAY to MusicTrack.PARTY_LIGHTS,
                AutoEditStyle.MEMORIES to MusicTrack.PAPER_MEMORIES,
                AutoEditStyle.SOCIAL_MEDIA to MusicTrack.FEED_LOOP,
                AutoEditStyle.PROFESSIONAL to MusicTrack.CLEAR_PATH,
                AutoEditStyle.FAST_MONTAGE to MusicTrack.QUICK_CUTS,
                AutoEditStyle.MINIMAL to MusicTrack.STILL_WATER,
                AutoEditStyle.MUSIC_SYNC to MusicTrack.PULSE_DRIVE,
            ),
            AutoEditStyle.entries.map { it to it.defaultTrack },
        )
        assertEquals(11, AutoEditStyle.entries.map { it.defaultTrack }.toSet().size)
        assertTrue(AutoEditStyle.entries.none { it.defaultTrack == MusicTrack.LATE_TAPE })
        for (style in AutoEditStyle.entries) {
            val title = style.title
            assertTrue(title.style.isValid && title.placement.isValid && title.animation.isValid, style.name)
            assertTrue(title.style.fontId.removePrefix("system:") in TextStyle.SYSTEM_FONTS, "${style.name} uses ${title.style.fontId}")
        }
    }

    @Test
    fun stylesCarryNoCuttingRules() {
        val fields = AutoEditStyle::class.java.declaredFields.filterNot { Modifier.isStatic(it.modifiers) }.map { it.name }
        assertEquals(setOf("defaultTrack", "title"), fields.toSet())
    }
}
