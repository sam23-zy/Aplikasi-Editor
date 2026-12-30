package com.frameflow.studio.core.autoedit.ai

import com.frameflow.studio.core.autoedit.music.MusicTrack
import com.frameflow.studio.core.autoedit.plan.AutoEditStyle
import com.frameflow.studio.core.autoedit.plan.PlanItem
import com.frameflow.studio.core.autoedit.plan.photo
import com.frameflow.studio.core.autoedit.plan.s
import com.frameflow.studio.core.autoedit.plan.video
import com.frameflow.studio.core.model.AspectChoice
import com.frameflow.studio.core.model.EffectKind
import com.frameflow.studio.core.model.TransitionKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AnswerCheckerTest {
    private fun clip(fps: Float? = 30f, lengthUs: Long = 10.s): PlanItem = video(durationUs = lengthUs, fps = fps ?: 30f).let {
        if (fps != null) it else it.copy(asset = it.asset.copy(frameRate = null), analysis = it.analysis?.copy(frameRate = null))
    }

    private fun seg(
        clip: Int?,
        start: Double? = null,
        end: Double? = null,
        seconds: Double? = null,
        speed: String? = null,
        transition: String? = null,
        sound: Boolean? = null,
        text: String? = null,
        focusX: Double? = null,
        focusY: Double? = null,
        effect: String? = null,
        motion: String? = null,
    ) = AnswerSegment(clip, start, end, seconds, speed, transition, sound, text, focusX, focusY, effect, motion)

    private fun answer(
        vararg segments: AnswerSegment,
        summary: String? = "An edit.",
        style: String? = null,
        aspect: String? = null,
        look: String? = null,
        music: String? = null,
        title: String? = null,
    ) = EditAnswer(summary, style, aspect, look, music, title, segments.toList())

    private fun check(answer: EditAnswer, items: List<PlanItem> = listOf(clip(), clip()), choices: EditChoices = EditChoices()) =
        AnswerChecker.check(answer, EditClips.of(items), choices)

    private fun checked(answer: EditAnswer, items: List<PlanItem> = listOf(clip(), clip()), choices: EditChoices = EditChoices()) =
        assertNotNull(check(answer, items, choices))

    @Test
    fun segmentsNamingNoClipAreDropped() {
        assertNull(check(answer(seg(3, 0.0, 2.0), seg(0, 0.0, 2.0), seg(null, 0.0, 2.0))))

        val edit = checked(answer(seg(3, 0.0, 2.0), seg(2, 0.0, 2.0)))
        assertEquals(listOf(2), edit.segments.map { it.clip })
    }

    @Test
    fun videoTimesAreClampedAndTooShortRangesDropped() {
        val early = checked(answer(seg(1, -1.0, 4.0))).segments.single()
        assertEquals(0L to 4.s, early.startUs to early.endUs)
        val late = checked(answer(seg(1, 8.0, 30.0))).segments.single()
        assertEquals(8.s to 10.s, late.startUs to late.endUs)

        assertEquals(listOf(2), checked(answer(seg(1, 9.8, 10.5), seg(2, 0.0, 2.0))).segments.map { it.clip }, "0.2 s is left")
        assertEquals(listOf(2), checked(answer(seg(1, 5.0, 5.0), seg(2, 0.0, 2.0))).segments.map { it.clip })
    }

    @Test
    fun missingEndDropsAVideoSegmentAndMissingStartIsZero() {
        assertNull(check(answer(seg(1, start = 2.0))))

        val segment = checked(answer(seg(1, end = 3.0))).segments.single()
        assertEquals(0L to 3.s, segment.startUs to segment.endUs)
    }

    @Test
    fun photosLastBetweenPointEightAndSixSeconds() {
        val edit = checked(answer(seg(1, seconds = 0.2), seg(2, seconds = 9.0), seg(3)), items = listOf(photo(), photo(), photo()))

        assertEquals(listOf(0.8.s, 6.s, 2.5.s), edit.segments.map { it.endUs - it.startUs })
        assertTrue(edit.segments.all { it.startUs == 0L })
    }

    @Test
    fun speedIsTheNearestAllowed() {
        val edit = checked(answer(seg(1, 0.0, 3.0, speed = "1.2"), seg(1, 3.0, 6.0, speed = "1.8"), seg(1, 6.0, 9.0, speed = "fast")))

        assertEquals(listOf(1f, 2f, 1f), edit.segments.map { it.speed })
    }

    @Test
    fun halfSpeedNeedsFiftyFrames() {
        val slow = answer(seg(1, 0.0, 3.0, speed = "0.5"))

        assertEquals(0.5f, checked(slow, items = listOf(clip(fps = 60f))).segments.single().speed)
        assertEquals(0.75f, checked(slow, items = listOf(clip(fps = 30f))).segments.single().speed)
        assertEquals(0.75f, checked(slow, items = listOf(clip(fps = null))).segments.single().speed, "unknown counts as under 50")
    }

    @Test
    fun fastSpeedKeepsThePlayedLengthAtLeastPointFourSeconds() {
        val segment = checked(answer(seg(1, 1.0, 1.6, speed = "2"))).segments.single()

        assertEquals(1.5f, segment.speed)
        assertEquals(400_000L, segment.playedUs)
    }

    @Test
    fun photosIgnoreSpeed() {
        val segment = checked(answer(seg(1, seconds = 3.0, speed = "2")), items = listOf(photo())).segments.single()

        assertEquals(1f, segment.speed)
        assertEquals(3.s, segment.playedUs)
    }

    @Test
    fun aRepeatOfMoreThanHalfIsDropped() {
        val edit = checked(
            answer(seg(1, 0.0, 4.0), seg(1, 1.0, 3.0), seg(1, 3.0, 8.0), seg(2, seconds = 2.0), seg(2, seconds = 3.0)),
            items = listOf(clip(), photo()),
        )

        assertEquals(listOf(1 to 0L, 1 to 3.s, 2 to 0L), edit.segments.map { it.clip to it.startUs })
        assertEquals(2.s, edit.segments.last().endUs, "the photo is kept the first time")
    }

    @Test
    fun unknownTransitionIsACutAndTheFirstHasNone() {
        val edit = checked(
            answer(seg(1, 0.0, 2.0, transition = "dissolve"), seg(1, 2.0, 4.0, transition = "swirl"), seg(1, 4.0, 6.0, transition = "Dip Black")),
        )

        assertEquals(listOf(null, null, TransitionKind.DIP_BLACK), edit.segments.map { it.transition })
        assertNull(checked(answer(seg(1, 0.0, 2.0), seg(1, 2.0, 4.0, transition = "cut"))).segments.last().transition)
    }

    @Test
    fun textsAreCleanedAndCutAtAWord() {
        assertEquals("Hari Raya di kampung bersama keluarga", AnswerChecker.cleanText("  Hari Raya di kampung bersama keluarga tercinta  ", 40))
        assertEquals("Hi there", AnswerChecker.cleanText("Hi\u0000 there", 40))
        assertEquals("Hi there", AnswerChecker.cleanText("Hi\nthere", 40))
        assertEquals("a".repeat(40), AnswerChecker.cleanText("a".repeat(50), 40))
        assertNull(AnswerChecker.cleanText("   ", 40))
        assertNull(AnswerChecker.cleanText(null, 40))

        val edit = checked(answer(seg(1, 0.0, 2.0, text = " Selamat\tpagi "), title = "\u0007"))
        assertEquals("Selamat pagi", edit.segments.single().text)
        assertNull(edit.title)
    }

    @Test
    fun summaryIsCutAtTwoHundred() {
        val long = List(60) { "word" }.joinToString(" ")

        val summary = checked(answer(seg(1, 0.0, 2.0), summary = long)).summary

        assertTrue(summary.length <= 200)
        assertTrue(long.startsWith(summary) && long[summary.length] == ' ', "cut at a word")
        assertEquals("", checked(answer(seg(1, 0.0, 2.0), summary = null)).summary)
    }

    @Test
    fun unknownLookEffectAndMusicBecomeNone() {
        assertNull(checked(answer(seg(1, 0.0, 2.0), look = "sepia")).look)
        assertNull(checked(answer(seg(1, 0.0, 2.0), look = "none")).look)
        assertEquals("teal_orange", checked(answer(seg(1, 0.0, 2.0), look = "Teal Orange")).look)
        assertNull(checked(answer(seg(1, 0.0, 2.0, effect = "laser"))).segments.single().effect)
        assertNull(checked(answer(seg(1, 0.0, 2.0, effect = "none"))).segments.single().effect)
        assertNull(checked(answer(seg(1, 0.0, 2.0), music = "jazz")).music)
        assertEquals(MusicTrack.OPEN_ROAD, checked(answer(seg(1, 0.0, 2.0), music = "Open Road")).music)
    }

    @Test
    fun photosCantTakeMotionOnlyEffects() {
        val items = listOf(photo(), photo(), clip())

        val edit = checked(answer(seg(1, effect = "glitch"), seg(2, effect = "film"), seg(3, 0.0, 2.0, effect = "glitch")), items = items)

        assertEquals(listOf(null, EffectKind.FILM, EffectKind.GLITCH), edit.segments.map { it.effect })
    }

    @Test
    fun styleIsThePersonsElseTheAisElseCinematic() {
        val one = seg(1, 0.0, 2.0)

        assertEquals(AutoEditStyle.TRAVEL, checked(answer(one, style = "gaming"), choices = EditChoices(style = AutoEditStyle.TRAVEL)).style)
        assertEquals(AutoEditStyle.FAST_MONTAGE, checked(answer(one, style = "Fast Montage")).style)
        assertEquals(AutoEditStyle.CINEMATIC, checked(answer(one, style = "vaporwave")).style)
        assertEquals(AutoEditStyle.CINEMATIC, checked(answer(one, style = null)).style)
    }

    @Test
    fun aspectIsThePersonsElseTheAis() {
        val one = seg(1, 0.0, 2.0)

        assertEquals(AspectChoice.R1_1, checked(answer(one, aspect = "9:16"), choices = EditChoices(aspect = AspectChoice.R1_1)).aspect)
        assertEquals(AspectChoice.R9_16, checked(answer(one, aspect = "9:16")).aspect)
        assertNull(checked(answer(one, aspect = "3:2")).aspect)
    }

    @Test
    fun focusIsClampedAndCentredWhenMissing() {
        val segment = checked(answer(seg(1, 0.0, 2.0, focusX = 1.4, focusY = -0.2))).segments.single()
        assertEquals(1f to 0f, segment.focusX to segment.focusY)

        val centred = checked(answer(seg(1, 0.0, 2.0))).segments.single()
        assertEquals(0.5f to 0.5f, centred.focusX to centred.focusY)
    }

    @Test
    fun motionIsForPhotosOnly() {
        val edit = checked(
            answer(seg(1, motion = "zoom_in"), seg(2, motion = "Zoom Out"), seg(3, 0.0, 2.0, motion = "zoom_in")),
            items = listOf(photo(), photo(), clip()),
        )

        assertEquals(listOf(PhotoMotion.ZOOM_IN, PhotoMotion.ZOOM_OUT, null), edit.segments.map { it.motion })
    }

    @Test
    fun unusedClipsAreCounted() {
        val edit = checked(answer(seg(1, 0.0, 2.0), seg(3, 0.0, 2.0)), items = listOf(clip(), clip(), clip(), clip()))

        assertEquals(2, edit.unusedClips)
    }

    @Test
    fun soundIsKeptOnlyWhereTheClipHasSound() {
        val silent = clip().let { it.copy(asset = it.asset.copy(hasAudio = false)) }

        val edit = checked(
            answer(seg(1, 0.0, 2.0, sound = true), seg(1, 2.0, 4.0), seg(2, 0.0, 2.0, sound = true), seg(3, sound = true)),
            items = listOf(clip(), silent, photo()),
        )

        assertEquals(listOf(true, false, false, false), edit.segments.map { it.sound })
    }

    @Test
    fun unreadableClipsAreNeverUsed() {
        val unreadable = clip().copy(analysis = null)

        val edit = checked(answer(seg(1, 0.0, 2.0), seg(2, 0.0, 2.0)), items = listOf(unreadable, clip(), clip()))

        assertEquals(listOf(2), edit.segments.map { it.clip })
        assertEquals(1, edit.unusedClips, "the unreadable clip isn't counted as unused")
    }
}
