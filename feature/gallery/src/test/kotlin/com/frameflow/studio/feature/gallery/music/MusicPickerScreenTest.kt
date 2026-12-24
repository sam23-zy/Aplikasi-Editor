package com.frameflow.studio.feature.gallery.music

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.autoedit.music.MusicTrack
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.model.TimeFormat
import com.frameflow.studio.core.testing.deviceAudio
import com.frameflow.studio.feature.gallery.MediaAccessLevel
import kotlin.test.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w400dp-h860dp")
class MusicPickerScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val calls = mutableListOf<String>()
    private val run = deviceAudio(1, "Morning Run", artist = "Sora", durationMs = 185_000)
    private val rain = deviceAudio(2, "Rain", artist = null, durationMs = 42_000)

    private fun show(state: MusicPickerUiState, blocked: Boolean = false, showLibrary: Boolean = true) {
        compose.setContent {
            FrameflowTheme {
                MusicPickerContent(
                    state = state,
                    blocked = blocked,
                    showLibrary = showLibrary,
                    onClose = { calls += "close" },
                    onSelectTab = { calls += "tab:$it" },
                    onQueryChange = { calls += "query:$it" },
                    onTogglePreview = { calls += "preview:${it.uri}" },
                    onPick = { calls += "pick:${it.uri}" },
                    onToggleLibraryPreview = { calls += "libraryPreview:$it" },
                    onPickLibrary = { calls += "pickLibrary:$it" },
                    onAllowAccess = { calls += "allow" },
                    onOpenSettings = { calls += "settings" },
                    onBrowseFiles = { calls += "browse" },
                )
            }
        }
    }

    private fun listed(vararg tracks: com.frameflow.studio.core.media.store.DeviceAudio, playing: String? = null) =
        MusicPickerUiState(access = MediaAccessLevel.FULL, loaded = true, tracks = tracks.toList(), playingUri = playing)

    @Test
    fun rowsShowTitleArtistAndLength() {
        show(listed(run, rain, playing = run.uri))

        compose.onNodeWithText("Morning Run").assertIsDisplayed()
        compose.onNodeWithText("Sora · 3:05").assertIsDisplayed()
        compose.onNodeWithText("Rain").assertIsDisplayed()
        compose.onNodeWithText("0:42").assertIsDisplayed()
        compose.onNodeWithContentDescription("Stop preview of Morning Run").assertIsDisplayed()
        compose.onNodeWithContentDescription("Play preview of Rain").assertIsDisplayed()
    }

    @Test
    fun tappingARowPicksIt() {
        show(listed(run, rain))

        compose.onNodeWithTag("music_play_1").performClick()
        compose.onNodeWithText("Morning Run").performClick()
        compose.onNodeWithText("Browse files").performClick()

        assertEquals(listOf("preview:${rain.uri}", "pick:${run.uri}", "browse"), calls)
    }

    @Test
    fun deniedOffersBrowseFiles() {
        show(MusicPickerUiState(access = MediaAccessLevel.DENIED))

        compose.onNodeWithText("Allow access to music and audio").assertIsDisplayed()
        compose.onNodeWithText("Allow access").performClick()
        compose.onNodeWithText("Browse files").performClick()

        assertEquals(listOf("allow", "browse"), calls)
    }

    @Test
    fun deniedForGoodOffersSettings() {
        show(MusicPickerUiState(access = MediaAccessLevel.DENIED), blocked = true)

        compose.onNodeWithText("Open settings").performClick()

        assertEquals(listOf("settings"), calls)
    }

    @Test
    fun emptyLibraryExplains() {
        show(listed())

        compose.onNodeWithText("No music on this device").assertIsDisplayed()
        compose.onNodeWithText("Browse files").performClick()

        assertEquals(listOf("browse"), calls)
    }

    @Test
    fun noMatchesSaysSo() {
        show(listed(run).copy(query = "zzz"))

        compose.onNodeWithText("No matches").assertIsDisplayed()
    }

    @Test
    fun libraryTabShowsTracks() {
        show(MusicPickerUiState(access = MediaAccessLevel.DENIED, tab = MusicTab.LIBRARY, preparing = MusicTrack.NEON_RUSH))

        compose.onNodeWithText("Open Road").assertIsDisplayed()
        compose.onNodeWithText("104 BPM · ${TimeFormat.duration(MusicTrack.OPEN_ROAD.durationUs)}").assertIsDisplayed()
        compose.onNodeWithText("Preparing…").assertIsDisplayed()
        // The phone's music asks for access on its own tab, not here.
        compose.onNodeWithText("Allow access to music and audio").assertDoesNotExist()

        compose.onNodeWithContentDescription("Play preview of Open Road").performClick()
        compose.onNodeWithText("Open Road").performClick()
        compose.onNodeWithText("Your music").performClick()

        assertEquals(listOf("libraryPreview:OPEN_ROAD", "pickLibrary:OPEN_ROAD", "tab:PHONE"), calls)
    }

    @Test
    fun aTrackThatCannotBeMadeSaysSo() {
        show(MusicPickerUiState(access = MediaAccessLevel.FULL, loaded = true, tab = MusicTab.LIBRARY, failedTrack = MusicTrack.OPEN_ROAD))

        compose.onNodeWithText("Couldn't prepare this track").assertIsDisplayed()
    }

    @Test
    fun handingBackShowsOnlyThePhonesMusic() {
        show(listed(run, rain), showLibrary = false)

        compose.onNodeWithText("Library").assertDoesNotExist()
        compose.onNodeWithText("Your music").assertDoesNotExist()
        compose.onNodeWithText("Morning Run").assertIsDisplayed()
    }
}
