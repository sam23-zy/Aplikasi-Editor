package com.frameflow.studio.core.ui.report

import android.content.Intent
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import android.app.Application

@RunWith(AndroidJUnit4::class)
class ReportSheetTest {
    @get:Rule
    val compose = createComposeRule()

    private val application: Application = ApplicationProvider.getApplicationContext()
    private var dismissed = 0

    private val image = ReportSubject(ReportFeature.IMAGE, provider = "Stability AI", model = "Stable Image Core", prompt = "a red fox")

    private fun show(subject: ReportSubject = image) = compose.setContent {
        FrameflowTheme { ReportSheet(subject, onDismiss = { dismissed++ }) }
    }

    private fun open() = compose.onNode(hasText("Open report") and hasClickAction()).performScrollTo()

    private fun opened(): Intent? = shadowOf(application).nextStartedActivity

    @Test
    fun openReportWaitsForAReason() {
        show()

        open().assertIsNotEnabled()
        compose.onNodeWithText("Violence or gore").performScrollTo().performClick()
        open().assertIsEnabled()
    }

    @Test
    fun theReportOpensItsPageFilledIn() {
        show()

        compose.onNodeWithText("Violence or gore").performClick()
        compose.onNodeWithTag("report_details").performTextInput("a scary face")
        compose.onNodeWithText("Include my prompt").performScrollTo().performClick()
        compose.onNodeWithText(
            "Sent: the feature, the provider and model, the app version, the date, your reason and details, and your prompt. Never the result itself, a key or a file name.",
        ).assertExists()
        open().performClick()

        val intent = opened()!!
        assertEquals(Intent.ACTION_VIEW, intent.action)
        val url = intent.dataString!!
        assertTrue(url, url.startsWith("https://github.com/sam23-zy/Aplikasi-Editor/issues/new?template=content-report.yml&title=Content%20report%3A%20Image%20generation"))
        assertTrue(url, url.contains("&reason=Violence%20or%20gore&details=a%20scary%20face&prompt=a%20red%20fox&app=FRAMEFLOW%20Studio%20"))
        assertTrue(url, url.contains("&provider=Stability%20AI%20%C2%B7%20Stable%20Image%20Core&"))
        assertEquals("the sheet closes once the page opens", 1, dismissed)
    }

    @Test
    fun thePromptStaysOutUnlessTicked() {
        show()

        compose.onNodeWithText("Hate or harassment").performClick()
        compose.onNodeWithText("Reports on GitHub are public.").performScrollTo().assertExists()
        open().performClick()

        assertTrue(opened()!!.dataString!!.contains("&prompt=&app="))
    }

    @Test
    fun withoutAPromptThereIsNothingToInclude() {
        show(ReportSubject(ReportFeature.ERASE, provider = "Stability AI", model = "Erase", prompt = null))

        compose.onNodeWithText("Something else").assertExists()
        compose.onNodeWithText("Include my prompt").assertDoesNotExist()
    }

    @Test
    fun aPhoneWithNoBrowserIsTold() {
        shadowOf(application).checkActivities(true)
        show()

        compose.onNodeWithText("Dangerous or illegal").performClick()
        open().performClick()

        compose.onNodeWithText("No browser on this phone can open the report.").performScrollTo().assertExists()
        assertNull(opened())
        assertEquals(0, dismissed)
    }
}
