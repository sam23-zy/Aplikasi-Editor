package com.frameflow.studio.core.media.device

import android.content.Context
import android.graphics.PixelFormat
import android.media.ImageReader
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.CompositionPlayer
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.frameflow.studio.core.media.color.BuiltInLutSource
import com.frameflow.studio.core.media.preview.CompositionFactory
import com.frameflow.studio.core.media.preview.PreviewState
import com.frameflow.studio.core.media.preview.ProjectPreviewPlayer
import com.frameflow.studio.core.model.Clip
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
    private val frames = ImageReader.newInstance(FRAME_WIDTH, FRAME_HEIGHT, PixelFormat.RGBA_8888, 3).apply {
        // Take every frame so the player never waits for the surface.
        setOnImageAvailableListener({ it.acquireLatestImage()?.close() }, Handler(frameThread.looper))
    }
    private var player: ProjectPreviewPlayer? = null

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

    @Test
    fun previewHonoursSpeed() {
        val preview = start(DeviceMedia.wholeClip(asset).copy(speed = 2f))

        val state = awaitState(preview, "ready") { it.ready }

        assertTrue("2x lasted ${state.durationUs} µs", abs(state.durationUs - asset.durationUs / 2) <= 100_000)
    }

    private fun start(clip: Clip): ProjectPreviewPlayer {
        val composition = checkNotNull(CompositionFactory(BuiltInLutSource()).build(DeviceMedia.project(asset, listOf(clip)), emptySet()))
        lateinit var created: ProjectPreviewPlayer
        instrumentation.runOnMainSync {
            created = ProjectPreviewPlayer(context)
            // The composition player needs the surface's size with a plain Surface (the app uses a SurfaceView).
            (created.player as CompositionPlayer).setVideoSurface(frames.surface, Size(FRAME_WIDTH, FRAME_HEIGHT))
            created.setComposition(composition)
        }
        player = created
        return created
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
    }
}
