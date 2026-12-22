package com.frameflow.studio.core.media.device

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.media.ImageReader
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.DebugTraceUtil
import androidx.media3.transformer.Composition
import androidx.media3.transformer.CompositionPlayer
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.frameflow.studio.core.media.preview.ProjectPreviewPlayer
import com.frameflow.studio.core.media.render.ClockSequence
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.Transition
import com.frameflow.studio.core.model.TransitionKind
import com.frameflow.studio.core.model.setTransition
import org.junit.After
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith

/**
 * A diagnosis, not a check: which shapes of multi-sequence composition the preview plays to their
 * end. It always fails so that its findings reach the CI log.
 */
@OptIn(UnstableApi::class)
@RunWith(AndroidJUnit4::class)
class PreviewEndDiagnosisTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val frameThread = HandlerThread("diagnosis-frames").apply { start() }
    private val frames = ImageReader.newInstance(640, 480, PixelFormat.RGBA_8888, 3).apply {
        setOnImageAvailableListener({ it.acquireLatestImage()?.close() }, Handler(frameThread.looper))
    }

    @After
    fun tearDown() {
        frames.close()
        frameThread.quitSafely()
    }

    @Test
    fun whichCompositionsEndInPreview() {
        val red = TestMedia.solidVideo(context, Color.RED, "red")
        val blue = TestMedia.solidVideo(context, Color.BLUE, "blue", toneHz = 440.0)
        val app = run {
            val clips = listOf(DeviceMedia.wholeClip(red, "c1"), DeviceMedia.wholeClip(blue, "c2"))
            val document = DeviceMedia.project(red, clips).let { it.copy(assets = listOf(red, blue)) }
                .setTransition("c2", Transition(TransitionKind.DISSOLVE, 500_000), nowMillis = 2)
            checkNotNull(DeviceMedia.factory(context).build(document, emptySet()))
        }
        val variants = linkedMapOf(
            "one" to composition(sequence(video(red), video(blue))),
            "app" to app,
            "twoVideos" to composition(sequence(video(red)), sequence(video(blue))),
            "clockVideo" to composition(ClockSequence.of(2_000_000, 30), sequence(video(red))),
            "gapStart" to composition(sequence(video(red)), sequence(1_000_000L, video(blue, 0, 1_000_000))),
            "gapEnd" to composition(sequence(video(red)), sequence(video(blue, 0, 1_000_000), 1_000_000L)),
            "twoItems" to composition(sequence(video(red, 0, 1_000_000), video(blue, 0, 1_000_000)), sequence(video(red))),
            "clockSandwich" to composition(
                ClockSequence.of(2_000_000, 30),
                sequence(500_000L, video(blue, 0, 1_000_000), 500_000L),
                sequence(video(red)),
            ),
            "clockSandwichVideo" to composition(
                ClockSequence.of(2_000_000, 30),
                videoSequence(500_000L, video(blue, 0, 1_000_000), 500_000L),
                videoSequence(video(red)),
            ),
            "gapEndVideo" to composition(videoSequence(video(red)), videoSequence(video(blue, 0, 1_000_000), 1_000_000L)),
        )
        val findings = variants.map { (name, composition) ->
            val finding = "$name: " + try {
                playToTheEnd(name, composition)
            } catch (e: Exception) {
                "crashed: $e"
            }
            Log.w(TAG, finding)
            finding
        }
        fail(findings.joinToString("\n"))
    }

    private fun playToTheEnd(name: String, composition: Composition): String {
        DebugTraceUtil.enableTracing = name == "app"
        DebugTraceUtil.reset()
        lateinit var preview: ProjectPreviewPlayer
        instrumentation.runOnMainSync {
            preview = ProjectPreviewPlayer(context)
            preview.setComposition(composition)
            (checkNotNull(preview.player.value) as CompositionPlayer).setVideoSurface(frames.surface, Size(640, 480))
        }
        try {
            val readyBy = SystemClock.elapsedRealtime() + 10_000
            while (!preview.state.value.ready && !preview.state.value.failed && SystemClock.elapsedRealtime() < readyBy) SystemClock.sleep(50)
            if (!preview.state.value.ready) return "not ready: ${preview.state.value}"
            instrumentation.runOnMainSync { preview.play() }
            val started = SystemClock.elapsedRealtime()
            var ended = false
            while (!ended && !preview.state.value.failed && SystemClock.elapsedRealtime() - started < 12_000) {
                instrumentation.runOnMainSync { ended = preview.player.value?.playbackState == Player.STATE_ENDED }
                SystemClock.sleep(100)
            }
            var inside = ""
            instrumentation.runOnMainSync { inside = InternalPlayers.describe(preview.player.value) }
            if (name == "app") {
                DebugTraceUtil.generateTraceSummary().chunked(3_000).forEach { Log.w(TAG, "trace: $it") }
            }
            return "ended=$ended in ${SystemClock.elapsedRealtime() - started} ms, ${preview.state.value}, $inside"
        } finally {
            instrumentation.runOnMainSync { preview.release() }
            DebugTraceUtil.enableTracing = false
        }
    }

    private fun composition(vararg sequences: EditedMediaItemSequence): Composition = Composition.Builder(sequences.toList()).build()

    /** Items and gaps (a Long, in µs) of picture and sound. */
    private fun sequence(vararg parts: Any): EditedMediaItemSequence = sequenceOf(setOf(C.TRACK_TYPE_AUDIO, C.TRACK_TYPE_VIDEO), parts)

    /** Items and gaps (a Long, in µs) of picture only. */
    private fun videoSequence(vararg parts: Any): EditedMediaItemSequence = sequenceOf(setOf(C.TRACK_TYPE_VIDEO), parts)

    private fun sequenceOf(trackTypes: Set<Int>, parts: Array<out Any>): EditedMediaItemSequence {
        val builder = EditedMediaItemSequence.Builder(trackTypes)
        for (part in parts) {
            when (part) {
                is EditedMediaItem -> builder.addItem(part)
                is Long -> builder.addGap(part)
                else -> error("Not a part: $part")
            }
        }
        return builder.build()
    }

    private fun video(asset: MediaAsset, fromUs: Long = 0, toUs: Long = asset.durationUs): EditedMediaItem {
        val clipping = MediaItem.ClippingConfiguration.Builder().setStartPositionUs(fromUs).setEndPositionUs(toUs).build()
        return EditedMediaItem.Builder(MediaItem.Builder().setUri(asset.uri).setClippingConfiguration(clipping).build())
            .setDurationUs(asset.durationUs)
            .build()
    }

    private companion object {
        const val TAG = "FfDiag"
    }
}
