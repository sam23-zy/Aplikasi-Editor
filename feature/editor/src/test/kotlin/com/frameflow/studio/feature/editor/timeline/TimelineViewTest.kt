package com.frameflow.studio.feature.editor.timeline

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pinch
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.model.Clip
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.feature.editor.ClipUi
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** At density 1 a dp is a pixel: 100 dp per second puts one second in 100 px. The playhead is at x = 200. */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w400dp-h500dp-mdpi")
class TimelineViewTest {
    @get:Rule
    val compose = createComposeRule()

    private val calls = mutableListOf<String>()
    private val scrubs = mutableListOf<Long>()

    private fun show(clips: List<ClipUi>, selected: String? = null, playheadUs: Long = 0, dpPerSecond: Float = 100f) {
        compose.setContent {
            var selection by remember { mutableStateOf(selected) }
            FrameflowTheme {
                TimelineView(
                    clips = clips,
                    selectedClipId = selection,
                    playheadUs = playheadUs,
                    durationUs = clips.lastOrNull()?.let { it.startUs + it.durationUs } ?: 0,
                    dpPerSecond = dpPerSecond,
                    onScrub = { scrubs += it },
                    onScrubEnd = { calls += "scrubEnd" },
                    onZoom = { calls += "zoom:$it" },
                    onSelect = {
                        selection = it
                        calls += "select:$it"
                    },
                    onTrim = { id, edge, deltaUs -> calls += "trim:$id:$edge:$deltaUs" },
                    onMove = { id, toIndex -> calls += "move:$id:$toIndex" },
                    onAddMedia = { calls += "add" },
                )
            }
        }
    }

    @Test
    fun tappingAClipSelectsIt_andAgainDeselects() {
        show(packed(video("a", 5), video("b", 3)))

        compose.onNodeWithTag("timeline_clip_a").performClick()
        compose.onNodeWithTag("timeline_clip_a").assertIsSelected()
        compose.onNodeWithTag("timeline_clip_a").performClick()

        compose.onNodeWithTag("timeline_clip_a").assertIsNotSelected()
        assertEquals(listOf("select:a", "select:null"), calls)
    }

    @Test
    fun draggingTheTrackScrubs() {
        show(packed(video("a", 5), video("b", 3)), playheadUs = 2_000_000)

        compose.onNodeWithTag("timeline").performTouchInput {
            down(center)
            moveBy(Offset(-50f, 0f))
            moveBy(Offset(-50f, 0f))
            advanceEventTime(200)
            up()
        }

        assertEquals(3_000_000L, scrubs.last())
        assertEquals(listOf("scrubEnd"), calls)
    }

    @Test
    fun scrubbingStopsAtTheEnds() {
        show(packed(video("a", 5)), playheadUs = 4_500_000)

        compose.onNodeWithTag("timeline").performTouchInput {
            down(center)
            moveBy(Offset(-150f, 0f))
            advanceEventTime(200)
            up()
        }

        assertEquals(5_000_000L, scrubs.last())
    }

    @Test
    fun draggingTheEndHandleTrims() {
        show(packed(video("a", 2, mediaSeconds = 5), video("b", 3)), selected = "a", playheadUs = 1_000_000)

        compose.onNodeWithTag("trim_end_a").performTouchInput {
            down(center)
            moveBy(Offset(25f, 0f))
            moveBy(Offset(25f, 0f))
            up()
        }

        assertEquals(listOf("trim:a:END:500000"), calls)
    }

    @Test
    fun draggingTheStartHandleTrimsTheStart() {
        show(packed(video("a", 4), video("b", 3)), selected = "a", playheadUs = 1_000_000)

        compose.onNodeWithTag("trim_start_a").performTouchInput {
            down(center)
            moveBy(Offset(30f, 0f))
            up()
        }

        assertEquals(listOf("trim:a:START:300000"), calls)
    }

    @Test
    fun trimShowsTheResultWhileDragging() {
        show(packed(video("a", 2, mediaSeconds = 5), video("b", 1)), selected = "a", playheadUs = 1_000_000)
        compose.onNodeWithTag("timeline_clip_a").assertWidthIsEqualTo(200.dp)

        compose.onNodeWithTag("trim_end_a").performTouchInput {
            down(center)
            moveBy(Offset(50f, 0f))
        }
        compose.onNodeWithTag("timeline_clip_a").assertWidthIsEqualTo(250.dp)
        assertTrue(calls.isEmpty())

        compose.onNodeWithTag("trim_end_a").performTouchInput { up() }
        assertEquals(listOf("trim:a:END:500000"), calls)
    }

    @Test
    fun aHandleNearThePlayheadSnaps() {
        // The end of a sits at 2 s; dragged 50 px it reaches 2.5 s, 3 px from the playhead.
        show(packed(video("a", 2, mediaSeconds = 5), video("b", 3)), selected = "a", playheadUs = 2_530_000)

        compose.onNodeWithTag("trim_end_a").performTouchInput {
            down(center)
            moveBy(Offset(25f, 0f))
            moveBy(Offset(25f, 0f))
            up()
        }

        assertEquals(listOf("trim:a:END:530000"), calls)
    }

    @Test
    fun longPressAndDragReorders() {
        show(packed(video("a", 5), video("b", 3)))
        val y = trackCentreY()

        compose.onNodeWithTag("timeline").performTouchInput {
            down(Offset(250f, y))
            advanceEventTime(viewConfiguration.longPressTimeoutMillis + 100)
            moveBy(Offset(150f, 0f))
            moveBy(Offset(150f, 0f))
            moveBy(Offset(150f, 0f))
            up()
        }

        assertEquals(listOf("move:a:1"), calls)
    }

    @Test
    fun pinchZoomsIn() {
        show(packed(video("a", 5)), dpPerSecond = 100f)

        compose.onNodeWithTag("timeline").performTouchInput {
            pinch(
                start0 = center + Offset(-20f, 0f),
                end0 = center + Offset(-120f, 0f),
                start1 = center + Offset(20f, 0f),
                end1 = center + Offset(120f, 0f),
            )
        }

        val zoom = calls.single { it.startsWith("zoom:") }.removePrefix("zoom:").toFloat()
        assertTrue(zoom > 100f, "zoom $zoom")
        assertTrue(calls.none { it.startsWith("select") || it == "scrubEnd" }, calls.toString())
    }

    @Test
    fun addButtonOpensTheGallery() {
        show(packed(video("a", 5)))

        compose.onNodeWithTag("timeline_add").performClick()

        assertEquals(listOf("add"), calls)
    }

    @Test
    fun withoutASavedZoomTheProjectFits() {
        // 8 s in 80% of 400 px: 40 px per second.
        show(packed(video("a", 5), video("b", 3)), dpPerSecond = 0f)

        compose.onNodeWithTag("timeline_clip_a").assertWidthIsEqualTo(200.dp)
    }

    @Test
    fun anOfflineClipHasNoTrimHandles() {
        show(packed(video("a", 5, offline = true)), selected = "a")

        compose.onNodeWithTag("timeline_clip_a").assertIsSelected()
        compose.onNodeWithTag("trim_end_a").assertDoesNotExist()
        compose.onNodeWithTag("trim_start_a").assertDoesNotExist()
    }

    @Test
    fun onlyClipsInViewAreComposed() {
        val clips = packed(*Array(300) { video("c$it", 2) })
        show(clips, playheadUs = 300_000_000)

        val shown = compose.onAllNodes(tagStartsWith("timeline_clip_")).fetchSemanticsNodes().size

        assertTrue(shown in 2..6, "$shown clips composed")
    }

    @Test
    fun aTwoHourClipAtTheClosestZoomMakesOnlyTheFramesInView() {
        show(packed(video("a", 7_200)), playheadUs = 3_600_000_000, dpPerSecond = 2_000f)

        compose.onNodeWithTag("timeline_clip_a").assertExists()
        val frames = compose.onAllNodes(tagStartsWith("timeline_frame")).fetchSemanticsNodes().size

        assertTrue(frames in 1..20, "$frames frames composed")
    }

    private fun trackCentreY(): Float {
        val timeline = compose.onNodeWithTag("timeline").fetchSemanticsNode().boundsInRoot
        val clip = compose.onNodeWithTag("timeline_clip_a").fetchSemanticsNode().boundsInRoot
        return clip.center.y - timeline.top
    }

    private fun tagStartsWith(prefix: String) = SemanticsMatcher("test tag starts with $prefix") {
        it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith(prefix) == true
    }

    private fun video(id: String, seconds: Int, mediaSeconds: Int = seconds, offline: Boolean = false) = ClipUi(
        clip = Clip(id, "asset-$id", startUs = 0, sourceStartUs = 0, sourceEndUs = seconds * 1_000_000L),
        asset = MediaAsset(
            id = "asset-$id",
            uri = "content://media/external/video/media/$id",
            kind = MediaKind.VIDEO,
            displayName = "$id.mp4",
            durationUs = mediaSeconds * 1_000_000L,
        ),
        offline = offline,
    )

    private fun packed(vararg clips: ClipUi): List<ClipUi> {
        var startUs = 0L
        return clips.map { ui -> ui.copy(clip = ui.clip.copy(startUs = startUs)).also { startUs += it.durationUs } }
    }
}
