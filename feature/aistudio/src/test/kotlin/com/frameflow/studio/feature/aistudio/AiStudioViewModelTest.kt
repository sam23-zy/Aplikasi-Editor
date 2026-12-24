package com.frameflow.studio.feature.aistudio

import androidx.lifecycle.SavedStateHandle
import com.frameflow.studio.core.data.ai.AiCatalogRepository
import com.frameflow.studio.core.model.ai.AiCategory
import com.frameflow.studio.core.model.ai.AiFeatureId
import com.frameflow.studio.core.model.ai.AiFeatureState
import com.frameflow.studio.core.model.ai.AiFeatureStatus
import com.frameflow.studio.core.testing.MainDispatcherRule
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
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

    private fun TestScope.viewModel(savedState: SavedStateHandle = SavedStateHandle()) =
        AiStudioViewModel(savedState, AiCatalogRepository()).also { viewModel ->
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
        }

    private val phaseFiveCounts = mapOf(
        AiFeatureStatus.AVAILABLE to 2,
        AiFeatureStatus.IN_DEVELOPMENT to 14,
        AiFeatureStatus.REQUIRES_API to 0,
    )

    @Test
    fun listsSixteenFeaturesWithAutoEditAndSceneDetectionAvailable() = runTest {
        val state = viewModel().uiState.value

        val features = state.groups.flatMap { it.features }
        assertTrue(state.loaded)
        assertNull(state.filter)
        assertEquals(16, features.size)
        assertEquals(
            listOf(AiFeatureId.AUTO_EDIT, AiFeatureId.SCENE_DETECTION),
            features.filter { it.status == AiFeatureStatus.AVAILABLE }.map { it.id },
        )
        assertEquals(phaseFiveCounts, state.counts)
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
        assertEquals(listOf(AiCategory.VIDEO), state.groups.map { it.category })
        assertEquals(listOf(AiFeatureId.AUTO_EDIT, AiFeatureId.SCENE_DETECTION), state.groups.single().features.map { it.id })
        assertEquals(phaseFiveCounts, state.counts)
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
        val autoEdit = AiFeatureState(AiFeatureId.AUTO_EDIT, AiFeatureStatus.AVAILABLE)
        val captions = AiFeatureState(AiFeatureId.CAPTIONS, AiFeatureStatus.REQUIRES_API)
        val upscaling = AiFeatureState(AiFeatureId.UPSCALING, AiFeatureStatus.REQUIRES_API)
        val video = AiFeatureState(AiFeatureId.VIDEO_GENERATION, AiFeatureStatus.IN_DEVELOPMENT)
        val catalogue = listOf(autoEdit, captions, upscaling, video)

        val requiresApi = aiStudioState(catalogue, AiFeatureStatus.REQUIRES_API)

        assertEquals(
            mapOf(AiFeatureStatus.AVAILABLE to 1, AiFeatureStatus.IN_DEVELOPMENT to 1, AiFeatureStatus.REQUIRES_API to 2),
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
}
