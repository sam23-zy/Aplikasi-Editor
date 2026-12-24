package com.frameflow.studio.core.autoedit.template

import com.frameflow.studio.core.autoedit.beat.BeatGrid
import com.frameflow.studio.core.autoedit.music.MusicTrack
import com.frameflow.studio.core.autoedit.plan.LeftOut
import com.frameflow.studio.core.autoedit.plan.LeftOutReason
import com.frameflow.studio.core.autoedit.plan.PlanItem
import com.frameflow.studio.core.autoedit.plan.PlanMusic
import com.frameflow.studio.core.autoedit.plan.PlanStyling
import com.frameflow.studio.core.autoedit.plan.music
import com.frameflow.studio.core.autoedit.plan.photo
import com.frameflow.studio.core.autoedit.plan.s
import com.frameflow.studio.core.autoedit.plan.sample
import com.frameflow.studio.core.autoedit.plan.samplesOver
import com.frameflow.studio.core.autoedit.plan.video
import com.frameflow.studio.core.model.Adjustments
import com.frameflow.studio.core.model.AspectRatio
import com.frameflow.studio.core.model.Clip
import com.frameflow.studio.core.model.ColorGrade
import com.frameflow.studio.core.model.EffectChoice
import com.frameflow.studio.core.model.EffectKind
import com.frameflow.studio.core.model.FilterChoice
import com.frameflow.studio.core.model.LayerPlacement
import com.frameflow.studio.core.model.MAX_SPEED
import com.frameflow.studio.core.model.MAX_VOLUME
import com.frameflow.studio.core.model.MIN_CLIP_US
import com.frameflow.studio.core.model.MIN_SPEED
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.OwnedMedia
import com.frameflow.studio.core.model.ProjectType
import com.frameflow.studio.core.model.ResolutionPreset
import com.frameflow.studio.core.model.SlotMotion
import com.frameflow.studio.core.model.Template
import com.frameflow.studio.core.model.TemplateOverlay
import com.frameflow.studio.core.model.TemplateSlot
import com.frameflow.studio.core.model.TemplateSound
import com.frameflow.studio.core.model.TemplateText
import com.frameflow.studio.core.model.TemplateTransition
import com.frameflow.studio.core.model.TextClip
import com.frameflow.studio.core.model.TextStyle
import com.frameflow.studio.core.model.TrackKind
import com.frameflow.studio.core.model.TransitionKind
import com.frameflow.studio.core.model.areValidEffects
import com.frameflow.studio.core.model.areValidKeyframes
import com.frameflow.studio.core.model.maxTracks
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs
import kotlin.math.min
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import org.junit.Test

class TemplateBuilderTest {

    /** Gives every picture and sound except the [missing] ones, as a phone with room does. */
    private class FakeMedia(private val missing: Set<String> = emptySet()) : TemplateMedia {
        override fun art(uri: String): MediaAsset? {
            if (uri in missing) return null
            val size = OwnedMedia.background(uri) ?: OwnedMedia.frame(uri)
            return MediaAsset(
                id = "art:$uri",
                uri = uri,
                kind = MediaKind.IMAGE,
                displayName = uri,
                mimeType = "image/png",
                width = size?.width ?: 512,
                height = size?.height ?: 512,
            )
        }

        override fun sound(id: String): MediaAsset? = if (id in missing) {
            null
        } else {
            MediaAsset(
                id = "sound:$id",
                uri = OwnedMedia.soundUri(id),
                kind = MediaKind.AUDIO,
                displayName = id,
                mimeType = "audio/wav",
                durationUs = 1_500_000,
                hasAudio = true,
            )
        }
    }

    private fun template(
        slots: List<TemplateSlot>,
        tempo: Float = 120f,
        texts: List<TemplateText> = emptyList(),
        overlays: List<TemplateOverlay> = emptyList(),
        sounds: List<TemplateSound> = emptyList(),
    ) = Template(
        id = "test-cut",
        name = "Test Cut",
        aspect = AspectRatio.Portrait9x16,
        tempoBpm = tempo,
        slots = slots,
        texts = texts,
        overlays = overlays,
        sounds = sounds,
        canvasArgb = 0xFF14121A,
    )

    /** [count] slots of [beats], each after the first coming in with [transition]. */
    private fun even(count: Int, beats: Float = 2f, transition: TemplateTransition? = null) =
        List(count) { TemplateSlot(beats = beats, transition = if (it == 0) null else transition) }

    /** A request whose new ids come from its own counter, so two equal requests give equal plans. */
    private fun request(
        template: Template,
        items: List<PlanItem>,
        music: PlanMusic? = null,
        scale: Float = 1f,
        texts: List<String>? = null,
        pinned: Map<Int, PlanItem> = emptyMap(),
        media: TemplateMedia = FakeMedia(),
    ): TemplateRequest {
        val ids = AtomicInteger()
        return TemplateRequest(
            template = template,
            items = items,
            pinned = pinned,
            music = music,
            scale = scale,
            texts = texts,
            media = media,
            resolution = ResolutionPreset.P1080,
            frameRate = 30,
            nowMillis = 1_766_000_000_000,
            newId = { "id${ids.incrementAndGet()}" },
        )
    }

    private fun build(
        template: Template,
        items: List<PlanItem>,
        music: PlanMusic? = null,
        scale: Float = 1f,
        texts: List<String>? = null,
        pinned: Map<Int, PlanItem> = emptyMap(),
        media: TemplateMedia = FakeMedia(),
    ) = TemplateBuilder.build(request(template, items, music, scale, texts, pinned, media))

    /** A song from the phone with [grid], its first beat [startUs] into the file. */
    private fun phoneSong(grid: BeatGrid, startUs: Long, durationUs: Long) = PlanMusic(
        asset = MediaAsset(
            id = "phone-song",
            uri = "content://media/audio/7",
            kind = MediaKind.AUDIO,
            displayName = "Phone song",
            durationUs = durationUs,
            hasAudio = true,
        ),
        grid = grid,
        startUs = startUs,
    )

    /** A library track, as the music library hands it to the builder. */
    private fun library(track: MusicTrack) = PlanMusic(
        asset = MediaAsset(
            id = "music:${track.id}",
            uri = OwnedMedia.musicUri(track.id),
            kind = MediaKind.AUDIO,
            displayName = track.title,
            durationUs = track.durationUs,
            hasAudio = true,
        ),
        grid = track.beatGrid(),
        startUs = 0,
    )

    private fun TemplatePlan.main(): List<Clip> = document.timeline.mainTrack!!.clips

    private fun TemplatePlan.lanes(kind: TrackKind) = document.timeline.tracks.filter { it.kind == kind }

    private fun TemplatePlan.uriOf(clip: Clip): String = document.asset(clip.assetId)!!.uri

    /** Each clip's cut: its start plus half its transition. */
    private fun TemplatePlan.cuts(): List<Long> = main().map { it.startUs + (it.transitionIn?.durationUs ?: 0) / 2 }

    /** Where each slot's cut should be, then the end: the clock at the scaled beats before it. */
    private fun expectedCuts(template: Template, music: PlanMusic?, scale: Float): List<Long> {
        val clock = BeatClock(music, template.tempoBpm)
        var beats = 0.0
        val cuts = template.slots.map { slot -> clock.timeUs(beats).also { beats += TemplateBuilder.scaledBeats(slot.beats, scale) } }
        return cuts + clock.timeUs(beats)
    }

    private fun assertNear(expected: Long, actual: Long, toleranceUs: Long = 1_000, message: String = "") =
        assertTrue(abs(expected - actual) <= toleranceUs, "$message: expected $expected µs, was $actual µs")

    @Test
    fun durationScaleRoundsToHalfBeats() {
        assertEquals(1.0f, TemplateBuilder.scaledBeats(1f, 0.75f))
        assertEquals(0.5f, TemplateBuilder.scaledBeats(1f, 0.5f))
        assertEquals(1.5f, TemplateBuilder.scaledBeats(2f, 0.75f))
        assertEquals(1.5f, TemplateBuilder.scaledBeats(3f, 0.5f))
        assertEquals(1.5f, TemplateBuilder.scaledBeats(1f, 1.5f))
        assertEquals(0.5f, TemplateBuilder.scaledBeats(0.5f, 0.5f))
        assertEquals(listOf(0.5f, 0.75f, 1f, 1.5f, 2f), TemplateBuilder.SCALES)
    }

    @Test
    fun cutsLandOnTheBeatsWithin1Ms() {
        // A phone song whose beats drift, its first beat 0.25 s into the file.
        val beats = List(80) { 250_000L + it * 480_000L + if (it % 3 == 1) 25_000L else 0L }
        val song = phoneSong(BeatGrid(125.0, beats, beats.filterIndexed { i, _ -> i % 4 == 0 }, 0.9f), startUs = 250_000, durationUs = 40.s)
        val t = template(
            listOf(2f, 4f, 1f, 3f, 2f, 1.5f, 4f).mapIndexed { i, b ->
                TemplateSlot(beats = b, transition = if (i % 2 == 1) TemplateTransition(TransitionKind.DISSOLVE, 0.5f) else null)
            },
        )
        val items = listOf(video(durationUs = 30.s), photo(), video(durationUs = 25.s))

        listOf(0.5f, 1f, 2f).forEach { scale ->
            val plan = build(t, items, music = song, scale = scale)

            val expected = expectedCuts(t, song, scale)
            assertEquals(t.slots.size, plan.clipCount)
            plan.cuts().forEachIndexed { k, cut -> assertNear(expected[k], cut, message = "cut $k at ×$scale") }
            assertNear(expected.last(), plan.durationUs, message = "the end at ×$scale")
        }
    }

    @Test
    fun transitionsAreCentredAndWithinLimits() {
        // At 40 BPM a beat is 1.5 s.
        val t = template(
            listOf(
                TemplateSlot(beats = 4f),
                TemplateSlot(beats = 4f, transition = TemplateTransition(TransitionKind.DISSOLVE, 1f)),
                // Four beats is longer than half of a two-beat slot: it is cut to fit.
                TemplateSlot(beats = 2f, transition = TemplateTransition(TransitionKind.DIP_BLACK, 4f)),
                TemplateSlot(beats = 16f, transition = TemplateTransition(TransitionKind.DIP_WHITE, 0.5f)),
                // Four beats is 6 s here: it is cut to the longest transition there is.
                TemplateSlot(beats = 16f, transition = TemplateTransition(TransitionKind.SLIDE_LEFT, 4f)),
            ),
            tempo = 40f,
        )

        val plan = build(t, listOf(photo(), photo(), video(durationUs = 60.s)))

        val clips = plan.main()
        val cuts = expectedCuts(t, null, 1f)
        assertEquals(listOf(null, 1_500_000L, 1_500_000L, 750_000L, 2_000_000L), clips.map { it.transitionIn?.durationUs })
        assertEquals(t.slots.map { it.transition?.kind }, clips.map { it.transitionIn?.kind })
        clips.forEachIndexed { k, clip ->
            val transition = clip.transitionIn ?: return@forEachIndexed
            assertTrue(transition.isValid)
            assertTrue(transition.durationUs <= min(cuts[k] - cuts[k - 1], cuts[k + 1] - cuts[k]) / 2, "transition $k is longer than half a slot")
            assertNear(cuts[k] - transition.durationUs / 2, clip.startUs, message = "clip $k starts")
            assertNear(cuts[k] + transition.durationUs / 2, clips[k - 1].endUs, message = "clip ${k - 1} ends")
        }
    }

    @Test
    fun fastestScaleKeepsEveryClipValid() {
        // ×0.5 at 150 BPM: a one-beat slot lasts 0.2 s and a one-beat transition is cut to 0.1 s.
        val t = template(even(12, beats = 1f, transition = TemplateTransition(TransitionKind.DISSOLVE, 1f)), tempo = 150f)

        val plan = build(t, listOf(video(), photo(), video(), photo(), video()), scale = 0.5f)

        val clips = plan.main()
        assertEquals(12, clips.size)
        assertEquals(11, clips.count { it.transitionIn != null })
        clips.forEach { clip ->
            assertTrue(clip.durationUs >= MIN_CLIP_US, "a clip of ${clip.durationUs} µs")
            assertTrue(clip.transitionIn?.isValid != false, "a transition of ${clip.transitionIn}")
            assertTrue(clip.speed in MIN_SPEED..MAX_SPEED, "a speed of ${clip.speed}")
        }
        plan.cuts().forEachIndexed { k, cut -> assertNear(k * 200_000L, cut, message = "cut $k") }
        assertNear(12 * 200_000L, plan.durationUs, message = "the end")
    }

    @Test
    fun aShortVideoIsSlowedToFill() {
        // One 4-beat slot at 120 BPM lasts 2 s: a 1.2 s video plays all of itself at 0.6×.
        val short = video(durationUs = 1_200_000)

        val clip = build(template(listOf(TemplateSlot(beats = 4f))), listOf(short)).main().single()

        assertEquals(0L, clip.sourceStartUs)
        assertEquals(1_200_000L, clip.sourceEndUs)
        assertEquals(0.6f, clip.speed, 0.001f)
        assertNear(2.s, clip.durationUs, message = "the clip")
    }

    @Test
    fun aSlotPlaysAtItsSpeed() {
        val clip = build(template(listOf(TemplateSlot(beats = 4f, speed = 2f))), listOf(video())).main().single()

        assertEquals(2f, clip.speed)
        assertEquals(4.s, clip.sourceEndUs - clip.sourceStartUs)
        assertNear(2.s, clip.durationUs, message = "the clip")
    }

    @Test
    fun artSlotsShowTheirCard() {
        val cardUri = OwnedMedia.backgroundUri("ember", 1080, 1920)
        val t = template(listOf(TemplateSlot(beats = 4f, art = cardUri), TemplateSlot(beats = 4f)))
        val person = photo()

        val plan = build(t, listOf(person))

        val (card, media) = plan.main()
        assertEquals(cardUri, plan.uriOf(card))
        assertEquals(MediaKind.IMAGE, plan.document.asset(card.assetId)!!.kind)
        assertEquals(person.asset.id, media.assetId)
        assertEquals(listOf(SlotFill(0, null, 0), SlotFill(1, person, 0)), plan.fills)
    }

    @Test
    fun photoMotionFollowsTheSlot() {
        val motions = listOf(SlotMotion.NONE, SlotMotion.ZOOM_IN, SlotMotion.ZOOM_OUT, SlotMotion.PAN_LEFT, SlotMotion.PAN_RIGHT)
        val t = template(motions.map { TemplateSlot(beats = 4f, motion = it) })
        val still = photo(width = 3000, height = 4000)
        val fill = PlanStyling.fillScale(still.asset, AspectRatio.Portrait9x16.value)

        val clips = build(t, listOf(still)).main()

        assertEquals(emptyList(), clips[0].keyframes)
        assertEquals(LayerPlacement(scale = fill), clips[0].placement)
        val (zoomIn, zoomOut, panLeft, panRight) = clips.drop(1).map { it.keyframes }
        assertEquals(fill, zoomIn.first().placement.scale, 1e-4f)
        assertEquals(fill * 1.12f, zoomIn.last().placement.scale, 1e-4f)
        assertEquals(fill * 1.12f, zoomOut.first().placement.scale, 1e-4f)
        assertEquals(fill, zoomOut.last().placement.scale, 1e-4f)
        assertEquals(listOf(0.54f, 0.46f), panLeft.map { it.placement.centerX })
        assertEquals(listOf(0.46f, 0.54f), panRight.map { it.placement.centerX })
        (panLeft + panRight).forEach { assertEquals(fill * 1.12f, it.placement.scale, 1e-4f) }
        clips.drop(1).forEach { clip ->
            assertEquals(listOf(0L, clip.durationUs), clip.keyframes.map { it.atUs })
            assertEquals(clip.keyframes.first().placement, clip.placement)
            assertTrue(clip.keyframes.areValidKeyframes)
        }

        // Only photos move: a video in a zooming slot keeps still.
        val moving = build(template(listOf(TemplateSlot(beats = 4f, motion = SlotMotion.ZOOM_IN))), listOf(video())).main().single()
        assertEquals(emptyList(), moving.keyframes)
    }

    @Test
    fun darkFootageIsLifted() {
        val dark = video(samples = samplesOver(20.s) { sample(it, luma = 0.2f) })
        val look = FilterChoice.builtin("teal_orange", 0.8f)
        val t = template(
            listOf(
                TemplateSlot(beats = 4f, grade = ColorGrade(adjustments = Adjustments(exposure = 0.1f, saturation = 0.2f), filter = look)),
                TemplateSlot(beats = 4f, grade = ColorGrade(adjustments = Adjustments(exposure = 0.9f))),
            ),
        )

        val (first, second) = build(t, listOf(dark)).main()

        val lift = PlanStyling.correction(dark.analysis!!.samples).exposure
        assertTrue(lift > 0f, "dark footage is not lifted")
        assertEquals(0.1f + lift, first.grade.adjustments.exposure, 1e-4f)
        assertEquals(0.2f, first.grade.adjustments.saturation, 1e-4f)
        assertEquals(look, first.grade.filter)
        // Kept within the adjustment's limit.
        assertEquals(1f, second.grade.adjustments.exposure)
        assertTrue(first.grade.isValid && second.grade.isValid)
    }

    @Test
    fun slotEffectsAndPlacementAreKept() {
        val glitch = listOf(EffectChoice(EffectKind.GLITCH, 0.5f))
        val inset = LayerPlacement(centerX = 0.5f, centerY = 0.4f, scale = 0.8f)
        val t = template(listOf(TemplateSlot(beats = 4f, effects = glitch, placement = inset), TemplateSlot(beats = 4f)))

        val (styled, plain) = build(t, listOf(video(), video())).main()

        assertEquals(glitch, styled.effects)
        assertEquals(inset, styled.placement)
        assertEquals(emptyList(), plain.effects)
        assertTrue(styled.effects.areValidEffects(forPhoto = false))
    }

    @Test
    fun textsFollowTheBeatsAndTheirReplacements() {
        val bebas = TextStyle(fontId = TextStyle.builtin("bebas"), size = 0.12f)
        val t = template(
            even(8),
            texts = listOf(
                TemplateText(startBeat = 0f, beats = 4f, text = "TITLE", style = bebas),
                TemplateText(startBeat = 4f, beats = 2f, text = "Second"),
                TemplateText(startBeat = 2f, beats = 6f, text = "Lower third", placement = LayerPlacement(centerY = 0.8f), lane = 1),
            ),
        )
        val items = listOf(photo())

        val plain = build(t, items)
        val doubled = build(t, items, scale = 2f, texts = listOf("Our trip", "  Day one  ", "Lower third"))

        fun TemplatePlan.lane(index: Int) = lanes(TrackKind.TEXT)[index].texts.map { it.text to (it.startUs to it.endUs) }
        assertEquals(2, plain.lanes(TrackKind.TEXT).size)
        assertEquals(listOf("TITLE" to (0L to 2.s), "Second" to (2.s to 3.s)), plain.lane(0))
        assertEquals(listOf("Lower third" to (1.s to 4.s)), plain.lane(1))
        assertEquals(bebas, plain.lanes(TrackKind.TEXT)[0].texts[0].style)
        assertEquals(LayerPlacement(centerY = 0.8f), plain.lanes(TrackKind.TEXT)[1].texts.single().placement)
        assertEquals(listOf("Our trip" to (0L to 4.s), "Day one" to (4.s to 6.s)), doubled.lane(0))
        assertEquals(listOf("Lower third" to (2.s to 8.s)), doubled.lane(1))
    }

    @Test
    fun aBlankTextIsLeftOut() {
        val t = template(even(4), texts = listOf(TemplateText(0f, 2f, "Hello"), TemplateText(2f, 2f, "World")))
        fun TemplatePlan.words() = lanes(TrackKind.TEXT).flatMap { it.texts }.map { it.text }

        assertEquals(listOf("Hi"), build(t, listOf(photo()), texts = listOf("Hi", "   ")).words())
        assertEquals(listOf("Hello", "World"), build(t, listOf(photo())).words())
        assertEquals(emptyList(), build(t, listOf(photo()), texts = listOf("", " ")).lanes(TrackKind.TEXT))
        val long = build(t, listOf(photo()), texts = listOf("a".repeat(TextClip.MAX_TEXT + 20), "b")).words()
        assertEquals(TextClip.MAX_TEXT, long.first().length)
    }

    @Test
    fun textsStayWithTheirSlotsWhenTheScaleRounds() {
        // At ×0.75 a one-beat slot rounds up to a beat, so a text over slots 8 and 9 stays over them.
        val t = template(even(12, beats = 1f), texts = listOf(TemplateText(startBeat = 8f, beats = 2f, text = "Here")))

        val plan = build(t, listOf(photo()), scale = 0.75f)

        val text = plan.lanes(TrackKind.TEXT).single().texts.single()
        val cuts = plan.cuts()
        assertNear(cuts[8], text.startUs, message = "the text's start")
        assertNear(cuts[10], text.endUs, message = "the text's end")
    }

    @Test
    fun overlaysBecomeOverlayClips() {
        val star = OwnedMedia.stickerUri("star")
        val heart = OwnedMedia.stickerUri("heart")
        val placement = LayerPlacement(centerX = 0.3f, centerY = 0.2f, scale = 0.4f, rotationDegrees = 10f)
        val t = template(
            even(8),
            // A star over beats 4–6, then three hearts over 5–7: the third heart finds no lane.
            overlays = listOf(TemplateOverlay(star, startBeat = 4f, beats = 2f, placement = placement)) + List(3) { TemplateOverlay(heart, startBeat = 5f, beats = 2f) },
        )

        val plan = build(t, listOf(photo()))

        val lanes = plan.lanes(TrackKind.OVERLAY)
        assertEquals(3, lanes.size)
        val starClip = lanes[0].clips.single()
        assertEquals(star, plan.uriOf(starClip))
        assertEquals(2.s to 3.s, starClip.startUs to starClip.endUs)
        assertEquals(placement, starClip.placement)
        assertEquals(listOf(heart, heart), lanes.drop(1).map { plan.uriOf(it.clips.single()) })
        assertEquals(1, plan.document.assets.count { it.uri == heart })
    }

    @Test
    fun musicCoversTheEditAndMutesTheClips() {
        val song = music(bpm = 120.0, bars = 8, startUs = 400_000)
        val t = template(even(8))

        val plan = build(t, listOf(video(), photo()), music = song)

        assertTrue(plan.document.timeline.mainTrack!!.muted)
        val bed = plan.lanes(TrackKind.AUDIO).single().clips.single()
        assertEquals(song.asset.id, bed.assetId)
        assertEquals(0L, bed.startUs)
        assertEquals(400_000L, bed.sourceStartUs)
        assertEquals(plan.durationUs, bed.durationUs)
        assertEquals(1f, bed.volume)
        assertEquals(1_500_000L, bed.fadeOutUs)
        assertTrue(song.asset in plan.document.assets)
        assertFalse(plan.weakBeat)
        assertTrue(build(t, listOf(photo()), music = music(bpm = 120.0, bars = 8, weak = true)).weakBeat)
    }

    @Test
    fun aShortSongStillGivesTheWholeEdit() {
        // Two bars of music under a 16-beat template: the edit runs its full 8 s, the song its 4 s.
        val song = music(bpm = 120.0, bars = 2)

        val plan = build(template(even(8)), listOf(photo()), music = song)

        assertNear(8.s, plan.durationUs, message = "the edit")
        assertEquals(4.s, plan.lanes(TrackKind.AUDIO).single().clips.single().durationUs)
    }

    @Test
    fun withoutMusicTheClipsKeepTheirSound() {
        val plan = build(template(even(4)), listOf(video()))

        assertFalse(plan.document.timeline.mainTrack!!.muted)
        assertEquals(emptyList(), plan.lanes(TrackKind.AUDIO))
        assertFalse(plan.weakBeat)
    }

    @Test
    fun soundsLandOnTheirBeats() {
        val t = template(
            even(4),
            sounds = listOf(
                TemplateSound("boom", 0f),
                TemplateSound("whoosh", 3f, volume = 0.6f),
                TemplateSound("chime", 7.5f),
                // At the end there is no room left for it.
                TemplateSound("ding", 8f),
            ) + List(5) { TemplateSound("pop", 2f) },
        )

        val plan = build(t, listOf(photo()))

        val lanes = plan.lanes(TrackKind.AUDIO)
        assertEquals(5, lanes.size)
        val clips = lanes.flatMap { it.clips }.groupBy { plan.document.asset(it.assetId)!!.displayName }
        assertEquals(setOf("boom", "whoosh", "chime", "pop"), clips.keys)
        assertEquals(4, clips.getValue("pop").size)
        val boom = clips.getValue("boom").single()
        assertEquals(0L to 1_500_000L, boom.startUs to boom.durationUs)
        val whoosh = clips.getValue("whoosh").single()
        assertEquals(1_500_000L, whoosh.startUs)
        assertEquals(0.6f, whoosh.volume)
        val chime = clips.getValue("chime").single()
        assertEquals(3_750_000L to 250_000L, chime.startUs to chime.durationUs)
    }

    @Test
    fun artTheMediaCannotGiveIsLeftOut() {
        val cardUri = OwnedMedia.backgroundUri("ink", 1080, 1920)
        val star = OwnedMedia.stickerUri("star")
        val heart = OwnedMedia.stickerUri("heart")
        val t = template(
            listOf(TemplateSlot(beats = 4f), TemplateSlot(beats = 4f, art = cardUri)),
            overlays = listOf(TemplateOverlay(star, 0f, 2f), TemplateOverlay(heart, 2f, 2f)),
            sounds = listOf(TemplateSound("boom", 0f), TemplateSound("chime", 4f)),
        )
        val person = photo()

        val plan = build(t, listOf(person), media = FakeMedia(missing = setOf(cardUri, star, "boom")))

        // The card's slot shows the person's media instead, so the edit keeps its length.
        assertEquals(listOf(person.asset.id, person.asset.id), plan.main().map { it.assetId })
        assertEquals(listOf(SlotFill(0, person, 0), SlotFill(1, person, 0)), plan.fills)
        assertNear(4.s, plan.durationUs, message = "the edit")
        assertEquals(listOf(heart), plan.lanes(TrackKind.OVERLAY).flatMap { it.clips }.map { plan.uriOf(it) })
        assertEquals(listOf(OwnedMedia.soundUri("chime")), plan.lanes(TrackKind.AUDIO).flatMap { it.clips }.map { plan.uriOf(it) })
        assertTrue(plan.document.assets.none { it.uri == cardUri || it.uri == star })
    }

    @Test
    fun aSlotNothingCanFillIsLeftOutAndTheRestMovesUp() {
        // At 120 BPM a 2-beat slot needs 0.25 s of footage and an 8-beat one 1 s: a 0.6 s video fills only the short ones.
        val t = template(
            listOf(TemplateSlot(beats = 2f), TemplateSlot(beats = 8f), TemplateSlot(beats = 2f)),
            texts = listOf(TemplateText(startBeat = 10f, beats = 2f, text = "Last")),
            sounds = listOf(TemplateSound("ding", 10f)),
        )
        val short = video(durationUs = 600_000)

        val plan = build(t, listOf(short))

        assertEquals(listOf(0, 2), plan.fills.map { it.slot })
        assertEquals(2, plan.clipCount)
        assertNear(2.s, plan.durationUs, message = "the edit")
        val text = plan.lanes(TrackKind.TEXT).single().texts.single()
        assertNear(1.s, text.startUs, message = "the text's start")
        assertNear(2.s, text.endUs, message = "the text's end")
        assertNear(1.s, plan.lanes(TrackKind.AUDIO).single().clips.single().startUs, message = "the sound")
        assertEquals(emptyList(), plan.leftOut)
    }

    @Test
    fun itemsThatFitNoSlotGiveNothing() {
        // Every slot lasts 2 s and needs 0.5 s of footage even at 0.25×.
        val shorts = List(2) { video(durationUs = 200_000) }

        val plan = build(template(even(4, beats = 4f)), shorts)

        assertEquals(0, plan.clipCount)
        assertEquals(0L, plan.durationUs)
        assertEquals(emptyList(), plan.fills)
        assertEquals(shorts.map { LeftOut(it.asset.id, LeftOutReason.TOO_SHORT) }, plan.leftOut)
    }

    @Test
    fun aPinnedItemFillsItsSlot() {
        val items = listOf(video(), video())
        val pin = photo()
        val tooShort = video(durationUs = 200_000)

        val pinned = build(template(even(3, beats = 4f)), items, pinned = mapOf(1 to pin))
        val refused = build(template(even(3, beats = 4f)), items, pinned = mapOf(1 to tooShort))

        // The pin takes the place of the second video; the slot after it keeps the first one's next window.
        assertEquals(listOf(items[0], pin, items[0]), pinned.fills.map { it.item })
        assertEquals(listOf(LeftOut(items[1].asset.id, LeftOutReason.NO_ROOM)), pinned.leftOut)
        assertTrue(pin.asset in pinned.document.assets)
        assertEquals(listOf(LeftOut(tooShort.asset.id, LeftOutReason.TOO_SHORT)), refused.leftOut)
        assertEquals(listOf(items[0], items[1], items[0]), refused.fills.map { it.item })
    }

    @Test
    fun aReusedVideoMovesOnThroughItsFootage() {
        val only = video(durationUs = 20.s)

        val plan = build(template(even(4, beats = 4f)), listOf(only))

        val windows = plan.fills.map { it.sourceStartUs until it.sourceStartUs + 2.s }
        windows.forEachIndexed { i, window ->
            windows.drop(i + 1).forEach { other -> assertTrue(window.last < other.first || other.last < window.first, "$window and $other overlap") }
        }
        assertEquals(plan.fills.map { it.sourceStartUs }, plan.main().map { it.sourceStartUs })
    }

    @Test
    fun theEditIsAnOrdinaryProject() {
        val items = listOf(video(durationUs = 30.s), photo(), video(durationUs = 12.s), photo(width = 3000, height = 4000))
        TemplateLibrary.all.forEach { template ->
            val song = template.music?.let { music -> library(MusicTrack.entries.first { it.id == music.trackId }) }
            TemplateBuilder.SCALES.forEach { scale ->
                assertOpenable(build(template, items, music = song, scale = scale), template, "${template.id} ×$scale")
            }
            assertOpenable(build(template, items, scale = 1f), template, "${template.id} without music")
        }
    }

    @Test
    fun theProjectIsNamedAndFramedAfterTheTemplate() {
        val t = template(even(4))

        val document = build(t, listOf(photo())).document

        assertEquals("Test Cut", document.name)
        assertEquals(ProjectType.VIDEO, document.type)
        assertEquals(AspectRatio.Portrait9x16, document.canvas.aspectRatio)
        assertEquals(ResolutionPreset.P1080, document.canvas.resolution)
        assertEquals(30, document.canvas.frameRate)
        assertEquals(0xFF14121A, document.canvas.backgroundArgb)
        assertEquals(1_766_000_000_000, document.createdAtMillis)
        assertEquals(1_766_000_000_000, document.updatedAtMillis)
    }

    @Test
    fun theSameRequestGivesTheSamePlan() {
        val t = TemplateLibrary.byId("story-time")!!
        val items = listOf(video(), photo(), video(durationUs = 8.s))
        val song = music(bpm = 96.0, bars = 12)

        assertEquals(build(t, items, music = song, scale = 1.5f), build(t, items, music = song, scale = 1.5f))
    }

    @Test
    fun lengthAtEachScale() {
        val t = template(listOf(2f, 4f, 1f, 3f).map { TemplateSlot(beats = it) }, tempo = 100f)
        val song = music(bpm = 90.0, bars = 4)

        val base = TemplateBuilder.lengthUs(t, null, 1f)

        assertEquals(6.s, base)
        assertEquals(2 * base, TemplateBuilder.lengthUs(t, null, 2f))
        assertEquals(BeatClock(song, 100f).timeUs(10.0), TemplateBuilder.lengthUs(t, song, 1f))
        TemplateBuilder.SCALES.forEach { scale ->
            assertNear(TemplateBuilder.lengthUs(t, song, scale), build(t, listOf(photo()), music = song, scale = scale).durationUs, message = "×$scale")
        }
    }

    /** What the project file check asks of an edit, so the editor can open it. */
    private fun assertOpenable(plan: TemplatePlan, template: Template, label: String) {
        val document = plan.document
        val timeline = document.timeline
        val main = assertNotNull(timeline.mainTrack, "$label: no main track")
        assertEquals(main, main.packed(), "$label: the main track is not packed")
        assertEquals(ProjectType.VIDEO, document.type)
        assertTrue(plan.clipCount >= 1, "$label: no clips")
        assertEquals(timeline.durationUs, plan.durationUs, label)
        TrackKind.entries.forEach { kind -> assertTrue(timeline.tracks.count { it.kind == kind } <= kind.maxTracks, "$label: too many $kind lanes") }
        assertEquals(timeline.tracks.size, timeline.tracks.map { it.id }.toSet().size, "$label: lane ids repeat")
        val assets = document.assets.associateBy { it.id }
        assertEquals(document.assets.size, assets.size, "$label: an asset is listed twice")
        val itemIds = timeline.clips.map { it.id } + timeline.texts.map { it.id }
        assertEquals(itemIds.size, itemIds.toSet().size, "$label: item ids repeat")
        timeline.tracks.forEach { track ->
            track.clips.forEach { clip ->
                val asset = assertNotNull(assets[clip.assetId], "$label: clip ${clip.id} has no asset")
                assertTrue(clip.startUs >= 0 && clip.sourceStartUs >= 0, "$label: clip ${clip.id} starts before 0")
                assertTrue(clip.durationUs >= MIN_CLIP_US, "$label: clip ${clip.id} lasts ${clip.durationUs} µs")
                assertTrue(clip.endUs <= plan.durationUs, "$label: clip ${clip.id} runs past the end")
                assertTrue(clip.speed in MIN_SPEED..MAX_SPEED && clip.volume in 0f..MAX_VOLUME, "$label: clip ${clip.id} speed or volume")
                assertTrue(clip.grade.isValid && clip.placement.isValid && clip.transform.isValid, "$label: clip ${clip.id} look")
                assertTrue(clip.keyframes.areValidKeyframes && clip.effects.areValidEffects(forPhoto = false), "$label: clip ${clip.id} motion or effects")
                assertTrue(clip.fadeInUs + clip.fadeOutUs <= clip.durationUs, "$label: clip ${clip.id} fades")
                assertTrue(clip.transitionIn?.isValid != false && (track.kind == TrackKind.MAIN || clip.transitionIn == null), "$label: clip ${clip.id} transition")
                if (asset.kind != MediaKind.IMAGE) assertTrue(clip.sourceEndUs <= asset.durationUs, "$label: clip ${clip.id} reads past its file")
                when (track.kind) {
                    TrackKind.AUDIO -> assertEquals(MediaKind.AUDIO, asset.kind, "$label: a picture on an audio lane")
                    else -> assertTrue(asset.isVisual, "$label: a sound on a picture lane")
                }
            }
            track.texts.forEach { text -> assertTrue(text.isValidFor(track.kind) && text.endUs <= plan.durationUs, "$label: text ${text.id}") }
            if (track.kind != TrackKind.MAIN) {
                val spans = track.clips.map { it.startUs to it.endUs } + track.texts.map { it.startUs to it.endUs }
                assertTrue(spans.zipWithNext().all { (a, b) -> a.second <= b.first }, "$label: lane ${track.id} overlaps or is out of order")
            }
        }
        assertEquals(template.name, document.name, label)
        assertEquals(template.aspect, document.canvas.aspectRatio, label)
        assertEquals(template.canvasArgb, document.canvas.backgroundArgb, label)
    }
}
