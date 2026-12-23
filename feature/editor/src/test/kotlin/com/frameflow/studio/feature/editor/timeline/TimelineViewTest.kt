package com.frameflow.studio.feature.editor.timeline

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pinch
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.model.Clip
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.TextClip
import com.frameflow.studio.core.model.TrackKind
import com.frameflow.studio.core.model.Transition
import com.frameflow.studio.core.model.TransitionKind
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
class TimelineViewTest {
    @get:Rule
    val compose = createComposeRule()

    private val calls = mutableListOf<String>()
    private val scrubs = mutableListOf<Long>()

    private fun show(
        clips: List<ClipUi>,
        selected: String? = null,
        playheadUs: Long = 0,
        dpPerSecond: Float = 100f,
        openTransition: String? = null,
    ) = showLanes(clips, listOf(mainLane()), selected, playheadUs, dpPerSecond, openTransition = openTransition)

    private fun showLanes(
        clips: List<ClipUi>,
        lanes: List<LaneUi>,
        selected: String? = null,
        playheadUs: Long = 0,
        dpPerSecond: Float = 100f,
        maxHeight: Dp = Dp.Unspecified,
        openTransition: String? = null,
    ) {
        compose.setContent {
            var selection by remember { mutableStateOf(selected) }
            FrameflowTheme {
                TimelineView(
                    clips = clips,
                    lanes = lanes,
                    waveforms = emptyMap(),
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
                    onMoveItem = { id, startUs, trackId -> calls += "moveItem:$id:$startUs:$trackId" },
                    onTrimItem = { id, edge, deltaUs -> calls += "trimItem:$id:$edge:$deltaUs" },
                    onSetTrackOff = { trackId, off -> calls += "off:$trackId:$off" },
                    onAddMedia = { calls += "add" },
                    onOpenTransition = { calls += "transition:$it" },
                    openTransitionId = openTransition,
                    maxHeight = maxHeight,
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
    fun draggingAnAudioItemMovesItWithSnap() {
        // 0 s is at x = -50, so m1 (0–1 s) lies under x = -50..50. Lifted at 0.9 s and carried
        // 247 px, it would start at 2.47 s, 3 px before the playhead.
        showLanes(packed(video("a", 5)), listOf(mainLane(), lane("a1", TrackKind.AUDIO, song("m1", "a1", 0.0, 1.0))), playheadUs = 2_500_000)
        val y = centreYOf("lane_a1")

        compose.onNodeWithTag("timeline").performTouchInput {
            down(Offset(40f, y))
            advanceEventTime(viewConfiguration.longPressTimeoutMillis + 100)
            moveBy(Offset(100f, 0f))
            moveBy(Offset(100f, 0f))
            moveBy(Offset(47f, 0f))
            up()
        }

        assertEquals(listOf("moveItem:m1:2500000:a1"), calls)
    }

    @Test
    fun draggingOntoAnotherAudioLaneGivesThatTrack() {
        showLanes(
            packed(video("a", 5)),
            listOf(
                mainLane(),
                lane("a1", TrackKind.AUDIO, song("m1", "a1", 0.0, 1.0)),
                lane("a2", TrackKind.AUDIO, song("m2", "a2", 3.0, 1.0)),
            ),
            playheadUs = 2_500_000,
        )
        val from = centreYOf("lane_a1")
        val to = centreYOf("lane_a2")

        compose.onNodeWithTag("timeline").performTouchInput {
            down(Offset(40f, from))
            advanceEventTime(viewConfiguration.longPressTimeoutMillis + 100)
            moveBy(Offset(25f, (to - from) / 2))
            moveBy(Offset(25f, (to - from) / 2))
            up()
        }

        // Half a second later, on the second sound lane.
        assertEquals(listOf("moveItem:m1:500000:a2"), calls)
    }

    @Test
    fun trimHandleIsClampedByTheNeighbour() {
        // m1 plays 0–2 s of a 10 s song, and may grow only until m2 starts at 3 s.
        val m1 = song("m1", "a1", 0.0, 2.0, mediaSeconds = 10.0).copy(trim = TrimRange(0, 3_000_000))
        showLanes(
            packed(video("a", 5)),
            listOf(mainLane(), lane("a1", TrackKind.AUDIO, m1, song("m2", "a1", 3.0, 2.0))),
            selected = "m1",
            playheadUs = 1_000_000,
        )

        compose.onNodeWithTag("trim_end_m1").performTouchInput {
            down(center)
            moveBy(Offset(100f, 0f))
            moveBy(Offset(100f, 0f))
            up()
        }

        assertEquals(listOf("trimItem:m1:END:1000000"), calls)
    }

    @Test
    fun mainTrimSnapsToTheMusicEnd() {
        // a ends at 2 s; dragged 50 px it reaches 2.5 s, 3 px from where the song ends.
        showLanes(
            packed(video("a", 2, mediaSeconds = 5), video("b", 3)),
            listOf(mainLane(), lane("a1", TrackKind.AUDIO, song("m1", "a1", 0.0, 2.53))),
            selected = "a",
            playheadUs = 1_000_000,
        )

        compose.onNodeWithTag("trim_end_a").performTouchInput {
            down(center)
            moveBy(Offset(25f, 0f))
            moveBy(Offset(25f, 0f))
            up()
        }

        assertEquals(listOf("trim:a:END:530000"), calls)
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

    @Test
    fun lanesAppearInScreenOrder() {
        val order = listOf(
            lane("cc", TrackKind.CAPTIONS, caption("q1", 0.0, 1.0)),
            lane("t1", TrackKind.TEXT, title("x1", 0.0, 2.0)),
            mainLane(),
            lane("a1", TrackKind.AUDIO, song("m1", "a1", 0.0, 3.0)),
            lane("a2", TrackKind.AUDIO, song("m2", "a2", 1.0, 1.0)),
        )
        showLanes(packed(video("a", 5)), order)

        val tops = order.map { compose.onNodeWithTag("lane_${it.trackId}").fetchSemanticsNode().boundsInRoot.top }

        assertEquals(tops.sorted(), tops)
        assertEquals(order.size, tops.distinct().size)
        compose.onNodeWithTag("item_x1").assertContentDescriptionEquals("Text, Hello, 0:00 to 0:02")
        compose.onNodeWithTag("item_q1").assertContentDescriptionEquals("Caption, Hello, 0:00 to 0:01")
    }

    @Test
    fun tappingAnAudioItemSelectsIt() {
        showLanes(packed(video("a", 5)), listOf(mainLane(), lane("a1", TrackKind.AUDIO, song("m1", "a1", 0.0, 3.0))), playheadUs = 1_000_000)

        compose.onNodeWithTag("item_m1").performClick()

        compose.onNodeWithTag("item_m1").assertIsSelected()
        assertEquals(listOf("select:m1"), calls)
    }

    @Test
    fun tappingEmptySpaceClearsTheSelection() {
        showLanes(
            packed(video("a", 5)),
            listOf(mainLane(), lane("a1", TrackKind.AUDIO, song("m1", "a1", 0.0, 1.0))),
            selected = "m1",
            playheadUs = 3_000_000,
        )
        val y = centreYOf("lane_a1")

        // 3.5 s on the sound lane: nothing is there.
        compose.onNodeWithTag("timeline").performTouchInput { click(Offset(250f, y)) }

        assertEquals(listOf("select:null"), calls)
    }

    @Test
    fun gutterTogglesTheLane() {
        showLanes(
            packed(video("a", 5)),
            listOf(
                mainLane(),
                lane("a1", TrackKind.AUDIO, song("m1", "a1", 0.0, 3.0)),
                lane("a2", TrackKind.AUDIO, song("m2", "a2", 0.0, 3.0), off = true),
            ),
        )

        compose.onNodeWithTag("gutter_a1").performClick()
        compose.onNodeWithTag("gutter_a2").performClick()

        assertEquals(listOf("off:a1:true", "off:a2:false"), calls)
    }

    @Test
    fun offLaneIsAnnounced() {
        showLanes(
            packed(video("a", 5)),
            listOf(
                lane("t1", TrackKind.TEXT, title("x1", 0.0, 2.0), off = true),
                mainLane(),
                lane("a1", TrackKind.AUDIO, song("m1", "a1", 0.0, 3.0), off = true),
                lane("a2", TrackKind.AUDIO, song("m2", "a2", 0.0, 3.0)),
            ),
        )

        compose.onNodeWithTag("gutter_a1").assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Muted"))
        compose.onNodeWithTag("gutter_t1").assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Hidden"))
        compose.onNodeWithTag("gutter_a2").assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.StateDescription))
    }

    @Test
    fun itemPastTheEndIsDimmed() {
        // The project is 5 s long; the song runs from 3 s to 8 s, the jingle from 1 s to 2 s.
        showLanes(
            packed(video("a", 5)),
            listOf(
                mainLane(),
                lane("a1", TrackKind.AUDIO, song("m1", "a1", 3.0, 5.0)),
                lane("a2", TrackKind.AUDIO, song("m2", "a2", 1.0, 1.0, name = "Jingle")),
            ),
            playheadUs = 4_000_000,
        )

        compose.onNodeWithTag("item_m1").assertContentDescriptionEquals("Audio, Song, 0:03 to 0:08, past the end")
        compose.onNodeWithTag("item_m2").assertContentDescriptionEquals("Audio, Jingle, 0:01 to 0:02")
    }

    @Test
    fun manyLanesScroll() {
        val sound = (1..7).map { lane("a$it", TrackKind.AUDIO, song("m$it", "a$it", 0.0, 3.0)) }
        showLanes(packed(video("a", 5)), listOf(mainLane()) + sound, maxHeight = 200.dp)
        compose.onNodeWithTag("timeline").assertHeightIsEqualTo(200.dp)
        compose.onNodeWithTag("lane_a7").assertIsNotDisplayed()

        compose.onNodeWithTag("timeline").performTouchInput { swipeUp(startY = height - 20f, endY = 30f) }

        compose.onNodeWithTag("lane_a7").assertIsDisplayed()
        // Scrolling the lanes is not scrubbing.
        assertTrue(scrubs.isEmpty(), scrubs.toString())
    }

    private fun centreYOf(tag: String): Float {
        val timeline = compose.onNodeWithTag("timeline").fetchSemanticsNode().boundsInRoot
        return compose.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot.center.y - timeline.top
    }

    @Test
    fun markersOnlyWhereATransitionFits() {
        // At 200 dp per second, with the playhead at 1.6 s, the screen shows 0.6 s to 2.6 s. Clip c
        // is 0.15 s: no transition fits on either side of it.
        show(
            packed(
                shortVideo("a", 1_000_000),
                shortVideo("b", 500_000, Transition(TransitionKind.DISSOLVE, 200_000)),
                shortVideo("c", 150_000),
                shortVideo("d", 1_000_000),
                shortVideo("e", 1_000_000),
            ),
            playheadUs = 1_600_000,
            dpPerSecond = 200f,
        )

        compose.onNodeWithTag("boundary_b").assertIsDisplayed().assertContentDescriptionEquals("Transition: Dissolve")
        compose.onNodeWithTag("boundary_e").assertIsDisplayed().assertContentDescriptionEquals("Transition: None")
        for (id in listOf("a", "c", "d")) compose.onNodeWithTag("boundary_$id").assertDoesNotExist()
    }

    @Test
    fun tappingAMarkerOpensTheTransition() {
        show(packed(video("a", 5), video("b", 3)), playheadUs = 4_000_000)

        compose.onNodeWithTag("boundary_b").performClick()

        assertEquals(listOf("transition:b"), calls)
    }

    @Test
    fun theOpenTransitionsMarkerIsSelected() {
        show(packed(video("a", 2), video("b", 2), video("c", 2)), playheadUs = 3_000_000, openTransition = "c")

        compose.onNodeWithTag("boundary_c").assertIsSelected()
        compose.onNodeWithTag("boundary_b").assertIsNotSelected()
    }

    @Test
    fun theSelectedClipsEdgesHaveItsHandlesNotMarkers() {
        // At 50 dp per second the boundaries are at x = 150, 250 and 350.
        show(packed(video("a", 2), video("b", 2), video("c", 2), video("d", 2)), selected = "b", playheadUs = 3_000_000, dpPerSecond = 50f)

        compose.onNodeWithTag("boundary_b").assertDoesNotExist()
        compose.onNodeWithTag("boundary_c").assertDoesNotExist()
        compose.onNodeWithTag("boundary_d").assertIsDisplayed()
    }

    private fun mainLane() = LaneUi(trackId = "main", kind = TrackKind.MAIN, off = false, items = emptyList())

    private fun lane(id: String, kind: TrackKind, vararg items: LaneItemUi, off: Boolean = false) =
        LaneUi(trackId = id, kind = kind, off = off, items = items.toList())

    private fun song(
        id: String,
        trackId: String,
        startSeconds: Double,
        seconds: Double,
        name: String = "Song",
        mediaSeconds: Double = seconds,
    ): LaneItemUi {
        val startUs = (startSeconds * 1_000_000).toLong()
        val durationUs = (seconds * 1_000_000).toLong()
        val asset = MediaAsset(
            id = "asset-$id",
            uri = "file:///sounds/$id.m4a",
            kind = MediaKind.AUDIO,
            displayName = "$name.m4a",
            durationUs = (mediaSeconds * 1_000_000).toLong(),
            hasAudio = true,
        )
        return LaneItemUi(
            id = id,
            trackId = trackId,
            startUs = startUs,
            durationUs = durationUs,
            label = name,
            clip = Clip(id, asset.id, startUs = startUs, sourceStartUs = 0, sourceEndUs = durationUs),
            asset = asset,
            text = null,
            offline = false,
            trim = TrimRange(0, startUs + durationUs),
        )
    }

    private fun title(id: String, startSeconds: Double, seconds: Double) = words(id, "t1", startSeconds, seconds)

    private fun caption(id: String, startSeconds: Double, seconds: Double) = words(id, "cc", startSeconds, seconds)

    private fun words(id: String, trackId: String, startSeconds: Double, seconds: Double): LaneItemUi {
        val text = TextClip(id, startUs = (startSeconds * 1_000_000).toLong(), durationUs = (seconds * 1_000_000).toLong(), text = "Hello")
        return LaneItemUi(
            id = id,
            trackId = trackId,
            startUs = text.startUs,
            durationUs = text.durationUs,
            label = text.text,
            clip = null,
            asset = null,
            text = text,
            offline = false,
            trim = TrimRange(0, text.endUs),
        )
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

    private fun shortVideo(id: String, durationUs: Long, transition: Transition? = null) = video(id, seconds = 10).let { ui ->
        ui.copy(clip = ui.clip.copy(sourceEndUs = durationUs, transitionIn = transition))
    }

    /** Back to back, each clip overlapping the one before by its transition. */
    private fun packed(vararg clips: ClipUi): List<ClipUi> {
        var endUs = 0L
        return clips.mapIndexed { index, ui ->
            val startUs = if (index == 0) 0L else endUs - (ui.clip.transitionIn?.durationUs ?: 0L)
            ui.copy(clip = ui.clip.copy(startUs = startUs)).also { endUs = startUs + it.durationUs }
        }
    }
}
