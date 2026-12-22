package com.frameflow.studio.core.media.preview

import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.SpeedParameters
import androidx.media3.common.util.ExperimentalApi
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.Presentation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import com.frameflow.studio.core.media.color.LutSource
import com.frameflow.studio.core.media.gl.ColorGradeEffect
import com.frameflow.studio.core.model.Canvas
import com.frameflow.studio.core.model.Clip
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.ProjectDocument
import com.frameflow.studio.core.model.ResolutionPreset
import javax.inject.Inject

/**
 * Turns a project's main track into the Media3 [Composition] the preview plays (and that
 * export will render in a later phase). Clips keep their trims; photos last as long as their
 * clip; every clip is fitted into the project's canvas.
 */
// SpeedParameters is marked experimental; its behaviour is pinned by the emulator export tests.
@OptIn(UnstableApi::class, ExperimentalApi::class)
class CompositionFactory @Inject constructor(private val lutSource: LutSource) {

    /**
     * The composition for [document], leaving out clips whose asset is in [offlineAssetIds];
     * null when nothing is left to play, so the player is never handed an empty composition.
     */
    fun build(document: ProjectDocument, offlineAssetIds: Set<String>): Composition? {
        val track = document.timeline.mainTrack ?: return null
        val fit = fitToCanvas(document.canvas)
        val items = track.clips
            .sortedBy { it.startUs }
            .mapNotNull { clip ->
                val asset = document.asset(clip.assetId) ?: return@mapNotNull null
                if (asset.id in offlineAssetIds) return@mapNotNull null
                editedItem(clip, asset, document.canvas, fit)
            }
        if (items.isEmpty()) return null
        // Effects work on SDR pictures: HDR clips are tone-mapped first, on the GPU, which the
        // preview player supports too.
        return Composition.Builder(EditedMediaItemSequence.withAudioAndVideoFrom(items))
            .setHdrMode(Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_OPEN_GL)
            .build()
    }

    /**
     * One clip: its trim, speed (pitch kept) and volume, then its own picture effects (rotate,
     * flip, crop), its colour, and the fit into the canvas.
     */
    private fun editedItem(clip: Clip, asset: MediaAsset, canvas: Canvas, fit: Presentation): EditedMediaItem? {
        val mediaItem = MediaItem.Builder()
            .setUri(asset.uri)
            .setMediaId(clip.id)
            .apply { asset.mimeType?.let(::setMimeType) }
        val videoEffects = clip.transform.videoEffects() + gradeEffects(clip) + fit
        return when (asset.kind) {
            MediaKind.IMAGE -> EditedMediaItem.Builder(mediaItem.setImageDurationMs(clip.durationUs / 1_000).build())
                .setFrameRate(canvas.frameRate)
                .setEffects(Effects(emptyList(), videoEffects))
                .build()
            MediaKind.VIDEO -> {
                val trim = MediaItem.ClippingConfiguration.Builder()
                    .setStartPositionUs(clip.sourceStartUs)
                    .setEndPositionUs(clip.sourceEndUs)
                    .build()
                EditedMediaItem.Builder(mediaItem.setClippingConfiguration(trim).build())
                    .setDurationUs(asset.durationUs)
                    .setEffects(Effects(volumeProcessors(clip.volume), videoEffects))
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

    /** Letterboxes each clip into the canvas, at no more than [MAX_PREVIEW] to keep preview light. */
    private fun fitToCanvas(canvas: Canvas): Presentation {
        val preview = canvas.copy(resolution = minOf(canvas.resolution, MAX_PREVIEW))
        return Presentation.createForWidthAndHeight(
            preview.outputWidth,
            preview.outputHeight,
            Presentation.LAYOUT_SCALE_TO_FIT,
        )
    }

    private companion object {
        val MAX_PREVIEW = ResolutionPreset.P720
    }
}
