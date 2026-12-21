package com.frameflow.studio.feature.projects

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.remember
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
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
class TrashContentTest {
    @get:Rule
    val compose = createComposeRule()

    private val calls = mutableListOf<String>()

    private fun show(state: TrashUiState) {
        compose.setContent {
            FrameflowTheme {
                TrashContent(
                    state = state,
                    snackbar = remember { SnackbarHostState() },
                    onBack = { calls += "back" },
                    onRestore = { calls += "restore:$it" },
                    onDeleteForever = { calls += "forever:$it" },
                    onEmptyTrash = { calls += "empty" },
                )
            }
        }
    }

    private fun deleted(id: String, name: String, daysLeft: Int) = TrashItem(
        project = ProjectSummary(
            id = id,
            name = name,
            type = ProjectType.VIDEO,
            createdAtMillis = 0,
            updatedAtMillis = 0,
            lastOpenedAtMillis = null,
            durationUs = 0,
            aspectRatio = AspectRatio.Portrait9x16,
            clipCount = 1,
            thumbnailPath = null,
            exportedAtMillis = null,
            deletedAtMillis = 0,
        ),
        daysLeft = daysLeft,
    )

    private val bali = deleted("p1", "Bali Trip", daysLeft = 27)

    @Test
    fun eachProjectSaysHowLongItStays() {
        show(TrashUiState(loaded = true, items = listOf(bali, deleted("p2", "Teaser", 1), deleted("p3", "Old cut", 0))))

        compose.onNodeWithText("27 days left").assertIsDisplayed()
        compose.onNodeWithText("1 day left").assertIsDisplayed()
        compose.onNodeWithText("Deletes today").assertIsDisplayed()
    }

    @Test
    fun howLongProjectsStayIsExplained() {
        show(TrashUiState(loaded = true, items = listOf(bali)))

        compose.onNodeWithText("Projects stay here for 30 days, then they're deleted for good.").assertIsDisplayed()
    }

    @Test
    fun restoreBringsTheProjectBack() {
        show(TrashUiState(loaded = true, items = listOf(bali)))

        compose.onNode(hasText("Restore") and hasClickAction()).performClick()

        assertEquals(listOf("restore:p1"), calls)
    }

    @Test
    fun deletingForGoodAsksFirst() {
        show(TrashUiState(loaded = true, items = listOf(bali)))

        compose.onNodeWithContentDescription("Delete Bali Trip for good").performClick()
        assertEquals(emptyList(), calls)
        compose.onNodeWithText("Delete “Bali Trip” for good?").assertIsDisplayed()
        compose.onNode(hasText("Delete") and hasAnyAncestor(isDialog())).performClick()

        assertEquals(listOf("forever:p1"), calls)
    }

    @Test
    fun cancellingKeepsTheProject() {
        show(TrashUiState(loaded = true, items = listOf(bali)))

        compose.onNodeWithContentDescription("Delete Bali Trip for good").performClick()
        compose.onNode(hasText("Cancel") and hasAnyAncestor(isDialog())).performClick()

        assertEquals(emptyList(), calls)
        compose.onNodeWithText("Delete “Bali Trip” for good?").assertDoesNotExist()
    }

    @Test
    fun deletingEverythingAsksFirst() {
        show(TrashUiState(loaded = true, items = listOf(bali, deleted("p2", "Teaser", 3))))

        compose.onNode(hasText("Delete all") and hasClickAction()).performClick()
        assertEquals(emptyList(), calls)
        compose.onNodeWithText("Delete all 2 projects for good?").assertIsDisplayed()
        compose.onNode(hasText("Delete all") and hasAnyAncestor(isDialog())).performClick()

        assertEquals(listOf("empty"), calls)
    }

    @Test
    fun withNothingDeletedItSaysSoAndOffersNoDeleteAll() {
        show(TrashUiState(loaded = true))

        compose.onNodeWithText("Nothing here").assertIsDisplayed()
        compose.onNode(hasText("Delete all")).assertDoesNotExist()
    }

    @Test
    fun nothingClaimsItIsEmptyBeforeItIsRead() {
        show(TrashUiState(loaded = false))

        compose.onNodeWithText("Nothing here").assertDoesNotExist()
    }

    @Test
    fun backLeaves() {
        show(TrashUiState(loaded = true))

        compose.onNodeWithContentDescription("Back").performClick()

        assertEquals(listOf("back"), calls)
    }
}
