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
import com.frameflow.studio.core.model.Timeline
import com.frameflow.studio.core.model.Track
import com.frameflow.studio.core.model.TrackKind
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
    private const val FREE_GRID_SALT = 1
    private const val FOOTAGE_SALT = 2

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
        val baseUs = options.durationS?.let { it.coerceIn(1, 60) * 1_000_000L } ?: min(naturalUs(entries, clipUs), style.autoCapUs)
        val lengthUs = targetUs(min(baseUs, MAX_LENGTH_US), music)
        val (grid, steps, nominalRunUs) = cutGrid(lengthUs, music, clipUs, options)
        val allocation = RunAllocator(RunLayout(grid, steps, lengthUs), nominalRunUs).allocate(entries)
        allocation.noRoom.forEach { leftOut += LeftOut(it.item.asset.id, LeftOutReason.NO_ROOM) }

        val clips = clips(allocation, options.seed, request.newId)
        return AutoEditPlan(
            document = document(request, clips, allocation.entries.map { it.item.asset }),
            durationUs = clips.lastOrNull()?.endUs ?: 0L,
            clipCount = clips.size,
            leftOut = picked(request, leftOut),
            weakBeat = weakBeat,
        )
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
    private fun naturalUs(entries: List<Entry>, clipUs: Long): Long = entries.sumOf { entry ->
        if (entry.isPhoto) {
            clipUs.coerceIn(PHOTO_MIN_US, PHOTO_MAX_US)
        } else {
            min((entry.durationUs / entry.speed.toDouble()).roundToLong(), NATURAL_RUNS_PER_VIDEO * clipUs)
        }
    }

    /**
     * The edit's length T. Without music, [baseUs] in whole milliseconds. With music, at most the
     * music left after its start, snapped down to a downbeat (a whole tempo bar on a weak grid),
     * and at least one bar.
     */
    private fun targetUs(baseUs: Long, music: PlanMusic?): Long {
        if (music == null) return ((baseUs + MS / 2) / MS * MS).coerceAtLeast(MS)
        val grid = music.grid
        val leftUs = music.asset.durationUs - music.startUs
        val limitUs = min(baseUs, leftUs)
        val barUs = BEATS_PER_BAR * MICROS_PER_MINUTE / grid.bpm
        if (grid.isWeak || grid.downbeatsUs.isEmpty()) {
            val bars = floor(limitUs / barUs).toLong().coerceAtLeast(1)
            return min((bars * barUs).roundToLong(), leftUs)
        }
        // The bar after the last downbeat counts when the music lasts to it.
        val after = grid.downbeatsUs.last() + barUs.roundToLong()
        val downbeats = if (after <= music.asset.durationUs) grid.downbeatsUs + after else grid.downbeatsUs
        val ends = downbeats.map { it - music.startUs }.filter { it >= barUs - MS && it <= leftUs }
        return ends.lastOrNull { it <= limitUs } ?: ends.firstOrNull() ?: limitUs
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

    /** Each run's clip, its footage chosen per video, laid one after another on the main track. */
    private fun clips(allocation: RunAllocator.Allocation, seed: Int, newId: () -> String): List<Clip> {
        val entries = allocation.entries
        val runs = allocation.laid.runs
        val rng = if (seed == 0) null else Rng(seedOf(seed, FOOTAGE_SALT))
        val starts = HashMap<Int, List<Long>>()
        entries.forEachIndexed { index, entry ->
            if (entry.isPhoto) return@forEachIndexed
            val windows = runs.filter { it.entry == index }.map { sourceUs(it.lengthUs, entry.speed) }
            if (windows.isNotEmpty()) starts[index] = FootageChooser.choose(entry.footage, windows, rng)
        }
        val taken = IntArray(entries.size)
        val laid = runs.map { run ->
            val entry = entries[run.entry]
            val asset = entry.item.asset
            if (entry.isPhoto) {
                Clip(id = newId(), assetId = asset.id, startUs = run.startUs, sourceStartUs = 0, sourceEndUs = run.lengthUs)
            } else {
                val start = starts.getValue(run.entry)[taken[run.entry]++]
                Clip(
                    id = newId(),
                    assetId = asset.id,
                    startUs = run.startUs,
                    sourceStartUs = start,
                    sourceEndUs = start + sourceUs(run.lengthUs, entry.speed),
                    speed = entry.speed,
                )
            }
        }
        return Track(id = MAIN_TRACK_ID, kind = TrackKind.MAIN, clips = laid).packed().clips
    }

    private fun document(request: AutoEditRequest, clips: List<Clip>, assets: List<MediaAsset>): ProjectDocument {
        val options = request.options
        val used = assets.filter { asset -> clips.any { it.assetId == asset.id } }
        val aspect = CanvasRules.resolveAspect(options.effectiveAspect(request.defaultAspect), used)
        val tracks = if (clips.isEmpty()) emptyList() else listOf(Track(id = MAIN_TRACK_ID, kind = TrackKind.MAIN, clips = clips))
        return ProjectDocument(
            id = request.newId(),
            name = options.title.trim().take(AutoEditOptions.MAX_TITLE).ifBlank { request.fallbackName },
            type = ProjectType.VIDEO,
            canvas = Canvas(aspectRatio = aspect, resolution = request.resolution, frameRate = request.frameRate),
            assets = used,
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
