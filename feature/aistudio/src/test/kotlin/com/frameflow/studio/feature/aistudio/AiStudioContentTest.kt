package com.frameflow.studio.feature.aistudio

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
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
import com.frameflow.studio.core.model.ai.AiPlace
import com.frameflow.studio.core.model.ai.placeWith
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
                    onOpenAiProviders = { calls += "providers:$it" },
                )
            }
        }
    }

    private fun feature(id: AiFeatureId, status: AiFeatureStatus, place: AiPlace = id.placeWith(false, false)) =
        AiFeatureState(id, status, place)

    private val phaseOne = AiFeatureId.entries.map { feature(it, AiFeatureStatus.IN_DEVELOPMENT) }

    /** One feature in each status but In development, which keeps the other thirteen. */
    private val everyStatus = phaseOne.map {
        when (it.id) {
            AiFeatureId.AUTO_EDIT -> it.copy(status = AiFeatureStatus.AVAILABLE)
            AiFeatureId.CAPTIONS -> it.copy(status = AiFeatureStatus.REQUIRES_API)
            AiFeatureId.BACKGROUND_REMOVER -> it.copy(status = AiFeatureStatus.NOT_ON_THIS_PHONE)
            else -> it
        }
    }

    private fun hasClickLabel(label: String) =
        SemanticsMatcher("click label is $label") { it.config.getOrNull(SemanticsActions.OnClick)?.label == label }

    private fun chip(label: String) = compose.onNode(hasText(label) and isSelectable())

    /** The row matching [matcher], scrolled into view first: rows lower in the list start off screen. */
    private fun row(matcher: SemanticsMatcher): SemanticsNodeInteraction {
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(matcher)
        return compose.onNode(matcher)
    }

    @Test
    fun theFiltersCountEachStatus() {
        show(aiStudioState(everyStatus, filter = null))

        compose.onNode(hasText("All") and hasText("16") and isSelectable()).assertIsSelected()
        compose.onNode(hasText("Available") and hasText("1") and isSelectable()).assertIsNotSelected()
        compose.onNode(hasText("In development") and hasText("13") and isSelectable()).assertExists()
        compose.onNode(hasText("Requires API") and hasText("1") and isSelectable()).assertExists()
        compose.onNode(hasText("Not on this phone") and hasText("1") and isSelectable()).assertExists()
    }

    @Test
    fun statusesWithNoFeaturesAreNotOffered() {
        val nothingInDevelopment = everyStatus.map {
            if (it.status == AiFeatureStatus.IN_DEVELOPMENT) it.copy(status = AiFeatureStatus.REQUIRES_API) else it
        }
        show(aiStudioState(nothingInDevelopment, filter = null))

        chip("In development").assertDoesNotExist()
        compose.onNodeWithText("Being built. The tag says which phase brings it.").assertDoesNotExist()
        chip("Requires API").assertExists()
        compose.onNode(hasText("Requires API") and hasText("Built, but needs an AI service that isn't connected.")).assertExists()
    }

    @Test
    fun fourStatusesHaveFourFilters() {
        show(aiStudioState(everyStatus, filter = null))

        for (label in listOf("Available", "In development", "Requires API", "Not on this phone")) {
            chip(label).performScrollTo().assertIsDisplayed()
        }
        chip("Not on this phone").performClick()

        assertEquals(listOf("filter:NOT_ON_THIS_PHONE"), calls)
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
        show(aiStudioState(everyStatus, filter = null))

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
        show(aiStudioState(everyStatus, filter = null))

        compose.onNode(hasText("Available") and hasText("Works now.")).assertIsDisplayed()
        compose.onNode(hasText("In development") and hasText("Being built. The tag says which phase brings it.")).assertIsDisplayed()
        compose.onNode(hasText("Requires API") and hasText("Built, but needs an AI service that isn't connected.")).assertIsDisplayed()
    }

    @Test
    fun theLegendExplainsNotOnThisPhone() {
        show(aiStudioState(everyStatus, filter = null))

        compose.onNode(hasText("Not on this phone") and hasText("Built, but this phone can't run it.")).assertIsDisplayed()
    }

    @Test
    fun eachFeatureShowsItsStatusPhaseAndWhereItRuns() {
        show(aiStudioState(phaseOne, filter = null))

        compose.onNode(hasText("Auto Edit") and hasText("In development · Phase 8") and hasText("On this phone or cloud")).assertIsDisplayed()
        compose.onNode(hasText("Scene detection") and hasText("In development · Phase 5") and hasText("On this phone")).assertIsDisplayed()
        row(hasText("Auto captions") and hasText("In development · Phase 6") and hasText("On this phone or cloud")).assertIsDisplayed()
    }

    @Test
    fun builtFeaturesSayWhetherTheyWorkOrNeedAnApi() {
        show(
            aiStudioState(
                listOf(
                    feature(AiFeatureId.SCENE_DETECTION, AiFeatureStatus.AVAILABLE),
                    feature(AiFeatureId.CAPTIONS, AiFeatureStatus.REQUIRES_API, AiPlace.CLOUD),
                ),
                filter = null,
            ),
        )

        compose.onNode(hasText("Scene detection") and hasText("Available") and hasText("On this phone")).assertIsDisplayed()
        compose.onNode(hasText("Auto captions") and hasText("Requires API") and hasText("Cloud · your key · Groq")).assertIsDisplayed()
    }

    @Test
    fun eachRowSaysWhereItRuns() {
        show(
            aiStudioState(
                listOf(
                    feature(AiFeatureId.CAPTIONS, AiFeatureStatus.AVAILABLE, AiPlace.ON_DEVICE),
                    feature(AiFeatureId.UPSCALING, AiFeatureStatus.REQUIRES_API, AiPlace.CLOUD),
                ),
                filter = null,
            ),
        )

        compose.onNode(hasText("Auto captions") and hasText("On this phone")).assertIsDisplayed()
        row(hasText("Upscale") and hasText("Cloud · your key · Stability AI")).assertIsDisplayed()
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
        compose.onNode(hasText("Video generation") and hasText("Cloud · your key")).assertIsDisplayed()
    }

    private val phaseFive = phaseOne.map {
        if (it.id == AiFeatureId.AUTO_EDIT || it.id == AiFeatureId.SCENE_DETECTION) it.copy(status = AiFeatureStatus.AVAILABLE) else it
    }

    @Test
    fun availableRowsOpenTheirFeature() {
        show(aiStudioState(phaseFive, filter = null), opens = setOf(AiFeatureId.AUTO_EDIT, AiFeatureId.SCENE_DETECTION))

        compose.onNode(hasText("Gemini watches your clips and edits them for you, with your key or on this phone where it can.")).assertIsDisplayed()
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
        row(hasText("Auto captions") and hasText("Available")).assertIsDisplayed().assertHasNoClickAction()
        assertEquals(emptyList(), calls)
    }

    @Test
    fun notOnThisPhoneRowsCannotBeTapped() {
        val noFaces = phaseFive.map {
            if (it.id == AiFeatureId.SMART_CROP) it.copy(status = AiFeatureStatus.NOT_ON_THIS_PHONE, place = AiPlace.ON_DEVICE) else it
        }
        show(aiStudioState(noFaces, filter = null), opens = setOf(AiFeatureId.SMART_CROP))

        compose.onNode(hasText("Smart crop") and hasText("Not on this phone")).assertIsDisplayed().assertHasNoClickAction()
        compose.onNode(hasText("Smart crop") and hasText("Not on this phone")).performClick()
        assertEquals(emptyList(), calls)
    }

    @Test
    fun aFeatureThatRequiresAnApiOpensAiProviders() {
        show(
            aiStudioState(
                listOf(
                    feature(AiFeatureId.AUTO_EDIT, AiFeatureStatus.AVAILABLE),
                    feature(AiFeatureId.IMAGE_GENERATION, AiFeatureStatus.REQUIRES_API, AiPlace.CLOUD),
                ),
                filter = null,
            ),
        )

        val waitingForAKey = hasText("Image generation") and hasText("Requires API")
        row(waitingForAKey and hasClickLabel("Add a key")).performClick()

        assertEquals(listOf("providers:IMAGE_GENERATION"), calls)
    }

    @Test
    fun requiresApiPassesItsFeature() {
        show(
            aiStudioState(
                listOf(
                    feature(AiFeatureId.AUTO_EDIT, AiFeatureStatus.REQUIRES_API),
                    feature(AiFeatureId.CAPTIONS, AiFeatureStatus.REQUIRES_API, AiPlace.CLOUD),
                ),
                filter = null,
            ),
            opens = setOf(AiFeatureId.AUTO_EDIT, AiFeatureId.CAPTIONS),
        )

        // Auto Edit's gate decides where a key is added; the others go straight to AI providers.
        row(hasText("Auto Edit") and hasText("Requires API") and hasClickLabel("Add a key")).performClick()
        row(hasText("Auto captions") and hasText("Requires API") and hasClickLabel("Add a key")).performClick()

        assertEquals(listOf("providers:AUTO_EDIT", "providers:CAPTIONS"), calls)
    }

    @Test
    fun builtFeaturesThatCannotOpenYetAreNotTappableEitherWhenInDevelopment() {
        show(aiStudioState(phaseOne, filter = null), opens = setOf(AiFeatureId.AUTO_EDIT))

        compose.onNode(hasText("Auto Edit") and hasText("In development · Phase 8")).assertHasNoClickAction()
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
