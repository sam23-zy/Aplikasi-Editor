package com.frameflow.studio.feature.export

import android.text.format.Formatter
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.media.export.VideoExportSettings
import com.frameflow.studio.core.model.ExportQuality
import com.frameflow.studio.core.model.ResolutionPreset
import com.frameflow.studio.core.model.ResolutionPreset.P480
import com.frameflow.studio.core.model.ResolutionPreset.P720
import com.frameflow.studio.core.model.TimeFormat
import com.frameflow.studio.core.model.VideoCodec
import com.frameflow.studio.core.model.VideoCodec.H264
import kotlin.test.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CompressScreenTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val calls = mutableListOf<String>()

    private val actions = object : CompressActions {
        override fun selectResolution(resolution: ResolutionPreset) {
            calls += "resolution $resolution"
        }

        override fun selectCodec(codec: VideoCodec) {
            calls += "codec $codec"
        }

        override fun selectQuality(quality: ExportQuality) {
            calls += "quality $quality"
        }

        override fun cancel() {
            calls += "cancel"
        }

        override fun retry() {
            calls += "retry"
        }
    }

    @Test
    fun showsTheVideoAndTheEstimate() {
        show(READY)
        val context = compose.activity

        compose.onNode(hasText("Compress") and isHeading()).assertIsDisplayed()
        compose.onNodeWithText("Holiday.mp4").assertIsDisplayed()
        val facts = "1280 × 720 · ${TimeFormat.duration(60_000_000)} · ${Formatter.formatShortFileSize(context, 120_000_000)} · 16.0 Mbit/s"
        compose.onNodeWithText(facts).assertIsDisplayed()
        val estimate = "About ${Formatter.formatShortFileSize(context, 45_000_000)} (now ${Formatter.formatShortFileSize(context, 120_000_000)})"
        compose.onNodeWithText(estimate).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Frame rate").assertDoesNotExist()
        compose.onNodeWithText("Audio").assertDoesNotExist()

        compose.onNode(hasText("480p") and hasClickAction()).performScrollTo().performClick()
        compose.onNode(hasText("Smaller file") and hasClickAction()).performScrollTo().performClick()
        compose.onNode(hasText("Compress") and hasClickAction()).performClick()

        assertEquals(listOf("resolution P480", "quality SMALLER", "compress"), calls)
    }

    @Test
    fun unreadableVideoSaysSoWithBack() {
        show(CompressUiState(status = CompressUiState.Status.UNREADABLE))

        compose.onNodeWithText("This video can't be read").assertIsDisplayed()
        compose.onNode(hasText("Back") and hasClickAction()).performClick()

        assertEquals(listOf("back"), calls)
    }

    @Test
    fun aSmallVideoSaysItIsSmallAlready() {
        show(CompressUiState(status = CompressUiState.Status.TOO_SMALL))

        compose.onNodeWithText("This video is already small").assertIsDisplayed()
        compose.onNode(hasText("Compress") and hasClickAction()).assertDoesNotExist()
    }

    @Test
    fun theRunningCompressionCanBeCancelled() {
        show(READY.copy(export = ExportState.Running(ExportJob.Compress("content://v", "Holiday.mp4", READY.options!!.choice), 30)))

        compose.onNodeWithText("30%").assertIsDisplayed()
        compose.onNodeWithText("Cancel").performClick()

        assertEquals(listOf("cancel"), calls)
    }

    private fun show(state: CompressUiState) {
        compose.setContent {
            FrameflowTheme {
                CompressContent(state = state, actions = actions, onCompress = { calls += "compress" }, onBack = { calls += "back" })
            }
        }
    }

    private companion object {
        val READY = CompressUiState(
            status = CompressUiState.Status.READY,
            video = SourceVideo("Holiday.mp4", 1280, 720, 60_000_000, 120_000_000, 16_000_000),
            options = CompressOptions(
                choice = VideoExportSettings(P720, 30, H264, ExportQuality.RECOMMENDED, 128, maxVideoBps = 15_872_000),
                resolutions = listOf(P480, P720),
                codecs = listOf(H264),
                bitrates = mapOf(ExportQuality.SMALLER to 3_000_000, ExportQuality.RECOMMENDED to 5_000_000, ExportQuality.HIGHER to 7_500_000),
                estimatedBytes = 45_000_000,
            ),
        )
    }
}
