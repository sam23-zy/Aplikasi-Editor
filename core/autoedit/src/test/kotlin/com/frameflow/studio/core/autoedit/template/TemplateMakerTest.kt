package com.frameflow.studio.core.autoedit.template

import com.frameflow.studio.core.autoedit.music.MusicTrack
import com.frameflow.studio.core.autoedit.plan.PlanItem
import com.frameflow.studio.core.autoedit.plan.PlanMusic
import com.frameflow.studio.core.autoedit.plan.PlanStyling
import com.frameflow.studio.core.autoedit.plan.photo
import com.frameflow.studio.core.autoedit.plan.s
import com.frameflow.studio.core.autoedit.plan.video
import com.frameflow.studio.core.model.AspectRatio
import com.frameflow.studio.core.model.Canvas
import com.frameflow.studio.core.model.Clip
import com.frameflow.studio.core.model.ColorGrade
import com.frameflow.studio.core.model.EffectChoice
import com.frameflow.studio.core.model.EffectKind
import com.frameflow.studio.core.model.FilterChoice
import com.frameflow.studio.core.model.Keyframe
import com.frameflow.studio.core.model.LayerPlacement
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaHint
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.OwnedMedia
import com.frameflow.studio.core.model.ProjectDocument
import com.frameflow.studio.core.model.ProjectType
import com.frameflow.studio.core.model.ResolutionPreset
import com.frameflow.studio.core.model.ShapeKind
import com.frameflow.studio.core.model.ShapeSpec
import com.frameflow.studio.core.model.SlotMotion
import com.frameflow.studio.core.model.Template
import com.frameflow.studio.core.model.TemplateCodec
import com.frameflow.studio.core.model.TemplateMusic
import com.frameflow.studio.core.model.TemplateOverlay
import com.frameflow.studio.core.model.TemplateSlot
import com.frameflow.studio.core.model.TemplateSound
import com.frameflow.studio.core.model.TemplateText
import com.frameflow.studio.core.model.TemplateTransition
import com.frameflow.studio.core.model.TextAnimation
import com.frameflow.studio.core.model.TextClip
import com.frameflow.studio.core.model.TextEnter
import com.frameflow.studio.core.model.TextStyle
import com.frameflow.studio.core.model.Timeline
import com.frameflow.studio.core.model.Track
import com.frameflow.studio.core.model.TrackKind
import com.frameflow.studio.core.model.Transition
import com.frameflow.studio.core.model.TransitionKind
import com.frameflow.studio.core.model.isValid
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Test

class TemplateMakerTest {

    private val ids = AtomicInteger()

    private fun nextId(prefix: String) = "$prefix${ids.incrementAndGet()}"

    private fun asset(uri: String, kind: MediaKind, durationUs: Long = 0, width: Int = 1920, height: Int = 1080) = MediaAsset(
        id = nextId("a"),
        uri = uri,
        kind = kind,
        displayName = uri.substringAfterLast('/'),
        durationUs = durationUs,
        width = width,
        height = height,
        hasAudio = kind != MediaKind.IMAGE,
    )

    private fun ownVideo() = asset("content://media/video/${ids.incrementAndGet()}", MediaKind.VIDEO, durationUs = 60.s)

    private fun ownPhoto() = asset("content://media/image/${ids.incrementAndGet()}", MediaKind.IMAGE, width = 4000, height = 3000)

    private fun art(uri: String) = asset(uri, MediaKind.IMAGE, width = 1080, height = 1920)

    private fun sound(id: String) = asset(OwnedMedia.soundUri(id), MediaKind.AUDIO, durationUs = 1_500_000)

    private fun libraryMusic(track: MusicTrack) = asset(OwnedMedia.musicUri(track.id), MediaKind.AUDIO, durationUs = track.durationUs)

    /** A clip of [asset] lasting [lengthUs], from [fromUs] of its source. */
    private fun clip(asset: MediaAsset, lengthUs: Long, fromUs: Long = 0, startUs: Long = 0, transition: Transition? = null) = Clip(
        id = nextId("c"),
        assetId = asset.id,
        startUs = startUs,
        sourceStartUs = fromUs,
        sourceEndUs = fromUs + lengthUs,
        transitionIn = transition,
    )

    private fun lane(kind: TrackKind, vararg clips: Clip) = Track(id = nextId("t"), kind = kind, clips = clips.toList())

    private fun mainOf(vararg clips: Clip) = Track(id = "main", kind = TrackKind.MAIN, clips = clips.toList()).packed()

    private fun textLane(vararg texts: TextClip) = Track(id = nextId("t"), kind = TrackKind.TEXT, texts = texts.toList())

    private fun text(words: String, startUs: Long, endUs: Long, style: TextStyle = TextStyle()) =
        TextClip(id = nextId("x"), startUs = startUs, durationUs = endUs - startUs, text = words, style = style)

    private fun project(
        tracks: List<Track>,
        assets: List<MediaAsset>,
        aspect: AspectRatio = AspectRatio.Portrait9x16,
        background: Long = 0xFF000000,
    ) = ProjectDocument(
        id = "project",
        name = "Our trip",
        type = ProjectType.VIDEO,
        canvas = Canvas(aspect, ResolutionPreset.P1080, 30, backgroundArgb = background),
        assets = assets,
        timeline = Timeline(tracks),
        createdAtMillis = 1,
        updatedAtMillis = 1,
    )

    private fun make(document: ProjectDocument, name: String = "My cut") = TemplateMaker.fromProject(document, name, "saved-1")

    private fun TemplateDraft.made(): Template = assertNotNull(template, "no template was made")

    @Test
    fun mainClipsBecomeSlotsInBeatsOfTheLibraryMusic() {
        // Party Lights is 120 BPM: a beat is 0.5 s, a bar 2 s; the music starts two bars in.
        val film = ownVideo()
        val still = ownPhoto()
        val song = libraryMusic(MusicTrack.PARTY_LIGHTS)
        val document = project(
            listOf(mainOf(clip(film, 2.s), clip(still, 1.s)), lane(TrackKind.AUDIO, clip(song, 3.s, fromUs = 4.s))),
            listOf(film, still, song),
        )

        val template = make(document).made()

        assertEquals(120f, template.tempoBpm)
        assertEquals(TemplateMusic("party-lights", startBar = 2), template.music)
        assertEquals(listOf(4f, 2f), template.slots.map { it.beats })
        assertEquals(listOf(MediaHint.PREFER_VIDEO, MediaHint.PREFER_PHOTO), template.slots.map { it.hint })
    }

    @Test
    fun withoutLibraryMusicTheTempoIs120() {
        val film = ownVideo()
        val phoneSong = asset("content://media/audio/9", MediaKind.AUDIO, durationUs = 90.s)
        val document = project(
            listOf(mainOf(clip(film, 1_500_000), clip(film, 1_300_000, fromUs = 5.s), clip(film, 100_000, fromUs = 10.s)), lane(TrackKind.AUDIO, clip(phoneSong, 3.s))),
            listOf(film, phoneSong),
        )

        val template = make(document).made()

        assertEquals(120f, template.tempoBpm)
        assertNull(template.music)
        // 1.3 s is 2.6 beats, to the half beat 2.5; 0.1 s is under half a beat.
        assertEquals(listOf(3f, 2.5f, 0.5f), template.slots.map { it.beats })
    }

    @Test
    fun transitionsBecomeBeats() {
        // At 120 BPM: 0.5 s is a beat, 0.3 s rounds to half a beat and 0.1 s to a quarter.
        val film = ownVideo()
        val main = mainOf(
            clip(film, 2.s),
            clip(film, 2.s, fromUs = 5.s, transition = Transition(TransitionKind.DISSOLVE, 500_000)),
            clip(film, 2.s, fromUs = 10.s, transition = Transition(TransitionKind.SLIDE_LEFT, 300_000)),
            clip(film, 2.s, fromUs = 15.s, transition = Transition(TransitionKind.DIP_BLACK, 100_000)),
        )

        val template = make(project(listOf(main), listOf(film))).made()

        assertEquals(
            listOf(null, TemplateTransition(TransitionKind.DISSOLVE, 1f), TemplateTransition(TransitionKind.SLIDE_LEFT, 0.5f), TemplateTransition(TransitionKind.DIP_BLACK, 0.25f)),
            template.slots.map { it.transition },
        )
        // Each cut is at its clip's start plus half its transition: at 1.75, 3.35 and 5.15 s, and the end at 7.1 s.
        assertEquals(listOf(3.5f, 3f, 3.5f, 4f), template.slots.map { it.beats })
    }

    @Test
    fun slotLooksAreKept() {
        val film = ownVideo()
        val grade = ColorGrade(filter = FilterChoice.builtin("teal_orange", 0.7f))
        val effects = listOf(EffectChoice(EffectKind.GLOW, 0.4f))
        val inset = LayerPlacement(centerX = 0.4f, scale = 0.8f)
        val main = mainOf(clip(film, 2.s).copy(speed = 2f, sourceEndUs = 4.s, grade = grade, effects = effects, placement = inset))

        val slot = make(project(listOf(main), listOf(film))).made().slots.single()

        assertEquals(2f, slot.speed)
        assertEquals(grade, slot.grade)
        assertEquals(effects, slot.effects)
        assertEquals(inset, slot.placement)
        // Two seconds on the timeline, whatever its speed.
        assertEquals(4f, slot.beats)
    }

    @Test
    fun photoKeyframesBecomeMotion() {
        val still = ownPhoto()
        fun moving(from: LayerPlacement, to: LayerPlacement) = clip(still, 2.s).copy(keyframes = listOf(Keyframe(0, from), Keyframe(2.s, to)), placement = from)
        val film = ownVideo()
        val main = mainOf(
            moving(LayerPlacement(scale = 1f), LayerPlacement(scale = 1.12f)),
            moving(LayerPlacement(scale = 1.12f), LayerPlacement(scale = 1f)),
            moving(LayerPlacement(centerX = 0.54f, scale = 1.12f), LayerPlacement(centerX = 0.46f, scale = 1.12f)),
            moving(LayerPlacement(centerX = 0.46f, scale = 1.12f), LayerPlacement(centerX = 0.54f, scale = 1.12f)),
            clip(still, 2.s),
            clip(film, 2.s).copy(keyframes = listOf(Keyframe(0, LayerPlacement(scale = 1f)), Keyframe(2.s, LayerPlacement(scale = 1.5f)))),
        )

        val slots = make(project(listOf(main), listOf(still, film))).made().slots

        assertEquals(
            listOf(SlotMotion.ZOOM_IN, SlotMotion.ZOOM_OUT, SlotMotion.PAN_LEFT, SlotMotion.PAN_RIGHT, SlotMotion.NONE, SlotMotion.NONE),
            slots.map { it.motion },
        )
        // A moving still starts from whatever fills the frame, whichever photo fills the slot.
        assertEquals(listOf(null, null, null, null), slots.take(4).map { it.placement })
    }

    @Test
    fun aPlacementThatJustFillsTheFrameFillsItWithAnyMedia() {
        // On a 9:16 canvas a 4:5 video fills at about ×1.42; a 16:9 one is too wide to fill and is fitted at ×1.
        val tall = asset("content://media/video/45", MediaKind.VIDEO, durationUs = 20.s, width = 1080, height = 1350)
        val wide = ownVideo()
        val fill = PlanStyling.fillScale(tall, AspectRatio.Portrait9x16.value)
        val moved = LayerPlacement(centerX = 0.4f, scale = fill)
        val main = mainOf(
            clip(tall, 2.s).copy(placement = LayerPlacement(scale = fill)),
            clip(tall, 2.s, fromUs = 5.s),
            clip(wide, 2.s),
            clip(tall, 2.s, fromUs = 10.s).copy(placement = moved),
        )

        val slots = make(project(listOf(main), listOf(tall, wide))).made().slots

        // What the app would have chosen for that media becomes its choice for any media; a fitted or moved picture stays so.
        assertEquals(listOf(null, LayerPlacement(), null, moved), slots.map { it.placement })
    }

    @Test
    fun textsBecomePlaceholdersOnTheirLanes() {
        val film = ownVideo()
        val bebas = TextStyle(fontId = TextStyle.builtin("bebas"), size = 0.12f)
        val rising = TextAnimation(enter = TextEnter.SLIDE_UP)
        val title = text("Our trip", 500_000, 2.s, bebas).copy(animation = rising, placement = LayerPlacement(centerY = 0.3f))
        val document = project(
            listOf(
                mainOf(clip(film, 4.s)),
                textLane(title, text("Day one", 2.s, 3_100_000)),
                textLane(text("Lower third", 1.s, 3_500_000), text("Past the end", 3_900_000, 6.s)),
            ),
            listOf(film),
        )

        val texts = make(document).made().texts

        assertEquals(
            listOf(
                TemplateText(startBeat = 1f, beats = 3f, text = "Our trip", style = bebas, animation = rising, placement = LayerPlacement(centerY = 0.3f), lane = 0),
                // 3.1 s is beat 6.2, to the quarter 6.25.
                TemplateText(startBeat = 4f, beats = 2.25f, text = "Day one", lane = 0),
                TemplateText(startBeat = 2f, beats = 5f, text = "Lower third", lane = 1),
                // Kept inside the template's 8 beats.
                TemplateText(startBeat = 7.75f, beats = 0.25f, text = "Past the end", lane = 1),
            ),
            texts,
        )
    }

    @Test
    fun appArtSoundsAndMusicAreKept() {
        val film = ownVideo()
        val cardUri = OwnedMedia.backgroundUri("ember", 1080, 1920)
        val card = art(cardUri)
        val starUri = OwnedMedia.stickerUri("star")
        val star = art(starUri)
        val shapeUri = OwnedMedia.shapeUri(ShapeSpec(ShapeKind.HEART, 0xFFFF4D5E.toInt(), filled = true))
        val shape = art(shapeUri)
        val frameUri = OwnedMedia.frameUri("instant", 1080, 1920)
        val frame = art(frameUri)
        val boom = sound("boom")
        val song = libraryMusic(MusicTrack.PARTY_LIGHTS)
        val moved = LayerPlacement(centerX = 0.3f, centerY = 0.2f, scale = 0.4f)
        val document = project(
            listOf(
                mainOf(clip(card, 2.s), clip(film, 2.s)),
                lane(
                    TrackKind.OVERLAY,
                    clip(star, 1.s, startUs = 500_000).copy(keyframes = listOf(Keyframe(0, moved), Keyframe(1.s, LayerPlacement()))),
                    clip(shape, 1.s, startUs = 2.s).copy(placement = LayerPlacement(scale = 0.3f), effects = listOf(EffectChoice(EffectKind.GLOW, 0.5f))),
                ),
                lane(TrackKind.OVERLAY, clip(frame, 4.s).copy(placement = LayerPlacement())),
                lane(TrackKind.AUDIO, clip(song, 4.s)),
                lane(TrackKind.AUDIO, clip(boom, 1.s, startUs = 1.s).copy(volume = 0.7f)),
            ),
            listOf(card, film, star, shape, frame, boom, song),
        )

        val draft = make(document)
        val template = draft.made()

        assertEquals(cardUri, template.slots[0].art)
        assertEquals(null, template.slots[1].art)
        assertEquals(
            listOf(
                TemplateOverlay(starUri, startBeat = 1f, beats = 2f, placement = moved),
                TemplateOverlay(shapeUri, startBeat = 4f, beats = 2f, placement = LayerPlacement(scale = 0.3f), effects = listOf(EffectChoice(EffectKind.GLOW, 0.5f))),
                TemplateOverlay(frameUri, startBeat = 0f, beats = 8f, placement = LayerPlacement()),
            ),
            template.overlays,
        )
        assertEquals(listOf(TemplateSound("boom", beat = 2f, volume = 0.7f)), template.sounds)
        assertEquals(TemplateMusic("party-lights", 0), template.music)
        assertFalse(draft.leftOut.any)
    }

    @Test
    fun ownMediaAndPhoneMusicAreLeftOutAndCounted() {
        val film = ownVideo()
        val overlayPhoto = ownPhoto()
        val overlayFilm = ownVideo()
        val phoneSong = asset("content://media/audio/4", MediaKind.AUDIO, durationUs = 90.s)
        val voice = asset(OwnedMedia.projectUri("voice-1.m4a"), MediaKind.AUDIO, durationUs = 3.s)
        val song = libraryMusic(MusicTrack.CLEAR_PATH)
        val another = libraryMusic(MusicTrack.NEON_RUSH)
        val document = project(
            listOf(
                mainOf(clip(film, 4.s)),
                lane(TrackKind.OVERLAY, clip(overlayPhoto, 1.s), clip(overlayFilm, 1.s, startUs = 2.s)),
                lane(TrackKind.AUDIO, clip(song, 4.s)),
                lane(TrackKind.AUDIO, clip(phoneSong, 2.s), clip(voice, 1.s, startUs = 2.s)),
                lane(TrackKind.AUDIO, clip(another, 4.s)),
                lane(TrackKind.AUDIO, clip(film, 2.s)),
            ),
            listOf(film, overlayPhoto, overlayFilm, phoneSong, voice, song, another),
        )

        val draft = make(document)

        assertEquals(LeftOutOfTemplate(clips = 0, media = 2, audio = 4), draft.leftOut)
        assertTrue(draft.leftOut.any)
        val template = draft.made()
        assertEquals(TemplateMusic("clear-path", 0), template.music)
        assertEquals(100f, template.tempoBpm)
        assertEquals(emptyList(), template.overlays)
        assertEquals(emptyList(), template.sounds)
    }

    @Test
    fun onlyTheFirstSixteenClipsBecomeSlots() {
        val film = ownVideo()
        val main = mainOf(*Array(20) { clip(film, 1.s, fromUs = it * 2_000_000L) })

        val draft = make(project(listOf(main), listOf(film)))

        val template = draft.made()
        assertEquals(16, template.slots.size)
        assertEquals(List(16) { 2f }, template.slots.map { it.beats })
        assertEquals(LeftOutOfTemplate(clips = 4, media = 0, audio = 0), draft.leftOut)
    }

    @Test
    fun aProjectWithoutMediaClipsMakesNoTemplate() {
        val card = art(OwnedMedia.backgroundUri("ink", 1080, 1920))
        val boom = sound("boom")

        assertNull(make(project(emptyList(), emptyList())).template)
        assertNull(make(project(listOf(mainOf(clip(card, 3.s)), lane(TrackKind.AUDIO, clip(boom, 1.s))), listOf(card, boom))).template)
    }

    @Test
    fun theTemplateIsValid() {
        val film = ownVideo()
        val still = ownPhoto()
        val star = art(OwnedMedia.stickerUri("star"))
        val document = project(
            listOf(
                mainOf(clip(film, 3.s), clip(still, 1_700_000, transition = Transition(TransitionKind.ZOOM_IN, 600_000)), clip(film, 2_350_000, fromUs = 8.s)),
                lane(TrackKind.OVERLAY, clip(star, 1_330_000, startUs = 700_000)),
                textLane(text("Hello", 0, 1_100_000), text("World", 1_100_000, 2.s)),
            ),
            listOf(film, still, star),
            aspect = AspectRatio.Landscape16x9,
            background = 0xFF223344,
        )

        val template = make(document, name = "  " + "A".repeat(70) + "  ").made()

        assertTrue(template.isValid)
        assertEquals("saved-1", template.id)
        assertEquals("A".repeat(Template.MAX_NAME), template.name)
        assertNull(template.category)
        assertEquals(AspectRatio.Landscape16x9, template.aspect)
        assertEquals(0xFF223344, template.canvasArgb)
        assertEquals(template, TemplateCodec.decode(TemplateCodec.encode(template)))
    }

    @Test
    fun textsRoundedOntoEachOtherStayApart() {
        // At 120 BPM 1.08 to 1.18 s is beats 2.16 to 2.36: both round to 2.25, so the text is given a quarter beat.
        val film = ownVideo()
        val document = project(listOf(mainOf(clip(film, 4.s)), textLane(text("Hi", 1_080_000, 1_180_000), text("World", 1_180_000, 2.s))), listOf(film))

        val texts = make(document).made().texts

        assertEquals(listOf(2.25f to 2.5f, 2.5f to 4f), texts.map { it.startBeat to it.startBeat + it.beats })
    }

    @Test
    fun textsStickersAndSoundsStayWithTheirClips() {
        // Clips of 1.3 s are 2.6 beats, slots of 2.5: what lies over the third clip stays over the third slot.
        val film = ownVideo()
        val star = art(OwnedMedia.stickerUri("star"))
        val pop = sound("pop")
        val document = project(
            listOf(
                mainOf(clip(film, 1_300_000), clip(film, 1_300_000, fromUs = 5.s), clip(film, 1_300_000, fromUs = 10.s)),
                lane(TrackKind.OVERLAY, clip(star, 1_300_000, startUs = 1_300_000)),
                textLane(text("Last", 2_600_000, 3_900_000)),
                lane(TrackKind.AUDIO, clip(pop, 300_000, startUs = 2_600_000)),
            ),
            listOf(film, star, pop),
        )

        val template = make(document).made()

        assertEquals(listOf(2.5f, 2.5f, 2.5f), template.slots.map { it.beats })
        assertEquals(listOf(2.5f to 2.5f), template.overlays.map { it.startBeat to it.beats })
        assertEquals(listOf(5f to 2.5f), template.texts.map { it.startBeat to it.beats })
        assertEquals(listOf(5f), template.sounds.map { it.beat })
    }

    @Test
    fun aLongClipIsCappedAtTheLongestSlot() {
        // 40 s at 120 BPM is 80 beats; a slot lasts at most 64, and the text over the next clip follows it.
        val film = asset("content://media/video/long", MediaKind.VIDEO, durationUs = 120.s)
        val document = project(listOf(mainOf(clip(film, 40.s), clip(film, 2.s, fromUs = 50.s)), textLane(text("After", 40.s, 42.s))), listOf(film))

        val template = make(document).made()

        assertEquals(listOf(Template.MAX_SLOT_BEATS, 4f), template.slots.map { it.beats })
        assertEquals(listOf(64f to 4f), template.texts.map { it.startBeat to it.beats })
        assertTrue(template.isValid)
    }

    @Test
    fun aSavedTemplateRebuildsTheSameCuts() {
        // A project made from a template at Party Lights' 120 BPM: its runs are whole half beats.
        val star = OwnedMedia.stickerUri("star")
        val original = Template(
            id = "source",
            name = "Source",
            aspect = AspectRatio.Portrait9x16,
            tempoBpm = 120f,
            slots = listOf(
                TemplateSlot(beats = 4f, hint = MediaHint.PREFER_VIDEO),
                TemplateSlot(beats = 2f, transition = TemplateTransition(TransitionKind.DISSOLVE, 1f), motion = SlotMotion.ZOOM_IN, hint = MediaHint.PREFER_PHOTO),
                TemplateSlot(beats = 2f, transition = TemplateTransition(TransitionKind.SLIDE_LEFT, 0.5f), hint = MediaHint.PREFER_VIDEO),
                TemplateSlot(beats = 3f, motion = SlotMotion.PAN_LEFT, hint = MediaHint.PREFER_PHOTO),
                TemplateSlot(beats = 1.5f, transition = TemplateTransition(TransitionKind.DIP_WHITE, 0.5f), hint = MediaHint.PREFER_VIDEO),
            ),
            texts = listOf(TemplateText(0.5f, 3f, "TITLE"), TemplateText(8f, 2f, "Next", lane = 1)),
            overlays = listOf(TemplateOverlay(star, 2f, 4f)),
            music = TemplateMusic("party-lights"),
            sounds = listOf(TemplateSound("boom", 4f)),
        )
        val items = listOf(video(durationUs = 30.s), photo())
        val music = PlanMusic(libraryMusic(MusicTrack.PARTY_LIGHTS), MusicTrack.PARTY_LIGHTS.beatGrid(), startUs = 0)
        val made = TemplateBuilder.build(templateRequest(original, items, music)).document

        val saved = TemplateMaker.fromProject(made, "Saved", "saved-2").made()
        val rebuilt = TemplateBuilder.build(templateRequest(saved, items, music)).document

        assertEquals(original.slots.map { it.beats }, saved.slots.map { it.beats })
        assertEquals(original.slots.map { it.transition }, saved.slots.map { it.transition })
        assertEquals(original.slots.map { it.motion }, saved.slots.map { it.motion })
        assertNear(cutsOf(made), cutsOf(rebuilt))
        assertEquals(made.timeline.mainTrack!!.clips.map { it.placement to it.keyframes }, rebuilt.timeline.mainTrack!!.clips.map { it.placement to it.keyframes })
        assertNear(made.timeline.texts.flatMap { listOf(it.startUs, it.endUs) }, rebuilt.timeline.texts.flatMap { listOf(it.startUs, it.endUs) })
        assertNear(spans(made, TrackKind.OVERLAY), spans(rebuilt, TrackKind.OVERLAY))
        assertNear(spans(made, TrackKind.AUDIO), spans(rebuilt, TrackKind.AUDIO))
    }

    private fun templateRequest(template: Template, items: List<PlanItem>, music: PlanMusic): TemplateRequest {
        val counter = AtomicInteger()
        val media = object : TemplateMedia {
            override fun art(uri: String) = MediaAsset(id = "art:$uri", uri = uri, kind = MediaKind.IMAGE, displayName = uri, width = 512, height = 512)

            override fun sound(id: String) =
                MediaAsset(id = "sound:$id", uri = OwnedMedia.soundUri(id), kind = MediaKind.AUDIO, displayName = id, durationUs = 1_500_000, hasAudio = true)
        }
        return TemplateRequest(
            template = template, items = items, music = music, media = media,
            resolution = ResolutionPreset.P1080, frameRate = 30, nowMillis = 1, newId = { "n${counter.incrementAndGet()}" },
        )
    }

    /** Each main clip's cut, then the end. */
    private fun cutsOf(document: ProjectDocument): List<Long> {
        val main = document.timeline.mainTrack!!
        return main.clips.map { it.startUs + (it.transitionIn?.durationUs ?: 0) / 2 } + main.endUs
    }

    private fun spans(document: ProjectDocument, kind: TrackKind): List<Long> =
        document.timeline.tracks.filter { it.kind == kind }.flatMap { it.clips }.flatMap { listOf(it.startUs, it.endUs) }

    private fun assertNear(expected: List<Long>, actual: List<Long>) {
        assertEquals(expected.size, actual.size, "$expected against $actual")
        expected.zip(actual).forEach { (e, a) -> assertTrue(abs(e - a) <= 1_000, "$expected against $actual") }
    }
}
