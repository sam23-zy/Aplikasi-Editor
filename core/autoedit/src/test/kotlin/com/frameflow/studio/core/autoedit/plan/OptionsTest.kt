package com.frameflow.studio.core.autoedit.plan

import com.frameflow.studio.core.model.AspectChoice
import com.frameflow.studio.core.model.TransitionKind
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json
import org.junit.Test

class OptionsTest {

    @Test
    fun optionsFollowTheStyleUntilSet() {
        val gaming = AutoEditOptions().withStyle(AutoEditStyle.GAMING)
        assertEquals(MusicChoice.Library("neon-rush"), gaming.effectiveMusic())
        assertTrue(gaming.effectiveOriginalSound())
        assertFalse(gaming.withStyle(AutoEditStyle.TRAVEL).effectiveOriginalSound())

        val silent = gaming.copy(music = MusicChoice.None, originalSound = false)
        assertEquals(MusicChoice.None, silent.withStyle(AutoEditStyle.TRAVEL).effectiveMusic())
        assertFalse(silent.withStyle(AutoEditStyle.BIRTHDAY).effectiveOriginalSound())
        val synced = silent.withStyle(AutoEditStyle.MUSIC_SYNC)
        assertEquals(MusicChoice.Library("pulse-drive"), synced.effectiveMusic())
        assertEquals(null, synced.music)

        val chosen = MusicChoice.Library("late-tape")
        assertEquals(chosen, AutoEditOptions(music = chosen).withStyle(AutoEditStyle.MUSIC_SYNC).effectiveMusic())
    }

    @Test
    fun withoutMusicTheClipsAreHeardUnlessTurnedOff() {
        val cinematic = AutoEditOptions(style = AutoEditStyle.CINEMATIC)
        assertFalse(cinematic.effectiveOriginalSound())

        val none = cinematic.copy(music = MusicChoice.None)
        assertTrue(none.effectiveOriginalSound())
        assertTrue(cinematic.effectiveOriginalSound(hasMusic = false))
        assertFalse(none.copy(originalSound = false).effectiveOriginalSound())
        assertFalse(none.withStyle(AutoEditStyle.MUSIC_SYNC).effectiveOriginalSound())
    }

    @Test
    fun musicSyncNeverPlaysWithoutMusic() {
        val options = AutoEditOptions(style = AutoEditStyle.MUSIC_SYNC, music = MusicChoice.None)

        assertEquals(MusicChoice.Library("pulse-drive"), options.effectiveMusic())
    }

    @Test
    fun socialMediaDefaultsToPortrait() {
        assertEquals(AspectChoice.R9_16, AutoEditOptions(style = AutoEditStyle.SOCIAL_MEDIA).effectiveAspect(AspectChoice.R16_9))
        assertEquals(AspectChoice.R16_9, AutoEditOptions(style = AutoEditStyle.TRAVEL).effectiveAspect(AspectChoice.R16_9))
        assertEquals(
            AspectChoice.R1_1,
            AutoEditOptions(style = AutoEditStyle.SOCIAL_MEDIA, aspect = AspectChoice.R1_1).effectiveAspect(AspectChoice.R16_9),
        )
    }

    @Test
    fun transitionSetsHoldTheirKinds() {
        val style = AutoEditStyle.LIFESTYLE
        assertEquals(
            listOf(TransitionKind.DISSOLVE, TransitionKind.DIP_BLACK, TransitionKind.DIP_WHITE, TransitionKind.BLUR),
            TransitionSet.SMOOTH.kinds(style),
        )
        assertEquals(
            setOf(
                TransitionKind.PUSH_LEFT, TransitionKind.PUSH_RIGHT, TransitionKind.PUSH_UP, TransitionKind.PUSH_DOWN,
                TransitionKind.SLIDE_LEFT, TransitionKind.SLIDE_RIGHT, TransitionKind.SLIDE_UP, TransitionKind.SLIDE_DOWN,
                TransitionKind.ZOOM_IN, TransitionKind.ZOOM_OUT, TransitionKind.SPIN,
            ),
            TransitionSet.DYNAMIC.kinds(style).toSet(),
        )
        assertEquals(11, TransitionSet.DYNAMIC.kinds(style).size)
        assertEquals(
            listOf(
                TransitionKind.GLITCH, TransitionKind.ZOOM_IN, TransitionKind.WIPE_LEFT,
                TransitionKind.WIPE_RIGHT, TransitionKind.WIPE_UP, TransitionKind.WIPE_DOWN,
            ),
            TransitionSet.GLITCH.kinds(style),
        )
        assertEquals(emptyList(), TransitionSet.CUTS_ONLY.kinds(style))
        assertEquals(style.palette, TransitionSet.STYLE.kinds(style))
    }

    @Test
    fun optionsSurviveJson() {
        val options = AutoEditOptions(
            style = AutoEditStyle.BIRTHDAY,
            durationS = 30,
            music = MusicChoice.Phone("content://media/external/audio/media/42", "Song.mp3"),
            aspect = AspectChoice.R4_5,
            transitions = TransitionSet.GLITCH,
            intensity = Intensity.HIGH,
            originalSound = false,
            order = ItemOrder.BY_DATE,
            title = "Mia turns 7",
            seed = 3,
        )

        val json = Json.encodeToString(AutoEditOptions.serializer(), options)

        assertEquals(options, Json.decodeFromString(AutoEditOptions.serializer(), json))
        assertEquals(AutoEditOptions(), Json.decodeFromString(AutoEditOptions.serializer(), "{}"))
        assertEquals(listOf(15, 30, 45, 60), AutoEditOptions.DURATIONS)
        assertEquals(60, AutoEditOptions.MAX_TITLE)
    }
}
