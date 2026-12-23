package com.frameflow.studio.feature.editor.timeline

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.model.Clip
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.TextClip
import com.frameflow.studio.core.model.TrackKind
import com.frameflow.studio.core.model.TrimRange
import com.frameflow.studio.feature.editor.ClipUi
import com.frameflow.studio.feature.editor.LaneItemUi
import com.frameflow.studio.feature.editor.LaneUi
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** At density 1 a dp is a pixel: 100 dp per second puts one second in 100 px. The playhead is at x = 200. */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w400dp-h500dp-mdpi")
class TimelineKeyframesTest {
    @get:Rule
    val compose = createComposeRule()

    private val calls = mutableListOf<String>()
    private val scrubs = mutableListOf<Long>()

    private fun show(lanes: List<LaneUi>, selected: String?, keyframeTimesUs: List<Long>, playheadUs: Long = 2_000_000) {
        compose.setContent {
            FrameflowTheme {
                TimelineView(
                    clips = listOf(video),
                    lanes = lanes,
                    waveforms = emptyMap(),
                    selectedClipId = selected,
                    playheadUs = playheadUs,
                    durationUs = 5_000_000,
                    dpPerSecond = 100f,
                    onScrub = { scrubs += it },
                    onScrubEnd = { calls += "scrubEnd" },
                    onZoom = {},
                    onSelect = { calls += "select:$it" },
                    onTrim = { _, _, _ -> },
                    onMove = { _, _ -> },
                    onMoveItem = { _, _, _ -> },
                    onTrimItem = { _, _, _ -> },
                    onSetTrackOff = { _, _ -> },
                    onAddMedia = {},
                    onOpenTransition = {},
                    keyframeTimesUs = keyframeTimesUs,
                )
            }
        }
    }

    private fun bounds(tag: String): Rect = compose.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot

    @Test
    fun diamondsAreDrawnOnTheSelectedItem() {
        show(listOf(mainLane), selected = "a", keyframeTimesUs = listOf(1_000_000, 3_000_000))

        val timeline = bounds("timeline")
        val block = bounds("timeline_clip_a")
        // 1 s before the playhead is 100 px left of it; 1 s after, 100 px right.
        assertEquals(100f, bounds("keyframe_1000000").center.x - timeline.left, 1f)
        assertEquals(300f, bounds("keyframe_3000000").center.x - timeline.left, 1f)
        for (tag in listOf("keyframe_1000000", "keyframe_3000000")) {
            val diamond = bounds(tag)
            assertTrue(diamond.center.y in block.top..block.bottom, "$tag on the block: $diamond in $block")
            assertEquals(8f, diamond.width, 0.5f)
        }
    }

    @Test
    fun diamondsAreDrawnOnASelectedTitle() {
        val title = LaneItemUi(
            id = "t1",
            trackId = "x1",
            startUs = 1_000_000,
            durationUs = 3_000_000,
            label = "Hello",
            clip = null,
            asset = null,
            text = TextClip("t1", 1_000_000, 3_000_000, "Hello"),
            offline = false,
            trim = TrimRange(0, 10_000_000),
        )
        show(listOf(LaneUi(trackId = "x1", kind = TrackKind.TEXT, off = false, items = listOf(title)), mainLane), selected = "t1", keyframeTimesUs = listOf(2_500_000))

        val diamond = bounds("keyframe_2500000")
        val block = bounds("item_t1")
        assertEquals(250f, diamond.center.x - bounds("timeline").left, 1f)
        assertTrue(diamond.center.y in block.top..block.bottom, "$diamond in $block")
    }

    @Test
    fun noDiamondsWithoutASelection() {
        show(listOf(mainLane), selected = null, keyframeTimesUs = emptyList())

        compose.onNodeWithTag("keyframe_1000000").assertDoesNotExist()
    }

    @Test
    fun tappingADiamondSeeksToIt() {
        show(listOf(mainLane), selected = "a", keyframeTimesUs = listOf(1_000_000))
        val timeline = bounds("timeline")
        val diamond = bounds("keyframe_1000000")

        // A little to its side still lands on it.
        compose.onNodeWithTag("timeline").performTouchInput {
            click(Offset(diamond.center.x - timeline.left + 8f, diamond.center.y - timeline.top))
        }

        assertEquals(listOf(1_000_000L), scrubs)
        assertEquals(listOf("scrubEnd"), calls, "the clip stays selected")
    }

    @Test
    fun talkBackGoesToADiamond() {
        show(listOf(mainLane), selected = "a", keyframeTimesUs = listOf(1_000_000))

        compose.onNodeWithTag("keyframe_1000000")
            .assertContentDescriptionEquals("Keyframe at 0:01")
            .performSemanticsAction(SemanticsActions.OnClick)

        assertEquals(listOf(1_000_000L), scrubs)
        assertEquals(listOf("scrubEnd"), calls)
    }

    private val mainLane = LaneUi(trackId = "main", kind = TrackKind.MAIN, off = false, items = emptyList())

    private val video = ClipUi(
        clip = Clip("a", "asset-a", startUs = 0, sourceStartUs = 0, sourceEndUs = 5_000_000),
        asset = MediaAsset(
            id = "asset-a",
            uri = "content://media/external/video/media/1",
            kind = MediaKind.VIDEO,
            displayName = "a.mp4",
            durationUs = 5_000_000,
        ),
        offline = false,
    )
}
