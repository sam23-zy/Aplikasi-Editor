package com.frameflow.studio.device

import android.util.Log
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.navigation.TopLevelDestination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import com.frameflow.studio.feature.aistudio.R as AiStudioR

/** Every AI feature says where it stands, and one that works on the phone opens. */
@RunWith(AndroidJUnit4::class)
class AiStudioDeviceTest {
    @get:Rule(order = 0)
    val permissions = AppDevice.permissions()

    @get:Rule(order = 1)
    val compose = appComposeRule()

    private val places = listOf(AiStudioR.string.ai_place_on_device, AiStudioR.string.ai_place_cloud, AiStudioR.string.ai_place_both)
        .map(AppDevice::str)
    private val available = AppDevice.str(AiStudioR.string.ai_status_available)
    private val statuses = listOf(
        AiStudioR.string.ai_status_available,
        AiStudioR.string.ai_status_in_development,
        AiStudioR.string.ai_status_requires_api,
        AiStudioR.string.ai_status_not_on_this_phone,
    ).map(AppDevice::str)

    /** "In development · Phase 7" is the in-development label with its phase. */
    private fun isStatus(text: String) = text in statuses || text.startsWith(AppDevice.str(AiStudioR.string.ai_status_in_development) + " ·")

    /** A feature row: the one item that names where the feature runs. */
    private val featureRow = SemanticsMatcher("an AI feature row") { node -> node.texts().any(::isPlace) }

    private fun isPlace(text: String) = places.any { text == it || text.startsWith("$it · ") }

    @Test
    fun everyFeatureShowsAStatusAndAnAvailableOneOpens() {
        // Each step is logged: on Android 14 and 16 emulators this test's process has ended with no
        // crash logged, before the rows showed; the next test logs how it ended (ExitReasonListener).
        Log.w("FfDiag", "ai studio: opening the tab")
        compose.openTab(TopLevelDestination.AI_STUDIO)
        val title = AppDevice.str(AiStudioR.string.ai_studio_title)
        compose.waitFor(heading(title))
        Log.w("FfDiag", "ai studio: title shown")
        compose.waitFor(featureRow)
        Log.w("FfDiag", "ai studio: open")

        // Each row's name, its status and where it runs, in list order.
        val rows = linkedMapOf<String, Pair<String?, String>>()
        val list = compose.onNode(VERTICAL_LIST)
        var unchanged = 0
        while (unchanged < 2) {
            val before = rows.size
            for (node in compose.onAllNodes(featureRow).fetchSemanticsNodes()) {
                val texts = node.texts()
                rows.getOrPut(texts.first()) { texts.firstOrNull(::isStatus) to texts.first(::isPlace) }
            }
            unchanged = if (rows.size == before) unchanged + 1 else 0
            list.performTouchInput { swipeUp() }
            compose.waitForIdle()
        }

        Log.w("FfDiag", "ai studio: rows $rows")
        assertTrue("AI Studio lists features", rows.isNotEmpty())
        val withoutStatus = rows.filterValues { it.first == null }.keys
        assertEquals("Features without one of the four statuses: $withoutStatus", emptySet<String>(), withoutStatus)

        val onPhone = AppDevice.str(AiStudioR.string.ai_place_on_device)
        val feature = rows.entries.firstOrNull { (_, value) -> value.first == available && value.second == onPhone }?.key
        assertNotNull("A feature available on this phone, among $rows", feature)
        val row = hasText(feature!!) and hasClickAction()
        list.performScrollToNode(row)
        Log.w("FfDiag", "ai studio: opening $feature")
        compose.onNode(row).performClick()
        // Its own screen, with its own title, replaces AI Studio.
        compose.waitFor(isHeading() and !hasText(title), PROJECT_MS)
    }

    private companion object {
        val VERTICAL_LIST = SemanticsMatcher("a vertical list") { it.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange) != null }

        fun SemanticsNode.texts(): List<String> = config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }
    }
}
