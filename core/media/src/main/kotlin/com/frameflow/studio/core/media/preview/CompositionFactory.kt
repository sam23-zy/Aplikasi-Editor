package com.frameflow.studio.core.media.preview

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.SpeedParameters
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.ExperimentalApi
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.Presentation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import com.frameflow.studio.core.media.audio.ClipGainProcessor
import com.frameflow.studio.core.media.audio.GainCurve
import com.frameflow.studio.core.common.IoDispatcher
import com.frameflow.studio.core.media.color.Lut3d
import com.frameflow.studio.core.media.color.LutSource
import com.frameflow.studio.core.media.effects.ClipEffect
import com.frameflow.studio.core.media.effects.KeyAndMaskEffect
import com.frameflow.studio.core.media.files.MediaLocator
import com.frameflow.studio.core.media.gl.ColorGradeEffect
import com.frameflow.studio.core.media.render.CanvasFillEffect
import com.frameflow.studio.core.media.render.ClockSequence
import com.frameflow.studio.core.media.render.GapPiece
import com.frameflow.studio.core.media.render.GlitchEffect
import com.frameflow.studio.core.media.render.LayerCompositorSettings
import com.frameflow.studio.core.media.render.LayerFinishEffect
import com.frameflow.studio.core.media.render.LayerInput
import com.frameflow.studio.core.media.render.LayerRole
import com.frameflow.studio.core.media.render.MediaPiece
import com.frameflow.studio.core.media.render.Piece
import com.frameflow.studio.core.media.render.PlacementTransformation
import com.frameflow.studio.core.media.render.RenderPlan
import com.frameflow.studio.core.media.render.RenderPlanner
import com.frameflow.studio.core.media.render.TransitionBlurEffect
import com.frameflow.studio.core.media.render.VideoLayer
import com.frameflow.studio.core.media.render.endUs
import com.frameflow.studio.core.media.text.TextLaneOverlay
import com.frameflow.studio.core.media.text.TextRenderer
import com.frameflow.studio.core.model.Canvas
import com.frameflow.studio.core.model.Clip
import com.frameflow.studio.core.model.FilterChoice
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.ProjectDocument
import com.frameflow.studio.core.model.TransitionKind
import javax.inject.Inject
import kotlin.math.roundToLong
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

/**
 * Turns a project's [RenderPlan] into the Media3 [Composition] the preview plays and export
 * renders, so both always agree. Each picture layer is one sequence of sound and picture, with gaps
 * where it shows nothing or media is offline, so every later clip keeps its time; each sound lane
 * is a sequence of its own, mixed under them. Every picture is fitted into the project's shape at
 * the size of the [RenderTarget] after its colour and effects, then placed where the clip's placement and keyframes put it
 * ([PlacementTransformation]); an overlay's opacity is the compositor's.
 *
 * With one layer the main track is the picture. With more (a transition puts the clip coming in
 * on a layer over the main track), a [ClockSequence] comes first to set the output's frame times,
 * then the layers top to bottom, and [LayerCompositorSettings] stacks them; a piece taking part in
 * a transition is blurred or glitched and then finished ([LayerFinishEffect]) after its fit. The
 * preview plays each layer's videos and photos as two inputs, its videos with [PreviewFiller] in
 * place of gaps, because Media3's preview stops for good where a layer goes from video to a gap
 * or a photo, and starts a video trimmed into its file at its key frame ([LeadInDropEffect]); an
 * export has one input for each layer, with its gaps, and starts every clip exactly.
 *
 * The project's canvas colour goes behind the finished picture ([CanvasFillEffect]) unless it is
 * black, which the empty parts of a frame already are. Titles and captions are drawn over it by one
 * [OverlayEffect]: a [TextLaneOverlay] for each text lane from the bottom one up, then the
 * captions. Call [warm] first, so their fonts are loaded before drawing starts.
 */
// SpeedParameters is marked experimental; its behaviour is pinned by the emulator export tests.
@OptIn(UnstableApi::class, ExperimentalApi::class)
class CompositionFactory @Inject constructor(
    private val lutSource: LutSource,
    private val locator: MediaLocator,
    private val texts: TextRenderer,
    @param:IoDispatcher private val io: CoroutineDispatcher,
) {

    /** Loads the fonts [plan]'s titles and captions use, so drawing them never waits for a file. */
    suspend fun warm(plan: RenderPlan) {
        val fontIds = plan.texts.flatMap { lane -> lane.captions?.let { listOf(it.style.fontId) } ?: lane.items.map { it.style.fontId } }
        texts.warm(fontIds.toSet())
    }

    /**
     * The look of every graded clip in [plan], each filter read once, on the I/O dispatcher: an
     * imported look is a file. Hand the map to [build] so building reads nothing.
     */
    suspend fun readLuts(plan: RenderPlan): Map<FilterChoice, Lut3d?> {
        val filters = plan.layers.asSequence()
            .flatMap { it.pieces }
            .filterIsInstance<MediaPiece>()
            .mapNotNull { piece -> piece.clip.grade.takeUnless { it.isIdentity }?.filter }
            .toSet()
        return withContext(io) { filters.associateWith(lutSource::lut) }
    }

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

    /**
     * The composition of [plan], a plan of project [projectId] whose canvas is [canvas]; see the
     * other [build]. Looks come from [luts] ([readLuts]) when given; one missing from it is read here.
     */
    fun build(
        plan: RenderPlan,
        canvas: Canvas,
        projectId: String,
        target: RenderTarget = RenderTarget.Preview,
        luts: Map<FilterChoice, Lut3d?>? = null,
    ): Composition? {
        if (plan.isEmpty) return null
        val lutOf = { choice: FilterChoice -> if (luts != null && choice in luts) luts[choice] else lutSource.lut(choice) }
        val frame = frameFor(canvas, target)
        val layered = plan.isLayered
        val layers = if (layered) plan.layers else plan.layers.filter { it.role == LayerRole.MAIN }
        val layeredPreview = layered && target == RenderTarget.Preview
        val inputs = if (layeredPreview) layers.flatMap { it.inputsByKind() } else layers.map { LayerInput(it) }
        val sequences = buildList {
            if (layered) add(ClockSequence.of(plan.lengthUs, frame.frameRate))
            for (input in inputs) {
                val picture = { piece: MediaPiece ->
                    val finish = if (layered) layerEffects(piece, frame, canvas) else emptyList()
                    pictureItem(piece, frame, projectId, finish = finish, fromKeyFrame = layeredPreview, lutOf = lutOf)
                }
                add(
                    when (input.kind) {
                        null -> sequence(setOf(C.TRACK_TYPE_AUDIO, C.TRACK_TYPE_VIDEO), input.layer.pieces, item = picture)
                        MediaKind.VIDEO -> sequence(
                            setOf(C.TRACK_TYPE_AUDIO, C.TRACK_TYPE_VIDEO),
                            input.layer.only(MediaKind.VIDEO, plan.lengthUs),
                            gap = PreviewFiller::items,
                            item = picture,
                        )
                        // Photos have no sound.
                        else -> sequence(setOf(C.TRACK_TYPE_VIDEO), input.layer.only(input.kind, plan.lengthUs), item = picture)
                    },
                )
            }
            plan.audio.forEach { lane -> add(sequence(setOf(C.TRACK_TYPE_AUDIO), lane.pieces) { soundItem(it, projectId) }) }
        }
        // Effects work on SDR pictures: HDR clips are tone-mapped first, on the GPU, which the
        // preview player supports too. The last fit sizes the frames of gaps, which have no effects;
        // the canvas colour goes behind the fitted frame, and the texts are drawn over it.
        val finish = buildList<Effect> {
            add(frame.fit())
            if (canvas.backgroundArgb != BLACK) add(CanvasFillEffect(canvas.backgroundArgb.toInt()))
            if (plan.texts.isNotEmpty()) add(OverlayEffect(plan.texts.map { TextLaneOverlay(it, frame.width, frame.height, texts) }))
        }
        return Composition.Builder(sequences)
            .setEffects(Effects(emptyList(), finish))
            .setHdrMode(Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_OPEN_GL)
            .apply { if (layered) setVideoCompositorSettings(LayerCompositorSettings(inputs, frame.width, frame.height)) }
            .build()
    }

    /**
     * What a piece taking part in a transition gets after its fit, in a layered composition: the
     * blur or glitch of its kind, then the finish, over the [canvas] colour. Anything else is drawn
     * as it is.
     */
    private fun layerEffects(piece: MediaPiece, frame: Frame, canvas: Canvas): List<Effect> {
        val window = piece.motion ?: return emptyList()
        return buildList {
            when (window.kind) {
                TransitionKind.BLUR -> add(TransitionBlurEffect(window, shortSidePx = minOf(frame.width, frame.height)))
                TransitionKind.GLITCH -> add(GlitchEffect(window))
                else -> Unit
            }
            add(LayerFinishEffect(window, opaque = true, backdropArgb = canvas.backgroundArgb.toInt()))
        }
    }

    /** [pieces] as a sequence: each gap as a gap of its length, or as what [gap] gives for it. */
    private fun sequence(
        trackTypes: Set<Int>,
        pieces: List<Piece>,
        gap: ((Long) -> List<EditedMediaItem>)? = null,
        item: (MediaPiece) -> EditedMediaItem,
    ): EditedMediaItemSequence {
        val builder = EditedMediaItemSequence.Builder(trackTypes)
        for (piece in pieces) {
            when (piece) {
                is GapPiece -> if (gap == null) builder.addGap(piece.durationUs) else builder.addItems(gap(piece.durationUs))
                is MediaPiece -> builder.addItem(item(piece))
            }
        }
        return builder.build()
    }

    /**
     * A piece of a picture layer: its trim, speed (pitch kept) and sound; for an export, video is
     * first thinned to the frame rate; then its own picture effects (rotate, flip, crop), its colour,
     * its effects ([ClipEffect]), an overlay's key and mask ([KeyAndMaskEffect]), the fit into the frame, its placement and [finish]. A photo lasts until its end on the millisecond grid, so
     * photos never pull later clips early. With [fromKeyFrame], a video trimmed into its file starts
     * at the key frame before its trim and drops the frames before it ([LeadInDropEffect]).
     */
    private fun pictureItem(
        piece: MediaPiece,
        frame: Frame,
        projectId: String,
        finish: List<Effect>,
        fromKeyFrame: Boolean,
        lutOf: (FilterChoice) -> Lut3d?,
    ): EditedMediaItem {
        val clip = piece.clip
        // Shrunk first to the size it is drawn at, so its colour, effects, key and mask work on those pixels.
        val preFit = PreFitEffect(frame.width, frame.height, PreFit.largestPlacementScale(clip))
        val pictureEffects = clip.transform.videoEffects() + preFit + gradeEffects(clip, lutOf) + clipEffects(clip) + keyAndMaskOf(clip) +
            frame.fit() + placementOf(piece, frame) + finish
        return when (piece.asset.kind) {
            MediaKind.IMAGE -> {
                val durationMs = (msOf(piece.endUs) - msOf(piece.startUs)).coerceAtLeast(1)
                EditedMediaItem.Builder(mediaItem(piece, projectId).setImageDurationMs(durationMs).build())
                    .setFrameRate(frame.frameRate)
                    .setEffects(Effects(emptyList(), pictureEffects))
                    .build()
            }
            else -> {
                val leadIn = fromKeyFrame && piece.sourceStartUs > 0
                val drop = if (leadIn) listOf(LeadInDropEffect(firstFrameUs = piece.startUs)) else emptyList()
                timed(piece, projectId, fromKeyFrame = leadIn)
                    .setEffects(Effects(gainOf(piece), drop + frame.thinning() + pictureEffects))
                    .build()
            }
        }
    }

    /** Where the clip's picture sits in the frame at each frame's time, unless it fills the frame as fitted. */
    private fun placementOf(piece: MediaPiece, frame: Frame): List<Effect> =
        if (PlacementTransformation.isNeeded(piece.clip)) {
            listOf(PlacementTransformation(piece.clip, piece.asset.kind, aspect = frame.width.toFloat() / frame.height))
        } else {
            emptyList()
        }

    /** A piece of a sound lane: a sound file, or a video's sound without its picture. */
    private fun soundItem(piece: MediaPiece, projectId: String): EditedMediaItem =
        timed(piece, projectId)
            .setRemoveVideo(true)
            .setEffects(Effects(gainOf(piece), emptyList()))
            .build()

    /** [piece]'s media from its source start (or the key frame before it) to its source end, at its clip's speed. */
    private fun timed(piece: MediaPiece, projectId: String, fromKeyFrame: Boolean = false): EditedMediaItem.Builder {
        val trim = MediaItem.ClippingConfiguration.Builder()
            .setStartPositionUs(piece.sourceStartUs)
            .setEndPositionUs(piece.sourceEndUs)
            .setStartsAtKeyFrame(fromKeyFrame)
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

    /** The clip's effects in their order, timed from the clip's start so a transition's parts continue. */
    /**
     * The clip's effects that change something: one at 0 would still cost a pass of the GPU, and
     * that pass alone moves the picture a little on some phones (Android 16's emulator).
     */
    private fun clipEffects(clip: Clip): List<ClipEffect> = clip.effects.filter { it.intensity > 0f }.map { ClipEffect(it, clip.startUs) }

    /** An overlay's chroma key and mask, which only overlays hold, on its own picture before the fit. */
    private fun keyAndMaskOf(clip: Clip): List<KeyAndMaskEffect> =
        if (clip.chromaKey == null && clip.mask == null) emptyList() else listOf(KeyAndMaskEffect(clip.chromaKey, clip.mask))

    /** The clip's colour grade, unless it changes nothing. A look missing from this device is left out. */
    private fun gradeEffects(clip: Clip, lutOf: (FilterChoice) -> Lut3d?): List<ColorGradeEffect> =
        if (clip.grade.isIdentity) emptyList() else listOf(ColorGradeEffect(clip.grade, clip.grade.filter?.let(lutOf)))

    /** The frame every clip is letterboxed into: the preview's ([previewFrameSize]) or the export's. */
    private fun frameFor(canvas: Canvas, target: RenderTarget): Frame = when (target) {
        RenderTarget.Preview -> previewFrameSize(canvas).let { Frame(it.width, it.height, canvas.frameRate, thins = false) }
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
        /** The canvas colour a project starts with, which an empty part of the frame already shows. */
        const val BLACK = 0xFF000000

        /** The nearest millisecond to [timeUs]. */
        fun msOf(timeUs: Long): Long = (timeUs / 1_000.0).roundToLong()
    }
}

/** The preview's inputs for this layer: its videos, then its photos, for each kind it holds. */
private fun VideoLayer.inputsByKind(): List<LayerInput> =
    listOf(MediaKind.VIDEO, MediaKind.IMAGE)
        .filter { kind -> pieces.any { it is MediaPiece && it.asset.kind == kind } }
        .map { LayerInput(this, it) }

/** This layer's media of [kind] with gaps everywhere else, from 0 to [lengthUs]. */
private fun VideoLayer.only(kind: MediaKind, lengthUs: Long): List<Piece> = buildList {
    var atUs = 0L
    for (piece in pieces) {
        if (piece !is MediaPiece || piece.asset.kind != kind) continue
        if (piece.startUs > atUs) add(GapPiece(atUs, piece.startUs - atUs))
        add(piece)
        atUs = piece.endUs
    }
    if (lengthUs > atUs) add(GapPiece(atUs, lengthUs - atUs))
}
