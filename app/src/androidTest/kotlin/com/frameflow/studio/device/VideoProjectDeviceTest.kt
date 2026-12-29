package com.frameflow.studio.device

import android.os.SystemClock
import android.provider.MediaStore
import android.util.Log
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import com.frameflow.studio.core.ui.TestTags
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs
import com.frameflow.studio.feature.editor.R as EditorR

/** A video project made from two picked clips: its order, playback, surviving recreation and rotation, and its export. */
@RunWith(AndroidJUnit4::class)
class VideoProjectDeviceTest {
    @get:Rule(order = 0)
    val permissions = AppDevice.permissions()

    @get:Rule(order = 1)
    val compose = appComposeRule()

    private val media = AppDevice.seedMedia()

    @Test
    fun twoPickedClipsShowTheirOrderAndOpenTheEditor() {
        // pickInGallery checks that clip A shows number 1 and clip B number 2.
        compose.newVideoProject(media)
        compose.waitFor(tagStartsWith("timeline_clip_"))
        assertEquals(2, compose.timelineClipCount())
    }

    /** The editor opens paused, showing the project's first frame rather than black. */
    @Test
    fun theEditorShowsTheFirstFrameBeforePlaying() {
        compose.newVideoProject(media)
        compose.waitForPreview()
        compose.waitForStagePicture()
    }

    /**
     * Play, tapped as soon as the editor offers it, holds while the preview is still being made
     * ready, and plays from its first picture on: two seconds from then move the playhead by about
     * two seconds. A busy phone can take a second or two to make the preview ready; that time is
     * not playing, and is not counted.
     */
    @Test
    fun playingMovesThePlayhead() {
        compose.newVideoProject(media)
        compose.waitForPreview()
        compose.onNodeWithTag(TestTags.EDITOR_PLAY).performClick()
        compose.waitForStagePicture()
        // The editor's time as it is now: on the screen it moves only with the test's clock, and on
        // a busy emulator the stage wait's last look at the screen can take a second or two.
        compose.passTime(PLAYHEAD_STEP_MS)
        val before = compose.runWithoutImplicitWait { compose.playheadSeconds() }
        val seen = keepPlaying(PLAY_MS)
        val rise = compose.playheadSeconds() - before
        if (rise !in 1.0..3.0) logThisProcess("playingMovesThePlayhead")
        assertTrue(
            "The playhead moved $rise s in ${PLAY_MS / 1000} s of playing from the first picture; every $PLAYHEAD_STEP_MS ms: $seen",
            rise in 1.0..3.0,
        )
    }

    @Test
    fun recreationKeepsTheClipsAndThePlayhead() {
        compose.newVideoProject(media)
        compose.waitForPreview()
        playFor(PLAY_MS)
        val before = compose.playheadSeconds()

        compose.activityRule.scenario.recreate()
        compose.waitFor(hasTestTag(TIMELINE), PROJECT_MS)
        compose.waitForPreview()

        assertEquals(2, compose.timelineClipCount())
        val after = compose.playheadSeconds()
        assertTrue("The playhead was at $before s and is at $after s after recreation", abs(after - before) <= 0.5)
    }

    @Test
    fun aRealRotationKeepsTheProject() {
        compose.newVideoProject(media)
        compose.waitFor(tagStartsWith("timeline_clip_"))
        val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
        try {
            device.setOrientationLandscape()
            device.waitForIdle()
            compose.waitForIdle()
            device.setOrientationNatural()
            device.waitForIdle()
        } finally {
            device.unfreezeRotation()
        }
        compose.waitFor(hasTestTag(TIMELINE), PROJECT_MS)
        compose.waitFor(tagStartsWith("timeline_clip_"))
        assertEquals(2, compose.timelineClipCount())
    }

    @Test
    fun exportFromTheEditorSavesAVideoOfTheProjectsLength() {
        compose.newVideoProject(media)
        compose.waitForPreview()
        val startedS = System.currentTimeMillis() / 1000

        compose.onNode(hasContentDescription(AppDevice.str(EditorR.string.editor_export)) and hasClickAction()).performClick()
        compose.waitFor(hasTestTag(TestTags.EXPORT_START))
        compose.onNodeWithTag(TestTags.EXPORT_START).performClick()
        compose.waitFor(hasTestTag(TestTags.EXPORT_SAVED), EXPORT_MS)

        val saved = newVideos(startedS)
        assertEquals("Videos added since the export started: $saved", 1, saved.size)
        val durationMs = saved.single().second
        assertTrue("The export is $durationMs ms; the two clips are 12,000 ms", abs(durationMs - 12_000) <= 200)
    }

    /** Taps Play, then lets the preview play for [ms] and pauses it ([keepPlaying]). */
    private fun playFor(ms: Long): List<String> {
        compose.onNodeWithTag(TestTags.EDITOR_PLAY).performClick()
        return keepPlaying(ms)
    }

    /**
     * Lets the preview play for [ms], then pauses it. Returns what the editor showed every quarter
     * second meanwhile, so a run that falls behind shows how: starting late, running slow or stopping.
     */
    private fun keepPlaying(ms: Long): List<String> {
        val start = SystemClock.elapsedRealtime()
        val seen = mutableListOf<String>()
        while (SystemClock.elapsedRealtime() - start < ms) {
            compose.passTime(minOf(PLAYHEAD_STEP_MS, ms - (SystemClock.elapsedRealtime() - start)).coerceAtLeast(0))
            seen += compose.previewWhilePlaying()
        }
        compose.tapWhilePlaying(hasTestTag(TestTags.EDITOR_PLAY))
        Log.w("FfDiag", "playhead every $PLAYHEAD_STEP_MS ms while playing: $seen")
        compose.waitForIdle()
        // The player says where it stopped a moment after pausing.
        SystemClock.sleep(SETTLE_MS)
        return seen
    }

    /** The videos MediaStore holds that were added from [sinceS] on, as (id, duration in ms); waits for their length to be read. */
    private fun newVideos(sinceS: Long): List<Pair<Long, Long>> {
        val resolver = AppDevice.target.contentResolver
        val collection = MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        val deadline = SystemClock.uptimeMillis() + SCAN_MS
        while (true) {
            val rows = resolver.query(
                collection,
                arrayOf(MediaStore.Video.Media._ID, MediaStore.Video.Media.DURATION),
                "${MediaStore.Video.Media.DATE_ADDED} >= ?",
                arrayOf(sinceS.toString()),
                null,
            )?.use { cursor ->
                buildList {
                    while (cursor.moveToNext()) add(cursor.getLong(0) to cursor.getLong(1))
                }
            }.orEmpty()
            if ((rows.isNotEmpty() && rows.all { it.second > 0 }) || SystemClock.uptimeMillis() > deadline) return rows
            SystemClock.sleep(500)
        }
    }

    private companion object {
        const val PLAY_MS = 2_000L
        const val SETTLE_MS = 300L
        const val PLAYHEAD_STEP_MS = 250L
        const val EXPORT_MS = 180_000L
        const val SCAN_MS = 15_000L
    }
}
