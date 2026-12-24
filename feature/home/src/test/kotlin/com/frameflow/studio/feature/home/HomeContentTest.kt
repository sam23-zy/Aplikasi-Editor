package com.frameflow.studio.feature.home

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.remember
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.model.AspectRatio
import com.frameflow.studio.core.model.ProjectSummary
import com.frameflow.studio.core.model.ProjectType
import kotlin.test.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w400dp-h860dp")
class HomeContentTest {
    @get:Rule
    val compose = createComposeRule()

    private val calls = mutableListOf<String>()

    private fun show(state: HomeUiState) {
        compose.setContent {
            FrameflowTheme {
                HomeContent(
                    state = state,
                    snackbar = remember { SnackbarHostState() },
                    onNewVideo = { calls += "newVideo" },
                    onNewPhoto = { calls += "newPhoto" },
                    onImport = { calls += "import" },
                    onOpenProject = { calls += "open:$it" },
                    onDismissResume = { calls += "dismissResume" },
                    onSeeAllProjects = { calls += "seeAll" },
                    onOpenDrafts = { calls += "drafts" },
                    onOpenTemplates = { calls += "templates" },
                    onOpenAiStudio = { calls += "aiStudio" },
                    onQuickTool = { calls += "quick:$it" },
                    onCancelImport = { calls += "cancelImport" },
                )
            }
        }
    }

    private fun project(id: String, name: String, type: ProjectType = ProjectType.VIDEO, durationUs: Long = 0) =
        ProjectSummary(
            id = id,
            name = name,
            type = type,
            createdAtMillis = 0,
            updatedAtMillis = System.currentTimeMillis(),
            lastOpenedAtMillis = null,
            durationUs = durationUs,
            aspectRatio = AspectRatio.Portrait9x16,
            clipCount = 1,
            thumbnailPath = null,
            exportedAtMillis = null,
            deletedAtMillis = null,
        )

    private val trip = project("p1", "Trip", durationUs = 42_000_000)
    private val portrait = project("p2", "Portrait", type = ProjectType.PHOTO)
    private val withProjects = HomeUiState(loaded = true, recent = listOf(trip, portrait), draftCount = 2)

    @Test
    fun theWordmarkHeadsTheScreen() {
        show(HomeUiState(loaded = true))

        compose.onNode(hasText("FRAMEFLOW") and isHeading()).assertIsDisplayed()
    }

    @Test
    fun theTwoMainActionsStartProjects() {
        show(HomeUiState(loaded = true))

        compose.onNodeWithText("New video").performClick()
        compose.onNodeWithText("New photo").performClick()

        assertEquals(listOf("newVideo", "newPhoto"), calls)
    }

    @Test
    fun recentProjectsShowTheirLengthAndOpen() {
        show(withProjects)

        compose.onNodeWithText("0:42", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Photo", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Portrait").performScrollTo().performClick()

        assertEquals(listOf("open:p2"), calls)
    }

    @Test
    fun seeAllOpensTheProjectList() {
        show(withProjects)

        compose.onNodeWithText("See all").performClick()

        assertEquals(listOf("seeAll"), calls)
    }

    @Test
    fun withoutProjectsHomeInvitesTheFirstOne() {
        show(HomeUiState(loaded = true))

        compose.onNodeWithText("No projects yet", substring = true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("See all").assertDoesNotExist()
        compose.onNodeWithText("Drafts").assertDoesNotExist()
    }

    @Test
    fun nothingClaimsThereAreNoProjectsBeforeTheListIsRead() {
        show(HomeUiState(loaded = false))

        compose.onNodeWithText("No projects yet", substring = true).assertDoesNotExist()
    }

    @Test
    fun theProjectLeftOpenIsOfferedForResuming() {
        show(withProjects.copy(resume = trip))

        compose.onNodeWithText("Continue editing").assertIsDisplayed()
        compose.onNodeWithText("Resume").performClick()
        compose.onNodeWithContentDescription("Dismiss").performClick()

        assertEquals(listOf("open:p1", "dismissResume"), calls)
    }

    @Test
    fun noResumeRowWithoutAnOffer() {
        show(withProjects)

        compose.onNodeWithText("Continue editing").assertDoesNotExist()
    }

    @Test
    fun theDraftsLinkShowsHowManyThereAre() {
        show(withProjects.copy(draftCount = 7))

        compose.onNodeWithText("7").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Drafts").performClick()

        assertEquals(listOf("drafts"), calls)
    }

    @Test
    fun importAndTemplatesWorkNow() {
        show(withProjects)

        compose.onNodeWithText("Import").performScrollTo().performClick()
        compose.onNodeWithText("Templates").performScrollTo().performClick()

        assertEquals(listOf("import", "templates"), calls)
    }

    @Test
    fun aToolNotBuiltYetSaysWhichPhaseBringsIt() {
        show(withProjects)

        compose.onNodeWithText("AI video").performScrollTo().performClick()
        compose.onNodeWithText("AI video is coming in Phase 6.").assertIsDisplayed()

        compose.onNodeWithText("AI photo").performScrollTo().performClick()
        compose.onNodeWithText("AI photo is coming in Phase 6.").assertIsDisplayed()
        compose.onNodeWithText("AI video is coming in Phase 6.").assertDoesNotExist()

        assertEquals(emptyList(), calls)
    }

    @Test
    fun autoEditToolOpensTheGallery() {
        show(withProjects)

        compose.onNodeWithText("Auto Edit").performScrollTo().performClick()

        assertEquals(listOf("quick:AUTO_EDIT"), calls)
        compose.onNodeWithText("Auto Edit is coming in Phase 5.").assertDoesNotExist()
        // Only the two AI tools still wait for their phase.
        compose.onAllNodesWithText("Soon").assertCountEquals(2)
    }

    @Test
    fun trimAndSpeedOpenTheirQuickTools() {
        show(withProjects)

        compose.onNodeWithText("Trim").performScrollTo().performClick()
        compose.onNodeWithText("Speed").performScrollTo().performClick()

        assertEquals(listOf("quick:TRIM", "quick:SPEED"), calls)
        compose.onNodeWithText("Trim is coming in Phase 2.").assertDoesNotExist()
    }

    @Test
    fun compressOpensItsQuickTool() {
        show(withProjects)

        compose.onNodeWithText("Compress").performScrollTo().performClick()

        assertEquals(listOf("quick:COMPRESS"), calls)
        compose.onNodeWithText("Compress is coming in Phase 3.").assertDoesNotExist()
    }

    @Test
    fun anAiToolPointsToAiStudio() {
        show(withProjects)

        compose.onNodeWithText("AI video").performScrollTo().performClick()
        compose.onNodeWithText("AI video is coming in Phase 6.").assertIsDisplayed()
        compose.onNodeWithText("Open AI Studio").performClick()

        assertEquals(listOf("aiStudio"), calls)
    }

    @Test
    fun anImportShowsItsRealProgressAndCanBeCancelled() {
        show(withProjects.copy(importing = ImportProgress(done = 1, total = 3)))

        compose.onNodeWithText("Reading 1 of 3").assertIsDisplayed()
        compose.onNodeWithText("Cancel").performClick()

        assertEquals(listOf("cancelImport"), calls)
    }

    @Test
    fun onceEveryFileIsReadTheProjectIsBeingCreated() {
        show(withProjects.copy(importing = ImportProgress(done = 3, total = 3)))

        compose.onNodeWithText("Creating project…").assertIsDisplayed()
    }
}
