package com.frameflow.studio.core.autoedit.ai

import com.frameflow.studio.core.autoedit.music.synth.Rng
import com.frameflow.studio.core.autoedit.plan.MIN_RUN_US
import com.frameflow.studio.core.autoedit.plan.MusicBed
import com.frameflow.studio.core.autoedit.plan.PlanMusic
import com.frameflow.studio.core.autoedit.plan.PlanStyling
import com.frameflow.studio.core.autoedit.plan.TitleLook
import com.frameflow.studio.core.model.AspectChoice
import com.frameflow.studio.core.model.Canvas
import com.frameflow.studio.core.model.CanvasRules
import com.frameflow.studio.core.model.Clip
import com.frameflow.studio.core.model.ColorGrade
import com.frameflow.studio.core.model.EffectChoice
import com.frameflow.studio.core.model.FilterChoice
import com.frameflow.studio.core.model.MIN_CLIP_US
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.ProjectDocument
import com.frameflow.studio.core.model.ProjectType
import com.frameflow.studio.core.model.ResolutionPreset
import com.frameflow.studio.core.model.TextClip
import com.frameflow.studio.core.model.Timeline
import com.frameflow.studio.core.model.Track
import com.frameflow.studio.core.model.TrackKind
import com.frameflow.studio.core.model.Transition
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong

data class BuildRequest(
    val edit: CheckedEdit,
    val clips: List<EditClip>,
    val choices: EditChoices,
    /** The Result's Aspect › choice; null keeps the edit's. */
    val aspect: AspectChoice?,
    /** The prepared music (the person's or the AI's), or null. */
    val music: PlanMusic?,
    /** Music was wanted but could not be prepared. */
    val musicFailed: Boolean,
    val resolution: ResolutionPreset,
    val frameRate: Int,
    /** Settings' aspect rule, for an edit with no aspect of its own. */
    val defaultAspect: AspectChoice,
    val fallbackName: String,
    val nowMillis: Long,
    val newId: () -> String,
)

data class BuiltEdit(
    val document: ProjectDocument,
    val durationUs: Long,
    /** Main-track clips. */
    val moments: Int,
    /** Distinct picked items in them. */
    val clipsUsed: Int,
    /** The chosen length, when the edit came out at least a second shorter than it. */
    val askedUs: Long?,
    /** The edit was cut to the chosen length or the three-minute cap (P16). */
    val trimmed: Boolean,
    /** Rule 11 turned the clips' sound on. */
    val forcedSound: Boolean,
)

/** A checked answer built into an ordinary project the editor opens (design §8). */
object EditBuilder {
    const val LOOK_STRENGTH = 0.6f
    const val MUSIC_UNDER_CLIPS = 0.35f
    const val PHOTO_ZOOM = 1.12f
    const val TITLE_START_US = 300_000L
    const val TITLE_MAX_US = 3_000_000L
    const val TEXT_INSET_US = 200_000L
    const val TEXT_MIN_US = 800_000L

    /** × the title look's size. */
    const val TEXT_SIZE = 0.6f
    const val TEXT_CENTER_Y = 0.82f

    /** Where a segment's text sits while a title in the lower part of the frame shows. */
    const val TEXT_TOP_Y = 0.18f
    const val LENGTH_SLACK = 1.1f
    const val AI_CAP_US = 180_000_000L

    private const val MAIN_TRACK_ID = "main"
    private const val LOW_TITLE_Y = 0.6f
    private const val SECOND_US = 1_000_000L

    /** Enough passes for a shortened last clip whose transition shrinks to settle on the target. */
    private const val CUT_PASSES = 24

    fun build(request: BuildRequest): BuiltEdit {
        val edit = request.edit
        val documentId = request.newId()
        val byNumber = request.clips.associateBy { it.number }
        val placed = edit.segments.mapNotNull { segment -> byNumber[segment.clip]?.let { it to segment } }
        val pictures = placed.map { it.first.item.asset }.distinctBy { it.id }
        val canvas = Canvas(
            aspectRatio = CanvasRules.resolveAspect(request.aspect ?: edit.aspect ?: request.defaultAspect, pictures),
            resolution = request.resolution,
            frameRate = request.frameRate,
        )
        val music = request.music?.takeIf { !request.musicFailed && it.grid.bpm > 0 && it.asset.durationUs - it.startUs >= MIN_RUN_US }
        val assets = (pictures + listOfNotNull(music?.asset)).associateBy { it.id }

        var main = Track(MAIN_TRACK_ID, TrackKind.MAIN, clips = placed.map { (clip, segment) -> laid(clip, segment, request.newId) }).packed()

        // Rule 6 (P16): over 110% of the chosen length, or over three minutes when the AI chose, it is cut.
        val chosenUs = request.choices.lengthS?.let { it * SECOND_US }
        val targetUs = chosenUs ?: AI_CAP_US
        val limitUs = chosenUs?.let { (it * LENGTH_SLACK.toDouble()).roundToLong() } ?: AI_CAP_US
        var trimmed = false
        if (main.endUs > limitUs) {
            main = cut(main, targetUs)
            trimmed = true
        }
        if (music != null && !music.grid.isWeak) {
            val grid = MusicBed.timelineGrid(music, main.endUs + 2 * BeatSnap.END_SLACK_US)
            main = BeatSnap.snap(main, assets, grid, musicStartUs = 0)
            // Moving to the beat never takes the edit past its limit.
            if (main.endUs > limitUs) {
                main = cut(main, targetUs)
                trimmed = true
            }
        }

        // Colour, framing and photo motion, from each clip's final range and length.
        val rng = Rng(documentId.hashCode().toLong())
        main = main.copy(clips = main.clips.mapIndexed { index, clip -> styled(clip, placed[index], canvas, edit.look, rng) })

        // Rule 11: with no music, an edit that would be silent keeps its clips' sound. Music that
        // couldn't be made gives back every clip's sound: the AI muted those parts for it.
        fun hasSound(clip: Clip) = assets[clip.assetId]?.let { it.kind == MediaKind.VIDEO && it.hasAudio } == true
        var forcedSound = false
        val silent = main.clips.none { it.volume > 0f && hasSound(it) }
        if (music == null && (request.musicFailed || silent) && main.clips.any { it.volume == 0f && hasSound(it) }) {
            main = main.copy(clips = main.clips.map { if (hasSound(it)) it.copy(volume = 1f) else it })
            forcedSound = true
        }
        val clipSound = main.clips.any { it.volume > 0f && hasSound(it) }
        val musicTrack = music?.let { MusicBed.repeated(it, main.endUs, if (clipSound) MUSIC_UNDER_CLIPS else 1f, request.newId) }

        val title = edit.title?.let { title(it, edit.style.title, main.endUs, request.newId) }
        val texts = texts(main, placed, edit, title, request.newId)
        val tracks = listOfNotNull(
            main,
            musicTrack,
            title?.let { Track(id = request.newId(), kind = TrackKind.TEXT, texts = listOf(it)) },
            texts.takeIf { it.isNotEmpty() }?.let { Track(id = request.newId(), kind = TrackKind.TEXT, texts = it) },
        )
        val used = main.clips.mapNotNull { assets[it.assetId] }.distinctBy { it.id } + listOfNotNull(music?.asset)
        val document = ProjectDocument(
            id = documentId,
            name = edit.title ?: request.fallbackName,
            type = ProjectType.VIDEO,
            canvas = canvas,
            assets = used,
            timeline = Timeline(tracks),
            createdAtMillis = request.nowMillis,
            updatedAtMillis = request.nowMillis,
        )
        val durationUs = document.durationUs
        return BuiltEdit(
            document = document,
            durationUs = durationUs,
            moments = main.clips.size,
            clipsUsed = placed.take(main.clips.size).map { it.first.number }.distinct().size,
            askedUs = chosenUs?.takeIf { durationUs <= it - SECOND_US },
            trimmed = trimmed,
            forcedSound = forcedSound,
        )
    }

    /** A segment as a main-track clip: its range, speed, transition in, effect and sound. */
    private fun laid(clip: EditClip, segment: CheckedSegment, newId: () -> String) = Clip(
        id = newId(),
        assetId = clip.item.asset.id,
        startUs = 0,
        sourceStartUs = segment.startUs,
        sourceEndUs = segment.endUs,
        speed = segment.speed,
        volume = if (segment.sound) 1f else 0f,
        transitionIn = segment.transition?.let { Transition(it) },
        effects = listOfNotNull(segment.effect?.let { EffectChoice(it) }),
    )

    /**
     * [clip] graded (the look at [LOOK_STRENGTH] over the correction measured from the range it
     * shows) and framed on its focus point; a photo asked to move zooms toward it.
     */
    private fun styled(clip: Clip, placed: Pair<EditClip, CheckedSegment>, canvas: Canvas, look: String?, rng: Rng): Clip {
        val (editClip, segment) = placed
        val asset = editClip.item.asset
        val aspect = canvas.aspectRatio.value
        val fill = PlanStyling.fillScale(asset, aspect)
        val samples = PlanStyling.samplesIn(editClip.item.analysis?.samples.orEmpty(), clip.sourceStartUs, clip.sourceEndUs)
        val grade = ColorGrade(adjustments = PlanStyling.correction(samples), filter = look?.let { FilterChoice.builtin(it, LOOK_STRENGTH) })
        val keyframes = segment.motion?.takeIf { editClip.isPhoto }?.let { motion ->
            PlanStyling.photoMotion(clip.durationUs, fill, PHOTO_ZOOM, motion == PhotoMotion.ZOOM_IN, rng).map { frame ->
                val at = frame.placement
                val focused = FocusFraming.placement(asset, aspect, at.scale, segment.focusX, segment.focusY, at.centerX - 0.5f, at.centerY - 0.5f)
                frame.copy(placement = at.copy(centerX = focused.centerX, centerY = focused.centerY))
            }
        }.orEmpty()
        val placement = keyframes.firstOrNull()?.placement ?: FocusFraming.placement(asset, aspect, fill, segment.focusX, segment.focusY)
        return clip.copy(grade = grade, placement = placement, keyframes = keyframes)
    }

    /**
     * [main] ending at [targetUs]: clips from there on are dropped and the last one left is
     * shortened from its end; one that would play under [AnswerChecker.MIN_SEGMENT_US] goes too.
     */
    private fun cut(main: Track, targetUs: Long): Track {
        var track = main
        var passes = 0
        while (track.endUs > targetUs && track.clips.isNotEmpty() && passes++ < CUT_PASSES) {
            val last = track.clips.last()
            val leftUs = targetUs - last.startUs
            val rest = track.clips.dropLast(1)
            track = if (leftUs < AnswerChecker.MIN_SEGMENT_US) {
                track.copy(clips = rest)
            } else {
                track.copy(clips = rest + last.copy(sourceEndUs = last.sourceStartUs + (leftUs * last.speed.toDouble()).roundToLong()))
            }.packed()
        }
        return track
    }

    /** The title, from [TITLE_START_US] for up to [TITLE_MAX_US], ending by the edit's end. */
    private fun title(text: String, look: TitleLook, endUs: Long, newId: () -> String): TextClip? {
        val lengthUs = min(TITLE_MAX_US, endUs - TITLE_START_US)
        if (lengthUs < MIN_CLIP_US) return null
        return TextClip(
            id = newId(),
            startUs = TITLE_START_US,
            durationUs = lengthUs,
            text = text,
            style = look.style,
            placement = look.placement,
            animation = look.animation,
        )
    }

    /**
     * One text per segment that has one (P14): from [TEXT_INSET_US] into its clip, for the clip's
     * length less [TEXT_INSET_US] at each end, at least [TEXT_MIN_US]. A text ends where the next
     * begins and by the edit's end, and one starting while a low title shows sits at [TEXT_TOP_Y].
     */
    private fun texts(main: Track, placed: List<Pair<EditClip, CheckedSegment>>, edit: CheckedEdit, title: TextClip?, newId: () -> String): List<TextClip> {
        val look = edit.style.title
        val wanted = main.clips.mapIndexedNotNull { index, clip ->
            placed[index].second.text?.let { text ->
                val startUs = clip.startUs + TEXT_INSET_US
                Triple(text, startUs, startUs + max(clip.durationUs - 2 * TEXT_INSET_US, TEXT_MIN_US))
            }
        }
        val lowTitle = title?.takeIf { look.placement.centerY > LOW_TITLE_Y }
        return wanted.mapIndexedNotNull { index, (text, startUs, wantedEndUs) ->
            val endUs = minOf(wantedEndUs, wanted.getOrNull(index + 1)?.second ?: Long.MAX_VALUE, main.endUs)
            if (endUs - startUs < MIN_CLIP_US) return@mapIndexedNotNull null
            val centerY = if (lowTitle != null && startUs < lowTitle.endUs) TEXT_TOP_Y else TEXT_CENTER_Y
            TextClip(
                id = newId(),
                startUs = startUs,
                durationUs = endUs - startUs,
                text = text,
                style = look.style.copy(size = look.style.size * TEXT_SIZE),
                placement = look.placement.copy(centerY = centerY),
                animation = look.animation,
            )
        }
    }
}
