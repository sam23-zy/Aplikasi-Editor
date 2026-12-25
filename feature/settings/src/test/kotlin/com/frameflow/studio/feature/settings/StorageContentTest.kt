package com.frameflow.studio.feature.settings

import android.content.Context
import android.text.format.Formatter
import androidx.compose.material3.SnackbarHostState
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.data.storage.StorageUsage
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import kotlin.test.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w400dp-h860dp")
class StorageContentTest {
    @get:Rule
    val compose = createComposeRule()

    private val calls = mutableListOf<String>()
    private val usage = StorageUsage(projectBytes = 2_400_000, thumbnailCacheBytes = 18_000_000, tempBytes = 0)

    private fun size(bytes: Long) = Formatter.formatShortFileSize(ApplicationProvider.getApplicationContext(), bytes)

    private fun show(state: StorageUiState) {
        compose.setContent {
            FrameflowTheme {
                StorageContent(
                    state = state,
                    snackbar = SnackbarHostState(),
                    onBack = { calls += "back" },
                    onClear = { calls += "clear:$it" },
                )
            }
        }
    }

    private fun clearButton(bucket: String) = compose.onNode(hasText("Clear") and hasContentDescription(bucket, substring = true))

    @Test
    fun showsWhatEachKindOfDataUses() {
        show(StorageUiState(usage = usage))

        // Only the app's own data is counted, not the app itself, so the total says so.
        compose.onNodeWithText("Projects and caches use ${size(usage.totalBytes)}").assertIsDisplayed()
        compose.onNode(hasText("Projects") and hasText(size(2_400_000))).assertIsDisplayed()
        compose.onNode(hasText("Thumbnail cache") and hasText(size(18_000_000))).performScrollTo().assertIsDisplayed()
        compose.onNode(hasText("Temporary files") and hasText(size(0))).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun showsStickersAndTemplatesWithSizes() {
        val withArt = usage.copy(artBytes = 3_000_000, templateBytes = 40_000)
        show(StorageUiState(usage = withArt))

        compose.onNode(hasText("Stickers, shapes and backgrounds") and hasText(size(3_000_000))).performScrollTo().assertIsDisplayed()
        compose.onNode(hasText("Saved templates") and hasText(size(40_000))).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Projects and caches use ${size(withArt.totalBytes)}").assertIsDisplayed()
    }

    @Test
    fun clearingAsksForThatKindOfData() {
        show(StorageUiState(usage = usage))

        clearButton("Thumbnail cache").performClick()

        assertEquals(listOf("clear:THUMBNAILS"), calls)
    }

    @Test
    fun emptyDataCannotBeCleared() {
        show(StorageUiState(usage = usage))

        clearButton("Temporary files").assertIsNotEnabled()
        clearButton("Thumbnail cache").assertIsEnabled()
    }

    @Test
    fun theRunningClearSaysSoAndNoOtherCanStart() {
        show(StorageUiState(usage = usage.copy(tempBytes = 300), clearing = StorageBucket.THUMBNAILS))

        compose.onNode(hasText("Clearing…") and hasContentDescription("Clearing Thumbnail cache")).assertIsNotEnabled()
        clearButton("Temporary files").assertIsNotEnabled()
    }

    @Test
    fun projectsCannotBeClearedHere() {
        show(StorageUiState(usage = usage))

        compose.onNode(hasText("Clear") and hasContentDescription("Projects", substring = true)).assertDoesNotExist()
    }

    @Test
    fun sizesSayTheyAreBeingMeasuredUntilTheyAreKnown() {
        show(StorageUiState())

        // Projects, music, pictures, templates, thumbnails, analysis, AI results and temporary files.
        compose.onAllNodes(hasText("Measuring…")).fetchSemanticsNodes().let { assertEquals(8, it.size) }
        clearButton("Thumbnail cache").assertIsNotEnabled()
    }

    @Test
    fun sizesThatCannotBeMeasuredSaySoAndCachesCanStillBeCleared() {
        show(StorageUiState(unmeasurable = true))

        compose.onNodeWithText("Storage couldn't be measured").assertIsDisplayed()
        compose.onAllNodes(hasText("Unknown")).fetchSemanticsNodes().let { assertEquals(8, it.size) }
        clearButton("Thumbnail cache").assertIsEnabled()
        clearButton("Temporary files").assertIsEnabled()
        clearButton("Media analysis").assertIsEnabled()
    }

    @Test
    fun eachOutcomeOfAClearHasItsOwnMessage() {
        val resources = ApplicationProvider.getApplicationContext<Context>().resources
        fun message(effect: StorageEffect) = storageMessage(effect, resources) { "$it B" }

        assertEquals("Freed 300 B", message(StorageEffect.Cleared(StorageBucket.TEMPORARY, freedBytes = 300)))
        assertEquals("Nothing to clear", message(StorageEffect.Cleared(StorageBucket.TEMPORARY, freedBytes = 0)))
        assertEquals("Cleared", message(StorageEffect.Cleared(StorageBucket.THUMBNAILS, freedBytes = null)))
        assertEquals("Couldn't clear the thumbnail cache. Try again.", message(StorageEffect.Failed(StorageBucket.THUMBNAILS)))
        assertEquals("Couldn't clear temporary files. Try again.", message(StorageEffect.Failed(StorageBucket.TEMPORARY)))
        assertEquals("Couldn't clear the media analysis. Try again.", message(StorageEffect.Failed(StorageBucket.ANALYSIS)))
    }

    @Test
    fun musicLibrarySizeIsShown() {
        show(StorageUiState(usage = usage.copy(musicBytes = 7_500_000)))

        compose.onNode(hasText("Built-in music") and hasText(size(7_500_000))).assertIsDisplayed()
        // Projects use the music, so it is not a cache to clear.
        compose.onNode(hasText("Clear") and hasContentDescription("Built-in music", substring = true)).assertDoesNotExist()
    }

    @Test
    fun analysisCanBeCleared() {
        show(StorageUiState(usage = usage.copy(analysisBytes = 64_000)))

        compose.onNode(hasText("Media analysis") and hasText(size(64_000))).assertIsDisplayed()
        clearButton("Media analysis").performClick()

        assertEquals(listOf("clear:ANALYSIS"), calls)
    }

    @Test
    fun yourMediaIsNotCountedOrCopied() {
        show(StorageUiState(usage = usage))

        compose.onNodeWithText("never copies them", substring = true).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun backLeaves() {
        show(StorageUiState(usage = usage))

        compose.onNode(hasContentDescription("Back") and hasClickAction()).performClick()

        assertEquals(listOf("back"), calls)
    }
}
