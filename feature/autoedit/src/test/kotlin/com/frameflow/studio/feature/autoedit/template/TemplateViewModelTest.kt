package com.frameflow.studio.feature.autoedit.template

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.Composition
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.cash.turbine.test
import com.frameflow.studio.core.autoedit.music.MusicTrack
import com.frameflow.studio.core.common.Clock
import com.frameflow.studio.core.common.IdGenerator
import com.frameflow.studio.core.data.templates.TemplateCatalog
import com.frameflow.studio.core.media.art.ArtLibrary
import com.frameflow.studio.core.media.art.TemplateAssets
import com.frameflow.studio.core.media.audio.SoundLibrary
import com.frameflow.studio.core.media.color.BuiltInLutSource
import com.frameflow.studio.core.media.files.MediaDirectories
import com.frameflow.studio.core.media.preview.CompositionFactory
import com.frameflow.studio.core.media.text.TextRenderer
import com.frameflow.studio.core.model.AspectRatio
import com.frameflow.studio.core.testing.FakeFontLibrary
import com.frameflow.studio.core.testing.FakeMediaAnalyzer
import com.frameflow.studio.core.testing.FakeMediaProbe
import com.frameflow.studio.core.testing.FakeMusicBeats
import com.frameflow.studio.core.testing.FakeMusicLibrary
import com.frameflow.studio.core.testing.FakePreviewPlayer
import com.frameflow.studio.core.testing.FakeSettingsRepository
import com.frameflow.studio.core.testing.FakeTemplateStore
import com.frameflow.studio.core.testing.MainDispatcherRule
import com.frameflow.studio.core.testing.testMediaLocator
import com.frameflow.studio.feature.autoedit.EditMaterials
import com.frameflow.studio.feature.autoedit.navigation.TemplateRoute
import java.io.File
import java.io.IOException
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode

@androidx.annotation.OptIn(UnstableApi::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TemplateViewModelTest {
    @get:Rule
    val main = MainDispatcherRule()

    @get:Rule
    val tmp = TemporaryFolder()

    private val music by lazy { FakeMusicLibrary(File(tmp.root, "music")) }
    private val players = mutableListOf<FakePreviewPlayer>()
    private val player: FakePreviewPlayer get() = players.single()
    private val stores = mutableListOf<ViewModelStore>()
    private var nextId = 0

    /** The folders [testMediaLocator] finds the app's own media in. */
    private val dirs by lazy {
        val root = tmp.root
        MediaDirectories(
            File(root, "projects"), File(root, "sounds"), File(root, "fonts"), File(root, "waveforms"), File(root, "analysis"),
            File(root, "music"), File(root, "assets"), File(root, "templates"), File(root, "placeholders"),
        )
    }

    private fun viewModel(templateId: String): TemplateViewModel {
        val ids = IdGenerator { "n${++nextId}" }
        val clock = Clock { 5_000 }
        val art = ArtLibrary(dirs, Dispatchers.Unconfined)
        val factory = viewModelFactory {
            initializer {
                TemplateViewModel(
                    route = TemplateRoute(templateId),
                    catalog = TemplateCatalog(FakeTemplateStore()),
                    assets = TemplateAssets(art, SoundLibrary(dirs, Dispatchers.Unconfined), clock),
                    art = art,
                    materials = EditMaterials(FakeMediaProbe(), FakeMediaAnalyzer(), music, FakeMusicBeats(), ids, clock),
                    compositions = CompositionFactory(BuiltInLutSource(), testMediaLocator(tmp.root), TextRenderer(FakeFontLibrary()), Dispatchers.Unconfined),
                    playerFactory = { FakePreviewPlayer().also(players::add) },
                    settings = FakeSettingsRepository(),
                    ids = ids,
                    clock = clock,
                    compute = main.dispatcher,
                )
            }
        }
        val store = ViewModelStore().also(stores::add)
        return ViewModelProvider.create(store, factory)[TemplateViewModel::class]
    }

    @After
    fun clear() {
        stores.forEach { it.clear() }
    }

    /** The files the player was last asked to play, picture and sound, in order. */
    private fun Composition.uris(): List<String> =
        sequences.flatMap { it.editedMediaItems }.mapNotNull { it.mediaItem.localConfiguration?.uri?.toString() }

    @Test
    fun placeholdersFillEverySlotAndThePreviewPlays() = runTest {
        val viewModel = viewModel("bold-intro")

        val state = viewModel.uiState.value
        assertEquals(TemplateStage.Ready, state.stage)
        assertEquals("Bold Intro", state.name)
        assertEquals(1, state.mediaSlots)
        assertEquals(MusicTrack.PULSE_DRIVE.title, state.musicTitle)
        assertEquals(AspectRatio.Landscape16x9, state.frame)
        assertFalse(state.preparingMusic)
        val uris = assertNotNull(player.compositions.last()).uris()
        // Its one media slot shows the placeholder numbered 1, after the template's own card.
        assertTrue(uris.any { "placeholders/slot-1-1920x1080" in it }, "$uris")
        assertTrue(uris.any { "assets/bg-ember" in it }, "$uris")
        assertTrue(uris.any { "pulse-drive" in it }, "the template's music plays: $uris")
        assertTrue(player.state.value.isPlaying)
        assertTrue(state.lengthUs > 0)
    }

    @Test
    fun theMusicIsMadeReadyFirst() = runTest {
        val gate = CompletableDeferred<Unit>()
        music.gate = gate
        val viewModel = viewModel("bold-intro")

        assertTrue(viewModel.uiState.value.preparingMusic)
        assertTrue(players.single().compositions.isEmpty())

        gate.complete(Unit)

        assertFalse(viewModel.uiState.value.preparingMusic)
        assertNotNull(player.compositions.last())
    }

    @Test
    fun musicThatCannotBeMadeIsSaidAndThePreviewPlaysWithout() = runTest {
        music.failure = IOException("no room")
        val viewModel = viewModel("bold-intro")

        viewModel.effects.test { assertEquals(TemplateEffect.MusicFailed, awaitItem()) }
        assertNull(viewModel.uiState.value.musicTitle)
        val uris = assertNotNull(player.compositions.last()).uris()
        assertTrue(uris.none { "pulse-drive" in it }, "$uris")
        assertTrue(player.state.value.isPlaying)
    }

    @Test
    fun aPreviewMadeOutOfSightStartsOnlyWhenTheScreenIsBack() = runTest {
        val gate = CompletableDeferred<Unit>()
        music.gate = gate
        val viewModel = viewModel("bold-intro")

        // The person moved on (Use, to the gallery) before the preview was made.
        viewModel.onStop()
        gate.complete(Unit)

        assertTrue(player.compositions.isEmpty(), "a screen out of sight hands its player nothing to prepare")
        assertFalse(player.state.value.isPlaying)
        viewModel.onStart()
        assertNotNull(player.compositions.single())
        assertTrue(player.state.value.isPlaying, "back in sight, the preview starts as it would have")
        viewModel.onStop()
        viewModel.onStart()
        assertFalse(player.state.value.isPlaying, "a preview paused by leaving stays paused")
        assertEquals(1, player.compositions.size, "coming back again hands nothing over again")
    }

    @Test
    fun aMissingTemplateSaysSo() = runTest {
        val viewModel = viewModel("no-such-template")

        assertEquals(TemplateStage.Missing, viewModel.uiState.value.stage)
        assertTrue(player.compositions.isEmpty())
    }

    @Test
    fun useTemplateAsksForAsManyItemsAsMediaSlots() = runTest {
        val viewModel = viewModel("bold-intro")

        viewModel.effects.test {
            viewModel.useTemplate()
            assertEquals(TemplateEffect.UseTemplate("bold-intro", slots = 1), awaitItem())
        }
    }

    @Test
    fun playPauseSeekAndStop() = runTest {
        val viewModel = viewModel("bold-intro")

        viewModel.togglePlay()
        assertFalse(viewModel.uiState.value.isPlaying)
        viewModel.seekTo(1_000_000)
        assertEquals(1_000_000, viewModel.uiState.value.positionUs)
        viewModel.seekTo(Long.MAX_VALUE)
        assertEquals(viewModel.uiState.value.lengthUs, player.seeks.last())
        viewModel.togglePlay()
        viewModel.onStop()
        assertFalse(viewModel.uiState.value.isPlaying)
    }
}
