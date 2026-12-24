package com.frameflow.studio.feature.gallery.music

import app.cash.turbine.test
import com.frameflow.studio.core.autoedit.music.MusicTrack
import com.frameflow.studio.core.media.audio.AudioPreviewFactory
import com.frameflow.studio.core.testing.FakeAudioPreview
import com.frameflow.studio.core.testing.FakeAudioStoreSource
import com.frameflow.studio.core.testing.FakeMusicLibrary
import com.frameflow.studio.core.testing.MainDispatcherRule
import com.frameflow.studio.core.testing.deviceAudio
import com.frameflow.studio.feature.gallery.MediaAccessLevel
import java.io.File
import java.io.IOException
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.runTest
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
    private val musicDir = File("/music")
    private val music = FakeMusicLibrary(musicDir)

    private fun viewModel() = MusicPickerViewModel(source, AudioPreviewFactory { preview }, music)

    private fun fileUri(track: MusicTrack) = File(musicDir, "${track.id}-v${track.version}.m4a").toURI().toString()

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

    @Test
    fun libraryListsTwelveTracks() {
        val viewModel = viewModel()
        // The built-in music needs no access to the phone's own.
        viewModel.onAccessChanged(MediaAccessLevel.DENIED)

        viewModel.selectTab(MusicTab.LIBRARY)

        assertEquals(MusicTab.LIBRARY, viewModel.uiState.value.tab)
        assertEquals(MusicTrack.entries, viewModel.uiState.value.library)
        assertEquals(12, viewModel.uiState.value.library.size)
    }

    @Test
    fun previewRendersThenPlays() {
        music.gate = CompletableDeferred()
        val viewModel = viewModel()

        viewModel.toggleLibraryPreview(MusicTrack.OPEN_ROAD)
        assertEquals(MusicTrack.OPEN_ROAD, viewModel.uiState.value.preparing)
        assertEquals(emptyList(), preview.played, "nothing plays before the track is made")

        music.gate!!.complete(Unit)
        assertNull(viewModel.uiState.value.preparing)
        assertEquals(listOf(fileUri(MusicTrack.OPEN_ROAD)), preview.played)
        assertEquals(MusicTrack.OPEN_ROAD, viewModel.uiState.value.playingTrack)

        // Tapped again, it stops.
        viewModel.toggleLibraryPreview(MusicTrack.OPEN_ROAD)
        assertNull(viewModel.uiState.value.playingTrack)
        assertEquals(1, preview.played.size)
    }

    @Test
    fun leavingWhileATrackIsMadePlaysNothing() {
        music.gate = CompletableDeferred()
        val viewModel = viewModel()
        viewModel.toggleLibraryPreview(MusicTrack.OPEN_ROAD)

        viewModel.onLeave()
        music.gate!!.complete(Unit)

        assertEquals(emptyList(), preview.played)
        assertNull(viewModel.uiState.value.preparing)
    }

    @Test
    fun pickingALibraryTrackHandsBackItsUri() = runTest {
        val viewModel = viewModel()

        viewModel.effects.test {
            viewModel.pickLibrary(MusicTrack.NEON_RUSH)

            assertEquals(MusicPickerEffect.Picked("ff-music:neon-rush", "Neon Rush"), awaitItem())
        }
        assertEquals(listOf(MusicTrack.NEON_RUSH), music.ensured, "made first, so it plays at once where it goes")
    }

    @Test
    fun aPickBeingMadeFinishesAfterThePickerIsLeft() = runTest {
        music.gate = CompletableDeferred()
        val viewModel = viewModel()

        viewModel.effects.test {
            viewModel.pickLibrary(MusicTrack.NEON_RUSH)
            assertEquals(MusicTrack.NEON_RUSH, viewModel.uiState.value.preparing)
            viewModel.onLeave()
            music.gate!!.complete(Unit)

            assertEquals(MusicPickerEffect.Picked("ff-music:neon-rush", "Neon Rush"), awaitItem())
        }
    }

    @Test
    fun aTrackThatCannotBeMadeSaysSoAndIsNotPicked() = runTest {
        music.failure = IOException("The disk is full")
        val viewModel = viewModel()

        viewModel.effects.test {
            viewModel.pickLibrary(MusicTrack.NEON_RUSH)
            assertEquals(MusicTrack.NEON_RUSH, viewModel.uiState.value.failedTrack)
            viewModel.toggleLibraryPreview(MusicTrack.OPEN_ROAD)
            expectNoEvents()
        }
        assertEquals(MusicTrack.OPEN_ROAD, viewModel.uiState.value.failedTrack)
        assertNull(viewModel.uiState.value.preparing)
        assertEquals(emptyList(), preview.played)
    }
}
