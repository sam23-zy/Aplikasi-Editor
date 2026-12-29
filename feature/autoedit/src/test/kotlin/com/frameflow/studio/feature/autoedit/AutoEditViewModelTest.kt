package com.frameflow.studio.feature.autoedit

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.Composition
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.cash.turbine.test
import com.frameflow.studio.core.autoedit.beat.BeatGrid
import com.frameflow.studio.core.autoedit.music.MusicTrack
import com.frameflow.studio.core.autoedit.plan.AutoEditStyle
import com.frameflow.studio.core.autoedit.plan.ItemOrder
import com.frameflow.studio.core.autoedit.plan.MusicChoice
import com.frameflow.studio.core.autoedit.plan.TransitionSet
import com.frameflow.studio.core.common.Clock
import com.frameflow.studio.core.common.IdGenerator
import com.frameflow.studio.core.data.importing.ImportMediaUseCase
import com.frameflow.studio.core.media.color.BuiltInLutSource
import com.frameflow.studio.core.media.preview.CompositionFactory
import com.frameflow.studio.core.media.text.TextRenderer
import com.frameflow.studio.core.model.AppSettings
import com.frameflow.studio.core.model.AspectChoice
import com.frameflow.studio.core.model.AspectRatio
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.OwnedMedia
import com.frameflow.studio.core.model.ProjectDocument
import com.frameflow.studio.core.model.TrackKind
import com.frameflow.studio.core.testing.FakeFontLibrary
import com.frameflow.studio.core.testing.FakeMediaAnalyzer
import com.frameflow.studio.core.testing.FakeMediaProbe
import com.frameflow.studio.core.testing.FakeMusicBeats
import com.frameflow.studio.core.testing.FakeMusicLibrary
import com.frameflow.studio.core.testing.FakePreviewPlayer
import com.frameflow.studio.core.testing.FakeProjectRepository
import com.frameflow.studio.core.testing.FakeSettingsRepository
import com.frameflow.studio.core.testing.FakeThumbnailGenerator
import com.frameflow.studio.core.testing.MainDispatcherRule
import com.frameflow.studio.core.testing.testMediaLocator
import com.frameflow.studio.feature.autoedit.navigation.AUTO_EDIT_MUSIC_RESULT
import com.frameflow.studio.feature.autoedit.navigation.AutoEditRoute
import com.frameflow.studio.feature.autoedit.navigation.collectPickedMusic
import java.io.IOException
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith

@androidx.annotation.OptIn(UnstableApi::class)
@RunWith(AndroidJUnit4::class)
class AutoEditViewModelTest {
    @get:Rule
    val main = MainDispatcherRule()

    @get:Rule
    val tmp = TemporaryFolder()

    private val probe = FakeMediaProbe()
    private val analyzer = FakeMediaAnalyzer()
    private val music = FakeMusicLibrary()
    private val beats = FakeMusicBeats()
    private val repository = FakeProjectRepository()
    private val thumbnails = FakeThumbnailGenerator()
    private val settings = FakeSettingsRepository(AppSettings(defaultAspect = AspectChoice.R16_9))
    private val players = mutableListOf<FakePreviewPlayer>()
    private val player: FakePreviewPlayer get() = players.single()
    private val stores = mutableListOf<ViewModelStore>()
    private var nextId = 0

    private fun videoUri(n: Int) = "content://media/external/video/media/$n"

    private fun photoUri(n: Int) = "content://media/external/images/media/$n"

    private fun songUri(n: Int) = "content://media/external/audio/media/$n"

    private fun video(n: Int, seconds: Int = 8) = videoUri(n).also { uri ->
        probe.assets[uri] = MediaAsset("probed$n", uri, MediaKind.VIDEO, "VID_$n.mp4", "video/mp4", seconds * 1_000_000L, 1920, 1080, hasAudio = true)
    }

    private fun photo(n: Int) = photoUri(n).also { uri ->
        probe.assets[uri] = MediaAsset("probed$n", uri, MediaKind.IMAGE, "IMG_$n.jpg", "image/jpeg", 0, 4000, 3000)
    }

    private fun song(n: Int, seconds: Int = 90) = songUri(n).also { uri ->
        probe.assets[uri] = MediaAsset("probed$n", uri, MediaKind.AUDIO, "Song $n.mp3", "audio/mpeg", seconds * 1_000_000L, hasAudio = true)
    }

    private fun threeItems() = listOf(video(1), video(2), photo(3))

    /** A view model held by a store of [stores], as a screen's would be, for the route [uris] and [dates]. */
    private fun viewModel(
        uris: List<String> = threeItems(),
        dates: List<Long> = List(uris.size) { 0L },
        savedState: SavedStateHandle = SavedStateHandle(),
    ): AutoEditViewModel {
        val ids = IdGenerator { "n${++nextId}" }
        val clock = Clock { 5_000 }
        val factory = viewModelFactory {
            initializer {
                AutoEditViewModel(
                    route = AutoEditRoute(uris, dates),
                    savedState = savedState,
                    materials = EditMaterials(probe, analyzer, music, beats, ids, clock),
                    compositions = CompositionFactory(BuiltInLutSource(), testMediaLocator(tmp.root), TextRenderer(FakeFontLibrary()), Dispatchers.Unconfined),
                    playerFactory = { FakePreviewPlayer().also(players::add) },
                    importer = ImportMediaUseCase(probe, thumbnails, repository, settings, ids, clock),
                    settings = settings,
                    ids = ids,
                    clock = clock,
                    compute = main.dispatcher,
                )
            }
        }
        val store = ViewModelStore().also(stores::add)
        return ViewModelProvider.create(store, factory)[AutoEditViewModel::class]
    }

    /** The files the player was last asked to play, picture and sound, in order. */
    private fun Composition.uris(): List<String> =
        sequences.flatMap { it.editedMediaItems }.mapNotNull { it.mediaItem.localConfiguration?.uri?.toString() }

    /** Taps Edit and returns the project it opened. */
    private suspend fun AutoEditViewModel.saved(): ProjectDocument {
        var projectId: String? = null
        effects.test {
            edit("Auto edit")
            projectId = (awaitItem() as AutoEditEffect.OpenEditor).projectId
        }
        return repository.document(checkNotNull(projectId))
    }

    private fun ProjectDocument.mainUris(): List<String> =
        timeline.mainTrack!!.clips.map { clip -> asset(clip.assetId)!!.uri }

    private fun ProjectDocument.musicClip() = timeline.tracks.singleOrNull { it.kind == TrackKind.AUDIO }?.clips?.single()

    /** Lets the analysis waiting now go on, and holds the next one at a new gate. */
    private fun analyzeOne() {
        val waiting = checkNotNull(analyzer.gate)
        analyzer.gate = CompletableDeferred()
        waiting.complete(Unit)
    }

    @Test
    fun looksThroughTheMediaWithHonestProgress() = runTest {
        analyzer.gate = CompletableDeferred()
        val viewModel = viewModel()

        assertEquals(AutoEditStage.Looking(0, 3), viewModel.uiState.value.stage)
        assertTrue(player.compositions.isEmpty(), "nothing plays while it looks")
        analyzeOne()
        assertEquals(AutoEditStage.Looking(1, 3), viewModel.uiState.value.stage)
        analyzeOne()
        analyzeOne()
        assertEquals(AutoEditStage.Ready, viewModel.uiState.value.stage)
        assertNotNull(player.compositions.single())
    }

    @Test
    fun unreadableItemsCountAsLookedThrough() = runTest {
        val uris = listOf(videoUri(1), video(2), photo(3))
        probe.failing += videoUri(1)
        analyzer.gate = CompletableDeferred()

        val viewModel = viewModel(uris)

        assertEquals(AutoEditStage.Looking(1, 3), viewModel.uiState.value.stage)
    }

    @Test
    fun unreadableItemsAreCountedAndTheRestPlanned() = runTest {
        val uris = listOf(video(1), videoUri(2), photo(3))
        probe.failing += videoUri(2)
        val viewModel = viewModel(uris)

        val summary = assertNotNull(viewModel.uiState.value.summary)
        assertEquals(1, summary.leftOut)
        assertEquals(AutoEditStage.Ready, viewModel.uiState.value.stage)
        assertEquals(setOf(videoUri(1), photoUri(3)), viewModel.saved().mainUris().toSet())
    }

    @Test
    fun nothingReadableSaysSo() = runTest {
        val uris = listOf(videoUri(1), photoUri(2))
        probe.failing += uris

        val viewModel = viewModel(uris)

        assertEquals(AutoEditStage.NothingReadable, viewModel.uiState.value.stage)
        assertNull(viewModel.uiState.value.summary)
        assertTrue(player.compositions.isEmpty())
    }

    @Test
    fun readyPlanPlaysFromTheStart() = runTest {
        val viewModel = viewModel()

        val state = viewModel.uiState.value
        val summary = assertNotNull(state.summary)
        assertTrue(summary.durationUs > 0 && summary.clips >= 3, "$summary")
        assertEquals(0, summary.leftOut)
        assertEquals(summary.durationUs, state.durationUs)
        assertNotNull(player.compositions.single())
        assertEquals(listOf(0L), player.startPositions)
        assertTrue(state.isPlaying)
        assertEquals(MusicStatus.READY, state.musicStatus)
        assertEquals(AspectChoice.R16_9, state.aspect, "Settings' default aspect")

        viewModel.togglePlay()
        assertFalse(viewModel.uiState.value.isPlaying)
        viewModel.seekTo(1_000_000)
        assertEquals(listOf(1_000_000L), player.seeks)
    }

    @Test
    fun theSummaryCarriesThePlansFrame() = runTest {
        val viewModel = viewModel()
        assertEquals(AspectRatio.Landscape16x9, viewModel.uiState.value.summary?.frame)

        viewModel.selectStyle(AutoEditStyle.SOCIAL_MEDIA)

        assertEquals(AspectRatio.Portrait9x16, viewModel.uiState.value.summary?.frame)
    }

    @Test
    fun changingTheStyleRebuildsThePlanAndItsMusic() = runTest {
        val viewModel = viewModel()
        assertEquals(MusicChoice.Library(MusicTrack.WIDE_HORIZONS.id), viewModel.uiState.value.music)

        viewModel.selectStyle(AutoEditStyle.GAMING)

        val state = viewModel.uiState.value
        assertEquals(AutoEditStyle.GAMING, state.options.style)
        assertEquals(MusicChoice.Library(MusicTrack.NEON_RUSH.id), state.music)
        assertEquals("Neon Rush", state.musicName)
        assertTrue(state.originalSound)
        assertEquals(MusicTrack.NEON_RUSH, music.ensured.last())
        assertEquals(2, player.compositions.size)
        assertEquals(listOf(0L, 0L), player.startPositions)
        assertTrue(player.compositions.last()!!.uris().any { it.endsWith("neon-rush-v${MusicTrack.NEON_RUSH.version}.m4a") })
    }

    @Test
    fun libraryMusicIsPreparedFirst() = runTest {
        music.gate = CompletableDeferred()
        val viewModel = viewModel()

        assertEquals(AutoEditStage.Ready, viewModel.uiState.value.stage)
        assertEquals(MusicStatus.PREPARING, viewModel.uiState.value.musicStatus)
        assertTrue(player.compositions.isEmpty(), "the plan waits for its music")

        music.gate!!.complete(Unit)

        assertEquals(MusicStatus.READY, viewModel.uiState.value.musicStatus)
        assertEquals(OwnedMedia.musicUri(MusicTrack.WIDE_HORIZONS.id), viewModel.saved().let { it.asset(it.musicClip()!!.assetId)!!.uri })
    }

    @Test
    fun phoneMusicFindsItsBeat() = runTest {
        val uri = song(9)
        val grid = BeatGrid(bpm = 120.0, beatsUs = List(160) { 500_000L + it * 500_000L }, downbeatsUs = List(40) { 500_000L + it * 2_000_000L }, confidence = 0.9f)
        beats.grids[uri] = grid
        beats.gate = CompletableDeferred()
        val viewModel = viewModel()

        viewModel.onMusicPicked(uri, "Holiday")

        assertEquals(MusicStatus.FINDING_BEAT, viewModel.uiState.value.musicStatus)
        assertEquals(MusicChoice.Phone(uri, "Holiday"), viewModel.uiState.value.music)
        assertEquals("Holiday", viewModel.uiState.value.musicName)
        beats.gate!!.complete(Unit)
        assertEquals(MusicStatus.READY, viewModel.uiState.value.musicStatus)
        assertFalse(viewModel.uiState.value.weakBeat)
        val clip = viewModel.saved().musicClip()!!
        assertEquals(500_000L, clip.sourceStartUs, "the music starts on its first beat")

        // A song without a steady beat says so.
        val drone = song(10)
        beats.grids[drone] = grid.copy(confidence = 0.1f)
        viewModel.onMusicPicked(drone, "Drone")
        assertTrue(viewModel.uiState.value.weakBeat)
    }

    @Test
    fun phoneSongPickedForAutoEditBecomesItsMusic() = runTest {
        val first = song(9)
        val second = song(10)
        val viewModel = viewModel()
        val results = SavedStateHandle()
        backgroundScope.launch { results.collectPickedMusic(viewModel::onMusicPicked) }
        runCurrent()

        // The music picker answers on Auto Edit's entry: the song's URI and its name.
        results[AUTO_EDIT_MUSIC_RESULT] = arrayListOf(first, "Holiday")
        runCurrent()

        assertNull(results.get<ArrayList<String>>(AUTO_EDIT_MUSIC_RESULT), "read once")
        assertEquals(MusicChoice.Phone(first, "Holiday"), viewModel.uiState.value.music)
        val asset = viewModel.saved().assets.single { it.kind == MediaKind.AUDIO }
        assertEquals(first, asset.uri)
        assertEquals("Holiday", asset.displayName)

        // A second pick from the picker reaches the same screen.
        results[AUTO_EDIT_MUSIC_RESULT] = arrayListOf(second, "Rain")
        runCurrent()
        assertEquals(MusicChoice.Phone(second, "Rain"), viewModel.uiState.value.music)
    }

    @Test
    fun musicThatFailsFallsBackToNone() = runTest {
        music.failure = IOException("The disk is full")
        val viewModel = viewModel()

        viewModel.effects.test {
            assertEquals(AutoEditEffect.ShowMessage(AutoEditMessage.MUSIC_FAILED), awaitItem())
            viewModel.selectStyle(AutoEditStyle.TRAVEL)
            assertEquals(AutoEditEffect.ShowMessage(AutoEditMessage.MUSIC_FAILED), awaitItem())
            // Music that failed is not made again, nor said again.
            viewModel.selectStyle(AutoEditStyle.CINEMATIC)
            expectNoEvents()
        }
        assertEquals(MusicStatus.FAILED, viewModel.uiState.value.musicStatus)
        assertTrue(viewModel.uiState.value.originalSound, "without music the clips are heard")
        assertTrue(player.compositions.last()!!.uris().none { it.contains("/music/") })
        assertNull(viewModel.saved().musicClip())
        assertEquals(listOf(MusicTrack.WIDE_HORIZONS, MusicTrack.OPEN_ROAD), music.ensured)
    }

    @Test
    fun shuffleUsesTheNextSeed() = runTest {
        val viewModel = viewModel()

        viewModel.shuffle()
        viewModel.shuffle()

        assertEquals(2, viewModel.uiState.value.options.seed)
        assertEquals(3, player.compositions.size)
    }

    @Test
    fun editSavesWithTheFallbackNameAndOpensTheEditor() = runTest {
        val viewModel = viewModel()

        val saved = viewModel.saved()

        assertEquals("Auto edit", saved.name)
        assertEquals(1, thumbnails.generatedFor.size)
        assertTrue(player.state.value.isPlaying.not(), "the preview stops when the editor opens")

        viewModel.setTitle("  Lisbon  ")
        assertEquals("Lisbon", viewModel.saved().name)
        viewModel.setTitle("x".repeat(80))
        assertEquals(60, viewModel.uiState.value.options.title.length)
    }

    @Test
    fun exportSavesAndOpensExport() = runTest {
        val viewModel = viewModel()

        viewModel.effects.test {
            viewModel.export("Auto edit")
            val opened = awaitItem() as AutoEditEffect.OpenExport
            assertEquals("Auto edit", repository.document(opened.projectId).name)
        }

        repository.createFailure = IOException("The disk is full")
        viewModel.effects.test {
            viewModel.export("Auto edit")
            assertEquals(AutoEditEffect.ShowMessage(AutoEditMessage.SAVE_FAILED), awaitItem())
        }
        assertFalse(viewModel.uiState.value.saving)
    }

    @Test
    fun optionsSurviveProcessDeath() = runTest {
        val savedState = SavedStateHandle()
        val first = viewModel(savedState = savedState)
        first.selectStyle(AutoEditStyle.GAMING)
        first.setDuration(15)
        first.setTransitions(TransitionSet.CUTS_ONLY)
        first.setTitle("Lisbon")

        val restored = viewModel(uris = threeItems(), savedState = savedState)

        val options = restored.uiState.value.options
        assertEquals(AutoEditStyle.GAMING, options.style)
        assertEquals(15, options.durationS)
        assertEquals(TransitionSet.CUTS_ONLY, options.transitions)
        assertEquals("Lisbon", options.title)
    }

    @Test
    fun datesFromTheGalleryOrderByDate() = runTest {
        val uris = listOf(video(1, seconds = 3), video(2, seconds = 3), video(3, seconds = 3))
        val viewModel = viewModel(uris, dates = listOf(3_000L, 1_000L, 2_000L))
        viewModel.setTransitions(TransitionSet.CUTS_ONLY)

        viewModel.setOrder(ItemOrder.BY_DATE)

        assertEquals(listOf(videoUri(2), videoUri(3), videoUri(1)), viewModel.saved().mainUris().distinct())
    }

    @Test
    fun onlyTheLatestChoiceReachesThePlayer() = runTest {
        music.gate = CompletableDeferred()
        val viewModel = viewModel()

        viewModel.selectStyle(AutoEditStyle.GAMING)
        viewModel.selectStyle(AutoEditStyle.TRAVEL)
        music.gate!!.complete(Unit)

        val composition = assertNotNull(player.compositions.single())
        assertTrue(composition.uris().any { it.endsWith("open-road-v${MusicTrack.OPEN_ROAD.version}.m4a") }, "${composition.uris()}")
        assertEquals(AutoEditStyle.TRAVEL, viewModel.uiState.value.options.style)
    }

    @Test
    fun aPlanMadeOutOfSightStartsOnlyWhenTheScreenIsBack() = runTest {
        analyzer.gate = CompletableDeferred()
        val viewModel = viewModel()

        // The person left the app while Auto Edit looked through the media.
        viewModel.onStop()
        analyzer.gate!!.complete(Unit)

        assertTrue(player.compositions.isEmpty(), "a screen out of sight hands its player nothing to prepare")
        assertFalse(player.state.value.isPlaying)
        viewModel.onStart()
        assertNotNull(player.compositions.single())
        assertTrue(player.state.value.isPlaying, "back in sight, the plan starts as it would have")
        viewModel.onStop()
        viewModel.onStart()
        assertFalse(player.state.value.isPlaying, "a plan paused by leaving stays paused")
        assertEquals(1, player.compositions.size, "coming back again hands nothing over again")
    }

    @Test
    fun leavingTheScreenPausesAndClearingReleasesThePlayer() = runTest {
        val viewModel = viewModel()

        viewModel.onStop()

        assertFalse(viewModel.uiState.value.isPlaying)
        stores.single().clear()
        assertTrue(player.released)
    }
}
