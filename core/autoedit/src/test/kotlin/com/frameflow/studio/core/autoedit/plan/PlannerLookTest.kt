package com.frameflow.studio.core.autoedit.plan

import com.frameflow.studio.core.model.AspectChoice
import com.frameflow.studio.core.model.Clip
import com.frameflow.studio.core.model.Easing
import com.frameflow.studio.core.model.EffectChoice
import com.frameflow.studio.core.model.EffectKind
import com.frameflow.studio.core.model.FilterChoice
import com.frameflow.studio.core.model.TrackKind
import com.frameflow.studio.core.model.areValidEffects
import com.frameflow.studio.core.model.areValidKeyframes
import kotlin.math.abs
import kotlin.math.min
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Test

class PlannerLookTest {

    /** Where each clip's cut is: its start plus half its transition, then the end. */
    private fun AutoEditPlan.cuts(): List<Long> = mainClips().map { it.startUs + (it.transitionIn?.durationUs ?: 0) / 2 } + durationUs

    @Test
    fun transitionsCentreOnTheirCuts() {
        val song = music(bpm = 72.0, bars = 40)
        val items = List(5) { video(durationUs = 30.s) } + List(2) { photo() }

        val plan = AutoEditPlanner.plan(request(items, AutoEditOptions(style = AutoEditStyle.MEMORIES, durationS = 60), music = song))

        val clips = plan.mainClips()
        val cuts = plan.cuts()
        assertTrue(clips.count { it.transitionIn != null } >= 2, "too few transitions")
        clips.forEachIndexed { i, clip ->
            assertTrue(song.grid.beatsUs.any { abs(it - cuts[i]) <= 1_000 }, "cut ${cuts[i]} is off the beat")
            val transition = clip.transitionIn ?: return@forEachIndexed
            val shorter = min(cuts[i] - cuts[i - 1], cuts[i + 1] - cuts[i])
            assertTrue(transition.durationUs <= 0.45 * shorter + 1, "${transition.durationUs} against a run of $shorter")
            assertTrue(transition.durationUs >= 100_000)
            assertTrue(transition.kind in AutoEditStyle.MEMORIES.palette)
        }
        val main = assertNotNull(plan.document.timeline.mainTrack)
        assertEquals(main, main.packed())
        assertTrue(abs(plan.durationUs - 60.s) <= 1_000)
    }

    @Test
    fun cutsOnlyHasNoTransitions() {
        val items = List(4) { video(durationUs = 20.s) }

        val cuts = AutoEditPlanner.plan(request(items, AutoEditOptions(style = AutoEditStyle.MEMORIES, transitions = TransitionSet.CUTS_ONLY)))
        val styled = AutoEditPlanner.plan(request(items, AutoEditOptions(style = AutoEditStyle.MEMORIES)))
        val glitchy = AutoEditPlanner.plan(request(items, AutoEditOptions(style = AutoEditStyle.MEMORIES, transitions = TransitionSet.GLITCH)))

        assertTrue(cuts.mainClips().none { it.transitionIn != null })
        assertTrue(styled.mainClips().any { it.transitionIn != null })
        val glitchKinds = glitchy.mainClips().mapNotNull { it.transitionIn?.kind }
        assertTrue(glitchKinds.isNotEmpty() && glitchKinds.all { it in TransitionSet.GLITCH.kinds(AutoEditStyle.MEMORIES) })
    }

    @Test
    fun musicSyncTransitionsOnlyOnDownbeats() {
        val song = music(bpm = 126.0, bars = 60)

        val plan = AutoEditPlanner.plan(request(List(6) { video(durationUs = 30.s) }, AutoEditOptions(style = AutoEditStyle.MUSIC_SYNC, durationS = 30), music = song))

        val cuts = plan.cuts()
        val withTransition = plan.mainClips().indices.filter { plan.mainClips()[it].transitionIn != null }
        assertTrue(withTransition.isNotEmpty())
        val offBeat = plan.mainClips().indices.count { i -> song.grid.downbeatsUs.none { abs(it - cuts[i]) <= 1_000 } }
        assertTrue(offBeat > 0, "every cut is a downbeat, so the test proves nothing")
        for (i in withTransition) {
            assertTrue(song.grid.downbeatsUs.any { abs(it - cuts[i]) <= 1_000 }, "transition at ${cuts[i]} is not on a downbeat")
        }
    }

    @Test
    fun transitionNeedsFootageForItsHalves() {
        val song = music(bpm = 72.0, bars = 40)
        val tight = List(2) { video(durationUs = 2.s) }
        val roomy = List(2) { video(durationUs = 40.s) }
        val items = listOf(roomy[0], tight[0], roomy[1], tight[1])

        val plan = AutoEditPlanner.plan(request(items, AutoEditOptions(style = AutoEditStyle.MEMORIES, durationS = 30), music = song))

        val clips = plan.mainClips()
        clips.forEachIndexed { i, clip ->
            val duration = items.first { it.asset.id == clip.assetId }.asset.durationUs
            assertTrue(clip.sourceStartUs >= 0 && clip.sourceEndUs <= duration, "${clip.sourceStartUs}..${clip.sourceEndUs} of $duration")
            if (tight.any { it.asset.id == clip.assetId }) {
                assertNull(clip.transitionIn, "a transition into a 2 s video")
                assertNull(clips.getOrNull(i + 1)?.transitionIn, "a transition out of a 2 s video")
            }
        }
        assertTrue(clips.any { it.transitionIn != null })
    }

    @Test
    fun fillOrFitByAspect() {
        val wide = video(width = 1920, height = 1080)
        val fourThree = video(width = 1440, height = 1080)

        val landscape = AutoEditPlanner.plan(request(listOf(wide, fourThree), AutoEditOptions(aspect = AspectChoice.R16_9)))
        val portrait = AutoEditPlanner.plan(request(listOf(wide), AutoEditOptions(aspect = AspectChoice.R9_16)))

        assertTrue(landscape.clipsOf(wide).all { it.placement.scale == 1f })
        assertTrue(landscape.clipsOf(fourThree).all { abs(it.placement.scale - 4f / 3f) < 1e-4f }, landscape.clipsOf(fourThree).map { it.placement }.toString())
        assertTrue(portrait.clipsOf(wide).all { it.placement.scale == 1f })
    }

    @Test
    fun rotatedPortraitVideoFillsAPortraitCanvas() {
        val sideways = video(width = 1920, height = 1080, rotation = 90)
        val sidewaysThreeFour = video(width = 1440, height = 1080, rotation = 90)

        val plan = AutoEditPlanner.plan(request(listOf(sideways, sidewaysThreeFour), AutoEditOptions(aspect = AspectChoice.R9_16)))

        assertTrue(plan.clipsOf(sideways).all { it.placement.scale == 1f && it.keyframes.isEmpty() })
        assertTrue(plan.clipsOf(sidewaysThreeFour).all { abs(it.placement.scale - 4f / 3f) < 1e-4f }, plan.clipsOf(sidewaysThreeFour).map { it.placement }.toString())
    }

    @Test
    fun photosGetKenBurnsKeyframes() {
        val photos = List(4) { photo(width = 4000, height = 3000) }
        val fill = (16f / 9f) / (4f / 3f)

        for ((intensity, zoom) in listOf(Intensity.LOW to 1.08f, Intensity.MEDIUM to 1.12f, Intensity.HIGH to 1.18f)) {
            val plan = AutoEditPlanner.plan(request(photos, AutoEditOptions(style = AutoEditStyle.TRAVEL, aspect = AspectChoice.R16_9, intensity = intensity)))

            val clips = plan.mainClips()
            assertEquals(4, clips.size)
            var drifted = false
            clips.forEachIndexed { i, clip ->
                val keys = clip.keyframes
                assertEquals(listOf(0L, clip.durationUs), keys.map { it.atUs })
                assertTrue(keys.all { it.easing == Easing.SMOOTH })
                val (from, to) = keys.map { it.placement.scale }
                val zoomIn = i % 2 == 0
                assertEquals(if (zoomIn) fill else fill * zoom, from, 1e-4f)
                assertEquals(if (zoomIn) fill * zoom else fill, to, 1e-4f)
                val still = keys[if (zoomIn) 0 else 1].placement
                val zoomed = keys[if (zoomIn) 1 else 0].placement
                assertEquals(0.5f, still.centerX)
                assertEquals(0.5f, still.centerY)
                val limit = min(0.03f, (zoom - 1f) / 2f) + 1e-6f
                assertTrue(abs(zoomed.centerX - 0.5f) <= limit && abs(zoomed.centerY - 0.5f) <= limit, "drift $zoomed")
                if (zoomed.centerX != 0.5f || zoomed.centerY != 0.5f) drifted = true
                assertTrue(keys.map { it.placement }.areAllValid())
            }
            assertTrue(drifted)
        }
        val minimal = AutoEditPlanner.plan(request(photos, AutoEditOptions(style = AutoEditStyle.MINIMAL, aspect = AspectChoice.R16_9)))
        assertTrue(minimal.mainClips().all { it.keyframes.isEmpty() && abs(it.placement.scale - fill) < 1e-4f })
    }

    @Test
    fun darkClipsAreLiftedAndFlatOnesGetContrast() {
        val dark = video(samples = samplesOver(20.s) { sample(it, luma = 0.2f) })
        val bright = video(samples = samplesOver(20.s) { sample(it, luma = 0.8f) })
        val flat = video(samples = samplesOver(20.s) { sample(it, contrast = 0.05f) })
        val dull = video(samples = samplesOver(20.s) { sample(it, colour = 0.1f) })
        val plain = video()
        val items = listOf(dark, bright, flat, dull, plain)

        val travel = AutoEditPlanner.plan(request(items, AutoEditOptions(style = AutoEditStyle.TRAVEL)))
        val minimal = AutoEditPlanner.plan(request(items, AutoEditOptions(style = AutoEditStyle.MINIMAL)))

        fun Clip.adjust() = grade.adjustments
        assertTrue(travel.clipsOf(dark).all { abs(it.adjust().exposure - 0.375f) < 1e-4f })
        assertTrue(travel.clipsOf(bright).all { abs(it.adjust().exposure + 0.24f) < 1e-4f })
        assertTrue(travel.clipsOf(flat).all { abs(it.adjust().contrast - 0.26f) < 1e-4f && it.adjust().exposure == 0f })
        assertTrue(travel.clipsOf(dull).all { abs(it.adjust().saturation - 0.1f) < 1e-4f })
        assertTrue(minimal.clipsOf(dull).all { it.adjust().saturation == 0f })
        assertTrue(travel.clipsOf(plain).all { it.adjust() == com.frameflow.studio.core.model.Adjustments() })
        assertTrue(travel.mainClips().all { it.grade.filter == FilterChoice.builtin("vivid", 0.5f) && it.grade.isValid })
        assertTrue(minimal.mainClips().all { it.grade.filter == FilterChoice.builtin("matte", 0.25f) })
    }

    @Test
    fun effectsFollowTheStyle() {
        val song = music(bpm = 128.0, bars = 60)
        val items = List(5) { video(durationUs = 30.s) }

        val gaming = AutoEditPlanner.plan(request(items, AutoEditOptions(style = AutoEditStyle.GAMING, durationS = 30), music = song))
        val loud = AutoEditPlanner.plan(request(items, AutoEditOptions(style = AutoEditStyle.GAMING, durationS = 30, intensity = Intensity.HIGH), music = song))
        val unscored = AutoEditPlanner.plan(request(items, AutoEditOptions(style = AutoEditStyle.GAMING, durationS = 30)))
        val lifestyle = AutoEditPlanner.plan(request(items, AutoEditOptions(style = AutoEditStyle.LIFESTYLE)))

        for ((plan, strength) in listOf(gaming to 0.35f, loud to 0.455f)) {
            val cuts = plan.cuts()
            val accents = plan.mainClips().indices.map { i -> song.grid.downbeatsUs.any { abs(it - cuts[i]) <= 1_000 } }
            assertTrue(accents.any { it } && accents.any { !it })
            plan.mainClips().forEachIndexed { i, clip ->
                if (accents[i]) {
                    val effect = clip.effects.single()
                    assertEquals(EffectKind.GLITCH, effect.kind)
                    assertEquals(strength, effect.intensity, 1e-4f)
                } else {
                    assertEquals(emptyList(), clip.effects)
                }
            }
        }
        unscored.mainClips().forEachIndexed { i, clip ->
            assertEquals(i % 4 == 0, clip.effects.isNotEmpty(), "clip $i")
        }
        assertTrue(lifestyle.mainClips().all { it.effects == listOf(EffectChoice(EffectKind.GLOW, 0.2f)) })
    }

    @Test
    fun musicGoesOnASoundLane() {
        val song = music(bpm = 120.0, bars = 40, startUs = 300_000)

        val plan = AutoEditPlanner.plan(request(List(3) { video(durationUs = 30.s) }, AutoEditOptions(style = AutoEditStyle.TRAVEL, durationS = 30), music = song))

        val audio = plan.document.timeline.tracks.single { it.kind == TrackKind.AUDIO }
        val clip = audio.clips.single()
        assertEquals(song.asset.id, clip.assetId)
        assertTrue(plan.document.assets.contains(song.asset))
        assertEquals(0L, clip.startUs)
        assertEquals(300_000L, clip.sourceStartUs)
        assertEquals(plan.durationUs, clip.durationUs)
        assertEquals(1_500_000L, clip.fadeOutUs)
        assertTrue(song.grid.beatsUs.any { abs(it - (plan.durationUs + 300_000)) <= 1_000 })

        val slow = AutoEditPlanner.plan(request(List(3) { video(durationUs = 30.s) }, AutoEditOptions(style = AutoEditStyle.MINIMAL, durationS = 30), music = music(200.0, 60)))
        assertEquals(1_200_000L, slow.document.timeline.tracks.single { it.kind == TrackKind.AUDIO }.clips.single().fadeOutUs)
    }

    @Test
    fun clipsSoundOffMutesTheMainTrack() {
        val items = List(3) { video(durationUs = 30.s) }
        val song = music(bpm = 120.0, bars = 40)

        val plan = AutoEditPlanner.plan(request(items, AutoEditOptions(style = AutoEditStyle.CINEMATIC), music = song))
        val turnedOff = AutoEditPlanner.plan(request(items, AutoEditOptions(style = AutoEditStyle.CINEMATIC, music = MusicChoice.None, originalSound = false)))

        assertTrue(assertNotNull(plan.document.timeline.mainTrack).muted)
        assertEquals(1f, plan.document.timeline.tracks.single { it.kind == TrackKind.AUDIO }.clips.single().volume)
        assertTrue(assertNotNull(turnedOff.document.timeline.mainTrack).muted)
        assertTrue(turnedOff.document.timeline.tracks.none { it.kind == TrackKind.AUDIO })
    }

    @Test
    fun withoutMusicTheClipsAreHeard() {
        val items = List(3) { video(durationUs = 30.s) }

        // No music, chosen or because it failed: the clips' own sound is all there is.
        val none = AutoEditPlanner.plan(request(items, AutoEditOptions(style = AutoEditStyle.CINEMATIC, music = MusicChoice.None)))
        val failed = AutoEditPlanner.plan(request(items, AutoEditOptions(style = AutoEditStyle.CINEMATIC)))

        for (plan in listOf(none, failed)) {
            assertTrue(!assertNotNull(plan.document.timeline.mainTrack).muted)
            assertTrue(plan.document.timeline.tracks.none { it.kind == TrackKind.AUDIO })
        }
    }

    @Test
    fun clipsSoundOnLowersTheMusic() {
        val items = List(3) { video(durationUs = 30.s) }
        val song = music(bpm = 120.0, bars = 40)

        val gaming = AutoEditPlanner.plan(request(items, AutoEditOptions(style = AutoEditStyle.GAMING), music = song))
        val chosen = AutoEditPlanner.plan(request(items, AutoEditOptions(style = AutoEditStyle.CINEMATIC, originalSound = true), music = song))

        for (plan in listOf(gaming, chosen)) {
            assertTrue(!assertNotNull(plan.document.timeline.mainTrack).muted)
            assertEquals(0.35f, plan.document.timeline.tracks.single { it.kind == TrackKind.AUDIO }.clips.single().volume)
        }
    }

    @Test
    fun titleShowsAtTheStart() {
        val items = List(3) { video(durationUs = 30.s) }

        val plan = AutoEditPlanner.plan(request(items, AutoEditOptions(style = AutoEditStyle.TRAVEL, title = "Lisbon")))
        val single = AutoEditPlanner.plan(request(listOf(photo()), AutoEditOptions(style = AutoEditStyle.BIRTHDAY, title = "Mia turns 7")))

        val text = plan.document.timeline.tracks.single { it.kind == TrackKind.TEXT }.texts.single()
        val look = AutoEditStyle.TRAVEL.title
        assertEquals("Lisbon", text.text)
        assertEquals(300_000L, text.startUs)
        assertEquals(min(3_000_000L, plan.cuts()[2] - 300_000), text.durationUs)
        assertEquals(look.style, text.style)
        assertEquals(look.placement, text.placement)
        assertEquals(look.animation, text.animation)
        assertTrue(text.isValidFor(TrackKind.TEXT))
        val lone = single.document.timeline.tracks.single { it.kind == TrackKind.TEXT }.texts.single()
        assertEquals(min(3_000_000L, single.durationUs - 300_000), lone.durationUs)
    }

    @Test
    fun noTitleNoTextLane() {
        val plan = AutoEditPlanner.plan(request(listOf(video()), AutoEditOptions(title = "  ")))

        assertTrue(plan.document.timeline.tracks.none { it.kind == TrackKind.TEXT })
    }

    @Test
    fun everyStyleMakesAValidProject() {
        val items = listOf(video(durationUs = 12.s), photo(), video(durationUs = 30.s, fps = 60f), photo(width = 1080, height = 1920), video(durationUs = 1.s))
        val song = music(bpm = 110.0, bars = 60)

        for (style in AutoEditStyle.entries) {
            for (withMusic in listOf(true, false)) {
                val plan = AutoEditPlanner.plan(
                    request(items, AutoEditOptions(style = style, durationS = 45, title = "Weekend", seed = 7), music = song.takeIf { withMusic }),
                )
                val document = plan.document
                val clips = document.timeline.clips
                assertTrue(clips.all { it.grade.isValid && it.placement.isValid && it.keyframes.areValidKeyframes && it.effects.areValidEffects(forPhoto = false) }, style.name)
                assertTrue(clips.all { it.transitionIn?.isValid != false && it.durationUs > 0 && it.sourceStartUs >= 0 }, style.name)
                assertTrue(clips.all { it.fadeInUs + it.fadeOutUs <= it.durationUs }, style.name)
                assertTrue(document.timeline.texts.all { it.isValidFor(TrackKind.TEXT) }, style.name)
                assertEquals(clips.map { it.id }.toSet().size + document.timeline.texts.size, (clips.map { it.id } + document.timeline.texts.map { it.id }).toSet().size)
                assertTrue(clips.all { clip -> document.assets.any { it.id == clip.assetId } }, style.name)
                for (clip in document.timeline.mainTrack!!.clips) {
                    val asset = document.assets.first { it.id == clip.assetId }
                    if (asset.durationUs > 0) assertTrue(clip.sourceEndUs <= asset.durationUs, "${style.name}: ${clip.sourceEndUs} of ${asset.durationUs}")
                }
            }
        }
    }

    private fun List<com.frameflow.studio.core.model.LayerPlacement>.areAllValid() = all { it.isValid }
}
