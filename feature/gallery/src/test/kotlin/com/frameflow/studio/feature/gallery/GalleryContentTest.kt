package com.frameflow.studio.feature.gallery

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.remember
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.media.store.AlbumGrouping
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.testing.deviceMedia
import kotlin.test.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w400dp-h860dp")
class GalleryContentTest {
    @get:Rule
    val compose = createComposeRule()

    private val calls = mutableListOf<String>()

    private fun show(state: GalleryUiState, blocked: Boolean = false) {
        compose.setContent {
            FrameflowTheme {
                GalleryContent(
                    state = state,
                    blocked = blocked,
                    snackbar = remember { SnackbarHostState() },
                    onClose = { calls += "close" },
                    onSelectTab = { calls += "tab:$it" },
                    onOpenAlbum = { calls += "album:${it.id}" },
                    onCloseAlbum = { calls += "closeAlbum" },
                    onToggle = { calls += "toggle:${it.id}" },
                    onRemove = { calls += "remove:$it" },
                    onPreview = { calls += "preview:${it.id}" },
                    onClosePreview = { calls += "closePreview" },
                    onConfirm = { calls += "confirm" },
                    onCancelImport = { calls += "cancelImport" },
                    onAllowAccess = { calls += "allow" },
                    onOpenSettings = { calls += "settings" },
                    onUseSystemPicker = { calls += "systemPicker" },
                    onManageAccess = { calls += "manage" },
                )
            }
        }
    }

    private val first = deviceMedia(1)
    private val second = deviceMedia(2)
    private val library = GalleryUiState(
        mode = GalleryMode.NEW_VIDEO_PROJECT,
        access = MediaAccessLevel.FULL,
        videos = listOf(second, first),
        albums = AlbumGrouping.group(listOf(second, first)),
    )

    @Test
    fun withoutAccessTheUserCanAllowItOrUseTheSystemPicker() {
        show(GalleryUiState(GalleryMode.NEW_VIDEO_PROJECT, access = MediaAccessLevel.NOT_REQUESTED))

        compose.onNodeWithText("Allow access").performClick()
        compose.onNodeWithText("Use system picker").performClick()

        assertEquals(listOf("allow", "systemPicker"), calls)
    }

    @Test
    fun onceAndroidStopsAskingTheUserIsSentToSettings() {
        show(GalleryUiState(GalleryMode.NEW_VIDEO_PROJECT, access = MediaAccessLevel.DENIED), blocked = true)

        compose.onNodeWithText("Allow access").assertDoesNotExist()
        compose.onNodeWithText("Open settings").performClick()

        assertEquals(listOf("settings"), calls)
    }

    @Test
    fun pickedItemsShowTheirNumbersAndTheTrayCreatesTheProject() {
        show(
            library.copy(
                selection = SelectionState(listOf(2, 1)),
                selectedItems = listOf(second, first),
                totalDurationUs = 10_000_000,
            ),
        )

        compose.onNode(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Selected, number 1")).assertExists()
        compose.onNode(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Selected, number 2")).assertExists()
        compose.onNodeWithText("2 selected").assertIsDisplayed()
        compose.onNodeWithText("0:10").assertIsDisplayed()
        compose.onNodeWithContentDescription("Remove number 1").performClick()
        compose.onNodeWithText("Create").performClick()

        assertEquals(listOf("remove:2", "confirm"), calls)
    }

    @Test
    fun quickToolsSayWhatThePickIsFor_andOpenIt() {
        val picked = library.copy(selection = SelectionState(listOf(2)), selectedItems = listOf(second), totalDurationUs = 5_000_000)

        show(picked.copy(mode = GalleryMode.QUICK_TRIM))
        compose.onNode(hasText("Trim a video") and isHeading()).assertIsDisplayed()
        compose.onNodeWithText("Open").performClick()

        assertEquals(listOf("confirm"), calls)
    }

    @Test
    fun theSpeedQuickToolSaysWhatThePickIsFor() {
        show(library.copy(mode = GalleryMode.QUICK_SPEED))

        compose.onNode(hasText("Change a video's speed") and isHeading()).assertIsDisplayed()
    }

    @Test
    fun theTrayStaysHiddenUntilSomethingIsPicked() {
        show(library)

        compose.onNodeWithText("Create").assertDoesNotExist()
        compose.onAllNodesWithContentDescription("Video, 0:05").assertCountEquals(2)
    }

    @Test
    fun partialAccessOffersToShareMore() {
        show(library.copy(access = MediaAccessLevel.PARTIAL))

        compose.onNodeWithText("Manage").performClick()

        assertEquals(listOf("manage"), calls)
    }

    @Test
    fun albumsListAllMediaFirstAndOpenOnTap() {
        show(library.copy(tab = GalleryTab.ALBUM))

        compose.onNodeWithText("All media").assertIsDisplayed()
        compose.onNodeWithText("Camera").performClick()

        assertEquals(listOf("album:camera"), calls)
    }

    @Test
    fun importShowsRealProgressAndCanBeCancelled() {
        show(library.copy(importProgress = ImportProgress(done = 3, total = 12)))

        compose.onNodeWithText("Reading 3 of 12").assertIsDisplayed()
        compose.onNodeWithText("Cancel").performClick()

        assertEquals(listOf("cancelImport"), calls)
    }

    @Test
    fun photoModesShowNoVideoTabAndNoLength() {
        val photo = deviceMedia(5, MediaKind.IMAGE)
        show(
            GalleryUiState(
                mode = GalleryMode.NEW_PHOTO_PROJECT,
                access = MediaAccessLevel.FULL,
                photos = listOf(photo),
                selection = SelectionState(listOf(5)),
                selectedItems = listOf(photo),
                totalDurationUs = 3_000_000,
            ),
        )

        compose.onNodeWithText("Video").assertDoesNotExist()
        compose.onNodeWithText("1 selected").assertIsDisplayed()
        compose.onNodeWithText("0:03").assertDoesNotExist()
    }
}
