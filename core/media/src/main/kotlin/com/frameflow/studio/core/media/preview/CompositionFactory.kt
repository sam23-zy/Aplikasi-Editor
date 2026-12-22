package com.frameflow.studio.core.media.preview

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.SpeedParameters
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.ExperimentalApi
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.Presentation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import com.frameflow.studio.core.media.audio.ClipGainProcessor
import com.frameflow.studio.core.media.audio.GainCurve
import com.frameflow.studio.core.media.color.LutSource
import com.frameflow.studio.core.media.files.MediaLocator
import com.frameflow.studio.core.media.gl.ColorGradeEffect
import com.frameflow.studio.core.media.render.ClockSequence
import com.frameflow.studio.core.media.render.GapPiece
import com.frameflow.studio.core.media.render.GlitchEffect
import com.frameflow.studio.core.media.render.LayerCompositorSettings
import com.frameflow.studio.core.media.render.LayerFinishEffect
import com.frameflow.studio.core.media.render.LayerRole
import com.frameflow.studio.core.media.render.MediaPiece
import com.frameflow.studio.core.media.render.Piece
import com.frameflow.studio.core.media.render.RenderPlan
import com.frameflow.studio.core.media.render.RenderPlanner
import com.frameflow.studio.core.media.render.TransitionBlurEffect
import com.frameflow.studio.core.media.render.endUs
import com.frameflow.studio.core.model.Canvas
import com.frameflow.studio.core.model.Clip
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.ProjectDocument
import com.frameflow.studio.core.model.ResolutionPreset
import com.frameflow.studio.core.model.TransitionKind
import javax.inject.Inject
import kotlin.math.roundToLong

/**
 * Turns a project's [RenderPlan] into the Media3 [Composition] the preview plays and export
 * renders, so both always agree. Each picture layer is one sequence of sound and picture, with gaps
 * where it shows nothing or media is offline, so every later clip keeps its time; each sound lane
 * is a sequence of its own, mixed under them. Every picture is fitted into the project's shape at
 * the size of the [RenderTarget].
 *
 * With one layer the main track is the picture. With more (a transition puts the clip coming in
 * on a layer over the main track), a [ClockSequence] comes first to set the output's frame times,
 * then the layers top to bottom, and [LayerCompositorSettings] stacks them; a piece taking part in
 * a transition is blurred or glitched and then finished ([LayerFinishEffect]) after its fit.
 */
// SpeedParameters is marked experimental; its behaviour is pinned by the emulator export tests.
@OptIn(UnstableApi::class, ExperimentalApi::class)
class CompositionFactory @Inject constructor(
    private val lutSource: LutSource,
    private val locator: MediaLocator,
) {

    /**
     * The composition of [document] for [target]: media in [offlineAssetIds] leaves gaps of its
     * length and items in [excludedIds] are left out. Null when the main track has nothing to
     * show, so nothing is handed an empty composition.
     */
    fun build(
        document: ProjectDocument,
        offlineAssetIds: Set<String>,
        target: RenderTarget = RenderTarget.Preview,
        excludedIds: Set<String> = emptySet(),
    ): Composition? = build(RenderPlanner.plan(document, offlineAssetIds, excludedIds), document.canvas, document.id, target)

    /** The composition of [plan], a plan of project [projectId] whose canvas is [canvas]; see the other [build]. */
    fun build(plan: RenderPlan, canvas: Canvas, projectId: String, target: RenderTarget = RenderTarget.Preview): Composition? {
        if (plan.isEmpty) return null
        val frame = frameFor(canvas, target)
        val layered = plan.isLayered
        val layers = if (layered) plan.layers else plan.layers.filter { it.role == LayerRole.MAIN }
        val sequences = buildList {
            if (layered) add(ClockSequence.of(plan.lengthUs, frame.frameRate))
            for (layer in layers) {
                add(
                    sequence(setOf(C.TRACK_TYPE_AUDIO, C.TRACK_TYPE_VIDEO), layer.pieces) {
                        pictureItem(it, frame, projectId, finish = if (layered) layerEffects(it, frame) else emptyList())
                    },
                )
            }
            plan.audio.forEach { lane -> add(sequence(setOf(C.TRACK_TYPE_AUDIO), lane.pieces) { soundItem(it, projectId) }) }
        }
        // Effects work on SDR pictures: HDR clips are tone-mapped first, on the GPU, which the
        // preview player supports too. The last fit sizes the frames of gaps, which have no effects.
        return Composition.Builder(sequences)
            .setEffects(Effects(emptyList(), listOf(frame.fit())))
            .setHdrMode(Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_OPEN_GL)
            .apply { if (layered) setVideoCompositorSettings(LayerCompositorSettings(plan.layers, frame.width, frame.height)) }
            .build()
    }

    /**
     * What a piece taking part in a transition gets after its fit, in a layered composition: the
     * blur or glitch of its kind, then the finish. Anything else is drawn as it is.
     */
    private fun layerEffects(piece: MediaPiece, frame: Frame): List<Effect> {
        val window = piece.motion ?: return emptyList()
        return buildList {
            when (window.kind) {
                TransitionKind.BLUR -> add(TransitionBlurEffect(window, shortSidePx = minOf(frame.width, frame.height)))
                TransitionKind.GLITCH -> add(GlitchEffect(window))
                else -> Unit
            }
            add(LayerFinishEffect(window, opaque = true))
        }
    }

    private fun sequence(trackTypes: Set<Int>, pieces: List<Piece>, item: (MediaPiece) -> EditedMediaItem): EditedMediaItemSequence {
        val builder = EditedMediaItemSequence.Builder(trackTypes)
        for (piece in pieces) {
            when (piece) {
                is GapPiece -> builder.addGap(piece.durationUs)
                is MediaPiece -> builder.addItem(item(piece))
            }
        }
        return builder.build()
    }

    /**
     * A piece of a picture layer: its trim, speed (pitch kept) and sound; for an export, video is
     * first thinned to the frame rate; then its own picture effects (rotate, flip, crop), its colour,
     * the fit into the frame and [finish]. A photo lasts until its end on the millisecond grid, so
     * photos never pull later clips early.
     */
    private fun pictureItem(piece: MediaPiece, frame: Frame, projectId: String, finish: List<Effect>): EditedMediaItem {
        val clip = piece.clip
        val pictureEffects = clip.transform.videoEffects() + gradeEffects(clip) + frame.fit() + finish
        return when (piece.asset.kind) {
            MediaKind.IMAGE -> {
                val durationMs = (msOf(piece.endUs) - msOf(piece.startUs)).coerceAtLeast(1)
                EditedMediaItem.Builder(mediaItem(piece, projectId).setImageDurationMs(durationMs).build())
                    .setFrameRate(frame.frameRate)
                    .setEffects(Effects(emptyList(), pictureEffects))
                    .build()
            }
            else -> timed(piece, projectId)
                .setEffects(Effects(gainOf(piece), frame.thinning() + pictureEffects))
                .build()
        }
    }

    /** A piece of a sound lane: a sound file, or a video's sound without its picture. */
    private fun soundItem(piece: MediaPiece, projectId: String): EditedMediaItem =
        timed(piece, projectId)
            .setRemoveVideo(true)
            .setEffects(Effects(gainOf(piece), emptyList()))
            .build()

    /** [piece]'s media from its source start to its source end, at its clip's speed. */
    private fun timed(piece: MediaPiece, projectId: String): EditedMediaItem.Builder {
        val trim = MediaItem.ClippingConfiguration.Builder()
            .setStartPositionUs(piece.sourceStartUs)
            .setEndPositionUs(piece.sourceEndUs)
            .build()
        return EditedMediaItem.Builder(mediaItem(piece, projectId).setClippingConfiguration(trim).build())
            .setDurationUs(piece.asset.durationUs)
            .apply {
                val speed = piece.clip.speed
                if (speed != 1f) setSpeed(SpeedParameters(ConstantSpeedProvider(speed), true))
            }
    }

    private fun mediaItem(piece: MediaPiece, projectId: String): MediaItem.Builder =
        MediaItem.Builder()
            .setUri(locator.uriOf(piece.asset, projectId))
            .setMediaId(piece.clip.id)
            .apply { piece.asset.mimeType?.let(::setMimeType) }

    /** The volume and fades of a piece with sound; silence when it is not heard. A piece with no sound has none. */
    private fun gainOf(piece: MediaPiece): List<AudioProcessor> {
        val asset = piece.asset
        val hasSound = asset.kind == MediaKind.AUDIO || asset.kind == MediaKind.VIDEO && asset.hasAudio
        if (!hasSound) return emptyList()
        return listOf(ClipGainProcessor(GainCurve(if (piece.audible) piece.clip.volume else 0f, piece.gain)))
    }

    /** The clip's colour grade, unless it changes nothing. A look missing from this device is left out. */
    private fun gradeEffects(clip: Clip): List<ColorGradeEffect> =
        if (clip.grade.isIdentity) emptyList() else listOf(ColorGradeEffect(clip.grade, clip.grade.filter?.let(lutSource::lut)))

    /** The frame every clip is letterboxed into: the preview's at no more than [MAX_PREVIEW], or the export's. */
    private fun frameFor(canvas: Canvas, target: RenderTarget): Frame = when (target) {
        RenderTarget.Preview -> {
            val preview = canvas.copy(resolution = minOf(canvas.resolution, MAX_PREVIEW))
            Frame(preview.outputWidth, preview.outputHeight, canvas.frameRate, thins = false)
        }
        is RenderTarget.Export -> Frame(target.width, target.height, target.frameRate, thins = true)
    }

    /** The size and frame rate a composition is made at; [thins] drops video frames above the rate. */
    private class Frame(val width: Int, val height: Int, val frameRate: Int, val thins: Boolean) {
        fun fit(): Presentation = Presentation.createForWidthAndHeight(width, height, Presentation.LAYOUT_SCALE_TO_FIT)

        /** Only ever lowers the rate: footage at or below it keeps every frame. */
        fun thinning(): List<Effect> =
            if (thins) listOf(FrameCapEffect(frameRate)) else emptyList()
    }

    private companion object {
        val MAX_PREVIEW = ResolutionPreset.P720

        /** The nearest millisecond to [timeUs]. */
        fun msOf(timeUs: Long): Long = (timeUs / 1_000.0).roundToLong()
    }
}
