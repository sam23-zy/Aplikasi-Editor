package com.frameflow.studio.core.media.preview

import androidx.annotation.OptIn
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.SpeedParameters
import androidx.media3.common.util.ExperimentalApi
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.FrameDropEffect
import androidx.media3.effect.Presentation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import com.frameflow.studio.core.media.color.LutSource
import com.frameflow.studio.core.media.gl.ColorGradeEffect
import com.frameflow.studio.core.model.Clip
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.ProjectDocument
import com.frameflow.studio.core.model.ResolutionPreset
import javax.inject.Inject

/**
 * Turns a project's main track into the Media3 [Composition] the preview plays and export
 * renders. Clips keep their trims; photos last as long as their clip; every clip is fitted into
 * the project's shape, at the size of the [RenderTarget].
 */
// SpeedParameters is marked experimental; its behaviour is pinned by the emulator export tests.
@OptIn(UnstableApi::class, ExperimentalApi::class)
class CompositionFactory @Inject constructor(private val lutSource: LutSource) {

    /**
     * The composition of [document] for [target], leaving out clips whose asset is in
     * [offlineAssetIds]; null when nothing is left, so nothing is handed an empty composition.
     */
    fun build(document: ProjectDocument, offlineAssetIds: Set<String>, target: RenderTarget = RenderTarget.Preview): Composition? {
        val track = document.timeline.mainTrack ?: return null
        val frame = frameFor(document, target)
        val items = track.clips
            .sortedBy { it.startUs }
            .mapNotNull { clip ->
                val asset = document.asset(clip.assetId) ?: return@mapNotNull null
                if (asset.id in offlineAssetIds) return@mapNotNull null
                editedItem(clip, asset, frame)
            }
        if (items.isEmpty()) return null
        // Effects work on SDR pictures: HDR clips are tone-mapped first, on the GPU, which the
        // preview player supports too.
        return Composition.Builder(EditedMediaItemSequence.withAudioAndVideoFrom(items))
            .setHdrMode(Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_OPEN_GL)
            .build()
    }

    /**
     * One clip: its trim, speed (pitch kept) and volume; for an export, video is first thinned to
     * the frame rate; then its own picture effects (rotate, flip, crop), its colour, and the fit
     * into the frame.
     */
    private fun editedItem(clip: Clip, asset: MediaAsset, frame: Frame): EditedMediaItem? {
        val mediaItem = MediaItem.Builder()
            .setUri(asset.uri)
            .setMediaId(clip.id)
            .apply { asset.mimeType?.let(::setMimeType) }
        val pictureEffects = clip.transform.videoEffects() + gradeEffects(clip) + frame.fit()
        return when (asset.kind) {
            MediaKind.IMAGE -> EditedMediaItem.Builder(mediaItem.setImageDurationMs(clip.durationUs / 1_000).build())
                .setFrameRate(frame.frameRate)
                .setEffects(Effects(emptyList(), pictureEffects))
                .build()
            MediaKind.VIDEO -> {
                val trim = MediaItem.ClippingConfiguration.Builder()
                    .setStartPositionUs(clip.sourceStartUs)
                    .setEndPositionUs(clip.sourceEndUs)
                    .build()
                EditedMediaItem.Builder(mediaItem.setClippingConfiguration(trim).build())
                    .setDurationUs(asset.durationUs)
                    .setEffects(Effects(volumeProcessors(clip.volume), frame.thinning() + pictureEffects))
                    .apply {
                        if (clip.speed != 1f) setSpeed(SpeedParameters(ConstantSpeedProvider(clip.speed), true))
                    }
                    .build()
            }
            MediaKind.AUDIO -> null
        }
    }

    /** The clip's colour grade, unless it changes nothing. A look missing from this device is left out. */
    private fun gradeEffects(clip: Clip): List<ColorGradeEffect> =
        if (clip.grade.isIdentity) emptyList() else listOf(ColorGradeEffect(clip.grade, clip.grade.filter?.let(lutSource::lut)))

    /** The frame every clip is letterboxed into: the preview's at no more than [MAX_PREVIEW], or the export's. */
    private fun frameFor(document: ProjectDocument, target: RenderTarget): Frame = when (target) {
        RenderTarget.Preview -> {
            val preview = document.canvas.copy(resolution = minOf(document.canvas.resolution, MAX_PREVIEW))
            Frame(preview.outputWidth, preview.outputHeight, document.canvas.frameRate, thins = false)
        }
        is RenderTarget.Export -> Frame(target.width, target.height, target.frameRate, thins = true)
    }

    /** The size and frame rate a composition is made at; [thins] drops video frames above the rate. */
    private class Frame(val width: Int, val height: Int, val frameRate: Int, val thins: Boolean) {
        fun fit(): Presentation = Presentation.createForWidthAndHeight(width, height, Presentation.LAYOUT_SCALE_TO_FIT)

        /** Only ever lowers the rate: footage at or below it keeps every frame. */
        fun thinning(): List<Effect> =
            if (thins) listOf(FrameDropEffect.createDefaultFrameDropEffect(frameRate.toFloat())) else emptyList()
    }

    private companion object {
        val MAX_PREVIEW = ResolutionPreset.P720
    }
}
