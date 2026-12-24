package com.frameflow.studio.core.autoedit.template

import com.frameflow.studio.core.autoedit.analysis.AnalysisSample
import com.frameflow.studio.core.autoedit.music.synth.Rng
import com.frameflow.studio.core.autoedit.plan.Footage
import com.frameflow.studio.core.autoedit.plan.LeftOut
import com.frameflow.studio.core.autoedit.plan.MIN_RUN_US
import com.frameflow.studio.core.autoedit.plan.MusicBed
import com.frameflow.studio.core.autoedit.plan.PlanItem
import com.frameflow.studio.core.autoedit.plan.PlanMusic
import com.frameflow.studio.core.autoedit.plan.PlanStyling
import com.frameflow.studio.core.autoedit.plan.Scoring
import com.frameflow.studio.core.autoedit.plan.sourceUs
import com.frameflow.studio.core.model.Adjustment
import com.frameflow.studio.core.model.Canvas
import com.frameflow.studio.core.model.Clip
import com.frameflow.studio.core.model.ColorGrade
import com.frameflow.studio.core.model.Keyframe
import com.frameflow.studio.core.model.LayerPlacement
import com.frameflow.studio.core.model.MIN_CLIP_US
import com.frameflow.studio.core.model.MIN_SPEED
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.ProjectDocument
import com.frameflow.studio.core.model.ProjectType
import com.frameflow.studio.core.model.ResolutionPreset
import com.frameflow.studio.core.model.SlotMotion
import com.frameflow.studio.core.model.Template
import com.frameflow.studio.core.model.TemplateSlot
import com.frameflow.studio.core.model.TextClip
import com.frameflow.studio.core.model.Timeline
import com.frameflow.studio.core.model.Track
import com.frameflow.studio.core.model.TrackKind
import com.frameflow.studio.core.model.Transition
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/** The app's own pictures and sounds a template uses, made ready on the phone: null for one that cannot be. */
interface TemplateMedia {
    /** A sticker, shape, frame or card, by its `ff-` URI. */
    fun art(uri: String): MediaAsset?

    /** A built-in sound, by its id. */
    fun sound(id: String): MediaAsset?
}

/**
 * Everything a filled template is made from. [pinned] holds the media the person chose for a
 * slot, by slot; [texts] one entry per template text, null keeping the placeholders. New ids come
 * from [newId]; nothing else varies between calls.
 */
data class TemplateRequest(
    val template: Template,
    val items: List<PlanItem>,
    val pinned: Map<Int, PlanItem> = emptyMap(),
    val music: PlanMusic?,
    val scale: Float = 1f,
    val texts: List<String>? = null,
    val media: TemplateMedia,
    val resolution: ResolutionPreset,
    val frameRate: Int,
    val nowMillis: Long,
    val newId: () -> String,
)

/** What fills slot [slot] of the edit: the person's [item] from [sourceStartUs], or, when null, the template's card. */
data class SlotFill(val slot: Int, val item: PlanItem?, val sourceStartUs: Long)

/**
 * A filled template: an ordinary project, what fills each of its slots, what was left out and
 * whether the beat was weak. [fills] has an entry for each slot in the edit, in order; a slot that
 * none of the person's media could fill is left out of the edit and has none. With nothing that
 * fills any slot, the project is empty.
 */
data class TemplatePlan(
    val document: ProjectDocument,
    val durationUs: Long,
    val fills: List<SlotFill>,
    val leftOut: List<LeftOut>,
    val weakBeat: Boolean,
) {
    val clipCount: Int get() = document.timeline.mainTrack?.clips?.size ?: 0
}

/**
 * Fills a template with the person's media (design §9): each slot like an Auto Edit run, with the
 * same analysis and window choice, re-timed to the music's beats. Pure and deterministic.
 */
object TemplateBuilder {
    /** The duration choices, as multiples of the template's beats. */
    val SCALES = listOf(0.5f, 0.75f, 1f, 1.5f, 2f)

    private const val MAIN_TRACK_ID = "main"
    private const val MIN_SLOT_BEATS = 0.5f
    private const val ZOOM = 1.12f
    private const val PAN_FROM = 0.54f
    private const val PAN_TO = 0.46f
    private const val OVERLAY_LANES = 3
    private const val SOUND_LANES = 5
    private const val MS = 1_000L

    /** A slot's length at [scale]: [beats] × [scale] to the nearest half beat, halves up, and never under half a beat. */
    fun scaledBeats(beats: Float, scale: Float): Float {
        val halves = floor(beats.toDouble() * scale * 2 + 0.5 + 1e-6)
        return max(MIN_SLOT_BEATS, (halves / 2).toFloat())
    }

    /** How long [template] lasts at [scale] under [music], or its own tempo without. */
    fun lengthUs(template: Template, music: PlanMusic?, scale: Float): Long =
        BeatClock(usable(music), template.tempoBpm).timeUs(template.slots.sumOf { scaledBeats(it.beats, scale).toDouble() })

    fun build(request: TemplateRequest): TemplatePlan {
        val template = request.template
        val music = usable(request.music)
        val weakBeat = music?.grid?.isWeak == true
        val clock = BeatClock(music, template.tempoBpm)
        val media = Shelf(request.media)
        val beats = template.slots.map { scaledBeats(it.beats, request.scale).toDouble() }
        // A card the phone cannot make leaves its slot to the person's media.
        val cards = template.slots.map { slot -> slot.art?.let(media::art) }
        val slots = template.slots.mapIndexed { i, slot -> if (slot.art != null && cards[i] == null) slot.copy(art = null) else slot }

        val filling = fill(slots, beats, clock, request)
        val kept = filling.kept
        val layout = filling.layout
        val chosen = filling.assignment.items
        val leftOut = picked(request, filling.leftOut)
        if (kept.indices.none { chosen[it] != null }) {
            return TemplatePlan(document(request, emptyList(), emptyList()), 0, emptyList(), leftOut, weakBeat)
        }

        val readable = (request.items + request.pinned.values).filter { it.isReadable }
        val scoring = Scoring(readable, motionTarget = 0.5f, soundWeight = 0f)
        val footage = HashMap<String, Footage>()
        val taken = HashMap<String, MutableList<LongRange>>()
        val fills = ArrayList<SlotFill>()
        val aspect = template.aspect.value
        val clips = kept.mapIndexed { j, index ->
            val slot = slots[index]
            val item = chosen[j]
            val asset = item?.asset ?: cards[index]!!
            val lengthUs = layout.clipUs[j]
            val samples = item?.analysis?.samples.orEmpty()
            val base = slot.placement ?: LayerPlacement(scale = PlanStyling.fillScale(asset, aspect))
            val clip = if (item != null && asset.kind == MediaKind.VIDEO) {
                val (startUs, endUs, speed) = window(item, lengthUs, slot.speed, footage.getOrPut(asset.id) { scoring.footage(item, footageUs(item)) }, taken.getOrPut(asset.id) { ArrayList() })
                fills += SlotFill(index, item, startUs)
                Clip(
                    id = request.newId(), assetId = asset.id, startUs = 0, sourceStartUs = startUs, sourceEndUs = endUs, speed = speed,
                    placement = base,
                    grade = graded(slot.grade, PlanStyling.samplesIn(samples, startUs, endUs)),
                )
            } else {
                fills += SlotFill(index, item, 0)
                val keyframes = motion(slot.motion, index, lengthUs, base.scale)
                Clip(
                    id = request.newId(), assetId = asset.id, startUs = 0, sourceStartUs = 0, sourceEndUs = lengthUs,
                    placement = keyframes.firstOrNull()?.placement ?: base,
                    keyframes = keyframes,
                    grade = graded(slot.grade, samples),
                )
            }
            clip.copy(transitionIn = layout.transitions[j], effects = slot.effects)
        }
        val main = Track(id = MAIN_TRACK_ID, kind = TrackKind.MAIN, clips = clips, muted = music != null).packed()
        val lengthUs = main.endUs

        val map = BeatMap(template.slots, beats, kept.toSet(), request.scale)
        val timing = Timing(clock, map, lengthUs)
        val overlays = overlayTracks(template, timing, media, request.newId)
        val texts = textTracks(template, request.texts, timing, request.newId)
        val bed = music?.let { MusicBed.track(it, lengthUs, volume = 1f, newId = request.newId) }
        val sounds = soundTracks(template, timing, media, request.newId)
        val tracks = listOf(main) + overlays + texts + listOfNotNull(bed) + sounds

        val assets = LinkedHashMap<String, MediaAsset>()
        val known = (kept.mapNotNull { cards[it] } + (request.items + request.pinned.values).map { it.asset } + media.given + listOfNotNull(music?.asset))
            .associateBy { it.id }
        tracks.flatMap { it.clips }.forEach { clip -> known[clip.assetId]?.let { assets.putIfAbsent(it.id, it) } }
        return TemplatePlan(
            document = document(request, tracks, assets.values.toList()),
            durationUs = lengthUs,
            fills = fills,
            leftOut = leftOut,
            weakBeat = weakBeat,
        )
    }

    /** The slots in the edit, where they fall, and what fills them. */
    private class Filling(val kept: List<Int>, val layout: Layout, val assignment: SlotFilling.Assignment, val leftOut: List<LeftOut>)

    /**
     * Assigns the media, leaving out each slot none of it can fill; the slots after it move up.
     * Leaving one out changes its neighbours' transitions, so the assignment is made again until
     * every slot left takes something.
     */
    private fun fill(slots: List<TemplateSlot>, beats: List<Double>, clock: BeatClock, request: TemplateRequest): Filling {
        var kept = slots.indices.toList()
        val refusedPins = LinkedHashMap<Int, LeftOut>()
        while (true) {
            val layout = Layout.of(kept, beats, slots, clock)
            val pins = request.pinned.mapNotNull { (slot, item) -> kept.indexOf(slot).takeIf { it >= 0 }?.let { it to item } }.toMap()
            val assignment = SlotFilling.assign(kept.map { slots[it] }, request.items, pins, fits = { item, j -> fits(item, layout.clipUs[j]) })
            val empty = kept.indices.filter { slots[kept[it]].art == null && assignment.items[it] == null }
            // A pin its slot could not keep is left out, even when the slot is then left out too.
            request.pinned.forEach { (slot, item) ->
                val j = kept.indexOf(slot)
                if (j >= 0 && slots[slot].art == null && assignment.items[j] !== item) {
                    assignment.leftOut.firstOrNull { it.assetId == item.asset.id }?.let { refusedPins[slot] = it }
                }
            }
            if (empty.isEmpty() || kept.size == empty.size) {
                // Pins of slots still in the edit are in this assignment's own list.
                val leftOut = (refusedPins.filterKeys { it !in kept }.values + assignment.leftOut).distinct()
                return Filling(kept, layout, assignment, leftOut)
            }
            kept = kept.filterIndexed { j, _ -> j !in empty }
        }
    }

    /** Where each slot of the edit falls: its cut, its incoming transition and the clip that covers it. */
    private class Layout(val transitions: List<Transition?>, val clipUs: LongArray) {
        companion object {
            /**
             * A transition lasts its beats, centred on its cut, within half of the shorter slot beside
             * it and within the longest there is; one shorter than the shortest there is goes.
             */
            fun of(kept: List<Int>, beats: List<Double>, slots: List<TemplateSlot>, clock: BeatClock): Layout {
                val starts = DoubleArray(kept.size + 1)
                kept.forEachIndexed { j, index -> starts[j + 1] = starts[j] + beats[index] }
                val cuts = LongArray(kept.size + 1) { clock.timeUs(starts[it]) }
                val runs = LongArray(kept.size) { cuts[it + 1] - cuts[it] }
                val transitions = kept.mapIndexed { j, index ->
                    val wanted = slots[index].transition
                    if (j == 0 || wanted == null) {
                        null
                    } else {
                        val half = wanted.beats / 2.0
                        val spanUs = clock.timeUs(starts[j] + half) - clock.timeUs(max(0.0, starts[j] - half))
                        val lengthUs = min(min(spanUs, min(runs[j - 1], runs[j]) / 2), Transition.MAX_US) / MS * MS
                        if (lengthUs < Transition.MIN_US) null else Transition(wanted.kind, lengthUs)
                    }
                }
                val clipUs = LongArray(kept.size) { j -> runs[j] + halfOf(transitions, j) + halfOf(transitions, j + 1) }
                return Layout(transitions, clipUs)
            }

            private fun halfOf(transitions: List<Transition?>, j: Int): Long = (transitions.getOrNull(j)?.durationUs ?: 0L) / 2
        }
    }

    /** A photo fills any slot; a video one it covers at the slowest speed there is. */
    private fun fits(item: PlanItem, clipUs: Long): Boolean =
        item.asset.kind == MediaKind.IMAGE || footageUs(item) >= ceil(clipUs * MIN_SPEED.toDouble()).toLong()

    private fun footageUs(item: PlanItem): Long = item.asset.durationUs.takeIf { it > 0 } ?: item.analysis?.durationUs ?: 0L

    private data class Window(val startUs: Long, val endUs: Long, val speed: Float)

    /**
     * The footage a video plays over [lengthUs] at [speed]: its next best window, or, when the video
     * is shorter than that, all of it at the lower speed that fills the slot.
     */
    private fun window(item: PlanItem, lengthUs: Long, speed: Float, footage: Footage, taken: MutableList<LongRange>): Window {
        val totalUs = footageUs(item)
        val neededUs = sourceUs(lengthUs, speed)
        if (totalUs < neededUs) {
            // The largest speed at which all of it lasts the slot, so the clip is never short of it.
            var slowed = (totalUs.toDouble() / lengthUs).toFloat()
            while (totalUs / slowed.toDouble() < lengthUs) slowed = Math.nextDown(slowed)
            taken += 0L until totalUs
            return Window(0, totalUs, slowed.coerceIn(MIN_SPEED, speed))
        }
        val startUs = WindowPicker.next(footage, neededUs, taken)
        taken += startUs until startUs + neededUs
        return Window(startUs, startUs + neededUs, speed)
    }

    /** The slot's colour, with the correction measured from the footage it shows added, within each adjustment's limits. */
    private fun graded(grade: ColorGrade, samples: List<AnalysisSample>): ColorGrade {
        val correction = PlanStyling.correction(samples)
        val adjustments = grade.adjustments
            .with(Adjustment.EXPOSURE, grade.adjustments.exposure + correction.exposure)
            .with(Adjustment.CONTRAST, grade.adjustments.contrast + correction.contrast)
            .with(Adjustment.SATURATION, grade.adjustments.saturation + correction.saturation)
        return grade.copy(adjustments = adjustments)
    }

    /**
     * A still's movement over [lengthUs]: a slow push in or out by ×1.12 from [fill], or a pan
     * across at [fill] × 1.12, its centre moving from 0.54 to 0.46 (left) or back (right).
     */
    private fun motion(motion: SlotMotion, slot: Int, lengthUs: Long, fill: Float): List<Keyframe> = when (motion) {
        SlotMotion.NONE -> emptyList()
        SlotMotion.ZOOM_IN, SlotMotion.ZOOM_OUT -> PlanStyling.photoMotion(lengthUs, fill, ZOOM, motion == SlotMotion.ZOOM_IN, Rng(slot + 1L))
        SlotMotion.PAN_LEFT, SlotMotion.PAN_RIGHT -> {
            val (from, to) = if (motion == SlotMotion.PAN_LEFT) PAN_FROM to PAN_TO else PAN_TO to PAN_FROM
            listOf(
                Keyframe(0, LayerPlacement(centerX = from, scale = fill * ZOOM)),
                Keyframe(lengthUs, LayerPlacement(centerX = to, scale = fill * ZOOM)),
            )
        }
    }

    /**
     * Where a template's beats fall in the edit's beats. Inside slot k a beat keeps its share of
     * that slot, so texts, stickers and sounds stay with their slots when lengths round to half
     * beats; a slot left out shrinks to its cut. Beats past the template's end go on at [scale].
     */
    private class BeatMap(slots: List<TemplateSlot>, scaled: List<Double>, kept: Set<Int>, private val scale: Float) {
        private val from = DoubleArray(slots.size + 1)
        private val to = DoubleArray(slots.size + 1)

        init {
            slots.forEachIndexed { k, slot ->
                from[k + 1] = from[k] + slot.beats
                to[k + 1] = to[k] + if (k in kept) scaled[k] else 0.0
            }
        }

        fun map(beat: Double): Double {
            if (beat <= 0) return 0.0
            val last = from.size - 1
            if (beat >= from[last]) return to[last] + (beat - from[last]) * scale
            var k = 0
            while (from[k + 1] <= beat) k++
            val share = (beat - from[k]) / (from[k + 1] - from[k])
            return to[k] + share * (to[k + 1] - to[k])
        }
    }

    /** Times on the edit for a template's beats, cut at the edit's end. */
    private class Timing(private val clock: BeatClock, private val map: BeatMap, val lengthUs: Long) {
        fun atUs(beat: Float): Long = min(clock.timeUs(map.map(beat.toDouble())), lengthUs)

        fun spanUs(startBeat: Float, beats: Float): Pair<Long, Long> = atUs(startBeat) to atUs(startBeat + beats)
    }

    /** Each text on its lane, one track per lane used, with the person's words in place of a placeholder. */
    private fun textTracks(template: Template, words: List<String>?, timing: Timing, newId: () -> String): List<Track> {
        val lanes = sortedMapOf<Int, MutableList<TextClip>>()
        template.texts.forEachIndexed { i, text ->
            val wording = capped((words?.getOrNull(i) ?: text.text).trim())
            if (wording.isEmpty()) return@forEachIndexed
            val (startUs, endUs) = timing.spanUs(text.startBeat, text.beats)
            if (endUs - startUs < MIN_CLIP_US) return@forEachIndexed
            val clip = TextClip(
                id = newId(),
                startUs = startUs,
                durationUs = endUs - startUs,
                text = wording,
                style = text.style,
                placement = text.placement,
                animation = text.animation,
            )
            lanes.getOrPut(text.lane) { ArrayList() } += clip
        }
        return lanes.values.mapNotNull { clips ->
            // In order and apart, as every lane is; a text squeezed out by the one before goes.
            val laid = ArrayList<TextClip>()
            for (clip in clips.sortedBy { it.startUs }) {
                val startUs = max(clip.startUs, laid.lastOrNull()?.endUs ?: 0L)
                if (clip.endUs - startUs >= MIN_CLIP_US) laid += clip.copy(startUs = startUs, durationUs = clip.endUs - startUs)
            }
            laid.takeIf { it.isNotEmpty() }?.let { Track(id = newId(), kind = TrackKind.TEXT, texts = it) }
        }
    }

    /** At most [TextClip.MAX_TEXT] characters, counted as code points. */
    private fun capped(text: String): String =
        if (text.codePointCount(0, text.length) <= TextClip.MAX_TEXT) text else text.substring(0, text.offsetByCodePoints(0, TextClip.MAX_TEXT))

    /** Each sticker, shape and frame the phone can give, first-fit on up to three overlay lanes. */
    private fun overlayTracks(template: Template, timing: Timing, media: Shelf, newId: () -> String): List<Track> {
        val lanes = List(OVERLAY_LANES) { ArrayList<Clip>() }
        template.overlays.sortedBy { it.startBeat }.forEach { overlay ->
            val asset = media.art(overlay.uri) ?: return@forEach
            val (startUs, endUs) = timing.spanUs(overlay.startBeat, overlay.beats)
            if (endUs - startUs < MIN_CLIP_US) return@forEach
            val lane = lanes.firstOrNull { lane -> lane.none { it.startUs < endUs && startUs < it.endUs } } ?: return@forEach
            lane += Clip(
                id = newId(), assetId = asset.id, startUs = startUs, sourceStartUs = 0, sourceEndUs = endUs - startUs,
                placement = overlay.placement,
                effects = overlay.effects,
            )
        }
        return lanes.filter { it.isNotEmpty() }.map { Track(id = newId(), kind = TrackKind.OVERLAY, clips = it.sortedBy { clip -> clip.startUs }) }
    }

    /** Each sound the phone can give at its beat, trimmed at the end, first-fit on up to five audio lanes. */
    private fun soundTracks(template: Template, timing: Timing, media: Shelf, newId: () -> String): List<Track> {
        val lanes = List(SOUND_LANES) { ArrayList<Clip>() }
        template.sounds.sortedBy { it.beat }.forEach { sound ->
            val asset = media.sound(sound.soundId) ?: return@forEach
            val startUs = timing.atUs(sound.beat)
            val lengthUs = min(asset.durationUs, timing.lengthUs - startUs)
            if (lengthUs < MIN_CLIP_US) return@forEach
            val endUs = startUs + lengthUs
            val lane = lanes.firstOrNull { lane -> lane.none { it.startUs < endUs && startUs < it.endUs } } ?: return@forEach
            lane += Clip(id = newId(), assetId = asset.id, startUs = startUs, sourceStartUs = 0, sourceEndUs = lengthUs, volume = sound.volume)
        }
        return lanes.filter { it.isNotEmpty() }.map { Track(id = newId(), kind = TrackKind.AUDIO, clips = it.sortedBy { clip -> clip.startUs }) }
    }

    /** The phone's pictures and sounds, asked for once each. */
    private class Shelf(private val media: TemplateMedia) {
        private val pictures = HashMap<String, MediaAsset?>()
        private val sounds = HashMap<String, MediaAsset?>()

        val given: List<MediaAsset> get() = (pictures.values + sounds.values).filterNotNull()

        fun art(uri: String): MediaAsset? = pictures.getOrPut(uri) { media.art(uri)?.takeIf { it.kind == MediaKind.IMAGE } }

        fun sound(id: String): MediaAsset? = sounds.getOrPut(id) { media.sound(id)?.takeIf { it.kind == MediaKind.AUDIO && it.durationUs > 0 } }
    }

    private fun document(request: TemplateRequest, tracks: List<Track>, assets: List<MediaAsset>): ProjectDocument {
        val template = request.template
        return ProjectDocument(
            id = request.newId(),
            name = template.name.trim().take(Template.MAX_NAME),
            type = ProjectType.VIDEO,
            canvas = Canvas(
                aspectRatio = template.aspect,
                resolution = request.resolution,
                frameRate = request.frameRate,
                backgroundArgb = template.canvasArgb,
            ),
            assets = assets,
            timeline = Timeline(tracks),
            createdAtMillis = request.nowMillis,
            updatedAtMillis = request.nowMillis,
        )
    }

    /** [leftOut] in the order the items were picked; a pin the person chose later comes after them. */
    private fun picked(request: TemplateRequest, leftOut: List<LeftOut>): List<LeftOut> {
        val position = request.items.withIndex().associate { it.value.asset.id to it.index }
        return leftOut.sortedBy { position[it.assetId] ?: Int.MAX_VALUE }
    }

    /** Music the edit can follow: with a tempo, and with at least a short run of it left after its start. */
    private fun usable(music: PlanMusic?): PlanMusic? =
        music?.takeIf { it.grid.bpm > 0 && it.asset.durationUs - it.startUs >= MIN_RUN_US }
}
