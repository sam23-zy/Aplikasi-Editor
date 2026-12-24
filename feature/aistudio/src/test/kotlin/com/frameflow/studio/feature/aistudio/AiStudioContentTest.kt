package com.frameflow.studio.feature.aistudio

import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.model.ai.AiFeatureId
import com.frameflow.studio.core.model.ai.AiFeatureState
import com.frameflow.studio.core.model.ai.AiFeatureStatus
import kotlin.test.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w400dp-h860dp")
class AiStudioContentTest {
    @get:Rule
    val compose = createComposeRule()

    private val calls = mutableListOf<String>()

    private fun show(state: AiStudioUiState, opens: Set<AiFeatureId> = emptySet()) {
        compose.setContent {
            FrameflowTheme {
                AiStudioContent(
                    state = state,
                    opens = opens,
                    onFilterChange = { calls += "filter:$it" },
                    onOpenFeature = { calls += "open:$it" },
                )
            }
        }
    }

    private val phaseOne = AiFeatureId.entries.map { AiFeatureState(it, AiFeatureStatus.IN_DEVELOPMENT) }

    private fun chip(label: String) = compose.onNode(hasText(label) and isSelectable())

    @Test
    fun theFiltersCountEachStatus() {
        show(aiStudioState(phaseOne, filter = null))

        compose.onNode(hasText("All") and hasText("16") and isSelectable()).assertIsSelected()
        compose.onNode(hasText("Available") and hasText("0") and isSelectable()).assertIsNotSelected()
        compose.onNode(hasText("In development") and hasText("16") and isSelectable()).assertExists()
        compose.onNode(hasText("Requires API") and hasText("0") and isSelectable()).assertExists()
    }

    @Test
    fun allCountsEveryFeatureWhateverItsStatus() {
        val mixed = phaseOne.map {
            when (it.id) {
                AiFeatureId.AUTO_EDIT -> it.copy(status = AiFeatureStatus.AVAILABLE)
                AiFeatureId.CAPTIONS -> it.copy(status = AiFeatureStatus.REQUIRES_API)
                else -> it
            }
        }
        show(aiStudioState(mixed, filter = null))

        compose.onNode(hasText("All") and hasText("16") and isSelectable()).assertExists()
        compose.onNode(hasText("Available") and hasText("1") and isSelectable()).assertExists()
        compose.onNode(hasText("In development") and hasText("14") and isSelectable()).assertExists()
        compose.onNode(hasText("Requires API") and hasText("1") and isSelectable()).assertExists()
    }

    @Test
    fun choosingAFilterAsksForIt() {
        show(aiStudioState(phaseOne, filter = null))

        chip("Requires API").performScrollTo().performClick()

        assertEquals(listOf("filter:REQUIRES_API"), calls)
    }

    @Test
    fun allClearsTheFilter() {
        show(aiStudioState(phaseOne, AiFeatureStatus.IN_DEVELOPMENT))

        chip("In development").assertIsSelected()
        chip("All").performClick()

        assertEquals(listOf("filter:null"), calls)
    }

    @Test
    fun theLegendSaysWhatEachStatusMeans() {
        show(aiStudioState(phaseOne, filter = null))

        compose.onNode(hasText("Available") and hasText("Works now.")).assertIsDisplayed()
        compose.onNode(hasText("In development") and hasText("Being built. The tag says which phase brings it.")).assertIsDisplayed()
        compose.onNode(hasText("Requires API") and hasText("Built, but needs an AI service that isn't connected.")).assertIsDisplayed()
    }

    @Test
    fun eachFeatureShowsItsStatusPhaseAndWhereItRuns() {
        show(aiStudioState(phaseOne, filter = null))

        compose.onNode(hasText("Auto Edit") and hasText("In development · Phase 5") and hasText("On-device")).assertIsDisplayed()
        compose.onNode(hasText("Auto captions") and hasText("In development · Phase 6") and hasText("Cloud API")).assertIsDisplayed()
    }

    @Test
    fun builtFeaturesSayWhetherTheyWorkOrNeedAnApi() {
        show(
            aiStudioState(
                listOf(
                    AiFeatureState(AiFeatureId.AUTO_EDIT, AiFeatureStatus.AVAILABLE),
                    AiFeatureState(AiFeatureId.CAPTIONS, AiFeatureStatus.REQUIRES_API),
                ),
                filter = null,
            ),
        )

        compose.onNode(hasText("Auto Edit") and hasText("Available") and hasText("On-device")).assertIsDisplayed()
        compose.onNode(hasText("Auto captions") and hasText("Requires API") and hasText("Cloud API")).assertIsDisplayed()
    }

    @Test
    fun featuresSitUnderTheirCategory() {
        show(aiStudioState(phaseOne, filter = null))

        compose.onNode(hasText("Video") and isHeading()).assertIsDisplayed()
        val list = compose.onNode(hasScrollToNodeAction())
        for (heading in listOf("Photo", "Audio & speech", "Generative")) {
            list.performScrollToNode(hasText(heading) and isHeading())
            compose.onNode(hasText(heading) and isHeading()).assertIsDisplayed()
        }
        list.performScrollToNode(hasText("Video generation"))
        compose.onNode(hasText("Video generation") and hasText("Cloud API")).assertIsDisplayed()
    }

    private val phaseFive = phaseOne.map {
        if (it.id == AiFeatureId.AUTO_EDIT || it.id == AiFeatureId.SCENE_DETECTION) it.copy(status = AiFeatureStatus.AVAILABLE) else it
    }

    @Test
    fun availableRowsOpenTheirFeature() {
        show(aiStudioState(phaseFive, filter = null), opens = setOf(AiFeatureId.AUTO_EDIT, AiFeatureId.SCENE_DETECTION))

        compose.onNode(hasText("Picks the best moments and cuts them to music, on your phone.")).assertIsDisplayed()
        compose.onNode(hasText("Finds the cuts in a video by comparing its frames, on your phone.")).assertIsDisplayed()
        compose.onNode(hasText("Auto Edit") and hasText("Available") and hasClickAction()).performClick()
        compose.onNode(hasText("Scene detection") and hasText("Available") and hasClickAction()).performClick()

        assertEquals(listOf("open:AUTO_EDIT", "open:SCENE_DETECTION"), calls)
    }

    @Test
    fun otherRowsAreNotTappable() {
        val captionsReady = phaseFive.map { if (it.id == AiFeatureId.CAPTIONS) it.copy(status = AiFeatureStatus.AVAILABLE) else it }
        show(aiStudioState(captionsReady, filter = null), opens = setOf(AiFeatureId.AUTO_EDIT, AiFeatureId.SCENE_DETECTION, AiFeatureId.SMART_CROP))

        // Being built, though it has somewhere to go: not yet.
        compose.onNode(hasText("Smart crop") and hasText("In development · Phase 6")).assertIsDisplayed().assertHasNoClickAction()
        // Available, but with nowhere to open.
        compose.onNode(hasText("Auto captions") and hasText("Available")).assertIsDisplayed().assertHasNoClickAction()
        assertEquals(emptyList(), calls)
    }

    @Test
    fun builtFeaturesThatCannotOpenYetAreNotTappableEitherWhenInDevelopment() {
        show(aiStudioState(phaseOne, filter = null), opens = setOf(AiFeatureId.AUTO_EDIT))

        compose.onNode(hasText("Auto Edit") and hasText("In development · Phase 5")).assertHasNoClickAction()
    }

    @Test
    fun anEmptyFilterSaysSoAndOffersEverything() {
        show(aiStudioState(phaseOne, AiFeatureStatus.AVAILABLE))

        compose.onNodeWithText("No AI features are available yet").assertIsDisplayed()
        compose.onNode(hasText("Show all") and hasClickAction()).performClick()

        assertEquals(listOf("filter:null"), calls)
    }

    @Test
    fun nothingClaimsThereAreNoFeaturesBeforeTheCatalogueIsRead() {
        show(AiStudioUiState(filter = AiFeatureStatus.AVAILABLE))

        compose.onNodeWithText("No AI features are available yet").assertDoesNotExist()
    }
}
