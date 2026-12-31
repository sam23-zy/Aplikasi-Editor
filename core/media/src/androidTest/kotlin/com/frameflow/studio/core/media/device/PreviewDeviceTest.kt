package com.frameflow.studio.core.media.device

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.media.Image
import android.media.ImageReader
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.Player
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.Composition
import androidx.media3.transformer.CompositionPlayer
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.frameflow.studio.core.media.preview.PreviewState
import com.frameflow.studio.core.media.preview.ProjectPreviewPlayer
import com.frameflow.studio.core.model.Clip
import com.frameflow.studio.core.model.LayerPlacement
import com.frameflow.studio.core.model.ProjectDocument
import com.frameflow.studio.core.model.Timeline
import com.frameflow.studio.core.model.Track
import com.frameflow.studio.core.model.TrackKind
import com.frameflow.studio.core.model.Transition
import com.frameflow.studio.core.model.TransitionKind
import com.frameflow.studio.core.model.setTransition
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** The editor's preview player on real media, drawing into an off-screen surface. */
@OptIn(UnstableApi::class)
@RunWith(AndroidJUnit4::class)
class PreviewDeviceTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val asset by lazy { TestMedia.twoColourVideo(context) }
    private val frameThread = HandlerThread("preview-frames").apply { start() }
    /** The colour at the middle of the last frame shown; null before the first. */
    @Volatile
    private var centre: Int? = null
    private val frames = ImageReader.newInstance(FRAME_WIDTH, FRAME_HEIGHT, PixelFormat.RGBA_8888, 3).apply {
        // Take every frame so the player never waits for the surface.
        setOnImageAvailableListener({ reader -> reader.acquireLatestImage()?.use { centre = centreOf(it) } }, Handler(frameThread.looper))
    }
    private var player: ProjectPreviewPlayer? = null

    /**
     * How many times the player has said it drew a first frame since it was given the surface: the
     * editor's frame keeps its picture covered until it hears that.
     */
    private val firstFrames = AtomicInteger()
    private val firstFrameListener = object : Player.Listener {
        override fun onRenderedFirstFrame() {
            firstFrames.incrementAndGet()
        }
    }

    @After
    fun tearDown() {
        instrumentation.runOnMainSync { player?.release() }
        frames.close()
        frameThread.quitSafely()
    }

    @Test
    fun previewReachesReadyAndPlays() {
        val preview = start(DeviceMedia.wholeClip(asset))

        awaitState(preview, "ready") { it.ready }
        instrumentation.runOnMainSync { preview.play() }
        SystemClock.sleep(1_000)

        val state = preview.state.value
        assertFalse("the preview failed", state.failed)
        assertTrue("played only to ${state.positionUs} µs", state.positionUs > 200_000)
    }

    /** The editor opens paused: its preview shows the first frame there, not black, before anything plays. */
    @Test
    fun aPausedPreviewShowsItsFirstFrame() {
        val preview = start(DeviceMedia.wholeClip(asset))

        assertFirstFrameShownWhilePaused(preview, "one layer")
    }

    /** The same with layers, as a project with a transition, a text or a sticker is previewed. */
    @Test
    fun aPausedLayeredPreviewShowsItsFirstFrame() {
        val preview = start(redThenBlue())

        assertFirstFrameShownWhilePaused(preview, "layered")
        assertTrue("a transition is played as layers", preview.state.value.layered)
    }

    /** The editor's surface can arrive after its player is ready: the frame there is still drawn on it. */
    @Test
    fun aSurfaceGivenOnceReadyShowsTheFrameThere() {
        val preview = start(DeviceMedia.project(asset, listOf(DeviceMedia.wholeClip(asset))), surface = false)
        awaitState(preview, "ready") { it.ready }
        instrumentation.runOnMainSync { giveSurface(preview) }

        assertFirstFrameShownWhilePaused(preview, "one layer, surface once ready")
    }

    @Test
    fun aSurfaceGivenOnceReadyShowsTheLayeredFrameThere() {
        val preview = start(redThenBlue(), surface = false)
        awaitState(preview, "ready") { it.ready }
        instrumentation.runOnMainSync { giveSurface(preview) }

        assertFirstFrameShownWhilePaused(preview, "layered, surface once ready")
    }

    /** Within [FIRST_FRAME_MS] of being ready, a paused [preview] shows a picture and says it drew a first frame. */
    private fun assertFirstFrameShownWhilePaused(preview: ProjectPreviewPlayer, what: String) {
        awaitState(preview, "ready") { it.ready }
        val deadline = SystemClock.elapsedRealtime() + FIRST_FRAME_MS
        while ((centre.let { it == null || isBlack(it) } || firstFrames.get() == 0) && SystemClock.elapsedRealtime() < deadline) {
            SystemClock.sleep(50)
        }

        val shown = centre
        Log.w("FfDiag", "paused preview ($what): centre ${shown?.let(::hex)}, first frames said ${firstFrames.get()}, playing ${preview.state.value.isPlaying}")
        assertFalse("the $what preview played", preview.state.value.isPlaying)
        assertTrue("the $what preview showed ${shown?.let(::hex) ?: "nothing"} before playing", shown != null && !isBlack(shown))
        assertTrue("the $what preview never said it drew a first frame, so the editor keeps it covered", firstFrames.get() > 0)
    }

    @Test
    fun previewHonoursSpeed() {
        val preview = start(DeviceMedia.wholeClip(asset).copy(speed = 2f))

        val state = awaitState(preview, "ready") { it.ready }

        assertTrue("2x lasted ${state.durationUs} µs", abs(state.durationUs - asset.durationUs / 2) <= 100_000)
    }

    @Test
    fun layeredCompositionPlaysToTheEnd() {
        val preview = start(redThenBlue())
        awaitState(preview, "ready") { it.ready }
        assertTrue("a transition is played as layers", preview.state.value.layered)

        playToTheEnd(preview)

        assertFalse(preview.state.value.failed)
    }

    @Test
    fun layeredPreviewShowsTheClipsNeverTheFiller() {
        // Red 0–2 s, blue 1.5–3.5 s, dissolving at 1.5–2 s; the black filler plays on the layer above
        // red until blue's head, and must never be seen.
        val composited = CompositedColours()
        val preview = start(redThenBlue(), composited)
        awaitState(preview, "ready") { it.ready }

        val seen = playToTheEnd(preview)

        // What the preview renders, by composition time: a slow GPU shows it later, never different.
        val frames = composited.frames.toList()
        val early = frames.filter { (timeUs, _) -> timeUs in 300_000L..1_200_000L }.map { it.second }
        val late = frames.filter { (timeUs, _) -> timeUs in 2_400_000L..3_300_000L }.map { it.second }
        assertTrue("no frame composited early on: ${frames.size} frames", early.isNotEmpty())
        assertTrue("no frame composited late on: ${frames.size} frames", late.isNotEmpty())
        assertTrue("red was not composited alone: ${early.map(::hex)}", early.all(::isRed))
        assertTrue("blue was not composited alone: ${late.map(::hex)}", late.all(::isBlue))
        assertTrue("black was composited: ${frames.map { it.first to hex(it.second) }}", frames.none { isBlack(it.second) })
        // On the screen: never the filler, and blue at the end.
        assertTrue("black was shown: ${seen.map { it.first to hex(it.second) }}", seen.none { isBlack(it.second) })
        assertTrue("the end was not blue: ${seen.takeLast(5).map { hex(it.second) }}", seen.isNotEmpty() && isBlue(seen.last().second))
    }

    @Test
    fun layeredPhotoAndVideoPlayToTheEnd() {
        // A photo for 2 s, then blue coming in over its last half second.
        val picture = TestMedia.twoColourPicture(context)
        val blue = TestMedia.solidVideo(context, Color.BLUE, "blue", toneHz = 440.0)
        val clips = listOf(Clip("c1", picture.id, startUs = 0, sourceStartUs = 0, sourceEndUs = 2_000_000), DeviceMedia.wholeClip(blue, "c2"))
        val document = DeviceMedia.project(picture, clips).let { it.copy(assets = listOf(picture, blue)) }
            .setTransition("c2", Transition(TransitionKind.DISSOLVE, 500_000), nowMillis = 2)
        val preview = start(document)
        awaitState(preview, "ready") { it.ready }
        assertTrue("a transition is played as layers", preview.state.value.layered)

        playToTheEnd(preview)

        assertFalse(preview.state.value.failed)
    }

    @Test
    fun previewPlaysAnOverlayCompositionToTheEnd() {
        // Red on the main track for 2 s, with a blue video then a photo over it at half size.
        val red = TestMedia.solidVideo(context, Color.RED, "red")
        val blue = TestMedia.solidVideo(context, Color.BLUE, "blue", toneHz = 440.0)
        val picture = TestMedia.twoColourPicture(context)
        val half = LayerPlacement(scale = 0.5f)
        val main = DeviceMedia.project(red, listOf(DeviceMedia.wholeClip(red, "c1")))
        val overlays = Track(
            "ov",
            TrackKind.OVERLAY,
            listOf(
                Clip("o1", blue.id, startUs = 0, sourceStartUs = 0, sourceEndUs = 1_000_000, placement = half),
                Clip("o2", picture.id, startUs = 1_000_000, sourceStartUs = 0, sourceEndUs = 1_000_000, placement = half),
            ),
        )
        val document = main.copy(assets = listOf(red, blue, picture), timeline = Timeline(main.timeline.tracks + overlays))
        val preview = start(document)
        awaitState(preview, "ready") { it.ready }
        assertTrue("an overlay is played as layers", preview.state.value.layered)

        playToTheEnd(preview)

        assertFalse(preview.state.value.failed)
    }

    @Test
    fun aLayeredPreviewReleasedWhilePlayingLeavesNoDecoderOnAGoneSurface() {
        val preview = start(redThenBlue())
        awaitState(preview, "ready") { it.ready }
        assertTrue("a transition is played as layers", preview.state.value.layered)
        instrumentation.runOnMainSync { preview.play() }
        // Red plays on the bottom layer and the filler on the layer above: two decoders at work.
        awaitState(preview, "playing") { it.isPlaying && it.positionUs >= 300_000 }

        val mark = DeviceLog.mark()
        instrumentation.runOnMainSync { preview.release() }
        player = null

        assertNoDecoderOnAGoneSurface(mark, "released")
    }

    @Test
    fun aLayeredPreviewPlaysAnEditOfItsComposition() {
        val document = redThenBlue()
        val preview = start(document)
        awaitState(preview, "ready") { it.ready }
        assertTrue("a transition is played as layers", preview.state.value.layered)

        // An edit that keeps the layers, handed over as the editor does: the surface follows the player.
        val edited = compositionOf(document.setTransition("c2", Transition(TransitionKind.DISSOLVE, 300_000), nowMillis = 3))
        val mark = DeviceLog.mark()
        instrumentation.runOnMainSync {
            val before = preview.player.value
            preview.setComposition(edited)
            if (preview.player.value !== before) giveSurface(preview)
        }
        awaitState(preview, "ready after the edit") { it.ready }
        assertNoDecoderOnAGoneSurface(mark, "given the edit")

        val seen = playToTheEnd(preview)

        assertFalse(preview.state.value.failed)
        assertTrue("the edit did not end on blue: ${seen.takeLast(5).map { hex(it.second) }}", seen.isNotEmpty() && isBlue(seen.last().second))
    }

    @Test
    fun aLayeredPreviewEditedWhilePlayingPlaysOn() {
        val document = redThenBlue()
        val preview = start(document)
        awaitState(preview, "ready") { it.ready }
        assertTrue("a transition is played as layers", preview.state.value.layered)
        instrumentation.runOnMainSync { preview.play() }
        awaitState(preview, "playing") { it.isPlaying && it.positionUs >= 300_000 }

        // As the editor does, the edit plays from where the playhead is.
        val edited = compositionOf(document.setTransition("c2", Transition(TransitionKind.DISSOLVE, 300_000), nowMillis = 3))
        val mark = DeviceLog.mark()
        instrumentation.runOnMainSync {
            val before = preview.player.value
            preview.setComposition(edited, startUs = preview.state.value.positionUs)
            if (preview.player.value !== before) giveSurface(preview)
        }

        awaitState(preview, "playing after the edit") { it.isPlaying }
        assertNoDecoderOnAGoneSurface(mark, "edited while playing")
    }

    /**
     * Fails if this process's log after [mark] says a decoder wrote into a surface that was gone: a
     * layer's decoder left running once the picture graph went, which can end the app (CI run 104).
     */
    private fun assertNoDecoderOnAGoneSurface(mark: String, what: String) {
        // The codecs' own threads log a moment after the call that caused it.
        SystemClock.sleep(LATE_LINES_MS)
        val gone = DeviceLog.linesAfter(mark).filter { "has been abandoned" in it || "Codec reported err" in it }
        assertTrue("decoders wrote into a gone surface when the layered preview was $what:\n${gone.take(8).joinToString("\n")}", gone.isEmpty())
    }

    /** Red (2 s) then blue (2 s), blue coming in over red's last half second: 3.5 s in all. */
    private fun redThenBlue(): ProjectDocument {
        val red = TestMedia.solidVideo(context, Color.RED, "red")
        val blue = TestMedia.solidVideo(context, Color.BLUE, "blue", toneHz = 440.0)
        val clips = listOf(DeviceMedia.wholeClip(red, "c1"), DeviceMedia.wholeClip(blue, "c2"))
        return DeviceMedia.project(red, clips).let { it.copy(assets = listOf(red, blue)) }
            .setTransition("c2", Transition(TransitionKind.DISSOLVE, 500_000), nowMillis = 2)
    }

    /** Plays [preview] until it ends, within 30 s; each step's position with the colour then at the middle of the picture. */
    private fun playToTheEnd(preview: ProjectPreviewPlayer): List<Pair<Long, Int>> {
        instrumentation.runOnMainSync { preview.play() }
        val seen = mutableListOf<Pair<Long, Int>>()
        val deadline = SystemClock.elapsedRealtime() + 30_000
        var ended = false
        while (!ended && SystemClock.elapsedRealtime() < deadline) {
            check(!preview.state.value.failed) { "The layered preview failed" }
            instrumentation.runOnMainSync { ended = preview.player.value?.playbackState == Player.STATE_ENDED }
            centre?.let { seen += preview.state.value.positionUs to it }
            SystemClock.sleep(50)
        }
        var inside = ""
        instrumentation.runOnMainSync { inside = InternalPlayers.describe(preview.player.value) }
        assertTrue("the layered preview did not reach its end: ${preview.state.value}, $inside", ended)
        return seen
    }

    private fun centreOf(image: Image): Int {
        val plane = image.planes[0]
        val offset = (image.height / 2) * plane.rowStride + (image.width / 2) * plane.pixelStride
        val buffer = plane.buffer
        return Color.rgb(buffer.get(offset).toInt() and 0xFF, buffer.get(offset + 1).toInt() and 0xFF, buffer.get(offset + 2).toInt() and 0xFF)
    }

    private fun isRed(color: Int) = Color.red(color) > 150 && Color.green(color) < 90 && Color.blue(color) < 90

    private fun isBlue(color: Int) = Color.blue(color) > 150 && Color.red(color) < 90 && Color.green(color) < 90

    private fun isBlack(color: Int) = Color.red(color) < 40 && Color.green(color) < 40 && Color.blue(color) < 40

    private fun hex(color: Int) = "%06x".format(color and 0xFFFFFF)

    private fun start(clip: Clip): ProjectPreviewPlayer = start(DeviceMedia.project(asset, listOf(clip)))

    /**
     * Prepares [document] for the off-screen surface, given at once unless [surface] is false; [probe],
     * when given, sees every composited frame.
     */
    private fun start(document: ProjectDocument, probe: CompositedColours? = null, surface: Boolean = true): ProjectPreviewPlayer {
        val built = compositionOf(document)
        val composition = if (probe == null) built else built.withLastVideoEffect(probe)
        lateinit var created: ProjectPreviewPlayer
        instrumentation.runOnMainSync {
            created = ProjectPreviewPlayer(context)
            created.setComposition(composition)
            if (surface) giveSurface(created)
        }
        player = created
        return created
    }

    private fun compositionOf(document: ProjectDocument): Composition = checkNotNull(DeviceMedia.factory(context).build(document, emptySet()))

    /** Gives [preview]'s player the off-screen surface, listening for first frames from then on. Main thread. */
    private fun giveSurface(preview: ProjectPreviewPlayer) {
        val composition = checkNotNull(preview.player.value) as CompositionPlayer
        composition.addListener(firstFrameListener)
        // The composition player needs the surface's size with a plain Surface (the app uses a SurfaceView).
        composition.setVideoSurface(frames.surface, Size(FRAME_WIDTH, FRAME_HEIGHT))
    }

    private fun awaitState(preview: ProjectPreviewPlayer, what: String, condition: (PreviewState) -> Boolean): PreviewState {
        val deadline = SystemClock.elapsedRealtime() + 10_000
        while (SystemClock.elapsedRealtime() < deadline) {
            val state = preview.state.value
            check(!state.failed) { "The preview failed while waiting for $what" }
            if (condition(state)) return state
            SystemClock.sleep(50)
        }
        throw AssertionError("The preview was not $what within 10 s: ${preview.state.value}")
    }

    private companion object {
        const val FRAME_WIDTH = 640
        const val FRAME_HEIGHT = 480

        /** How long a ready preview may take to draw its first frame on an emulator's software GPU. */
        const val FIRST_FRAME_MS = 5_000L

        /** How long after a call the device log is read, for what the codecs' threads log late. */
        const val LATE_LINES_MS = 500L
    }
}
