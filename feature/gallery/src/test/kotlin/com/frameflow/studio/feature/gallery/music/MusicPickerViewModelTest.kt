package com.frameflow.studio.feature.gallery.music

import com.frameflow.studio.core.media.audio.AudioPreviewFactory
import com.frameflow.studio.core.testing.FakeAudioPreview
import com.frameflow.studio.core.testing.FakeAudioStoreSource
import com.frameflow.studio.core.testing.MainDispatcherRule
import com.frameflow.studio.core.testing.deviceAudio
import com.frameflow.studio.feature.gallery.MediaAccessLevel
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.Test

class MusicPickerViewModelTest {
    @get:Rule
    val main = MainDispatcherRule()

    private val run = deviceAudio(1, "Morning Run", artist = "Sora")
    private val drive = deviceAudio(2, "Night Drive", artist = "Kaito")
    private val rain = deviceAudio(3, "Rain", artist = null)
    private val source = FakeAudioStoreSource(listOf(run, drive, rain))
    private val preview = FakeAudioPreview()

    private fun viewModel() = MusicPickerViewModel(source, AudioPreviewFactory { preview })

    private fun MusicPickerViewModel.shownTitles() = uiState.value.shown.map { it.title }

    @Test
    fun searchFiltersTitleAndArtist() {
        val viewModel = viewModel()
        viewModel.onAccessChanged(MediaAccessLevel.FULL)

        viewModel.onQueryChange("night")
        assertEquals(listOf("Night Drive"), viewModel.shownTitles())

        viewModel.onQueryChange("SORA")
        assertEquals(listOf("Morning Run"), viewModel.shownTitles())

        viewModel.onQueryChange("  ")
        assertEquals(listOf("Morning Run", "Night Drive", "Rain"), viewModel.shownTitles())

        viewModel.onQueryChange("nothing like this")
        assertTrue(viewModel.uiState.value.shown.isEmpty())
        assertEquals(3, viewModel.uiState.value.tracks.size)
    }

    @Test
    fun playTogglesThePreview() {
        val viewModel = viewModel()
        viewModel.onAccessChanged(MediaAccessLevel.FULL)

        viewModel.togglePreview(run)
        assertEquals(run.uri, viewModel.uiState.value.playingUri)

        // Another track replaces the one playing.
        viewModel.togglePreview(drive)
        assertEquals(listOf(run.uri, drive.uri), preview.played)
        assertEquals(drive.uri, viewModel.uiState.value.playingUri)

        // The one playing stops.
        viewModel.togglePreview(drive)
        assertNull(viewModel.uiState.value.playingUri)
        assertEquals(1, preview.stops)

        // A track that plays to its end shows Play again.
        viewModel.togglePreview(rain)
        preview.finish()
        assertNull(viewModel.uiState.value.playingUri)
    }

    @Test
    fun leavingStopsThePreview() {
        val viewModel = viewModel()
        viewModel.onAccessChanged(MediaAccessLevel.FULL)
        viewModel.togglePreview(run)

        viewModel.onLeave()

        assertNull(preview.playing.value)
        assertNull(viewModel.uiState.value.playingUri)
    }

    @Test
    fun deniedAccessShowsNoList() {
        val viewModel = viewModel()

        viewModel.onAccessChanged(MediaAccessLevel.DENIED)
        assertEquals(0, source.queries)
        assertTrue(viewModel.uiState.value.shown.isEmpty())

        // Revoked while the list shows: the list goes, and so does the preview.
        viewModel.onAccessChanged(MediaAccessLevel.FULL)
        viewModel.togglePreview(run)
        viewModel.onAccessChanged(MediaAccessLevel.DENIED)

        assertTrue(viewModel.uiState.value.tracks.isEmpty())
        assertNull(viewModel.uiState.value.playingUri)
        assertNull(preview.playing.value)
    }

    @Test
    fun theListFollowsTheLibrary() {
        val viewModel = viewModel()
        viewModel.onAccessChanged(MediaAccessLevel.FULL)
        assertTrue(viewModel.uiState.value.loaded)

        source.audio.value = listOf(rain)
        source.notifyChanged()

        assertEquals(listOf("Rain"), viewModel.shownTitles())
    }
}
