package com.frameflow.studio.core.autoedit.ai

import com.frameflow.studio.core.autoedit.music.synth.Rng
import com.frameflow.studio.core.autoedit.plan.AutoEditStyle
import com.frameflow.studio.core.autoedit.plan.PlanMusic
import com.frameflow.studio.core.autoedit.plan.PlanStyling
import com.frameflow.studio.core.autoedit.plan.music
import com.frameflow.studio.core.autoedit.plan.photo
import com.frameflow.studio.core.autoedit.plan.s
import com.frameflow.studio.core.autoedit.plan.sample
import com.frameflow.studio.core.autoedit.plan.samplesOver
import com.frameflow.studio.core.autoedit.plan.video
import com.frameflow.studio.core.model.Adjustments
import com.frameflow.studio.core.model.AspectChoice
import com.frameflow.studio.core.model.AspectRatio
import com.frameflow.studio.core.model.EffectChoice
import com.frameflow.studio.core.model.EffectKind
import com.frameflow.studio.core.model.FilterChoice
import com.frameflow.studio.core.model.ResolutionPreset
import com.frameflow.studio.core.model.Track
import com.frameflow.studio.core.model.TrackKind
import com.frameflow.studio.core.model.Transition
import com.frameflow.studio.core.model.TransitionKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class EditBuilderTest {
    // Two 10 s landscape videos with sound and a 4:3 photo: clips 1, 2 and 3.
    private val first = video(durationUs = 10.s)
    private val second = video(durationUs = 10.s)
    private val still = photo()
    private val clips = EditClips.of(listOf(first, second, still))

    private fun seg(
        clip: Int,
        startS: Double,
        endS: Double,
        speed: Float = 1f,
        transition: TransitionKind? = null,
        sound: Boolean = true,
        text: String? = null,
        focusX: Float = 0.5f,
        focusY: Float = 0.5f,
        effect: EffectKind? = null,
        motion: PhotoMotion? = null,
    ) = CheckedSegment(clip, startS.s, endS.s, speed, transition, sound, text, focusX, focusY, effect, motion)

    private fun edit(
        vararg segments: CheckedSegment,
        style: AutoEditStyle = AutoEditStyle.CINEMATIC,
        aspect: AspectChoice? = AspectChoice.R9_16,
        look: String? = null,
        title: String? = null,
    ) = CheckedEdit("An edit.", style, aspect, look, music = null, title = title, segments = segments.toList(), unusedClips = 0)

    private fun build(
        edit: CheckedEdit,
        clips: List<EditClip> = this.clips,
        choices: EditChoices = EditChoices(),
        aspect: AspectChoice? = null,
        music: PlanMusic? = null,
        musicFailed: Boolean = false,
        resolution: ResolutionPreset = ResolutionPreset.P1080,
        frameRate: Int = 30,
        defaultAspect: AspectChoice = AspectChoice.AUTO,
    ): BuiltEdit {
        var ids = 0
        return EditBuilder.build(
            BuildRequest(
                edit = edit,
                clips = clips,
                choices = choices,
                aspect = aspect,
                music = music,
                musicFailed = musicFailed,
                resolution = resolution,
                frameRate = frameRate,
                defaultAspect = defaultAspect,
                fallbackName = "Auto edit 1",
                nowMillis = 7L,
                newId = { "id${++ids}" },
            ),
        )
    }

    private val BuiltEdit.main: Track get() = document.timeline.tracks.single { it.kind == TrackKind.MAIN }
    private val BuiltEdit.audio: Track? get() = document.timeline.tracks.singleOrNull { it.kind == TrackKind.AUDIO }
    private val BuiltEdit.textTracks: List<Track> get() = document.timeline.tracks.filter { it.kind == TrackKind.TEXT }

    @Test
    fun segmentsBecomeMainTrackClipsInOrder() {
        val built = build(edit(seg(1, 2.0, 5.0), seg(3, 0.0, 2.5, sound = false), seg(2, 1.0, 4.0, speed = 2f)))

        val main = built.main
        assertEquals("main", main.id)
        assertEquals(listOf(first.asset.id, still.asset.id, second.asset.id), main.clips.map { it.assetId })
        assertEquals(listOf(2.s to 5.s, 0L to 2.5.s, 1.s to 4.s), main.clips.map { it.sourceStartUs to it.sourceEndUs })
        assertEquals(listOf(1f, 1f, 2f), main.clips.map { it.speed })
        assertEquals(listOf(0L, 3.s, 5.5.s), main.clips.map { it.startUs })
        assertEquals(7.s, built.durationUs)
        assertEquals(3, built.moments)
        assertEquals(3, built.clipsUsed)
        assertEquals(listOf(first.asset.id, still.asset.id, second.asset.id), built.document.assets.map { it.id })
        assertEquals(7L, built.document.createdAtMillis)
    }

    @Test
    fun gradeIsTheLookAtPointSixPlusCorrection() {
        val dark = video(durationUs = 10.s, samples = samplesOver(10.s) { sample(it, luma = 0.2f) })
        val darkClips = EditClips.of(listOf(dark))
        val expected = PlanStyling.correction(PlanStyling.samplesIn(dark.analysis!!.samples, 2.s, 5.s))
        assertNotEquals(Adjustments(), expected)

        val warm = build(edit(seg(1, 2.0, 5.0), look = "warm"), clips = darkClips).main.clips.single().grade
        assertEquals(FilterChoice.builtin("warm", 0.6f), warm.filter)
        assertEquals(expected, warm.adjustments)

        val plain = build(edit(seg(1, 2.0, 5.0)), clips = darkClips).main.clips.single().grade
        assertNull(plain.filter)
        assertEquals(expected, plain.adjustments)
    }

    @Test
    fun effectUsesThePanelDefaultStrength() {
        val clip = build(edit(seg(1, 2.0, 5.0, effect = EffectKind.FILM))).main.clips.single()

        assertEquals(listOf(EffectChoice(EffectKind.FILM, 0.5f)), clip.effects)
    }

    @Test
    fun transitionsAreHalfASecondFittedToNeighbours() {
        val wide = build(edit(seg(1, 0.0, 2.0), seg(2, 0.0, 2.0, transition = TransitionKind.DISSOLVE))).main.clips
        assertNull(wide[0].transitionIn)
        assertEquals(Transition(TransitionKind.DISSOLVE, 500_000), wide[1].transitionIn)

        val narrow = build(edit(seg(1, 0.0, 0.6), seg(2, 0.0, 2.0, transition = TransitionKind.DISSOLVE))).main.clips
        assertEquals(300_000L, narrow[1].transitionIn?.durationUs)
    }

    @Test
    fun clipSoundIsOnOrOffBySegment() {
        val clips = build(edit(seg(1, 0.0, 2.0, sound = false), seg(2, 0.0, 2.0, sound = true))).main.clips

        assertEquals(listOf(0f, 1f), clips.map { it.volume })
    }

    @Test
    fun musicSitsUnderClipsThatKeepTheirSound() {
        val song = music(120.0, 10)

        val under = build(edit(seg(1, 0.0, 2.0, sound = true), seg(2, 0.0, 2.0, sound = false)), music = song)
        val bed = under.audio!!.clips.single()
        assertEquals(0.35f, bed.volume)
        assertEquals(song.asset.id, bed.assetId)
        assertTrue(under.document.assets.any { it.id == song.asset.id })
        assertFalse(under.forcedSound)

        val full = build(edit(seg(1, 0.0, 2.0, sound = false), seg(2, 0.0, 2.0, sound = false)), music = song)
        assertEquals(1f, full.audio!!.clips.single().volume)
        assertEquals(listOf(0f, 0f), full.main.clips.map { it.volume })
    }

    @Test
    fun neverSilent() {
        val built = build(edit(seg(1, 0.0, 2.0, sound = false), seg(3, 0.0, 2.5, sound = false), seg(2, 0.0, 2.0, sound = false)))

        assertNull(built.audio)
        assertEquals(listOf(1f, 0f, 1f), built.main.clips.map { it.volume }) // a photo has no sound to keep
        assertTrue(built.forcedSound)
    }

    @Test
    fun musicThatFailedToPrepareLeavesTheClipsSound() {
        val built = build(edit(seg(1, 0.0, 2.0, sound = false), seg(2, 0.0, 2.0, sound = false)), musicFailed = true)

        assertNull(built.audio)
        assertEquals(listOf(1f, 1f), built.main.clips.map { it.volume })
        assertTrue(built.forcedSound)
    }

    @Test
    fun musicThatFailedToPrepareGivesBackTheSoundTheAiMutedUnderIt() {
        // The AI kept the first clip's sound and muted the second under its music, which couldn't be made.
        val built = build(edit(seg(1, 0.0, 2.0, sound = true), seg(2, 0.0, 2.0, sound = false), seg(3, 0.0, 2.5, sound = false)), musicFailed = true)

        assertNull(built.audio)
        assertEquals(listOf(1f, 1f, 0f), built.main.clips.map { it.volume }) // a photo has no sound to give back
        assertTrue(built.forcedSound)
    }

    @Test
    fun lengthOverTheAskedIsTrimmedFromTheEnd() {
        val long = EditClips.of(listOf(video(durationUs = 30.s), video(durationUs = 30.s)))
        val thirty = EditChoices(lengthS = 30)

        val trimmed = build(edit(seg(1, 0.0, 20.0), seg(2, 0.0, 20.0)), clips = long, choices = thirty)
        assertEquals(30.s, trimmed.durationUs)
        assertTrue(trimmed.trimmed)
        assertEquals(listOf(0L to 20.s, 0L to 10.s), trimmed.main.clips.map { it.sourceStartUs to it.sourceEndUs })

        val kept = build(edit(seg(1, 0.0, 16.0), seg(2, 0.0, 16.0)), clips = long, choices = thirty)
        assertEquals(32.s, kept.durationUs)
        assertFalse(kept.trimmed)

        // 0.2 s of the second clip would be left: under 0.4 s, it goes too.
        val dropped = build(edit(seg(1, 0.0, 29.8), seg(2, 0.0, 10.0)), clips = long, choices = thirty)
        assertEquals(1, dropped.moments)
        assertEquals(29.8.s, dropped.durationUs)
        assertEquals(listOf(long[0].item.asset.id), dropped.document.assets.map { it.id })
    }

    @Test
    fun shorterThanAskedIsKeptAndNoted() {
        val built = build(edit(seg(1, 0.0, 10.0), seg(2, 0.0, 10.0), seg(3, 0.0, 2.0, sound = false)), choices = EditChoices(lengthS = 30))

        assertEquals(22.s, built.durationUs)
        assertEquals(30.s, built.askedUs)
        assertFalse(built.trimmed)
    }

    @Test
    fun aShortfallUnderASecondIsNotNoted() {
        val long = EditClips.of(listOf(video(durationUs = 30.s)))
        val thirty = EditChoices(lengthS = 30)

        assertNull(build(edit(seg(1, 0.0, 29.5)), clips = long, choices = thirty).askedUs)
        assertEquals(30.s, build(edit(seg(1, 0.0, 29.0)), clips = long, choices = thirty).askedUs)
        assertNull(build(edit(seg(1, 0.0, 10.0))).askedUs) // the AI chose the length
    }

    @Test
    fun aiChosenLengthIsCappedAtThreeMinutes() {
        val long = EditClips.of(listOf(video(durationUs = 100.s), video(durationUs = 100.s)))

        val built = build(edit(seg(1, 0.0, 100.0), seg(2, 0.0, 100.0)), clips = long)

        assertEquals(180.s, built.durationUs)
        assertTrue(built.trimmed)
    }

    @Test
    fun theCapHoldsAfterTheBeat() {
        // Beats a third of a second into the file: the end at 179.9 s would move to the bar end at 180.3 s.
        val long = EditClips.of(listOf(video(durationUs = 100.s), video(durationUs = 100.s)))
        val song = music(120.0, 100).let { it.copy(grid = it.grid.copy(beatsUs = it.grid.beatsUs.map { b -> b + 0.3.s }, downbeatsUs = it.grid.downbeatsUs.map { b -> b + 0.3.s })) }

        val built = build(edit(seg(1, 0.0, 99.8), seg(2, 0.0, 80.1)), clips = long, music = song)

        assertEquals(180.s, built.durationUs)
        assertTrue(built.trimmed)
    }

    @Test
    fun musicRepeatsUnderALongerEdit() {
        val song = music(120.0, 5) // 10 s
        val long = EditClips.of(listOf(video(durationUs = 30.s)))

        val passes = build(edit(seg(1, 0.0, 25.0)), clips = long, music = song).audio!!.clips
        assertEquals(listOf(0L, 10.s, 20.s), passes.map { it.startUs })
        assertEquals(listOf(10.s, 10.s, 5.s), passes.map { it.durationUs })
        assertTrue(passes.all { it.sourceStartUs == song.startUs })
        assertEquals(listOf(0L, 0L, 1.5.s), passes.map { it.fadeOutUs }) // only the last fades out

        // Under a second left over is no third pass: the song ends with its own ending.
        val twice = build(edit(seg(1, 0.0, 20.7)), clips = long, music = song).audio!!.clips
        assertEquals(listOf(0L, 10.s), twice.map { it.startUs })
    }

    @Test
    fun titleRunsFromPointThreeForUpToThreeSeconds() {
        val built = build(edit(seg(1, 0.0, 4.0), seg(2, 0.0, 4.0), title = "Raya"))

        val title = built.textTracks.single().texts.single()
        val look = AutoEditStyle.CINEMATIC.title
        assertEquals(300_000L, title.startUs)
        assertEquals(3.s, title.durationUs)
        assertEquals("Raya", title.text)
        assertEquals(look.style, title.style)
        assertEquals(look.placement, title.placement)
        assertEquals(look.animation, title.animation)

        // A shorter edit's title ends with it.
        assertEquals(1.7.s, build(edit(seg(1, 0.0, 2.0), title = "Raya")).textTracks.single().texts.single().durationUs)
    }

    @Test
    fun segmentTextsSitInTheLowerThird() {
        val built = build(edit(seg(1, 0.0, 2.0), seg(2, 0.0, 3.0, text = "Selamat"), seg(3, 0.0, 2.5, sound = false)))

        val text = built.textTracks.single().texts.single()
        val look = AutoEditStyle.CINEMATIC.title
        assertEquals(2.2.s, text.startUs)
        assertEquals(2.6.s, text.durationUs)
        assertEquals("Selamat", text.text)
        assertEquals(look.placement.copy(centerY = 0.82f), text.placement)
        assertEquals(look.style.copy(size = look.style.size * 0.6f), text.style)

        val brief = build(edit(seg(1, 0.0, 2.0), seg(2, 0.0, 1.0, text = "Selamat"), seg(3, 0.0, 2.5, sound = false)))
        assertEquals(0.8.s, brief.textTracks.single().texts.single().durationUs)
    }

    @Test
    fun textsNeverOverlapOrOutlastTheEdit() {
        val built = build(edit(seg(1, 0.0, 0.5, text = "One"), seg(2, 0.0, 0.5, text = "Two")))

        // "One" would run 0.2–1.0 s: it ends where "Two" starts; "Two" ends with the edit.
        assertEquals(listOf(0.2.s to 0.7.s, 0.7.s to 1.s), built.textTracks.single().texts.map { it.startUs to it.endUs })
        assertEquals(1.s, built.durationUs)
    }

    @Test
    fun textsMoveUpWhileALowTitleShows() {
        val segments = arrayOf(seg(1, 0.0, 4.0, text = "Early"), seg(2, 0.0, 4.0, text = "Later"))

        val low = build(edit(*segments, style = AutoEditStyle.PROFESSIONAL, title = "Raya")).textTracks.last().texts
        assertEquals(listOf(0.18f, 0.82f), low.map { it.placement.centerY })

        val centred = build(edit(*segments, style = AutoEditStyle.CINEMATIC, title = "Raya")).textTracks.last().texts
        assertEquals(listOf(0.82f, 0.82f), centred.map { it.placement.centerY })
    }

    @Test
    fun everyStyleBuildsValidTexts() {
        for (style in AutoEditStyle.entries) {
            val built = build(edit(seg(1, 0.0, 4.0, text = "Selamat pagi"), seg(2, 0.0, 0.5, text = "Hi"), style = style, title = "Hari Raya"))

            built.textTracks.forEach { track ->
                assertTrue(track.texts.all { it.isValidFor(TrackKind.TEXT) }, "$style: ${track.texts}")
                assertTrue(track.texts.zipWithNext().all { (a, b) -> a.endUs <= b.startUs }, "$style overlaps")
                assertTrue(track.endUs <= built.main.endUs, "$style outlasts the picture")
            }
        }
    }

    @Test
    fun nameIsTheTitleElseTheFallback() {
        assertEquals("Raya", build(edit(seg(1, 0.0, 2.0), title = "Raya")).document.name)
        assertEquals("Auto edit 1", build(edit(seg(1, 0.0, 2.0))).document.name)
    }

    @Test
    fun aspectIsTheOverrideElseTheEditsElseTheSettingsRule() {
        val square = edit(seg(1, 0.0, 2.0), aspect = AspectChoice.R1_1)
        assertEquals(AspectRatio.Landscape16x9, build(square, aspect = AspectChoice.R16_9).document.canvas.aspectRatio)
        assertEquals(AspectRatio.Square, build(square).document.canvas.aspectRatio)

        val open = edit(seg(1, 0.0, 2.0), aspect = null)
        assertEquals(AspectRatio.Portrait4x5, build(open, defaultAspect = AspectChoice.R4_5).document.canvas.aspectRatio)
        assertEquals(AspectRatio.Landscape16x9, build(open, defaultAspect = AspectChoice.AUTO).document.canvas.aspectRatio) // the first clip is landscape
    }

    @Test
    fun resolutionAndFrameRateComeFromTheRequest() {
        val canvas = build(edit(seg(1, 0.0, 2.0)), resolution = ResolutionPreset.P720, frameRate = 24).document.canvas

        assertEquals(ResolutionPreset.P720, canvas.resolution)
        assertEquals(24, canvas.frameRate)
    }

    @Test
    fun photoMotionUsesTheTemplateZoom() {
        val built = build(edit(seg(1, 0.0, 2.0), seg(3, 0.0, 3.0, sound = false, motion = PhotoMotion.ZOOM_IN), aspect = AspectChoice.R16_9))

        val clip = built.main.clips[1]
        val fill = PlanStyling.fillScale(still.asset, 16f / 9f)
        val expected = PlanStyling.photoMotion(clip.durationUs, fill, 1.12f, true, Rng(built.document.id.hashCode().toLong()))
        assertEquals(expected, clip.keyframes)
        assertEquals(expected.first().placement, clip.placement)
        assertTrue(built.main.clips[0].keyframes.isEmpty())
    }

    @Test
    fun photoMotionZoomsTowardTheFocus() {
        // The subject is near the photo's top: the photo sits lower, more so as it zooms in, and still covers the frame.
        val frames = build(edit(seg(3, 0.0, 3.0, sound = false, focusY = 0.2f, motion = PhotoMotion.ZOOM_IN), aspect = AspectChoice.R16_9))
            .main.clips.single().keyframes

        assertTrue(frames.all { it.placement.centerY > 0.5f })
        assertTrue(frames.last().placement.centerY > frames.first().placement.centerY)
        // 4:3 in 16:9 is as tall as the frame at scale 1, so its top edge is at centerY − scale / 2.
        assertTrue(frames.all { it.placement.centerY - it.placement.scale / 2 <= 1e-4f })
    }

    @Test
    fun rebuildingForANewAspectKeepsTheMoments() {
        val edit = edit(seg(1, 1.0, 3.0), seg(3, 0.0, 2.5, sound = false, focusY = 0.3f), aspect = AspectChoice.R9_16)

        val tall = build(edit)
        val wide = build(edit, aspect = AspectChoice.R16_9)

        assertEquals(AspectRatio.Portrait9x16, tall.document.canvas.aspectRatio)
        assertEquals(AspectRatio.Landscape16x9, wide.document.canvas.aspectRatio)
        assertEquals(tall.main.clips.map { it.sourceStartUs to it.sourceEndUs }, wide.main.clips.map { it.sourceStartUs to it.sourceEndUs })
        assertNotEquals(tall.main.clips[1].placement, wide.main.clips[1].placement)
    }
}
