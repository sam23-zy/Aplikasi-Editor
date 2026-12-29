package com.frameflow.studio.feature.projects

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.remember
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasProgressBarRangeInfo
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.longClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.model.AspectRatio
import com.frameflow.studio.core.model.ProjectFilter
import com.frameflow.studio.core.model.ProjectSort
import com.frameflow.studio.core.model.ProjectSummary
import com.frameflow.studio.core.model.ProjectType
import kotlin.test.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w400dp-h860dp")
class ProjectsContentTest {
    @get:Rule
    val compose = createComposeRule()

    private val calls = mutableListOf<String>()

    private fun show(state: ProjectsUiState) {
        compose.setContent {
            FrameflowTheme {
                ProjectsContent(
                    state = state,
                    snackbar = remember { SnackbarHostState() },
                    onQueryChange = { calls += "query:$it" },
                    onFilterChange = { calls += "filter:$it" },
                    onSortChange = { calls += "sort:$it" },
                    onClearSearchAndFilter = { calls += "clear" },
                    onOpenProject = { calls += "open:$it" },
                    onRename = { id, name -> calls += "rename:$id:$name" },
                    onDuplicate = { calls += "duplicate:$it" },
                    onExport = { calls += "export:$it" },
                    onDelete = { calls += "delete:$it" },
                    onImport = { calls += "import" },
                    onOpenTrash = { calls += "trash" },
                    onNewVideo = { calls += "newVideo" },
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

    private val bali = project("p1", "Bali Trip", durationUs = 42_000_000)
    private val portrait = project("p2", "Portrait", type = ProjectType.PHOTO)
    private val listed = ProjectsUiState(loaded = true, projects = listOf(bali, portrait), totalCount = 2, trashCount = 3)

    private fun openMenuOf(name: String) {
        compose.onNodeWithContentDescription("More options for $name").performClick()
    }

    @Test
    fun everyProjectShowsItsName() {
        show(listed)

        compose.onNodeWithText("Bali Trip").assertIsDisplayed()
        compose.onNodeWithText("Portrait").assertIsDisplayed()
    }

    @Test
    fun aVideoShowsItsLength() {
        show(listed)

        compose.onNodeWithText("0:42").assertIsDisplayed()
    }

    @Test
    fun theCountSaysHowManyProjectsAreShown() {
        show(listed)

        compose.onNodeWithText("2 projects").assertIsDisplayed()
    }

    @Test
    fun theCountIsOfTheProjectsShownNotAll() {
        show(listed.copy(projects = listOf(bali), totalCount = 5, query = "bali"))

        compose.onNodeWithText("1 project").assertIsDisplayed()
    }

    @Test
    fun aPhotoShowsNoLength() {
        show(listed.copy(projects = listOf(portrait), totalCount = 1))

        compose.onNodeWithText("0:00").assertDoesNotExist()
    }

    @Test
    fun longPressingAProjectOpensItsMenu() {
        show(listed)

        compose.onNodeWithText("Bali Trip").performTouchInput { longClick() }

        compose.onNode(hasText("Export project file") and hasAnyAncestor(isDialog())).assertIsDisplayed()
        assertEquals(emptyList(), calls)
    }

    @Test
    fun tappingAProjectOpensIt() {
        show(listed)

        compose.onNodeWithText("Bali Trip").performClick()

        assertEquals(listOf("open:p1"), calls)
    }

    @Test
    fun theMenuOffersEveryProjectAction() {
        show(listed)

        openMenuOf("Bali Trip")

        for (action in listOf("Open", "Rename", "Duplicate", "Export project file", "Delete")) {
            compose.onNode(hasText(action) and hasAnyAncestor(isDialog())).assertIsDisplayed()
        }
    }

    @Test
    fun openFromTheMenuOpensTheProject() {
        show(listed)
        openMenuOf("Portrait")

        compose.onNodeWithText("Open").performClick()

        assertEquals(listOf("open:p2"), calls)
    }

    @Test
    fun deleteFromTheMenuDeletesAtOnceAndClosesIt() {
        show(listed)
        openMenuOf("Bali Trip")

        compose.onNodeWithText("Delete").performClick()

        assertEquals(listOf("delete:p1"), calls)
        compose.onNodeWithText("Export project file").assertDoesNotExist()
    }

    @Test
    fun duplicateFromTheMenu() {
        show(listed)
        openMenuOf("Bali Trip")

        compose.onNodeWithText("Duplicate").performClick()

        assertEquals(listOf("duplicate:p1"), calls)
    }

    @Test
    fun exportFromTheMenu() {
        show(listed)
        openMenuOf("Bali Trip")

        compose.onNodeWithText("Export project file").performClick()

        assertEquals(listOf("export:p1"), calls)
    }

    @Test
    fun renameAsksForTheNewName() {
        show(listed)
        openMenuOf("Bali Trip")
        compose.onNodeWithText("Rename").performClick()

        val field = compose.onNode(hasSetTextAction() and hasAnyAncestor(isDialog()))
        field.assertTextEquals("Bali Trip")
        field.performTextReplacement("Lombok")
        compose.onNode(hasText("Rename") and hasClickAction()).performClick()

        assertEquals(listOf("rename:p1:Lombok"), calls)
    }

    @Test
    fun typingSearches() {
        show(listed)

        compose.onNode(hasSetTextAction()).performTextInput("trip")

        compose.waitForIdle()
        assertEquals("query:trip", calls.last())
    }

    @Test
    fun theChipsShowAndChangeTheFilter() {
        show(listed.copy(filter = ProjectFilter.DRAFTS))

        compose.onNode(hasText("Drafts") and isSelectable()).assertIsSelected()
        compose.onNode(hasText("Photo") and isSelectable()).performClick()

        assertEquals(listOf("filter:PHOTO"), calls)
    }

    @Test
    fun theSortControlShowsTheOrderAndChangesIt() {
        show(listed.copy(sort = ProjectSort.NAME))

        compose.onNode(hasText("Name") and hasClickAction()).performClick()
        compose.onNode(hasText("Name") and hasAnyAncestor(isPopup())).assertIsSelected()
        compose.onNode(hasText("Length") and hasAnyAncestor(isPopup())).performClick()

        assertEquals(listOf("sort:DURATION"), calls)
    }

    @Test
    fun theOverflowMenuImportsAProjectFile() {
        show(listed)

        compose.onNodeWithContentDescription("More options").performClick()
        compose.onNodeWithText("Import project file").performClick()

        assertEquals(listOf("import"), calls)
    }

    @Test
    fun theOverflowMenuLeadsToRecentlyDeletedAndCountsIt() {
        show(listed)

        compose.onNodeWithContentDescription("More options").performClick()
        compose.onNode(hasText("Recently deleted") and hasText("3")).performClick()

        assertEquals(listOf("trash"), calls)
    }

    @Test
    fun withNoProjectsItOffersANewVideo() {
        show(ProjectsUiState(loaded = true))

        compose.onNodeWithText("No projects yet").assertIsDisplayed()
        compose.onNode(hasText("New video") and hasClickAction()).performClick()

        assertEquals(listOf("newVideo"), calls)
    }

    @Test
    fun withNoProjectsThereIsNothingToSearch() {
        show(ProjectsUiState(loaded = true))

        compose.onNode(hasSetTextAction()).assertDoesNotExist()
    }

    @Test
    fun countLineIsHiddenWhenTheSearchMatchesNothing() {
        val state = ProjectsUiState(loaded = true, query = "zzz", totalCount = 2)
        assertEquals(false, state.showsCount)

        show(state)

        compose.onNodeWithText("0 projects").assertDoesNotExist()
        compose.onNodeWithText("No matching projects").assertIsDisplayed()
    }

    @Test
    fun withNoMatchesItOffersToClearSearchAndFilters() {
        show(ProjectsUiState(loaded = true, query = "zzz", filter = ProjectFilter.PHOTO, totalCount = 2))

        compose.onNodeWithText("No matching projects").assertIsDisplayed()
        compose.onNode(hasText("Clear search and filters") and hasClickAction()).performClick()

        compose.waitForIdle()
        assertEquals(setOf("clear", "query:"), calls.toSet())
        compose.onNode(hasSetTextAction()).assertTextEquals("")
    }

    @Test
    fun nothingClaimsThereAreNoProjectsBeforeTheListIsRead() {
        show(ProjectsUiState(loaded = false))

        compose.onNodeWithText("No projects yet").assertDoesNotExist()
    }

    @Test
    fun aRunningCopyExportOrImportShowsProgress() {
        show(listed.copy(working = true))

        compose.onNode(hasProgressBarRangeInfo(ProgressBarRangeInfo.Indeterminate)).assertExists()
    }
}
