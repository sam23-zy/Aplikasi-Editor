package com.frameflow.studio.feature.export

import android.Manifest
import android.content.Intent
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.foundation.clickable
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.core.app.ActivityOptionsCompat
import androidx.core.content.IntentCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.media.export.ExportFailure
import com.frameflow.studio.core.media.export.ExportRules
import com.frameflow.studio.core.media.export.VideoExportSettings
import com.frameflow.studio.core.media.gl.PixelSize
import com.frameflow.studio.core.media.photo.PhotoSizeOption
import com.frameflow.studio.core.model.ExportQuality
import com.frameflow.studio.core.model.PhotoFormat
import com.frameflow.studio.core.model.ResolutionPreset
import com.frameflow.studio.core.model.VideoCodec
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
class ExportScreenTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val calls = mutableListOf<String>()
    private var current by mutableStateOf(ExportUiState())

    private fun show(state: ExportUiState) {
        current = state
        compose.setContent {
            FrameflowTheme {
                ExportContent(state = current, actions = RecordingExportActions(calls), onExport = { calls += "export" }, onBack = {})
            }
        }
    }

    @Test
    fun exportScreenShowsTheRunningJob() {
        show(videoReady.copy(export = ExportState.Running(ExportJob.Video("p1", "Trip", SETTINGS), 42)))

        compose.onNodeWithText("Trip").assertIsDisplayed()
        compose.onNodeWithText("42%").assertIsDisplayed()
        compose.onNode(hasText("Cancel") and hasClickAction()).assertIsDisplayed()
        compose.onNodeWithText("Resolution").assertDoesNotExist()
    }

    @Test
    fun cancelCancels() {
        show(videoReady.copy(export = ExportState.Running(ExportJob.Video("p1", "Trip", SETTINGS), 42)))

        compose.onNode(hasText("Cancel") and hasClickAction()).performClick()

        assertEquals(listOf("cancel"), calls)
    }

    @Test
    fun doneShowsTheFolderShareAndOpen() {
        val job = ExportJob.Video("p1", "Trip", SETTINGS)
        show(videoReady.copy(export = ExportState.Done(job, "content://media/external/video/media/7", "Movies/FRAMEFLOW", "video/mp4")))
        val saved = Uri.parse("content://media/external/video/media/7")

        compose.onNodeWithText("Saved to Movies/FRAMEFLOW").assertIsDisplayed()

        compose.onNode(hasText("Share") and hasClickAction()).performClick()
        val chooser = shadowOf(compose.activity).nextStartedActivity
        assertEquals(Intent.ACTION_CHOOSER, chooser.action)
        val share = IntentCompat.getParcelableExtra(chooser, Intent.EXTRA_INTENT, Intent::class.java)!!
        assertEquals(Intent.ACTION_SEND, share.action)
        assertEquals("video/mp4", share.type)
        assertEquals(saved, IntentCompat.getParcelableExtra(share, Intent.EXTRA_STREAM, Uri::class.java))
        assertTrue(share.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)

        compose.onNode(hasText("Open") and hasClickAction()).performClick()
        val open = shadowOf(compose.activity).nextStartedActivity
        assertEquals(Intent.ACTION_VIEW, open.action)
        assertEquals(saved, open.data)
        assertEquals("video/mp4", open.type)
        assertTrue(open.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
    }

    @Test
    fun failureShowsTheReasonAndTryAgain() {
        show(videoReady.copy(export = ExportState.Failed(ExportJob.Video("p1", "Trip", SETTINGS), ExportFailure.Reason.NO_SPACE)))

        compose.onNodeWithText("Export failed").assertIsDisplayed()
        compose.onNodeWithText("There isn't enough free space.").assertIsDisplayed()
        compose.onNode(hasText("Try again") and hasClickAction()).performClick()

        assertEquals(listOf("retry"), calls)
    }

    @Test
    fun pngHidesQuality() {
        show(photoReady)
        compose.onNode(slider).assertExists()

        current = photoReady.copy(photo = photoReady.photo!!.copy(format = PhotoFormat.PNG))

        compose.onNode(slider).assertDoesNotExist()
        compose.onNodeWithText("Original · 6000 × 4000").assertIsDisplayed()
        compose.onNodeWithText("Largest possible · 4096 × 2731").assertIsDisplayed()
        compose.onNodeWithText("2048 px · 2048 × 1365").assertIsDisplayed()
    }

    @Test
    fun jpegOfATransparentCutoutShowsTheNote() {
        val note = "JPEG has no transparency: the background will be white"
        val transparent = photoReady.copy(photo = photoReady.photo!!.copy(format = PhotoFormat.PNG, transparent = true))
        show(transparent)
        compose.onNodeWithText(note).assertDoesNotExist()

        current = transparent.copy(photo = transparent.photo!!.copy(format = PhotoFormat.JPEG))

        compose.onNodeWithText(note).assertIsDisplayed()

        current = photoReady
        compose.onNodeWithText(note).assertDoesNotExist()
    }

    @Test
    fun videoChoicesAskForWhatIsTapped() {
        show(videoReady)

        compose.onNodeWithText("Never higher than your footage").assertIsDisplayed()
        compose.onNode(hasText("Recommended") and hasText("12.0 Mbit/s")).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Estimated size").performScrollTo().assertIsDisplayed()
        compose.onNode(hasText("720p") and hasClickAction()).performScrollTo().performClick()
        compose.onNode(hasText("24 fps") and hasClickAction()).performScrollTo().performClick()
        compose.onNode(hasText("H.265") and hasClickAction()).performScrollTo().performClick()
        compose.onNode(hasText("Smaller file") and hasClickAction()).performScrollTo().performClick()
        compose.onNode(hasText("320 kb/s") and hasClickAction()).performScrollTo().performClick()
        compose.onNode(hasText("Export") and hasClickAction()).performClick()

        assertEquals(listOf("resolution P720", "rate 24", "codec H265", "quality SMALLER", "audio 320", "export"), calls)
    }

    @Test
    fun offlineItemsAreWarnedAbout() {
        show(videoReady.copy(offlineItems = 2))

        compose.onNodeWithText("2 items can't be found", substring = true).assertExists()
    }

    @Test
    fun withEverythingOnlineThereIsNoWarning() {
        show(videoReady)

        compose.onNodeWithText("can't be found", substring = true).assertDoesNotExist()
    }

    @Test
    fun silentVideoHasNoAudioChoice() {
        show(videoReady.copy(video = videoReady.video!!.copy(audioKbps = emptyList())))

        compose.onNodeWithText("Audio").assertDoesNotExist()
    }

    @Test
    @Config(sdk = [28])
    fun androidNineAsksForStorageFirstAndARefusalStops() {
        val asked = mutableListOf<String>()
        var started = 0
        var refused = 0
        showStarter(answer = false, asked = asked, onStart = { started++ }, onRefused = { refused++ })

        compose.onNodeWithText("Start").performClick()

        assertEquals(listOf(Manifest.permission.WRITE_EXTERNAL_STORAGE), asked)
        assertEquals(0, started)
        assertEquals(1, refused)
    }

    @Test
    fun newerAndroidAsksForNotificationsAndExportsEitherWay() {
        val asked = mutableListOf<String>()
        var started = 0
        showStarter(answer = false, asked = asked, onStart = { started++ }, onRefused = {})

        compose.onNodeWithText("Start").performClick()

        assertEquals(listOf(Manifest.permission.POST_NOTIFICATIONS), asked)
        assertEquals(1, started)
    }

    /** A button wired through [rememberExportStart], with Android's permission answers replaced by [answer]. */
    private fun showStarter(answer: Boolean, asked: MutableList<String>, onStart: () -> Unit, onRefused: () -> Unit) {
        val registry = object : ActivityResultRegistry() {
            override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?) {
                asked += input as String
                dispatchResult(requestCode, answer)
            }
        }
        val owner = object : ActivityResultRegistryOwner {
            override val activityResultRegistry = registry
        }
        compose.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner) {
                val start = rememberExportStart(onStart = onStart, onStorageRefused = onRefused)
                Text("Start", modifier = Modifier.clickable(onClick = start))
            }
        }
    }

    private val slider = SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo)

    private companion object {
        val SETTINGS = VideoExportSettings(ResolutionPreset.P1080, 30, VideoCodec.H264, ExportQuality.RECOMMENDED, 192)

        val videoReady = ExportUiState(
            status = ExportUiState.Status.READY,
            title = "Trip",
            video = VideoOptions(
                choice = SETTINGS,
                resolutions = listOf(ResolutionPreset.P480, ResolutionPreset.P720, ResolutionPreset.P1080),
                frameRates = ExportRules.FRAME_RATES,
                codecs = listOf(VideoCodec.H264, VideoCodec.H265),
                audioKbps = ExportRules.AUDIO_KBPS,
                bitrates = mapOf(
                    ExportQuality.SMALLER to 7_200_000,
                    ExportQuality.RECOMMENDED to 12_000_000,
                    ExportQuality.HIGHER to 18_000_000,
                ),
                estimatedBytes = 15_240_000,
            ),
        )

        val sizes = listOf(
            PhotoSizeOption(PixelSize(6000, 4000), PhotoSizeOption.Kind.ORIGINAL),
            PhotoSizeOption(PixelSize(4096, 2731), PhotoSizeOption.Kind.LARGEST),
            PhotoSizeOption(PixelSize(2048, 1365), PhotoSizeOption.Kind.LONG_SIDE),
        )

        val photoReady = ExportUiState(
            status = ExportUiState.Status.READY,
            title = "Beach",
            photo = PhotoOptions(sizes, sizes[0], PhotoFormat.JPEG, 92),
        )
    }
}

/** Records each choice as a short line. */
private class RecordingExportActions(private val calls: MutableList<String>) : ExportActions {
    override fun selectResolution(resolution: ResolutionPreset) { calls += "resolution $resolution" }
    override fun selectFrameRate(frameRate: Int) { calls += "rate $frameRate" }
    override fun selectCodec(codec: VideoCodec) { calls += "codec $codec" }
    override fun selectQuality(quality: ExportQuality) { calls += "quality $quality" }
    override fun selectAudio(kbps: Int) { calls += "audio $kbps" }
    override fun selectPhotoSize(option: PhotoSizeOption) { calls += "size ${option.size}" }
    override fun selectPhotoFormat(format: PhotoFormat) { calls += "format $format" }
    override fun setPhotoQuality(quality: Int) { calls += "photo quality $quality" }
    override fun cancel() { calls += "cancel" }
    override fun retry() { calls += "retry" }
}
