package com.frameflow.studio.feature.editor

import com.frameflow.studio.core.model.Clip
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.TrackKind
import com.frameflow.studio.core.model.TrimRange
import kotlin.test.assertEquals
import org.junit.Test

class EditorToolbarTest {
    @Test
    fun nothingSelected_offersOverlayAfterAdd() {
        assertEquals(
            listOf(Tool.SPLIT, Tool.ADD, Tool.OVERLAY, Tool.AUDIO, Tool.TEXT, Tool.CAPTIONS, Tool.RATIO),
            toolsFor(selection = null),
        )
    }

    @Test
    fun overlayPhoto_toolsAreSplitOpacityKeyMaskCropAdjustFiltersEffectsDuplicateDelete() {
        assertEquals(
            listOf(Tool.SPLIT, Tool.OPACITY, Tool.CHROMA_KEY, Tool.MASK, Tool.CROP, Tool.ADJUST, Tool.FILTERS, Tool.EFFECTS, Tool.DUPLICATE, Tool.DELETE),
            toolsFor(overlay(photo())),
        )
    }

    @Test
    fun overlayVideo_toolsAddSpeedVolumeAndExtract() {
        assertEquals(
            listOf(
                Tool.SPLIT, Tool.SPEED, Tool.VOLUME, Tool.OPACITY, Tool.CHROMA_KEY, Tool.MASK, Tool.CROP, Tool.ADJUST, Tool.FILTERS,
                Tool.EFFECTS,
                Tool.EXTRACT_AUDIO, Tool.DUPLICATE, Tool.DELETE,
            ),
            toolsFor(overlay(video(sound = true))),
        )
        assertEquals(
            listOf(Tool.SPLIT, Tool.SPEED, Tool.OPACITY, Tool.CHROMA_KEY, Tool.MASK, Tool.CROP, Tool.ADJUST, Tool.FILTERS, Tool.EFFECTS, Tool.DUPLICATE, Tool.DELETE),
            toolsFor(overlay(video(sound = false))),
            "no sound: no Volume or Extract audio",
        )
        assertEquals(
            listOf(
                Tool.SPLIT, Tool.SPEED, Tool.VOLUME, Tool.OPACITY, Tool.CHROMA_KEY, Tool.MASK, Tool.CROP, Tool.ADJUST, Tool.FILTERS,
                Tool.EFFECTS,
                Tool.DUPLICATE, Tool.DELETE,
            ),
            toolsFor(overlay(video(sound = true), volume = 0f)),
            "a silenced video has no sound to extract",
        )
    }

    @Test
    fun offlineOverlay_onlyRelinksOrDeletes() {
        assertEquals(listOf(Tool.RELINK, Tool.DELETE), toolsFor(overlay(video(sound = true), offline = true)))
    }

    private fun video(sound: Boolean) =
        MediaAsset("a1", "content://media/external/video/media/1", MediaKind.VIDEO, "VID_1.mp4", durationUs = 4_000_000, width = 1920, height = 1080, hasAudio = sound)

    private fun photo() = MediaAsset("a2", "content://media/external/images/media/2", MediaKind.IMAGE, "IMG_2.jpg", width = 3000, height = 4000)

    private fun overlay(asset: MediaAsset, volume: Float = 1f, offline: Boolean = false): Selection {
        val clip = Clip("o1", asset.id, startUs = 1_000_000, sourceStartUs = 0, sourceEndUs = 3_000_000, volume = volume)
        val item = LaneItemUi("o1", "v1", clip.startUs, clip.durationUs, "VID_1", clip, asset, text = null, offline = offline, trim = TrimRange(0, 10_000_000))
        return Selection.LaneClip(item, TrackKind.OVERLAY)
    }
}
