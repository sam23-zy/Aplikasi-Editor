package com.frameflow.studio.core.autoedit.plan

import com.frameflow.studio.core.model.AspectChoice
import com.frameflow.studio.core.model.AspectRatio
import com.frameflow.studio.core.model.ResolutionPreset
import kotlin.math.abs
import kotlin.math.roundToLong
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import org.junit.Test

class PlannerRunsTest {

    @Test
    fun cutsLandOnBeats() {
        val items = List(6) { video(durationUs = 20.s) }
        val song = music(bpm = 104.0, bars = 44)
        val options = AutoEditOptions(style = AutoEditStyle.TRAVEL, transitions = TransitionSet.CUTS_ONLY, durationS = 30)

        val plan = AutoEditPlanner.plan(request(items, options, music = song))

        val beats = song.grid.beatsUs
        for (clip in plan.mainClips()) {
            for (edge in listOf(clip.startUs, clip.endUs)) {
                assertTrue(beats.any { abs(it - edge) <= 1_000 }, "edge $edge is off the beat")
            }
        }
        val barUs = 4 * 60_000_000.0 / 104.0
        val bars = plan.durationUs / barUs
        assertTrue(abs(bars - bars.roundToLong()) * barUs <= 1_000, "${plan.durationUs} is not a whole number of bars")
        assertTrue(plan.durationUs <= 30.s && plan.durationUs > 30.s - barUs, "length ${plan.durationUs}")
        assertEquals(plan.durationUs, plan.document.durationUs)
        assertEquals(plan.mainClips().size, plan.clipCount)
        assertTrue(items.all { item -> plan.clipsOf(item).isNotEmpty() })
    }

    @Test
    fun lengthIsWithinOneBeatOfTheTarget() {
        val items = List(8) { video(durationUs = 30.s) }
        for (bpm in listOf(120.0, 100.0)) {
            val song = music(bpm = bpm, bars = 60)
            val beatUs = 60_000_000.0 / bpm
            val target = song.grid.downbeatsUs.last { it <= 30.s }

            val plan = AutoEditPlanner.plan(request(items, AutoEditOptions(style = AutoEditStyle.LIFESTYLE, durationS = 30), music = song))

            assertTrue(abs(plan.durationUs - target) <= beatUs, "$bpm BPM: ${plan.durationUs} against $target")
        }

        val free = AutoEditPlanner.plan(request(items, AutoEditOptions(style = AutoEditStyle.LIFESTYLE, durationS = 30)))
        assertTrue(abs(free.durationUs - 30.s) <= 1_000, "free length ${free.durationUs}")
    }

    @Test
    fun everyItemIsUsedWhenRunsAllow() {
        val photos = List(5) { photo() }
        val videos = List(3) { video(durationUs = 20.s) }
        val items = listOf(photos[0], videos[0], photos[1], photos[2], videos[1], photos[3], videos[2], photos[4])

        val plan = AutoEditPlanner.plan(request(items))

        assertEquals(emptyList(), plan.leftOut)
        assertTrue(items.all { item -> plan.clipsOf(item).isNotEmpty() })
        assertEquals(items.map { it.asset.id }, plan.mainClips().map { it.assetId }.distinct())
        assertEquals(items.map { it.asset.id }.toSet(), plan.document.assets.map { it.id }.toSet())
    }

    @Test
    fun lowestScoringItemsAreLeftOutWhenRunsRunShort() {
        val sharpness = List(20) { (it * 7 % 20) / 19f }
        val items = List(20) { i -> video(durationUs = 5.s, samples = samplesOver(5.s) { sample(it, sharpness = sharpness[i]) }) }

        val plan = AutoEditPlanner.plan(request(items, AutoEditOptions(style = AutoEditStyle.PROFESSIONAL, durationS = 15)))

        val kept = plan.mainClips().map { it.assetId }.distinct()
        val n = kept.size
        assertTrue(n in 3..7, "kept $n")
        val best = items.indices.sortedByDescending { sharpness[it] }.take(n).map { items[it].asset.id }.toSet()
        assertEquals(items.map { it.asset.id }.filter { it in best }, kept)
        assertEquals(20 - n, plan.leftOut.size)
        assertTrue(plan.leftOut.all { it.reason == LeftOutReason.NO_ROOM })
        assertEquals(items.map { it.asset.id }.filter { it !in best }.toSet(), plan.leftOut.map { it.assetId }.toSet())
        assertTrue(abs(plan.durationUs - 15.s) <= 1_000)
    }

    @Test
    fun leftoverRunsSpreadOverTheVideos() {
        val long = video(durationUs = 60.s)
        val shorter = video(durationUs = 20.s)

        val plan = AutoEditPlanner.plan(request(listOf(long, shorter), AutoEditOptions(style = AutoEditStyle.TRAVEL, durationS = 30)))

        val longRuns = plan.clipsOf(long).size
        val shorterRuns = plan.clipsOf(shorter).size
        assertTrue(shorterRuns >= 2, "the 20 s video got $shorterRuns runs, the 60 s one $longRuns")
        assertTrue(longRuns > shorterRuns, "the 60 s video got $longRuns runs, the 20 s one $shorterRuns")
    }

    @Test
    fun autoKeepsEveryItemWhenTheCapAllows() {
        for (seed in 0 until 20) {
            val photos = List(4) { photo() }
            val travel = AutoEditPlanner.plan(request(photos, AutoEditOptions(style = AutoEditStyle.TRAVEL, seed = seed)))
            assertEquals(emptyList(), travel.leftOut, "seed $seed")
        }
        val photos = List(6) { photo() }
        val fast = AutoEditPlanner.plan(request(photos, AutoEditOptions(style = AutoEditStyle.FAST_MONTAGE), music = music(bpm = 150.0, bars = 60)))

        assertEquals(emptyList(), fast.leftOut)
        assertEquals(6, fast.clipCount)
        assertTrue(fast.durationUs <= AutoEditStyle.FAST_MONTAGE.autoCapUs)
    }

    @Test
    fun videoTooShortIsLeftOut() {
        val short = video(durationUs = 300_000)
        val other = video(durationUs = 20.s)

        val plan = AutoEditPlanner.plan(request(listOf(short, other)))

        assertEquals(listOf(LeftOut(short.asset.id, LeftOutReason.TOO_SHORT)), plan.leftOut)
        assertTrue(plan.document.assets.none { it.id == short.asset.id })
        assertTrue(plan.clipsOf(other).isNotEmpty())
    }

    @Test
    fun unreadableItemsAreLeftOut() {
        val broken = video().copy(analysis = null)
        val other = photo()

        val plan = AutoEditPlanner.plan(request(listOf(broken, other)))

        assertEquals(listOf(LeftOut(broken.asset.id, LeftOutReason.UNREADABLE)), plan.leftOut)
        assertEquals(listOf(other.asset.id), plan.document.assets.map { it.id })
    }

    @Test
    fun nothingUsableGivesAnEmptyPlan() {
        val plan = AutoEditPlanner.plan(request(listOf(video().copy(analysis = null), video(durationUs = 200_000))))

        assertEquals(0L, plan.durationUs)
        assertEquals(0, plan.clipCount)
        assertEquals(listOf(LeftOutReason.UNREADABLE, LeftOutReason.TOO_SHORT), plan.leftOut.map { it.reason })
    }

    @Test
    fun halfSecondVideoGetsOneShortRun() {
        val tiny = video(durationUs = 500_000)

        val alone = AutoEditPlanner.plan(request(listOf(tiny), AutoEditOptions(style = AutoEditStyle.FAST_MONTAGE)))
        val among = AutoEditPlanner.plan(
            request(
                listOf(video(durationUs = 30.s), tiny, video(durationUs = 30.s)),
                AutoEditOptions(style = AutoEditStyle.FAST_MONTAGE, durationS = 30),
            ),
        )

        for (plan in listOf(alone, among)) {
            val clips = plan.clipsOf(tiny)
            assertEquals(1, clips.size)
            val clip = clips.single()
            assertTrue(clip.durationUs in 400_000L..500_000L, "run ${clip.durationUs}")
            assertTrue(clip.sourceStartUs >= 0 && clip.sourceEndUs <= 500_000, "window ${clip.sourceStartUs}..${clip.sourceEndUs}")
        }
    }

    @Test
    fun runsFromOneVideoStayTogetherInTimeOrder() {
        val long = video(durationUs = 60.s)
        val still = photo()

        val plan = AutoEditPlanner.plan(request(listOf(long, still), AutoEditOptions(style = AutoEditStyle.TRAVEL, durationS = 30)))

        val clips = plan.mainClips()
        val own = clips.withIndex().filter { it.value.assetId == long.asset.id }
        assertTrue(own.size >= 5, "only ${own.size} runs")
        assertEquals(own.indices.toList(), own.map { it.index })
        assertEquals(still.asset.id, clips.last().assetId)
        own.map { it.value }.zipWithNext { a, b -> assertTrue(b.sourceStartUs >= a.sourceEndUs + 500_000, "${a.sourceEndUs} then ${b.sourceStartUs}") }
    }

    @Test
    fun windowsAvoidBoundariesAndStayInside() {
        val cut = video(
            durationUs = 20.s,
            boundariesUs = listOf(5.s, 12.s),
            samples = samplesOver(20.s) { at -> sample(at, sharpness = if (at in 6.s..11.s) 0.9f else 0.3f) },
        )

        val plan = AutoEditPlanner.plan(request(listOf(cut), AutoEditOptions(style = AutoEditStyle.TRAVEL)))

        val clips = plan.clipsOf(cut)
        assertTrue(clips.size >= 2)
        for (clip in clips) {
            for (boundary in listOf(5.s, 12.s)) {
                assertTrue(!(clip.sourceStartUs < boundary && clip.sourceEndUs > boundary), "${clip.sourceStartUs}..${clip.sourceEndUs} crosses $boundary")
            }
            assertTrue(clip.sourceEndUs <= 20.s)
        }
    }

    @Test
    fun windowsPreferSharpWellExposedFootage() {
        val mixed = video(
            durationUs = 20.s,
            samples = samplesOver(20.s) { at ->
                if (at < 10.s) sample(at, sharpness = 0.1f, luma = 0.15f) else sample(at, sharpness = 0.8f, luma = 0.5f)
            },
        )

        val mirrored = video(
            durationUs = 20.s,
            samples = samplesOver(20.s) { at ->
                if (at < 10.s) sample(at, sharpness = 0.8f, luma = 0.5f) else sample(at, sharpness = 0.1f, luma = 0.15f)
            },
        )

        val plan = AutoEditPlanner.plan(request(listOf(mixed), AutoEditOptions(style = AutoEditStyle.TRAVEL)))
        val mirroredPlan = AutoEditPlanner.plan(request(listOf(mirrored), AutoEditOptions(style = AutoEditStyle.TRAVEL)))

        val clips = plan.clipsOf(mixed)
        assertTrue(clips.isNotEmpty())
        assertTrue(clips.all { it.sourceStartUs >= 10.s && it.sourceEndUs <= 20.s }, clips.map { it.sourceStartUs..it.sourceEndUs }.toString())
        val mirroredClips = mirroredPlan.clipsOf(mirrored)
        assertTrue(mirroredClips.all { it.sourceEndUs <= 10.s }, mirroredClips.map { it.sourceStartUs..it.sourceEndUs }.toString())
    }

    @Test
    fun byDateOrdersByDateThenPicked() {
        val a = video(date = 3_000)
        val b = photo(date = null)
        val c = video(date = 1_000)
        val d = photo(date = 3_000)
        val items = listOf(a, b, c, d)

        val byDate = AutoEditPlanner.plan(request(items, AutoEditOptions(order = ItemOrder.BY_DATE)))
        val asPicked = AutoEditPlanner.plan(request(items))

        assertEquals(listOf(c, a, d, b).map { it.asset.id }, byDate.mainClips().map { it.assetId }.distinct())
        assertEquals(items.map { it.asset.id }, asPicked.mainClips().map { it.assetId }.distinct())
    }

    @Test
    fun photosLastOneToFiveSeconds() {
        // Cuts only, so each clip is exactly its run.
        val cuts = TransitionSet.CUTS_ONLY
        val fast = AutoEditPlanner.plan(request(List(6) { photo() }, AutoEditOptions(style = AutoEditStyle.FAST_MONTAGE, durationS = 15, transitions = cuts)))
        val slow = AutoEditPlanner.plan(
            request(
                List(4) { photo() },
                AutoEditOptions(style = AutoEditStyle.MEMORIES, durationS = 30, transitions = cuts),
                music = music(bpm = 72.0, bars = 40),
            ),
        )

        assertEquals(6, fast.clipCount)
        assertTrue(fast.mainClips().all { it.durationUs in 1_000_000L..5_000_000L }, fast.mainClips().map { it.durationUs }.toString())
        assertEquals(4, slow.clipCount)
        assertTrue(slow.mainClips().all { it.durationUs in 1_000_000L..5_000_000L }, slow.mainClips().map { it.durationUs }.toString())
        assertTrue(slow.mainClips().any { it.durationUs >= 4_900_000 })
    }

    @Test
    fun shortPhoneMusicShortensTheEdit() {
        val song = music(bpm = 120.0, bars = 10)

        val plan = AutoEditPlanner.plan(request(List(4) { video(durationUs = 30.s) }, AutoEditOptions(durationS = 30), music = song))

        assertTrue(plan.durationUs <= 20.s, "length ${plan.durationUs}")
        assertTrue(plan.durationUs >= 18.s)
        assertTrue(plan.durationUs % 2.s <= 1_000 || 2.s - plan.durationUs % 2.s <= 1_000, "${plan.durationUs} is off the bar")
    }

    @Test
    fun weakBeatCutsOnTheTempoAndSaysSo() {
        val song = music(bpm = 120.0, bars = 40, weak = true)

        val plan = AutoEditPlanner.plan(request(List(4) { video(durationUs = 30.s) }, AutoEditOptions(style = AutoEditStyle.TRAVEL, durationS = 30), music = song))

        assertTrue(plan.weakBeat)
        val cuts = plan.mainClips().map { it.startUs + (it.transitionIn?.durationUs ?: 0) / 2 }
        assertTrue(cuts.all { abs(it % 500_000) <= 1_000 || 500_000 - it % 500_000 <= 1_000 }, cuts.toString())
        assertTrue(abs(plan.durationUs - 30.s) <= 1_000)
        assertTrue(!AutoEditPlanner.plan(request(List(4) { video(durationUs = 30.s) }, music = music(120.0, 40))).weakBeat)
    }

    @Test
    fun freeRunsVaryAroundTheClipLength() {
        val options = AutoEditOptions(style = AutoEditStyle.TRAVEL, durationS = 30, transitions = TransitionSet.CUTS_ONLY)
        val plan = AutoEditPlanner.plan(request(List(3) { video(durationUs = 40.s) }, options))

        val runs = plan.mainClips().map { it.durationUs }
        assertTrue(runs.dropLast(1).all { it in 1_875_000L..3_125_000L }, runs.toString())
        assertTrue(runs.toSet().size > 3, "runs $runs do not vary")
        assertTrue(abs(plan.durationUs - 30.s) <= 1_000)
    }

    @Test
    fun cinematicSlowsHighFrameRateFootage() {
        val fast = video(fps = 60f)
        val normal = video(fps = 30f)

        val cinematic = AutoEditPlanner.plan(request(listOf(fast, normal)))
        val travel = AutoEditPlanner.plan(request(listOf(fast, normal), AutoEditOptions(style = AutoEditStyle.TRAVEL)))

        assertTrue(cinematic.clipsOf(fast).isNotEmpty() && cinematic.clipsOf(fast).all { it.speed == 0.5f })
        assertTrue(cinematic.clipsOf(normal).all { it.speed == 1f })
        assertTrue(travel.clipsOf(fast).all { it.speed == 1f })
        for (clip in cinematic.clipsOf(fast)) {
            assertTrue(abs(clip.durationUs - 2 * (clip.sourceEndUs - clip.sourceStartUs)) <= 2)
        }
    }

    @Test
    fun sameSeedSamePlanNextSeedDifferent() {
        val items = List(4) { video(durationUs = 20.s) } + photo()

        val first = AutoEditPlanner.plan(request(items, AutoEditOptions(style = AutoEditStyle.TRAVEL, seed = 3)))
        val again = AutoEditPlanner.plan(request(items, AutoEditOptions(style = AutoEditStyle.TRAVEL, seed = 3)))
        val next = AutoEditPlanner.plan(request(items, AutoEditOptions(style = AutoEditStyle.TRAVEL, seed = 4)))

        assertEquals(first, again)
        assertNotEquals(first.document.timeline, next.document.timeline)
    }

    @Test
    fun nameIsTheTitleOrTheFallback() {
        val items = listOf(video())

        assertEquals("Lisbon", AutoEditPlanner.plan(request(items, AutoEditOptions(title = "Lisbon"))).document.name)
        assertEquals(
            "Travel · 24 Dec",
            AutoEditPlanner.plan(request(items, AutoEditOptions(title = "   "), fallbackName = "Travel · 24 Dec")).document.name,
        )
    }

    @Test
    fun canvasFollowsSettingsAndAspect() {
        val landscape = listOf(video(width = 1920, height = 1080))
        val sideways = listOf(video(width = 1920, height = 1080, rotation = 90))

        val auto = AutoEditPlanner.plan(request(landscape, resolution = ResolutionPreset.P720, frameRate = 60)).document.canvas

        assertEquals(AspectRatio.Landscape16x9, auto.aspectRatio)
        assertEquals(ResolutionPreset.P720, auto.resolution)
        assertEquals(60, auto.frameRate)
        assertEquals(AspectRatio.Portrait9x16, AutoEditPlanner.plan(request(sideways)).document.canvas.aspectRatio)
        assertEquals(
            AspectRatio.Portrait9x16,
            AutoEditPlanner.plan(request(landscape, AutoEditOptions(style = AutoEditStyle.SOCIAL_MEDIA))).document.canvas.aspectRatio,
        )
        assertEquals(
            AspectRatio.Portrait4x5,
            AutoEditPlanner.plan(request(landscape, AutoEditOptions(style = AutoEditStyle.TRAVEL), defaultAspect = AspectChoice.R4_5)).document.canvas.aspectRatio,
        )
        assertEquals(
            AspectRatio.Square,
            AutoEditPlanner.plan(request(landscape, AutoEditOptions(aspect = AspectChoice.R1_1))).document.canvas.aspectRatio,
        )
    }
}
