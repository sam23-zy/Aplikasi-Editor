package com.frameflow.studio.feature.editor

import com.frameflow.studio.core.model.Clip
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.OwnedMedia
import com.frameflow.studio.core.model.ReverseSource
import com.frameflow.studio.core.model.ShapeKind
import com.frameflow.studio.core.model.ShapeSpec
import com.frameflow.studio.core.model.TrackKind
import com.frameflow.studio.core.model.TrimRange
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.junit.Test

class EditorToolbarTest {
    @Test
    fun nothingSelected_offersOverlayAfterAdd() {
        assertEquals(
            listOf(Tool.SPLIT, Tool.ADD, Tool.OVERLAY, Tool.AUDIO, Tool.TEXT, Tool.CAPTIONS, Tool.STICKERS, Tool.SHAPES, Tool.FRAMES, Tool.BACKGROUNDS, Tool.RATIO),
            toolsFor(selection = null),
        )
    }

    @Test
    fun overlayPhoto_toolsAreSplitOpacityKeyMaskCutOutCropAdjustFiltersEffectsDuplicateDelete() {
        assertEquals(
            listOf(
                Tool.SPLIT, Tool.OPACITY, Tool.CHROMA_KEY, Tool.MASK, Tool.CUT_OUT, Tool.CROP, Tool.ADJUST, Tool.FILTERS, Tool.EFFECTS,
                Tool.DUPLICATE, Tool.DELETE,
            ),
            toolsFor(overlay(photo())),
        )
    }

    @Test
    fun photoOverlaysOfferCutOut() {
        val tools = toolsFor(overlay(photo()))
        assertEquals(tools.indexOf(Tool.MASK) + 1, tools.indexOf(Tool.CUT_OUT), "after Mask: $tools")
        assertEquals("cut_out", Tool.CUT_OUT.tag)
        assertEquals(R.string.editor_tool_cut_out, Tool.CUT_OUT.label)
    }

    @Test
    fun artAndCutOutsDoNotOfferCutOut() {
        val art = listOf(
            OwnedMedia.stickerUri("heart"),
            OwnedMedia.shapeUri(ShapeSpec(ShapeKind.CIRCLE, argb = 0xFFFFFFFF.toInt(), filled = true)),
            OwnedMedia.projectUri("cutout-cut-a2.png"),
        )
        for (uri in art) {
            val tools = toolsFor(overlay(photo().copy(uri = uri)))
            assertFalse(Tool.CUT_OUT in tools, "$uri: $tools")
            assertTrue(Tool.MASK in tools, "the other photo tools stay: $tools")
        }
    }

    @Test
    fun videoOverlaysDoNotOfferCutOut() {
        assertFalse(Tool.CUT_OUT in toolsFor(overlay(video(sound = true))))
        assertFalse(Tool.CUT_OUT in toolsFor(main(photo())), "a main clip fills the frame, with nothing behind it to show")
        assertFalse(Tool.CUT_OUT in toolsFor(overlay(photo(), offline = true)))
    }

    @Test
    fun overlayVideo_toolsAddSpeedVolumeReverseAndExtract() {
        assertEquals(
            listOf(
                Tool.SPLIT, Tool.SPEED, Tool.VOLUME, Tool.OPACITY, Tool.CHROMA_KEY, Tool.MASK, Tool.CROP, Tool.ADJUST, Tool.FILTERS,
                Tool.EFFECTS, Tool.REVERSE,
                Tool.EXTRACT_AUDIO, Tool.DUPLICATE, Tool.DELETE,
            ),
            toolsFor(overlay(video(sound = true))),
        )
        assertEquals(
            listOf(
                Tool.SPLIT, Tool.SPEED, Tool.OPACITY, Tool.CHROMA_KEY, Tool.MASK, Tool.CROP, Tool.ADJUST, Tool.FILTERS, Tool.EFFECTS,
                Tool.REVERSE, Tool.DUPLICATE, Tool.DELETE,
            ),
            toolsFor(overlay(video(sound = false))),
            "no sound: no Volume or Extract audio",
        )
        assertEquals(
            listOf(
                Tool.SPLIT, Tool.SPEED, Tool.VOLUME, Tool.OPACITY, Tool.CHROMA_KEY, Tool.MASK, Tool.CROP, Tool.ADJUST, Tool.FILTERS,
                Tool.EFFECTS, Tool.REVERSE,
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

    @Test
    fun mainVideo_offersFreezeAndReverse() {
        assertEquals(
            listOf(
                Tool.SPLIT, Tool.SCENES, Tool.SPEED, Tool.VOLUME, Tool.EXTRACT_AUDIO, Tool.REPLACE, Tool.TRANSFORM, Tool.CROP, Tool.ADJUST,
                Tool.FILTERS, Tool.EFFECTS, Tool.FREEZE, Tool.REVERSE, Tool.DUPLICATE, Tool.DELETE,
            ),
            toolsFor(main(video(sound = true))),
        )
        assertEquals(
            listOf(
                Tool.SPLIT, Tool.SCENES, Tool.SPEED, Tool.REPLACE, Tool.TRANSFORM, Tool.CROP, Tool.ADJUST, Tool.FILTERS, Tool.EFFECTS, Tool.FREEZE,
                Tool.REVERSE, Tool.DUPLICATE, Tool.DELETE,
            ),
            toolsFor(main(video(sound = false))),
        )
    }

    @Test
    fun mainPhoto_replacesAfterDuration_andAnOfflineClipIsRelinked() {
        assertEquals(
            listOf(
                Tool.SPLIT, Tool.DURATION, Tool.REPLACE, Tool.TRANSFORM, Tool.CROP, Tool.ADJUST, Tool.FILTERS, Tool.EFFECTS, Tool.DUPLICATE,
                Tool.DELETE,
            ),
            toolsFor(main(photo())),
        )
        // Relink finds the missing file; Replace is for media that plays.
        assertEquals(listOf(Tool.RELINK, Tool.DELETE), toolsFor(main(video(sound = true), offline = true)))
        assertTrue(Tool.REPLACE !in toolsFor(overlay(video(sound = true))), "an overlay is changed in the gallery's Overlay")
    }

    @Test
    fun freeze_isEnabledOnlyWhenItCanAct() {
        // The view model says when: on the selected clip's own part, outside a transition.
        val state = EditorUiState(canSplit = true, canReverse = true)
        assertFalse(Tool.FREEZE.isEnabledIn(state))
        assertTrue(Tool.FREEZE.isEnabledIn(state.copy(canFreeze = true)))
    }

    @Test
    fun reverse_isEnabledOnlyWhenItCanAct() {
        val state = EditorUiState(canSplit = true, canFreeze = true)
        assertFalse(Tool.REVERSE.isEnabledIn(state))
        assertTrue(Tool.REVERSE.isEnabledIn(state.copy(canReverse = true)))
        assertFalse(Tool.SPLIT.isEnabledIn(EditorUiState()), "Split as before")
        assertTrue(Tool.EFFECTS.isEnabledIn(EditorUiState()))
    }

    @Test
    fun reverse_isHiddenOverSixtySeconds() {
        val long = video(sound = false).copy(durationUs = 90_000_000)
        assertTrue(Tool.REVERSE !in toolsFor(main(long, sourceEndUs = 60_000_001)))
        assertTrue(Tool.REVERSE in toolsFor(main(long, sourceEndUs = 60_000_000)), "60 s exactly can be")
        assertTrue(Tool.REVERSE !in toolsFor(overlay(long, sourceEndUs = 61_000_000)))
        val reversed = main(long, sourceEndUs = 61_000_000, reversedFrom = ReverseSource("a0", 0, 61_000_000))
        assertTrue(Tool.REVERSE in toolsFor(reversed), "a reversed clip can always go back")
    }

    @Test
    fun scenesToolOnlyForLongOnlineVideos() {
        val tools = toolsFor(main(video(sound = true)))
        assertEquals(Tool.SCENES, tools[tools.indexOf(Tool.SPLIT) + 1], "next to Split")
        assertTrue(Tool.SCENES in toolsFor(main(video(sound = false), sourceEndUs = 1_000_000)), "1 s exactly can be")
        assertTrue(Tool.SCENES !in toolsFor(main(video(sound = false), sourceEndUs = 999_999)))
        assertTrue(Tool.SCENES !in toolsFor(main(video(sound = false), sourceEndUs = 3_000_000, speed = 4f)), "3 s at 4x is 0.75 s long")
        assertTrue(Tool.SCENES !in toolsFor(main(photo())))
        assertTrue(Tool.SCENES !in toolsFor(main(video(sound = true), offline = true)))
        assertTrue(Tool.SCENES !in toolsFor(overlay(video(sound = true))), "main-track clips only")
        assertTrue(Tool.SCENES.isEnabledIn(EditorUiState()))
    }

    @Test
    fun overlayVideo_offersReverseNotFreeze() {
        val tools = toolsFor(overlay(video(sound = true)))
        assertTrue(Tool.REVERSE in tools)
        assertTrue(Tool.FREEZE !in tools, "a frozen frame goes on the main track")
    }

    @Test
    fun photos_offerNeither() {
        for (tools in listOf(toolsFor(main(photo())), toolsFor(overlay(photo())))) {
            assertTrue(Tool.FREEZE !in tools && Tool.REVERSE !in tools, tools.toString())
        }
        assertEquals(listOf(Tool.RELINK, Tool.DELETE), toolsFor(main(video(sound = true), offline = true)))
    }

    private fun video(sound: Boolean) =
        MediaAsset("a1", "content://media/external/video/media/1", MediaKind.VIDEO, "VID_1.mp4", durationUs = 4_000_000, width = 1920, height = 1080, hasAudio = sound)

    private fun photo() = MediaAsset("a2", "content://media/external/images/media/2", MediaKind.IMAGE, "IMG_2.jpg", width = 3000, height = 4000)

    private fun main(
        asset: MediaAsset,
        sourceEndUs: Long = 3_000_000,
        reversedFrom: ReverseSource? = null,
        offline: Boolean = false,
        speed: Float = 1f,
    ): Selection {
        val clip = Clip("c1", asset.id, startUs = 0, sourceStartUs = 0, sourceEndUs = sourceEndUs, speed = speed, reversedFrom = reversedFrom)
        return Selection.MainClip(ClipUi(clip, asset, offline))
    }

    private fun overlay(asset: MediaAsset, volume: Float = 1f, offline: Boolean = false, sourceEndUs: Long = 3_000_000): Selection {
        val clip = Clip("o1", asset.id, startUs = 1_000_000, sourceStartUs = 0, sourceEndUs = sourceEndUs, volume = volume)
        val item = LaneItemUi("o1", "v1", clip.startUs, clip.durationUs, "VID_1", clip, asset, text = null, offline = offline, trim = TrimRange(0, 10_000_000))
        return Selection.LaneClip(item, TrackKind.OVERLAY)
    }
}
