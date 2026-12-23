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
import androidx.media3.common.GlObjectsProvider
import androidx.media3.common.GlTextureInfo
import androidx.media3.common.Player
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.GlEffect
import androidx.media3.effect.GlShaderProgram
import androidx.media3.effect.PassthroughShaderProgram
import androidx.media3.transformer.Composition
import androidx.media3.transformer.CompositionPlayer
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.frameflow.studio.core.media.preview.ProjectPreviewPlayer
import com.frameflow.studio.core.model.ProjectDocument
import com.frameflow.studio.core.model.Transition
import com.frameflow.studio.core.model.TransitionKind
import com.frameflow.studio.core.model.setTransition
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicReference
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Throwaway, removed once the layered preview shows every layer to its end: where a layered
 * preview's frames stop. Red (2 s) then blue (2 s), blue dissolving in over red's last half second,
 * is played as the app builds it ("app") and with the top layer's filler swapped for gaps
 * ("topGap"). Every item carries a probe as its last effect, which notes each frame it hands on,
 * so each frame the compositor is given; the screen notes each frame shown; the players' state is
 * sampled. All of it is logged as FfDiag lines. The test fails while the app's shape never shows
 * blue alone late on, so the device test script prints the findings.
 */
@OptIn(UnstableApi::class)
@RunWith(AndroidJUnit4::class)
class LayeredFramesDiagnosisTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val origin = SystemClock.elapsedRealtime()

    private class Frame(val label: String, val ptsUs: Long, val atMs: Long)

    private val frames = ConcurrentLinkedQueue<Frame>()
    private val notes = ConcurrentLinkedQueue<String>()
    private val shown = ConcurrentLinkedQueue<Pair<Long, Int>>()

    private fun nowMs() = SystemClock.elapsedRealtime() - origin

    @Test
    fun whereTheFramesStop() {
        val document = redThenBlue()
        val built = checkNotNull(DeviceMedia.factory(context).build(document, emptySet()))
        val lateColours = mutableMapOf<String, List<Int>>()
        for ((shape, composition) in listOf("app" to built, "topGap" to built.withTopFillerAsGaps())) {
            frames.clear()
            notes.clear()
            shown.clear()
            lateColours[shape] = play(shape, composition.probed())
        }
        val app = lateColours.getValue("app")
        assertTrue("app: blue was not shown alone late on: ${app.map(::hex)}", app.isNotEmpty() && app.all(::isBlue))
    }

    /** Plays [composition] to its end; the colours seen from 2.4 s to 3.3 s. */
    private fun play(shape: String, composition: Composition): List<Int> {
        val thread = HandlerThread("diagnosis-frames").apply { start() }
        val centre = AtomicReference<Int?>(null)
        val reader = ImageReader.newInstance(WIDTH, HEIGHT, PixelFormat.RGBA_8888, 3).apply {
            setOnImageAvailableListener({ r ->
                r.acquireLatestImage()?.use { image ->
                    val plane = image.planes[0]
                    val offset = (image.height / 2) * plane.rowStride + (image.width / 2) * plane.pixelStride
                    val b = plane.buffer
                    val colour = Color.rgb(b.get(offset).toInt() and 0xFF, b.get(offset + 1).toInt() and 0xFF, b.get(offset + 2).toInt() and 0xFF)
                    centre.set(colour)
                    shown += nowMs() to colour
                }
            }, Handler(thread.looper))
        }
        lateinit var preview: ProjectPreviewPlayer
        instrumentation.runOnMainSync {
            preview = ProjectPreviewPlayer(context)
            preview.setComposition(composition)
            (checkNotNull(preview.player.value) as CompositionPlayer).setVideoSurface(reader.surface, Size(WIDTH, HEIGHT))
        }
        val seen = mutableListOf<Pair<Long, Int>>()
        try {
            val readyBy = SystemClock.elapsedRealtime() + 10_000
            while (!preview.state.value.ready && SystemClock.elapsedRealtime() < readyBy) SystemClock.sleep(50)
            notes += "${nowMs()} ready=${preview.state.value.ready}"
            instrumentation.runOnMainSync { preview.play() }
            val deadline = SystemClock.elapsedRealtime() + 15_000
            var ended = false
            var nextDescribeMs = 0L
            while (!ended && SystemClock.elapsedRealtime() < deadline) {
                instrumentation.runOnMainSync {
                    ended = preview.player.value?.playbackState == Player.STATE_ENDED
                    if (nowMs() >= nextDescribeMs) {
                        notes += "${nowMs()} pos=${preview.state.value.positionUs / 1_000} ${InternalPlayers.describe(preview.player.value)}"
                        nextDescribeMs = nowMs() + 700
                    }
                }
                centre.get()?.let { seen += preview.state.value.positionUs to it }
                SystemClock.sleep(50)
            }
            notes += "${nowMs()} ended=$ended failed=${preview.state.value.failed}"
        } finally {
            instrumentation.runOnMainSync { preview.release() }
            reader.close()
            thread.quitSafely()
        }
        report(shape, seen)
        return seen.filter { (positionUs, _) -> positionUs in 2_400_000L..3_300_000L }.map { it.second }
    }

    private fun report(shape: String, seen: List<Pair<Long, Int>>) {
        fun log(line: String) = Log.w(TAG, "FfDiag $shape $line")
        log("seen by position: " + runs(seen.map { (positionUs, colour) -> positionUs / 1_000 to colour }))
        log("shown by time: " + runs(shown.toList()))
        frames.groupBy { it.label }.forEach { (label, list) ->
            val ordered = list.sortedBy { it.atMs }
            val stalls = ordered.zipWithNext().filter { (a, b) -> b.atMs - a.atMs > 200 }
                .take(6).joinToString { (a, b) -> "${a.ptsUs / 1_000}→${b.ptsUs / 1_000}ms after ${b.atMs - a.atMs}ms" }
            val backwards = ordered.zipWithNext().count { (a, b) -> b.ptsUs < a.ptsUs }
            log(
                "in $label: n=${ordered.size} pts ${ordered.first().ptsUs / 1_000}..${ordered.last().ptsUs / 1_000}ms " +
                    "at ${ordered.first().atMs}..${ordered.last().atMs}ms backwards=$backwards stalls=[$stalls]",
            )
        }
        notes.forEach { log(it.take(3_000)) }
    }

    /** Runs of the same colour, as colour×count over first..last. */
    private fun runs(points: List<Pair<Long, Int>>): String {
        if (points.isEmpty()) return "none"
        val out = StringBuilder()
        var start = points.first()
        var last = start
        var count = 0
        for (point in points) {
            if (kind(point.second) != kind(start.second)) {
                out.append("${kind(start.second)}×$count@${start.first}..${last.first} ")
                start = point
                count = 0
            }
            last = point
            count++
        }
        out.append("${kind(start.second)}×$count@${start.first}..${last.first}")
        return out.toString()
    }

    private fun kind(colour: Int): String = when {
        isRed(colour) -> "red"
        isBlue(colour) -> "blue"
        Color.red(colour) < 40 && Color.green(colour) < 40 && Color.blue(colour) < 40 -> "black"
        else -> hex(colour)
    }

    /** [this] with a probe as the last effect of every item but the gaps. */
    private fun Composition.probed(): Composition = rebuilt { sequenceIndex, itemIndex, item ->
        val label = "s${sequenceIndex}i$itemIndex:${what(item)}"
        listOf(item.buildUpon().setEffects(Effects(item.effects.audioProcessors, item.effects.videoEffects + Probe(label))).build())
    }

    /** [this] with the filler of sequence 1 (the top layer) swapped for gaps of its length. */
    private fun Composition.withTopFillerAsGaps(): Composition = rebuilt { sequenceIndex, _, item ->
        if (sequenceIndex == 1 && item.mediaItem.mediaId == FILLER_ID) {
            val clipping = item.mediaItem.clippingConfiguration
            listOf(GapMarker(clipping.endPositionUs - clipping.startPositionUs))
        } else {
            listOf(item)
        }
    }

    /** Stands for a gap while a sequence is rebuilt. */
    private class GapMarker(val durationUs: Long)

    private fun Composition.rebuilt(change: (Int, Int, EditedMediaItem) -> List<Any>): Composition {
        val rebuiltSequences = sequences.mapIndexed { sequenceIndex, sequence ->
            val builder = EditedMediaItemSequence.Builder(sequence.trackTypes)
            sequence.editedMediaItems.forEachIndexed { itemIndex, item ->
                if (item.mediaItem.mediaId == GAP_ID) {
                    builder.addGap(item.durationUs)
                } else {
                    change(sequenceIndex, itemIndex, item).forEach {
                        when (it) {
                            is GapMarker -> builder.addGap(it.durationUs)
                            is EditedMediaItem -> builder.addItem(it)
                        }
                    }
                }
            }
            builder.setIsLooping(sequence.isLooping).build()
        }
        return Composition.Builder(rebuiltSequences)
            .setEffects(effects)
            .setHdrMode(hdrMode)
            .setVideoCompositorSettings(videoCompositorSettings)
            .build()
    }

    private fun what(item: EditedMediaItem): String = when {
        item.mediaItem.mediaId == FILLER_ID -> "filler"
        item.mediaItem.localConfiguration?.uri?.scheme == "data" -> "clock"
        else -> item.mediaItem.localConfiguration?.uri?.lastPathSegment ?: item.mediaItem.mediaId
    }

    /** Notes each frame it hands on, and each end of a stream. */
    private inner class Probe(private val label: String) : GlEffect {
        override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram {
            notes += "${nowMs()} $label configured"
            return object : PassthroughShaderProgram() {
                override fun queueInputFrame(glObjectsProvider: GlObjectsProvider, inputTexture: GlTextureInfo, presentationTimeUs: Long) {
                    frames += Frame(label, presentationTimeUs, nowMs())
                    super.queueInputFrame(glObjectsProvider, inputTexture, presentationTimeUs)
                }

                override fun signalEndOfCurrentInputStream() {
                    notes += "${nowMs()} $label stream ended"
                    super.signalEndOfCurrentInputStream()
                }
            }
        }
    }

    /** Red (2 s) then blue (2 s), blue coming in over red's last half second: 3.5 s in all. */
    private fun redThenBlue(): ProjectDocument {
        val red = TestMedia.solidVideo(context, Color.RED, "red")
        val blue = TestMedia.solidVideo(context, Color.BLUE, "blue", toneHz = 440.0)
        val clips = listOf(DeviceMedia.wholeClip(red, "c1"), DeviceMedia.wholeClip(blue, "c2"))
        return DeviceMedia.project(red, clips).let { it.copy(assets = listOf(red, blue)) }
            .setTransition("c2", Transition(TransitionKind.DISSOLVE, 500_000), nowMillis = 2)
    }

    private fun isRed(color: Int) = Color.red(color) > 150 && Color.green(color) < 90 && Color.blue(color) < 90

    private fun isBlue(color: Int) = Color.blue(color) > 150 && Color.red(color) < 90 && Color.green(color) < 90

    private fun hex(color: Int) = "%06x".format(color and 0xFFFFFF)

    private companion object {
        const val TAG = "FfDiag"
        const val WIDTH = 640
        const val HEIGHT = 480
        const val FILLER_ID = "frameflow:filler"
        const val GAP_ID = "androidx-media3-GapMediaItem"
    }
}
