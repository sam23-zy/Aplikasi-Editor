package com.frameflow.studio.device

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.MainActivity
import com.frameflow.studio.core.ui.TestTags
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import com.frameflow.studio.feature.editor.R as EditorR

/** A photo project: a look chosen in Filters survives recreation, and the photo exports. */
@RunWith(AndroidJUnit4::class)
class PhotoProjectDeviceTest {
    @get:Rule(order = 0)
    val permissions = AppDevice.permissions()

    @get:Rule(order = 1)
    val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun filterSurvivesRecreationAndExportSaves() {
        compose.newPhotoProject(AppDevice.seedMedia())
        openFilters()

        // The first look after "None".
        val look = compose.onAllNodes(tagStartsWith("look_")).fetchSemanticsNodes()
            .map { it.config[SemanticsProperties.TestTag] }
            .first { it != "look_none" }
        val name = compose.onNodeWithTag(look).fetchSemanticsNode().config.getOrElse(SemanticsProperties.Text) { emptyList() }
            .joinToString { it.text }
        assertNotEquals("The look $look has a name", "", name)
        compose.onNodeWithTag(look).performClick()
        compose.onNodeWithTag(look).assertIsSelected()

        compose.activityRule.scenario.recreate()
        compose.waitFor(hasTestTag(TestTags.PHOTO_CANVAS), PROJECT_MS)
        if (compose.onAllNodesWithTag(look).fetchSemanticsNodes().isEmpty()) openFilters()
        compose.onNodeWithTag(look).assertIsSelected()

        compose.onNode(hasContentDescription(AppDevice.str(EditorR.string.editor_export)) and hasClickAction()).performClick()
        compose.waitFor(hasTestTag(TestTags.EXPORT_START))
        compose.onNodeWithTag(TestTags.EXPORT_START).performClick()
        compose.waitFor(hasTestTag(TestTags.EXPORT_SAVED), EXPORT_MS)
    }

    private fun openFilters() {
        compose.onNodeWithTag("tool_filters").performClick()
        compose.waitFor(hasTestTag("look_none"))
        compose.waitUntil(SCREEN_MS) { compose.onAllNodes(tagStartsWith("look_")).fetchSemanticsNodes().size > 1 }
    }

    private companion object {
        const val EXPORT_MS = 60_000L
    }
}
