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
import androidx.media3.transformer.Effects
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.frameflow.studio.core.media.preview.LeadInDropEffect
import com.frameflow.studio.core.media.preview.PreviewFiller
import com.frameflow.studio.core.media.preview.ProjectPreviewPlayer
import com.frameflow.studio.core.media.render.ClockSequence
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.Transition
import com.frameflow.studio.core.model.TransitionKind
import com.frameflow.studio.core.model.addAudio
import com.frameflow.studio.core.model.setTransition
import org.junit.After
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Which shapes of composition the layered preview (no video pre-warming) plays to their end, and
 * where the threads wait when one does not: it fails, with every finding, when a shape that should
 * end stops or one that should stop ends. A layer video started exactly at a trim into its file is
 * expected to stop the preview; started at its key frame, with the frames before the trim dropped,
 * it plays on.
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
        val tone = TestMedia.toneAudio(context, hz = 880.0, seconds = 1.0, amplitude = 0.3)
        val factory = DeviceMedia.factory(context)
        val redAlone = DeviceMedia.project(red, listOf(DeviceMedia.wholeClip(red, "c1")))
        val app = run {
            val clips = listOf(DeviceMedia.wholeClip(red, "c1"), DeviceMedia.wholeClip(blue, "c2"))
            val document = DeviceMedia.project(red, clips).let { it.copy(assets = listOf(red, blue)) }
                .setTransition("c2", Transition(TransitionKind.DISSOLVE, 500_000), nowMillis = 2)
            checkNotNull(factory.build(document, emptySet()))
        }
        val filler = { durationUs: Long -> PreviewFiller.items(durationUs).toTypedArray() }
        val variants = linkedMapOf<String, () -> Composition>(
            "app" to { app },
            "musicLate" to {
                checkNotNull(factory.build(redAlone.addAudio(tone, atUs = 500_000, newId = "m1", newTrackId = { "a1" }, nowMillis = 2), emptySet()))
            },
            "musicEarly" to {
                checkNotNull(factory.build(redAlone.addAudio(tone, atUs = 0, newId = "m1", newTrackId = { "a1" }, nowMillis = 2), emptySet()))
            },
            "audioSecondary" to { composition(sequence(video(red)), audioSequence(sound(tone), 1_000_000L)) },
            "audioSecondaryGapFirst" to { composition(sequence(video(red)), audioSequence(1_000_000L, sound(tone))) },
            "secVideoVideoSilent" to {
                composition(ClockSequence.of(2_000_000, 30), videoSequence(video(red, 0, 1_000_000), video(blue, 0, 1_000_000)))
            },
            "secVideoVideo" to {
                composition(ClockSequence.of(2_000_000, 30), sequence(video(red, 0, 1_000_000), video(blue, 0, 1_000_000)))
            },
            "secFillerVideoSilent" to {
                composition(ClockSequence.of(2_000_000, 30), videoSequence(*filler(1_000_000), video(blue, 0, 1_000_000)))
            },
            "appShapeSilent" to {
                composition(
                    ClockSequence.of(3_500_000, 30),
                    videoSequence(*filler(1_500_000), video(blue, 0, 500_000), *filler(1_500_000)),
                    videoSequence(video(red), video(blue, 500_000, 2_000_000)),
                )
            },
            "appShape" to {
                composition(
                    ClockSequence.of(3_500_000, 30),
                    sequence(*filler(1_500_000), video(blue, 0, 500_000), *filler(1_500_000)),
                    sequence(video(red), video(blue, 500_000, 2_000_000)),
                )
            },
            "appShapeKeyFrame" to {
                composition(
                    ClockSequence.of(3_500_000, 30),
                    sequence(*filler(1_500_000), video(blue, 0, 500_000), *filler(1_500_000)),
                    sequence(video(red), video(blue, 500_000, 2_000_000, keyFrameStartUs = 2_000_000)),
                )
            },
        )
        val expectedToStop = setOf("appShapeSilent", "appShape")
        var surprises = 0
        val findings = variants.map { (name, composition) ->
            val (ended, finding) = try {
                playToTheEnd(name, composition())
            } catch (e: Exception) {
                false to "crashed: $e"
            }
            if (ended == name in expectedToStop) surprises++
            "$name (${if (name in expectedToStop) "should stop" else "should end"}): $finding".also { Log.w(TAG, it) }
        }
        if (surprises > 0) fail(findings.joinToString("\n"))
    }

    /** Whether the preview of [composition] ended, and what was seen. */
    private fun playToTheEnd(name: String, composition: Composition): Pair<Boolean, String> {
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
            if (!preview.state.value.ready) return false to "not ready: ${preview.state.value}"
            instrumentation.runOnMainSync { preview.play() }
            val started = SystemClock.elapsedRealtime()
            var ended = false
            while (!ended && !preview.state.value.failed && SystemClock.elapsedRealtime() - started < 9_000) {
                instrumentation.runOnMainSync { ended = preview.player.value?.playbackState == Player.STATE_ENDED }
                SystemClock.sleep(100)
            }
            var inside = ""
            instrumentation.runOnMainSync { inside = InternalPlayers.describe(preview.player.value) }
            if (!ended) {
                threads().forEach { Log.w(TAG, "$name thread: $it") }
                if (name == "app") DebugTraceUtil.generateTraceSummary().chunked(3_000).forEach { Log.w(TAG, "$name trace: $it") }
            }
            return ended to "ended=$ended in ${SystemClock.elapsedRealtime() - started} ms, ${preview.state.value}, $inside"
        } finally {
            instrumentation.runOnMainSync { preview.release() }
            DebugTraceUtil.enableTracing = false
        }
    }

    /** Every thread running Media3 code, with where it is. */
    private fun threads(): List<String> = Thread.getAllStackTraces().entries
        .filter { (_, stack) -> stack.any { it.className.startsWith("androidx.media3") } }
        .map { (thread, stack) ->
            "${thread.name} ${thread.state}: " +
                stack.take(16).joinToString(" < ") { "${it.className.substringAfterLast('.')}.${it.methodName}:${it.lineNumber}" }
        }

    private fun composition(vararg sequences: EditedMediaItemSequence): Composition = Composition.Builder(sequences.toList()).build()

    /** Items and gaps (a Long, in µs) of picture and sound. */
    private fun sequence(vararg parts: Any): EditedMediaItemSequence = sequenceOf(setOf(C.TRACK_TYPE_AUDIO, C.TRACK_TYPE_VIDEO), parts)

    /** Items and gaps (a Long, in µs) of picture only. */
    private fun videoSequence(vararg parts: Any): EditedMediaItemSequence = sequenceOf(setOf(C.TRACK_TYPE_VIDEO), parts)

    /** Items and gaps (a Long, in µs) of sound only. */
    private fun audioSequence(vararg parts: Any): EditedMediaItemSequence = sequenceOf(setOf(C.TRACK_TYPE_AUDIO), parts)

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

    /** [asset] from [fromUs] to [toUs]; with [keyFrameStartUs], its start in the composition, from the key frame before [fromUs]. */
    private fun video(asset: MediaAsset, fromUs: Long = 0, toUs: Long = asset.durationUs, keyFrameStartUs: Long? = null): EditedMediaItem {
        val clipping = MediaItem.ClippingConfiguration.Builder()
            .setStartPositionUs(fromUs)
            .setEndPositionUs(toUs)
            .setStartsAtKeyFrame(keyFrameStartUs != null)
            .build()
        return EditedMediaItem.Builder(MediaItem.Builder().setUri(asset.uri).setClippingConfiguration(clipping).build())
            .setDurationUs(asset.durationUs)
            .apply { if (keyFrameStartUs != null) setEffects(Effects(emptyList(), listOf(LeadInDropEffect(keyFrameStartUs)))) }
            .build()
    }

    private fun sound(asset: MediaAsset): EditedMediaItem =
        EditedMediaItem.Builder(MediaItem.Builder().setUri(asset.uri).build()).setDurationUs(asset.durationUs).build()

    private companion object {
        const val TAG = "FfDiag"
    }
}
