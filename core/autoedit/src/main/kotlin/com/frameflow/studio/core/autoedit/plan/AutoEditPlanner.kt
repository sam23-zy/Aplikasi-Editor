package com.frameflow.studio.core.autoedit.plan

import com.frameflow.studio.core.autoedit.analysis.MediaAnalysis
import com.frameflow.studio.core.autoedit.beat.BeatGrid
import com.frameflow.studio.core.autoedit.music.synth.Rng
import com.frameflow.studio.core.model.AspectChoice
import com.frameflow.studio.core.model.Canvas
import com.frameflow.studio.core.model.CanvasRules
import com.frameflow.studio.core.model.Clip
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.ProjectDocument
import com.frameflow.studio.core.model.ProjectType
import com.frameflow.studio.core.model.ResolutionPreset
import com.frameflow.studio.core.model.TextClip
import com.frameflow.studio.core.model.Timeline
import com.frameflow.studio.core.model.Track
import com.frameflow.studio.core.model.TrackKind
import com.frameflow.studio.core.model.Transition
import com.frameflow.studio.core.model.withFadesFitted
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.roundToLong

/** A picked video or photo, with what analysis measured: null when the file could not be read. */
data class PlanItem(val asset: MediaAsset, val analysis: MediaAnalysis?)

/** The edit's music: its asset, its beats, and where in the file the edit starts. */
data class PlanMusic(val asset: MediaAsset, val grid: BeatGrid, val startUs: Long)

/** Everything a plan is made from. New ids come from [newId]; nothing else varies between calls. */
data class AutoEditRequest(
    val items: List<PlanItem>,
    val options: AutoEditOptions,
    val music: PlanMusic?,
    val resolution: ResolutionPreset,
    val frameRate: Int,
    val defaultAspect: AspectChoice,
    val fallbackName: String,
    val nowMillis: Long,
    val newId: () -> String,
)

enum class LeftOutReason { UNREADABLE, TOO_SHORT, NO_ROOM }

data class LeftOut(val assetId: String, val reason: LeftOutReason)

/** A planned edit: an ordinary project, what it holds, what was left out and whether the beat was weak. */
data class AutoEditPlan(
    val document: ProjectDocument,
    val durationUs: Long,
    val clipCount: Int,
    val leftOut: List<LeftOut>,
    val weakBeat: Boolean,
)

/**
 * Turns picked media into an edit (design §6.3). Pure and deterministic: the same request gives
 * the same plan, and every random choice comes from the options' seed.
 */
object AutoEditPlanner {
    private const val MAIN_TRACK_ID = "main"
    private const val MAX_LENGTH_US = 60_000_000L
    private const val NATURAL_RUNS_PER_VIDEO = 3
    private const val SLOW_MOTION_FPS = 50f
    private const val SLOW_MOTION_SPEED = 0.5f
    private const val BEATS_PER_BAR = 4
    private const val MICROS_PER_MINUTE = 60_000_000.0
    private const val MS = 1_000L
    private const val MUSIC_FADE_US = 1_500_000L
    private const val MUSIC_UNDER_CLIPS = 0.35f
    private const val TITLE_START_US = 300_000L
    private const val TITLE_MAX_US = 3_000_000L
    private const val FREE_GRID_SALT = 1
    private const val FOOTAGE_SALT = 2
    private const val TRANSITION_SALT = 3
    private const val MOTION_SALT = 4

    fun plan(request: AutoEditRequest): AutoEditPlan {
        val options = request.options
        val style = options.style
        val leftOut = ArrayList<LeftOut>()
        val usable = ArrayList<PlanItem>()
        for (item in ordered(request.items, options.order)) {
            when {
                item.analysis == null || !item.asset.isVisual -> leftOut += LeftOut(item.asset.id, LeftOutReason.UNREADABLE)
                item.asset.kind == MediaKind.VIDEO && footageUs(item) < MIN_RUN_US -> leftOut += LeftOut(item.asset.id, LeftOutReason.TOO_SHORT)
                else -> usable += item
            }
        }
        val music = request.music?.takeIf { it.grid.bpm > 0 && it.asset.durationUs - it.startUs >= MIN_RUN_US }
        val weakBeat = music?.grid?.isWeak == true
        if (usable.isEmpty()) return AutoEditPlan(document(request, emptyList(), emptyList()), 0, 0, picked(request, leftOut), weakBeat)

        val clipUs = (style.clipUs * options.intensity.clipScale.toDouble()).roundToLong()
        val scoring = Scoring(usable, style)
        val entries = usable.map { item ->
            val isPhoto = item.asset.kind == MediaKind.IMAGE
            val durationUs = if (isPhoto) 0L else footageUs(item)
            Entry(item, scoring.footage(item, durationUs), durationUs, speedOf(item, style))
        }
        val allocation = allocate(entries, clipUs, music, options)
        allocation.noRoom.forEach { leftOut += LeftOut(it.item.asset.id, LeftOutReason.NO_ROOM) }

        val assets = allocation.entries.map { it.item.asset }
        val canvas = Canvas(
            aspectRatio = CanvasRules.resolveAspect(options.effectiveAspect(request.defaultAspect), assets),
            resolution = request.resolution,
            frameRate = request.frameRate,
        )
        val clipSound = options.effectiveOriginalSound(hasMusic = music != null)
        val main = mainTrack(allocation, music, canvas, options, request.newId).copy(muted = !clipSound)
        val lengthUs = main.endUs
        val tracks = listOfNotNull(
            main,
            music?.let { musicTrack(it, lengthUs, clipSound, request.newId) },
            titleTrack(options, main, request.newId),
        )
        return AutoEditPlan(
            document = document(request, tracks, assets + listOfNotNull(music?.asset), canvas),
            durationUs = lengthUs,
            clipCount = main.clips.size,
            leftOut = picked(request, leftOut),
            weakBeat = weakBeat,
        )
    }

    /**
     * Lays the runs over the target length. On Auto, an edit whose items do not all fit grows,
     * as far as the style's cap and the music allow, rather than leaving an item out.
     */
    private fun allocate(entries: List<Entry>, clipUs: Long, music: PlanMusic?, options: AutoEditOptions): RunAllocator.Allocation {
        val style = options.style
        val auto = options.durationS == null
        val ceilingUs = min(if (auto) style.autoCapUs else options.durationS!!.coerceIn(1, 60) * 1_000_000L, MAX_LENGTH_US)
        val baseUs = if (auto) min(naturalUs(entries, clipUs), ceilingUs) else ceilingUs
        var lengthUs = targetUs(baseUs, music, ceilingUs, up = false)
        while (true) {
            val (grid, steps, nominalRunUs) = cutGrid(lengthUs, music, clipUs, options)
            val allocation = RunAllocator(RunLayout(grid, steps, lengthUs), nominalRunUs).allocate(entries)
            if (!auto || allocation.noRoom.isEmpty()) return allocation
            val shortUs = allocation.noRoom.sumOf { naturalOf(it, clipUs) }
            val grown = targetUs(min(lengthUs + shortUs, ceilingUs), music, ceilingUs, up = true)
            if (grown <= lengthUs) return allocation
            lengthUs = grown
        }
    }

    /** As picked, or by date taken with unknown dates last; equal dates keep the picked order. */
    private fun ordered(items: List<PlanItem>, order: ItemOrder): List<PlanItem> = when (order) {
        ItemOrder.AS_PICKED -> items
        ItemOrder.BY_DATE -> items.sortedWith(compareBy(nullsLast()) { it.asset.dateTakenMillis })
    }

    private fun footageUs(item: PlanItem): Long = item.asset.durationUs.takeIf { it > 0 } ?: item.analysis?.durationUs ?: 0L

    /** Cinematic plays footage of 50 fps or more at half speed. */
    private fun speedOf(item: PlanItem, style: AutoEditStyle): Float {
        val fps = item.asset.frameRate ?: item.analysis?.frameRate ?: 0f
        return if (style.slowMotion && item.asset.kind == MediaKind.VIDEO && fps >= SLOW_MOTION_FPS) SLOW_MOTION_SPEED else 1f
    }

    /** Auto's natural length: a video gives up to three clip lengths of its footage, a photo one (1–5 s). */
    private fun naturalUs(entries: List<Entry>, clipUs: Long): Long = entries.sumOf { naturalOf(it, clipUs) }

    private fun naturalOf(entry: Entry, clipUs: Long): Long = if (entry.isPhoto) {
        clipUs.coerceIn(PHOTO_MIN_US, PHOTO_MAX_US)
    } else {
        min((entry.durationUs / entry.speed.toDouble()).roundToLong(), NATURAL_RUNS_PER_VIDEO * clipUs)
    }

    /**
     * The edit's length T, at most [ceilingUs]. Without music, [baseUs] in whole milliseconds. With
     * music, at most the music left after its start, snapped to a downbeat (a whole tempo bar on a
     * weak grid) — down, or [up] when growing — and at least one bar.
     */
    private fun targetUs(baseUs: Long, music: PlanMusic?, ceilingUs: Long, up: Boolean): Long {
        if (music == null) return ((min(baseUs, ceilingUs) + MS / 2) / MS * MS).coerceAtLeast(MS)
        val grid = music.grid
        val leftUs = music.asset.durationUs - music.startUs
        val limitUs = min(min(baseUs, ceilingUs), leftUs)
        val barUs = BEATS_PER_BAR * MICROS_PER_MINUTE / grid.bpm
        val ends = if (grid.isWeak || grid.downbeatsUs.isEmpty()) {
            (1..floor(leftUs / barUs).toLong()).map { (it * barUs).roundToLong() }
        } else {
            // The bar after the last downbeat counts when the music lasts to it.
            val after = grid.downbeatsUs.last() + barUs.roundToLong()
            val downbeats = if (after <= music.asset.durationUs) grid.downbeatsUs + after else grid.downbeatsUs
            downbeats.map { it - music.startUs }.filter { it >= barUs - MS && it <= leftUs }
        }
        val fitting = ends.filter { it <= min(ceilingUs, leftUs) }
        val chosen = if (up) fitting.firstOrNull { it >= limitUs } ?: fitting.lastOrNull() else fitting.lastOrNull { it <= limitUs }
        return chosen ?: ends.firstOrNull() ?: limitUs
    }

    /** The cut grid, the steps a run spans on it, and a run's usual length. */
    private fun cutGrid(lengthUs: Long, music: PlanMusic?, clipUs: Long, options: AutoEditOptions): Triple<CutGrid, Int, Long> {
        if (music == null) return Triple(CutGrid.free(clipUs, lengthUs, seedOf(options.seed, FREE_GRID_SALT)), 1, clipUs)
        val grid = music.grid
        val beatUs = grid.beatUs
        val steps = beatsPerCut(options.style, options.intensity, beatUs)
        val cuts = if (grid.isWeak || grid.downbeatsUs.isEmpty()) CutGrid.tempo(grid.bpm, lengthUs) else CutGrid.beats(grid, music.startUs, lengthUs)
        return Triple(cuts, steps, steps * beatUs)
    }

    /**
     * The main track: each run's clip with its transition, footage, framing, motion, colour and
     * effects, laid one after another.
     */
    private fun mainTrack(
        allocation: RunAllocator.Allocation,
        music: PlanMusic?,
        canvas: Canvas,
        options: AutoEditOptions,
        newId: () -> String,
    ): Track {
        val style = options.style
        val entries = allocation.entries
        val runs = allocation.laid.runs
        val accents = accentsOf(runs, music)
        val transitions = PlanTransitions.decide(runs, entries, options, accents, Rng(seedOf(options.seed, TRANSITION_SALT)))
        val starts = footage(entries, runs, transitions, options.seed)
        val motion = Rng(seedOf(options.seed, MOTION_SALT))
        val taken = IntArray(entries.size)
        var photos = 0
        val clips = runs.mapIndexed { k, run ->
            val entry = entries[run.entry]
            val asset = entry.item.asset
            val lengthUs = PlanTransitions.clipUs(runs, transitions, k)
            val fill = PlanStyling.fillScale(asset, canvas.aspectRatio.value)
            val samples = entry.item.analysis?.samples.orEmpty()
            val base = if (entry.isPhoto) {
                val keyframes = if (style.stillPhotos) emptyList() else PlanStyling.photoMotion(lengthUs, fill, options.intensity.photoZoom, photos % 2 == 0, motion)
                photos++
                Clip(
                    id = newId(), assetId = asset.id, startUs = run.startUs, sourceStartUs = 0, sourceEndUs = lengthUs,
                    keyframes = keyframes,
                    grade = PlanStyling.grade(style, samples),
                )
            } else {
                val start = starts.getValue(run.entry)[taken[run.entry]++]
                val end = start + sourceUs(lengthUs, entry.speed)
                Clip(
                    id = newId(), assetId = asset.id, startUs = run.startUs, sourceStartUs = start, sourceEndUs = end, speed = entry.speed,
                    grade = PlanStyling.grade(style, PlanStyling.samplesIn(samples, start, end)),
                )
            }
            base.copy(
                transitionIn = transitions[k],
                placement = base.keyframes.firstOrNull()?.placement ?: base.placement.copy(scale = fill),
                effects = PlanStyling.effects(style, options.intensity, accents[k]),
            )
        }
        return Track(id = MAIN_TRACK_ID, kind = TrackKind.MAIN, clips = clips).packed()
    }

    /** Where each video's runs play: windows of their clips' footage, chosen per video. */
    private fun footage(entries: List<Entry>, runs: List<Run>, transitions: Array<Transition?>, seed: Int): Map<Int, List<Long>> {
        val rng = if (seed == 0) null else Rng(seedOf(seed, FOOTAGE_SALT))
        val starts = HashMap<Int, List<Long>>()
        entries.forEachIndexed { index, entry ->
            if (entry.isPhoto) return@forEachIndexed
            val windows = runs.indices.filter { runs[it].entry == index }.map { sourceUs(PlanTransitions.clipUs(runs, transitions, it), entry.speed) }
            if (windows.isNotEmpty()) starts[index] = FootageChooser.choose(entry.footage, windows, rng)
        }
        return starts
    }

    /**
     * The music under the whole edit, from where it starts, fading out over a bar or 1.5 s; full
     * when the clips' own sound is off, else lowered beneath them. It never reads past the file.
     */
    private fun musicTrack(music: PlanMusic, lengthUs: Long, clipSound: Boolean, newId: () -> String): Track {
        val barUs = (BEATS_PER_BAR * MICROS_PER_MINUTE / music.grid.bpm).roundToLong()
        val clip = Clip(
            id = newId(),
            assetId = music.asset.id,
            startUs = 0,
            sourceStartUs = music.startUs,
            sourceEndUs = min(music.startUs + lengthUs, music.asset.durationUs),
            volume = if (clipSound) MUSIC_UNDER_CLIPS else 1f,
            fadeOutUs = min(barUs, MUSIC_FADE_US),
        ).withFadesFitted()
        return Track(id = newId(), kind = TrackKind.AUDIO, clips = listOf(clip))
    }

    /** The title, from 0.3 s until the end of the second run (the first when there is one), at most 3 s. */
    private fun titleTrack(options: AutoEditOptions, main: Track, newId: () -> String): Track? {
        val text = options.title.trim().take(AutoEditOptions.MAX_TITLE)
        if (text.isEmpty()) return null
        // The third clip's cut ends the second run; with fewer clips, the edit's end does.
        val third = main.clips.getOrNull(2)
        val runEndUs = third?.let { it.startUs + (it.transitionIn?.durationUs ?: 0) / 2 } ?: main.endUs
        val lengthUs = min(TITLE_MAX_US, runEndUs - TITLE_START_US)
        if (lengthUs <= 0) return null
        val look = options.style.title
        val title = TextClip(
            id = newId(),
            startUs = TITLE_START_US,
            durationUs = lengthUs,
            text = text,
            style = look.style,
            placement = look.placement,
            animation = look.animation,
        )
        return Track(id = newId(), kind = TrackKind.TEXT, texts = listOf(title))
    }

    private fun document(request: AutoEditRequest, tracks: List<Track>, assets: List<MediaAsset>, canvas: Canvas? = null): ProjectDocument {
        val options = request.options
        return ProjectDocument(
            id = request.newId(),
            name = options.title.trim().take(AutoEditOptions.MAX_TITLE).ifBlank { request.fallbackName },
            type = ProjectType.VIDEO,
            canvas = canvas ?: Canvas(
                aspectRatio = CanvasRules.resolveAspect(options.effectiveAspect(request.defaultAspect), emptyList()),
                resolution = request.resolution,
                frameRate = request.frameRate,
            ),
            assets = assets,
            timeline = Timeline(tracks),
            createdAtMillis = request.nowMillis,
            updatedAtMillis = request.nowMillis,
        )
    }

    /** [leftOut] in the order the items were picked. */
    private fun picked(request: AutoEditRequest, leftOut: List<LeftOut>): List<LeftOut> {
        val position = request.items.withIndex().associate { it.value.asset.id to it.index }
        return leftOut.sortedBy { position[it.assetId] ?: Int.MAX_VALUE }
    }

    /** A generator's seed for one kind of choice, from the options' seed. */
    internal fun seedOf(seed: Int, salt: Int): Long = (seed.toLong() shl 8) + salt
}
