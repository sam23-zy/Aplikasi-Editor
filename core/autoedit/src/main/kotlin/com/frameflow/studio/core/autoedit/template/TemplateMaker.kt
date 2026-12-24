package com.frameflow.studio.core.autoedit.template

import com.frameflow.studio.core.autoedit.music.MusicTrack
import com.frameflow.studio.core.autoedit.plan.PlanStyling
import com.frameflow.studio.core.model.Clip
import com.frameflow.studio.core.model.LayerPlacement
import com.frameflow.studio.core.model.MAX_SPEED
import com.frameflow.studio.core.model.MAX_VOLUME
import com.frameflow.studio.core.model.MIN_SPEED
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaHint
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.OwnedMedia
import com.frameflow.studio.core.model.ProjectDocument
import com.frameflow.studio.core.model.SlotMotion
import com.frameflow.studio.core.model.Template
import com.frameflow.studio.core.model.TemplateMusic
import com.frameflow.studio.core.model.TemplateOverlay
import com.frameflow.studio.core.model.TemplateSlot
import com.frameflow.studio.core.model.TemplateSound
import com.frameflow.studio.core.model.TemplateText
import com.frameflow.studio.core.model.TemplateTransition
import com.frameflow.studio.core.model.TrackKind
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * What a template made from a project could not keep: main clips past the sixteenth, the
 * person's own photos and videos over the picture, and audio other than the app's sounds and the
 * library music it follows.
 */
data class LeftOutOfTemplate(val clips: Int, val media: Int, val audio: Int) {
    val any: Boolean get() = clips > 0 || media > 0 || audio > 0
}

/** A template made from a project, null when the project has no photo or video to make a slot of, and what it left out. */
data class TemplateDraft(val template: Template?, val leftOut: LeftOutOfTemplate)

/**
 * Turns a project into a template of the app's own media (design §9): its main clips become slots
 * in beats of its library music, or of 120 BPM without; its texts become placeholders; its
 * stickers, shapes, frames, cards, sounds and library music are kept. Pure.
 */
object TemplateMaker {
    private const val DEFAULT_BPM = 120f
    private const val BEATS_PER_BAR = 4
    private const val MICROS_PER_MINUTE = 60_000_000.0
    private const val TOLERANCE = 1e-3f

    fun fromProject(document: ProjectDocument, name: String, id: String): TemplateDraft {
        val timeline = document.timeline
        val assets = document.assets.associateBy { it.id }
        fun uriOf(clip: Clip): String? = assets[clip.assetId]?.uri

        val audio = timeline.tracks.filter { it.kind == TrackKind.AUDIO }.flatMap { track -> track.clips.sortedBy { it.startUs } }
        val musicClip = audio.filter { clip -> uriOf(clip)?.let(OwnedMedia::musicId)?.let(MusicTrack::byId) != null }.minByOrNull { it.startUs }
        val track = musicClip?.let { MusicTrack.byId(OwnedMedia.musicId(uriOf(it)!!)!!) }
        val tempo = track?.bpm?.toFloat() ?: DEFAULT_BPM
        val beatUs = MICROS_PER_MINUTE / tempo
        val music = track?.let { TemplateMusic(it.id, startBar = (musicClip.sourceStartUs / (beatUs * BEATS_PER_BAR)).roundToInt()) }

        val main = timeline.mainTrack?.clips.orEmpty()
        val used = main.take(Template.MAX_SLOTS)
        val map = SlotMap(cutsOf(main, used.size), beatUs)
        val slots = used.mapIndexed { i, clip -> slot(clip, assets[clip.assetId], first = i == 0, map.beats[i], beatUs, document.canvas.aspectRatio.value) }
        val lengthBeats = map.lengthBeats

        var media = 0
        val overlays = ArrayList<TemplateOverlay>()
        timeline.tracks.filter { it.kind == TrackKind.OVERLAY }.flatMap { lane -> lane.clips.sortedBy { it.startUs } }.forEach { clip ->
            val uri = uriOf(clip)
            if (uri == null || !OwnedMedia.isOverlayArt(uri)) {
                media++
                return@forEach
            }
            val (startBeat, endBeat) = span(map.beatAt(clip.startUs), map.beatAt(clip.endUs), notBefore = 0f, lengthBeats) ?: return@forEach
            if (overlays.size < Template.MAX_OVERLAYS) {
                overlays += TemplateOverlay(uri, startBeat, endBeat - startBeat, placement = startPlacement(clip), effects = clip.effects)
            }
        }

        // Each text lane in order, its texts in order, each kept apart from the one before it.
        val texts = timeline.tracks.filter { it.kind == TrackKind.TEXT }.flatMapIndexed { lane, textTrack ->
            var laneEnd = 0f
            textTrack.texts.sortedBy { it.startUs }.mapNotNull { text ->
                val words = text.text.trim().takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                val (startBeat, endBeat) = span(map.beatAt(text.startUs), map.beatAt(text.endUs), notBefore = laneEnd, lengthBeats) ?: return@mapNotNull null
                laneEnd = endBeat
                TemplateText(
                    startBeat = startBeat,
                    beats = endBeat - startBeat,
                    text = words,
                    style = text.style,
                    animation = text.animation,
                    placement = text.placement,
                    lane = lane,
                )
            }
        }.take(Template.MAX_TEXTS)

        var otherAudio = 0
        val sounds = ArrayList<TemplateSound>()
        audio.forEach { clip ->
            val soundId = uriOf(clip)?.let(OwnedMedia::soundId)
            when {
                soundId != null -> {
                    val beat = quarter(map.beatAt(clip.startUs))
                    if (beat < lengthBeats && sounds.size < Template.MAX_SOUNDS) sounds += TemplateSound(soundId, beat, clip.volume.coerceIn(0f, MAX_VOLUME))
                }
                musicClip != null && clip.assetId == musicClip.assetId -> Unit
                else -> otherAudio++
            }
        }

        val leftOut = LeftOutOfTemplate(clips = main.size - used.size, media = media, audio = otherAudio)
        if (slots.none { it.art == null }) return TemplateDraft(null, leftOut)
        val template = Template(
            id = id,
            name = name.trim().ifEmpty { document.name.trim() }.take(Template.MAX_NAME),
            category = null,
            aspect = document.canvas.aspectRatio,
            tempoBpm = tempo,
            slots = slots,
            texts = texts,
            overlays = overlays,
            music = music,
            sounds = sounds.sortedBy { it.beat },
            canvasArgb = document.canvas.backgroundArgb or 0xFF000000,
        )
        return TemplateDraft(template, leftOut)
    }

    /**
     * Where the slots of the first [count] clips start and end: the first at 0, each later one at
     * its clip's start plus half its transition, the last at the track's end, or at the next clip's
     * cut when clips are left out after it.
     */
    private fun cutsOf(main: List<Clip>, count: Int): LongArray {
        fun cut(clip: Clip): Long = clip.startUs + (clip.transitionIn?.durationUs ?: 0L) / 2
        return LongArray(count + 1) { i ->
            when {
                i == 0 -> 0L
                i < count -> cut(main[i])
                count < main.size -> cut(main[count])
                else -> main[count - 1].endUs
            }
        }
    }

    private fun slot(clip: Clip, asset: MediaAsset?, first: Boolean, beats: Float, beatUs: Double, aspect: Float): TemplateSlot {
        val still = asset?.kind == MediaKind.IMAGE
        val motion = if (still) motionOf(clip) else SlotMotion.NONE
        return TemplateSlot(
            beats = beats,
            transition = clip.transitionIn?.takeUnless { first }?.let { TemplateTransition(it.kind, quarter(it.durationUs / beatUs).coerceIn(Template.MIN_TRANSITION_BEATS, Template.MAX_TRANSITION_BEATS)) },
            speed = clip.speed.coerceIn(MIN_SPEED, MAX_SPEED),
            grade = clip.grade,
            effects = clip.effects,
            motion = motion,
            // A moving still moves from whatever fills the frame; a picture placed just as the app
            // would have placed it is placed so for any media.
            placement = if (motion != SlotMotion.NONE) null else startPlacement(clip).takeUnless { fills(it, asset, aspect) },
            hint = when (asset?.kind) {
                MediaKind.VIDEO -> MediaHint.PREFER_VIDEO
                MediaKind.IMAGE -> MediaHint.PREFER_PHOTO
                else -> MediaHint.ANY
            },
            art = asset?.uri?.takeIf { OwnedMedia.background(it) != null },
        )
    }

    /** A still's movement from its first keyframe to its last: a push in or out, else a pan, else none. */
    private fun motionOf(clip: Clip): SlotMotion {
        val frames = clip.keyframes.sortedBy { it.atUs }
        if (frames.size < 2) return SlotMotion.NONE
        val from = frames.first().placement
        val to = frames.last().placement
        return when {
            to.scale > from.scale * (1 + TOLERANCE) -> SlotMotion.ZOOM_IN
            to.scale < from.scale * (1 - TOLERANCE) -> SlotMotion.ZOOM_OUT
            to.centerX < from.centerX - TOLERANCE -> SlotMotion.PAN_LEFT
            to.centerX > from.centerX + TOLERANCE -> SlotMotion.PAN_RIGHT
            else -> SlotMotion.NONE
        }
    }

    /** Where a layer is at its start: at its first keyframe, or where it was placed. */
    private fun startPlacement(clip: Clip): LayerPlacement = clip.keyframes.minByOrNull { it.atUs }?.placement ?: clip.placement

    /** Whether [placement] just fills the frame with [asset] the way Auto Edit and templates do: centred, upright, opaque, at its fill scale. */
    private fun fills(placement: LayerPlacement, asset: MediaAsset?, aspect: Float): Boolean {
        val fill = asset?.let { PlanStyling.fillScale(it, aspect) } ?: 1f
        return abs(placement.centerX - 0.5f) <= TOLERANCE && abs(placement.centerY - 0.5f) <= TOLERANCE &&
            abs(placement.rotationDegrees) <= TOLERANCE && abs(placement.opacity - 1f) <= TOLERANCE &&
            abs(placement.scale - fill) <= fill * TOLERANCE
    }

    /**
     * A layer's beats inside the template, to the quarter beat: from no earlier than [notBefore],
     * at least a quarter beat long, and ending by [lengthBeats]; null when it cannot start before the end.
     */
    private fun span(fromBeat: Double, toBeat: Double, notBefore: Float, lengthBeats: Float): Pair<Float, Float>? {
        val start = max(quarter(fromBeat), notBefore)
        if (start + Template.MIN_TEXT_BEATS > lengthBeats) return null
        val end = min(max(quarter(toBeat), start + Template.MIN_TEXT_BEATS), lengthBeats)
        return start to end
    }

    private fun quarter(beats: Double): Float = ((beats * 4).roundToInt() / 4.0).toFloat()

    /**
     * The project's slots in beats: each run to the half beat, within half a beat and the longest
     * slot there is. A time inside a slot keeps its share of it, so what lay over a clip stays over
     * its slot; times past the last slot go on at the tempo.
     */
    private class SlotMap(private val cuts: LongArray, private val beatUs: Double) {
        val beats: List<Float> = List(cuts.size - 1) { k ->
            (((cuts[k + 1] - cuts[k]) / beatUs * 2).roundToInt() / 2f).coerceIn(0.5f, Template.MAX_SLOT_BEATS)
        }
        private val starts = DoubleArray(cuts.size).also { starts -> beats.forEachIndexed { k, b -> starts[k + 1] = starts[k] + b } }
        val lengthBeats: Float = starts.last().toFloat()

        fun beatAt(timeUs: Long): Double {
            val last = cuts.size - 1
            if (last == 0 || timeUs <= 0) return 0.0
            if (timeUs >= cuts[last]) return starts[last] + (timeUs - cuts[last]) / beatUs
            var k = 0
            while (k < last - 1 && cuts[k + 1] <= timeUs) k++
            val runUs = cuts[k + 1] - cuts[k]
            val share = if (runUs > 0) (timeUs - cuts[k]).toDouble() / runUs else 0.0
            return starts[k] + share * beats[k]
        }
    }
}
