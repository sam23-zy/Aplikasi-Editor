package com.frameflow.studio

import android.Manifest
import android.provider.MediaStore
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.ai.autoedit.AutoEditAvailability
import com.frameflow.studio.core.ai.autoedit.AutoEditEngines
import com.frameflow.studio.core.ai.autoedit.NanoAvailability
import com.frameflow.studio.core.ai.di.AutoEditAvailabilityModule
import com.frameflow.studio.core.data.project.ProjectRepository
import com.frameflow.studio.core.model.AppSettings
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.ProjectType
import com.frameflow.studio.core.testing.FakeAutoEditAvailability
import dagger.hilt.android.testing.BindValue
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import dagger.hilt.android.testing.UninstallModules
import javax.inject.Inject
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@HiltAndroidTest
@UninstallModules(AutoEditAvailabilityModule::class)
@RunWith(AndroidJUnit4::class)
@Config(application = HiltTestApplication::class, qualifiers = "w400dp-h860dp")
class NavigationTest {

    @get:Rule(order = 0)
    val hilt = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val compose = createAndroidComposeRule<MainActivity>()

    @Inject
    lateinit var projects: ProjectRepository

    /** The AIs Auto Edit can use: none, as on a phone with no key and no Gemini Nano, unless a test says. */
    private val ai = FakeAutoEditAvailability(NO_AI)

    @BindValue
    @JvmField
    val availability: AutoEditAvailability = ai

    @Test
    fun everyTabOpensItsScreen() {
        val tabs = listOf(
            "Projects" to "Projects",
            "AI Studio" to "AI Studio",
            "Templates" to "Templates",
            "Settings" to "Settings",
            "Home" to "FRAMEFLOW",
        )
        for ((tab, title) in tabs) {
            compose.onNode(hasText(tab) and isTab).performClick()
            compose.onNode(hasText(title) and isHeading()).assertIsDisplayed()
        }
    }

    @Test
    fun backFromProjectsReturnsHome() {
        compose.onNode(hasText("Projects") and isTab).performClick()
        compose.onNode(hasText("Projects") and isHeading()).assertIsDisplayed()

        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }

        compose.onNode(hasText("FRAMEFLOW") and isHeading()).assertIsDisplayed()
    }

    @Test
    fun recentlyDeletedOpensFromProjectsAndBackReturns() {
        compose.onNode(hasText("Projects") and isTab).performClick()
        compose.onNodeWithContentDescription("More options").performClick()
        compose.onNodeWithText("Recently deleted").performClick()

        compose.onNode(hasText("Recently deleted") and isHeading()).assertIsDisplayed()
        compose.onAllNodes(isTab).assertCountEquals(0)

        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }

        compose.onNode(hasText("Projects") and isHeading()).assertIsDisplayed()
    }

    @Test
    fun withNoProjectsNewVideoOnProjectsOpensTheGallery() {
        compose.onNode(hasText("Projects") and isTab).performClick()
        compose.onNode(hasText("New video") and isButton).performClick()

        compose.onNode(hasText("New video") and isHeading()).assertIsDisplayed()
    }

    @Test
    fun newVideoOnHomeOpensTheGalleryAndBackReturns() {
        compose.onNode(hasText("New video") and isButton).performClick()
        compose.onNode(hasText("New video") and isHeading()).assertIsDisplayed()

        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }

        compose.onNode(hasText("FRAMEFLOW") and isHeading()).assertIsDisplayed()
    }

    @Test
    fun newPhotoOnHomeOpensTheGalleryForOnePhoto() {
        compose.onNode(hasText("New photo") and isButton).performClick()

        compose.onNode(hasText("New photo") and isHeading()).assertIsDisplayed()
    }

    @Test
    fun trimAndSpeedOnHomeOpenTheGalleryForOneVideo() {
        compose.onNode(hasText("Trim") and isButton).performScrollTo().performClick()
        compose.onNode(hasText("Trim a video") and isHeading()).assertIsDisplayed()

        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.onNode(hasText("Speed") and isButton).performScrollTo().performClick()

        compose.onNode(hasText("Change a video's speed") and isHeading()).assertIsDisplayed()
    }

    @Test
    fun compressGoesThroughTheGalleryToItsScreen() {
        Robolectric.setupContentProvider(OneVideoMediaStore::class.java, MediaStore.AUTHORITY)
        shadowOf(compose.activity.application).grantPermissions(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO)

        compose.onNode(hasText("Compress") and isButton).performScrollTo().performClick()

        compose.onNode(hasText("Compress a video") and isHeading()).assertIsDisplayed()
        compose.onNode(hasText("Video") and isTab).assertIsDisplayed()
        compose.onNode(hasText("Photo") and isTab).assertDoesNotExist()
        val video = hasContentDescription("Video, ", substring = true)
        compose.waitUntil(5_000) { compose.onAllNodes(video).fetchSemanticsNodes().isNotEmpty() }
        compose.onNode(video).performClick()
        compose.onNode(hasText("Open") and isButton).performClick()

        // Robolectric cannot decode the file, so the Compress screen says so.
        compose.waitUntil(5_000) { compose.onAllNodes(hasText("This video can't be read")).fetchSemanticsNodes().isNotEmpty() }
        compose.onNode(hasText("Compress") and isHeading()).assertIsDisplayed()
        compose.onNode(hasText("Back") and isButton).performClick()
        compose.onNode(hasText("Compress") and isButton).assertIsDisplayed()
    }

    @Test
    fun autoEditGoesThroughTheGalleryAndBackReturnsToThePicks() {
        ai.state.value = GEMINI
        Robolectric.setupContentProvider(OneVideoMediaStore::class.java, MediaStore.AUTHORITY)
        shadowOf(compose.activity.application).grantPermissions(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO)

        // With Gemini, the gate goes straight on to the gallery.
        compose.onNode(hasText("Auto Edit") and isButton).performScrollTo().performClick()

        compose.onNode(hasText("Choose for Auto Edit") and isHeading()).assertIsDisplayed()
        compose.onNode(hasText("Video") and isTab).assertIsDisplayed()
        compose.onNode(hasText("Photo") and isTab).assertIsDisplayed()
        val video = hasContentDescription("Video, ", substring = true)
        compose.waitUntil(5_000) { compose.onAllNodes(video).fetchSemanticsNodes().isNotEmpty() }
        compose.onNode(video).performClick()
        compose.onNode(hasText("Next") and isButton).performClick()

        // Robolectric cannot decode the file, so Auto Edit says so and offers Back.
        compose.waitUntil(5_000) { compose.onAllNodes(hasText("None of these files can be read")).fetchSemanticsNodes().isNotEmpty() }
        compose.onNode(hasText("Auto Edit") and isHeading()).assertIsDisplayed()
        compose.onNode(hasText("Back") and isButton).performClick()

        // Back at the gallery, with the pick still made, to change it.
        compose.onNode(hasText("Choose for Auto Edit") and isHeading()).assertIsDisplayed()
        compose.onNode(hasText("Next") and isButton).assertIsDisplayed()
    }

    @Test
    fun autoEditWithoutAiAsksForItAndConnectGeminiOpensGeminisKey() {
        compose.onNode(hasText("Auto Edit") and isButton).performScrollTo().performClick()

        compose.onNode(hasText("Auto Edit needs AI") and isHeading()).assertIsDisplayed()
        compose.onNode(hasText("Choose for Auto Edit") and isHeading()).assertDoesNotExist()
        compose.onNode(hasTestTag("auto_edit_connect_gemini")).performClick()

        compose.onNode(hasText("AI providers") and isHeading()).assertIsDisplayed()
        compose.onNode(hasTestTag("enter_key_GEMINI")).assertIsDisplayed()

        // The gate left as AI providers opened, so Back returns Home.
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.onNode(hasText("FRAMEFLOW") and isHeading()).assertIsDisplayed()
    }

    @Test
    fun theTemplatesToolOpensTheTemplatesTab() {
        compose.onNode(hasText("Templates") and isButton).performScrollTo().performClick()

        compose.onNode(hasText("Templates") and isHeading()).assertIsDisplayed()
        compose.onNode(hasText("Templates") and isTab).assertIsSelected()
    }

    @Test
    fun anAiToolLeadsToAiStudio() {
        // The tool opens AI Studio itself, where its status is shown.
        compose.onNode(hasText("AI video") and isButton).performScrollTo().performClick()

        compose.onNode(hasText("AI Studio") and isHeading()).assertIsDisplayed()
        compose.onNode(hasText("AI Studio") and isTab).assertIsSelected()
    }

    @Test
    fun eachSettingsPageOpensWithoutTheTabsAndBackReturnsToSettings() {
        compose.onNode(hasText("Settings") and isTab).performClick()
        val pages = listOf("Storage" to "Storage", "Privacy" to "Privacy", "About FRAMEFLOW Studio" to "About")
        for ((row, title) in pages) {
            openSettingsRow(row)

            compose.onNode(hasText(title) and isHeading()).assertIsDisplayed()
            compose.onAllNodes(isTab).assertCountEquals(0)

            compose.onNode(hasContentDescription("Back") and hasClickAction()).performClick()
            compose.onNode(hasText("Settings") and isHeading()).assertIsDisplayed()
        }
    }

    @Test
    fun settingsOpensAiProviders() {
        compose.onNode(hasText("Settings") and isTab).performClick()
        openSettingsRow("AI providers")

        compose.onNode(hasText("AI providers") and isHeading()).assertIsDisplayed()
        // The providers come from storage, read off the main thread.
        compose.waitUntil(5_000) { compose.onAllNodesWithText("Groq").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Groq").assertIsDisplayed()
        compose.onAllNodes(isTab).assertCountEquals(0)

        compose.onNode(hasContentDescription("Back") and hasClickAction()).performClick()
        compose.onNode(hasText("Settings") and isHeading()).assertIsDisplayed()
    }

    @Test
    fun aboutShowsThisBuildAndOpensTheLicences() {
        compose.onNode(hasText("Settings") and isTab).performClick()
        openSettingsRow("About FRAMEFLOW Studio")

        compose.onNode(hasText(BuildConfig.VERSION_NAME)).assertIsDisplayed()
        compose.onNode(hasText(BuildConfig.COMMIT, substring = true)).assertIsDisplayed()

        compose.onNode(hasText("Open-source licences") and isButton).performClick()
        compose.onNode(hasText("Open-source licences") and isHeading()).assertIsDisplayed()

        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }

        compose.onNode(hasText("About") and isHeading()).assertIsDisplayed()
    }

    @Test
    fun exportOpensFromTheEditor() {
        hilt.inject()
        runBlocking {
            val clip = MediaAsset(
                id = "v1",
                uri = "content://media/external/video/media/1",
                kind = MediaKind.VIDEO,
                displayName = "VID_1.mp4",
                durationUs = 5_000_000,
                width = 1920,
                height = 1080,
            )
            projects.createProject(ProjectType.VIDEO, listOf(clip), AppSettings(), name = "Trip")
        }
        val trip = hasText("Trip") and hasClickAction()
        // Home learns of the project from the database, a moment later.
        compose.waitUntil(5_000) { compose.onAllNodes(trip).fetchSemanticsNodes().isNotEmpty() }
        compose.onNode(trip).performScrollTo().performClick()

        // The editor reads the project off the main thread before its top bar offers Export.
        compose.waitUntil(5_000) { compose.onAllNodes(hasContentDescription("Export")).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithContentDescription("Export").performClick()
        compose.onNode(hasText("Export") and isHeading()).assertIsDisplayed()

        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }

        compose.onNodeWithContentDescription("Export").assertIsDisplayed()
    }

    /** Settings is a lazy list: rows below the fold exist only once scrolled to. */
    private fun openSettingsRow(title: String) {
        val row = hasText(title) and isButton
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(row)
        compose.onNode(row).performClick()
    }

    private val isTab = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)
    private val isButton = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button)

    private companion object {
        val NO_AI = AutoEditEngines(gemini = false, geminiModel = null, nano = NanoAvailability.NOT_ON_THIS_PHONE)
        val GEMINI = AutoEditEngines(gemini = true, geminiModel = "Gemini 3 Flash", nano = NanoAvailability.NOT_ON_THIS_PHONE)
    }
}
