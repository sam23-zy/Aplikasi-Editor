package com.frameflow.studio.feature.aistudio

import androidx.lifecycle.SavedStateHandle
import com.frameflow.studio.core.data.ai.AiCatalogRepository
import com.frameflow.studio.core.model.ai.AiCategory
import com.frameflow.studio.core.model.ai.AiFeatureId
import com.frameflow.studio.core.model.ai.AiFeatureState
import com.frameflow.studio.core.model.ai.AiFeatureStatus
import com.frameflow.studio.core.model.ai.AiPlace
import com.frameflow.studio.core.testing.FakeAiEngines
import com.frameflow.studio.core.testing.MainDispatcherRule
import com.frameflow.studio.core.testing.testKeyVault
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AiStudioViewModelTest {
    @get:Rule
    val main = MainDispatcherRule()

    private val engines = FakeAiEngines()

    private fun TestScope.viewModel(savedState: SavedStateHandle = SavedStateHandle()) =
        AiStudioViewModel(savedState, AiCatalogRepository(engines, testKeyVault())).also { viewModel ->
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
        }

    /**
     * Erase, Upscale, Enhance, image generation, photo to video and video generation read as in
     * development, because the services they called have closed; music and Auto Edit still need a key.
     */
    private val builtCounts = mapOf(
        AiFeatureStatus.AVAILABLE to 8,
        AiFeatureStatus.IN_DEVELOPMENT to 6,
        AiFeatureStatus.REQUIRES_API to 2,
        AiFeatureStatus.NOT_ON_THIS_PHONE to 0,
    )

    @Test
    fun listsSixteenFeaturesWithTheBuiltOnesAvailable() = runTest {
        val state = viewModel().uiState.value

        val features = state.groups.flatMap { it.features }
        assertTrue(state.loaded)
        assertNull(state.filter)
        assertEquals(16, features.size)
        assertEquals(
            listOf(
                AiFeatureId.SCENE_DETECTION,
                AiFeatureId.SMART_CROP,
                AiFeatureId.CAPTIONS,
                AiFeatureId.BACKGROUND_REMOVER,
                AiFeatureId.BACKGROUND_REPLACEMENT,
                AiFeatureId.PORTRAIT_ENHANCEMENT,
                AiFeatureId.SPEECH_TO_TEXT,
                AiFeatureId.VOICEOVER,
            ),
            features.filter { it.status == AiFeatureStatus.AVAILABLE }.map { it.id },
        )
        assertEquals(builtCounts, state.counts)
    }

    @Test
    fun nothingIsClaimedUntilTheEnginesAreChecked() = runTest {
        val gate = CompletableDeferred<Unit>()
        engines.gate = gate

        val viewModel = viewModel()

        assertFalse(viewModel.uiState.value.loaded)
        assertTrue(viewModel.uiState.value.groups.isEmpty())
        gate.complete(Unit)
        assertTrue(viewModel.uiState.value.loaded)
        assertEquals(1, engines.checks)
    }

    @Test
    fun featuresAreGroupedByCategoryInCatalogueOrder() = runTest {
        val state = viewModel().uiState.value

        assertEquals(
            listOf(AiCategory.VIDEO, AiCategory.PHOTO, AiCategory.AUDIO_SPEECH, AiCategory.GENERATIVE),
            state.groups.map { it.category },
        )
        assertEquals(
            listOf(AiFeatureId.AUTO_EDIT, AiFeatureId.SCENE_DETECTION, AiFeatureId.SMART_CROP, AiFeatureId.CAPTIONS),
            state.groups.first().features.map { it.id },
        )
    }

    @Test
    fun filteringByAvailableShowsOnlyWhatWorksAndKeepsTheCounts() = runTest {
        val viewModel = viewModel()

        viewModel.setFilter(AiFeatureStatus.AVAILABLE)

        val state = viewModel.uiState.value
        assertEquals(AiFeatureStatus.AVAILABLE, state.filter)
        assertEquals(listOf(AiCategory.VIDEO, AiCategory.PHOTO, AiCategory.AUDIO_SPEECH), state.groups.map { it.category })
        assertEquals(
            listOf(
                AiFeatureId.SCENE_DETECTION,
                AiFeatureId.SMART_CROP,
                AiFeatureId.CAPTIONS,
                AiFeatureId.BACKGROUND_REMOVER,
                AiFeatureId.BACKGROUND_REPLACEMENT,
                AiFeatureId.PORTRAIT_ENHANCEMENT,
                AiFeatureId.SPEECH_TO_TEXT,
                AiFeatureId.VOICEOVER,
            ),
            state.groups.flatMap { it.features }.map { it.id },
        )
        assertEquals(builtCounts, state.counts)
    }

    @Test
    fun clearingTheFilterShowsEveryFeatureAgain() = runTest {
        val viewModel = viewModel()
        viewModel.setFilter(AiFeatureStatus.REQUIRES_API)

        viewModel.setFilter(null)

        assertNull(viewModel.uiState.value.filter)
        assertEquals(16, viewModel.uiState.value.groups.sumOf { it.features.size })
    }

    @Test
    fun theFilterSurvivesTheAppBeingRecreated() = runTest {
        val saved = SavedStateHandle()
        viewModel(saved).setFilter(AiFeatureStatus.IN_DEVELOPMENT)

        assertEquals(AiFeatureStatus.IN_DEVELOPMENT, viewModel(saved).uiState.value.filter)
    }

    @Test
    fun aMixedCatalogueIsCountedAndFilteredByStatus() {
        val autoEdit = AiFeatureState(AiFeatureId.AUTO_EDIT, AiFeatureStatus.AVAILABLE, AiPlace.ON_DEVICE)
        val captions = AiFeatureState(AiFeatureId.CAPTIONS, AiFeatureStatus.REQUIRES_API, AiPlace.CLOUD)
        val upscaling = AiFeatureState(AiFeatureId.UPSCALING, AiFeatureStatus.REQUIRES_API, AiPlace.CLOUD)
        val video = AiFeatureState(AiFeatureId.VIDEO_GENERATION, AiFeatureStatus.IN_DEVELOPMENT, AiPlace.CLOUD)
        val catalogue = listOf(autoEdit, captions, upscaling, video)

        val requiresApi = aiStudioState(catalogue, AiFeatureStatus.REQUIRES_API)

        assertEquals(
            mapOf(
                AiFeatureStatus.AVAILABLE to 1,
                AiFeatureStatus.IN_DEVELOPMENT to 1,
                AiFeatureStatus.REQUIRES_API to 2,
                AiFeatureStatus.NOT_ON_THIS_PHONE to 0,
            ),
            requiresApi.counts,
        )
        assertEquals(
            listOf(AiGroup(AiCategory.VIDEO, listOf(captions)), AiGroup(AiCategory.PHOTO, listOf(upscaling))),
            requiresApi.groups,
        )
        assertEquals(
            listOf(AiGroup(AiCategory.VIDEO, listOf(autoEdit, captions)), AiGroup(AiCategory.PHOTO, listOf(upscaling)), AiGroup(AiCategory.GENERATIVE, listOf(video))),
            aiStudioState(catalogue, filter = null).groups,
        )
    }

    @Test
    fun filteringByNotOnThisPhoneShowsItsRows() {
        val crop = AiFeatureState(AiFeatureId.SMART_CROP, AiFeatureStatus.NOT_ON_THIS_PHONE, AiPlace.ON_DEVICE)
        val retouch = AiFeatureState(AiFeatureId.PORTRAIT_ENHANCEMENT, AiFeatureStatus.NOT_ON_THIS_PHONE, AiPlace.ON_DEVICE)
        val autoEdit = AiFeatureState(AiFeatureId.AUTO_EDIT, AiFeatureStatus.AVAILABLE, AiPlace.ON_DEVICE)

        val state = aiStudioState(listOf(autoEdit, crop, retouch), AiFeatureStatus.NOT_ON_THIS_PHONE)

        assertEquals(
            listOf(AiGroup(AiCategory.VIDEO, listOf(crop)), AiGroup(AiCategory.PHOTO, listOf(retouch))),
            state.groups,
        )
    }

    @Test
    fun shownStatusesLeaveOutEmptyOnes() {
        val crop = AiFeatureState(AiFeatureId.SMART_CROP, AiFeatureStatus.NOT_ON_THIS_PHONE, AiPlace.ON_DEVICE)
        val autoEdit = AiFeatureState(AiFeatureId.AUTO_EDIT, AiFeatureStatus.AVAILABLE, AiPlace.ON_DEVICE)

        val state = aiStudioState(listOf(crop, autoEdit), filter = null)

        assertEquals(listOf(AiFeatureStatus.AVAILABLE, AiFeatureStatus.NOT_ON_THIS_PHONE), state.shownStatuses)
        assertEquals(emptyList(), AiStudioUiState().shownStatuses, "nothing is offered before the catalogue is read")
    }

    @Test
    fun countsIncludeTheFourthStatus() {
        val crop = AiFeatureState(AiFeatureId.SMART_CROP, AiFeatureStatus.NOT_ON_THIS_PHONE, AiPlace.ON_DEVICE)

        val state = aiStudioState(listOf(crop), filter = null)

        assertEquals(1, state.counts[AiFeatureStatus.NOT_ON_THIS_PHONE])
        assertEquals(4, state.counts.size)
        assertEquals(1, state.total)
    }
}
