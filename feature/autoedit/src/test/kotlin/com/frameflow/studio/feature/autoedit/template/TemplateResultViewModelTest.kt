package com.frameflow.studio.feature.autoedit.template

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
import com.frameflow.studio.core.autoedit.plan.MusicChoice
import com.frameflow.studio.core.autoedit.template.TemplateBuilder
import com.frameflow.studio.core.autoedit.template.TemplateLibrary
import com.frameflow.studio.core.common.Clock
import com.frameflow.studio.core.common.IdGenerator
import com.frameflow.studio.core.data.importing.ImportMediaUseCase
import com.frameflow.studio.core.data.templates.TemplateCatalog
import com.frameflow.studio.core.media.art.ArtLibrary
import com.frameflow.studio.core.media.art.TemplateAssets
import com.frameflow.studio.core.media.audio.SoundLibrary
import com.frameflow.studio.core.media.color.BuiltInLutSource
import com.frameflow.studio.core.media.files.MediaDirectories
import com.frameflow.studio.core.media.preview.CompositionFactory
import com.frameflow.studio.core.media.text.TextRenderer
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
import com.frameflow.studio.core.testing.FakeTemplateStore
import com.frameflow.studio.core.testing.FakeThumbnailGenerator
import com.frameflow.studio.core.testing.MainDispatcherRule
import com.frameflow.studio.core.testing.testMediaLocator
import com.frameflow.studio.feature.autoedit.AutoEditStage
import com.frameflow.studio.feature.autoedit.EditMaterials
import com.frameflow.studio.feature.autoedit.MusicStatus
import com.frameflow.studio.feature.autoedit.navigation.SlotPick
import com.frameflow.studio.feature.autoedit.navigation.TEMPLATE_SLOT_RESULT
import com.frameflow.studio.feature.autoedit.navigation.TemplateResultRoute
import com.frameflow.studio.feature.autoedit.navigation.collectSlotPicks
import java.io.File
import java.io.IOException
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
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
class TemplateResultViewModelTest {
    @get:Rule
    val main = MainDispatcherRule()

    @get:Rule
    val tmp = TemporaryFolder()

    private val probe = FakeMediaProbe()
    private val analyzer = FakeMediaAnalyzer()
    private val music by lazy { FakeMusicLibrary(File(tmp.root, "music")) }
    private val beats = FakeMusicBeats()
    private val repository = FakeProjectRepository()
    private val thumbnails = FakeThumbnailGenerator()
    private val settings = FakeSettingsRepository()
    private val players = mutableListOf<FakePreviewPlayer>()
    private val player: FakePreviewPlayer get() = players.last()
    private val stores = mutableListOf<ViewModelStore>()
    private var nextId = 0

    /** Glow Up: eight slots of four beats at 120 BPM, so 2 s each and 16 s in all, with four texts. */
    private val glowUp = TemplateLibrary.all.single { it.id == GLOW_UP }

    /** The folders [testMediaLocator] finds the app's own media in. */
    private val dirs by lazy {
        val root = tmp.root
        MediaDirectories(
            File(root, "projects"), File(root, "sounds"), File(root, "fonts"), File(root, "waveforms"), File(root, "analysis"),
            File(root, "music"), File(root, "assets"), File(root, "templates"), File(root, "placeholders"),
        )
    }

    private fun video(n: Int, durationUs: Long = 8_000_000) = "content://media/external/video/media/$n".also { uri ->
        probe.assets[uri] = MediaAsset("probed$n", uri, MediaKind.VIDEO, "VID_$n.mp4", "video/mp4", durationUs, 1920, 1080, hasAudio = true)
    }

    private fun photo(n: Int) = "content://media/external/images/media/$n".also { uri ->
        probe.assets[uri] = MediaAsset("probed$n", uri, MediaKind.IMAGE, "IMG_$n.jpg", "image/jpeg", 0, 4000, 3000)
    }

    private fun song(n: Int) = "content://media/external/audio/media/$n".also { uri ->
        probe.assets[uri] = MediaAsset("probed$n", uri, MediaKind.AUDIO, "Song $n.mp3", "audio/mpeg", 90_000_000, hasAudio = true)
    }

    private fun photos(count: Int) = (1..count).map(::photo)

    /** A view model held by a store of [stores], as a screen's would be. */
    private fun viewModel(
        templateId: String = GLOW_UP,
        uris: List<String> = photos(3),
        dates: List<Long> = List(uris.size) { 0L },
        savedState: SavedStateHandle = SavedStateHandle(),
    ): TemplateResultViewModel {
        val ids = IdGenerator { "n${++nextId}" }
        val clock = Clock { 5_000 }
        val art = ArtLibrary(dirs, Dispatchers.Unconfined)
        val factory = viewModelFactory {
            initializer {
                TemplateResultViewModel(
                    route = TemplateResultRoute(templateId, uris, dates),
                    savedState = savedState,
                    catalog = TemplateCatalog(FakeTemplateStore()),
                    assets = TemplateAssets(art, SoundLibrary(dirs, Dispatchers.Unconfined), clock),
                    materials = EditMaterials(probe, analyzer, music, beats, ids, clock),
                    compositions = CompositionFactory(BuiltInLutSource(), testMediaLocator(tmp.root), TextRenderer(FakeFontLibrary()), Dispatchers.Unconfined),
                    locator = testMediaLocator(tmp.root),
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
        return ViewModelProvider.create(store, factory)[TemplateResultViewModel::class]
    }

    @After
    fun clear() {
        stores.forEach { it.clear() }
    }

    /** The files a composition the player was given plays, picture and sound, in order. */
    private fun Composition?.uris(): List<String> =
        checkNotNull(this) { "The player was given no composition" }.sequences.flatMap { it.editedMediaItems }.mapNotNull { it.mediaItem.localConfiguration?.uri?.toString() }

    private fun musicFile(track: MusicTrack) = "${track.id}-v${track.version}.m4a"

    /** Taps Edit and returns the project it opened. */
    private suspend fun TemplateResultViewModel.saved(): ProjectDocument {
        var projectId: String? = null
        effects.test {
            edit("Template")
            projectId = (awaitItem() as TemplateResultEffect.OpenEditor).projectId
        }
        return repository.document(checkNotNull(projectId))
    }

    /** The project's words, in time order. */
    private fun ProjectDocument.words(): List<String> =
        timeline.tracks.filter { it.kind == TrackKind.TEXT }.flatMap { it.texts }.sortedBy { it.startUs }.map { it.text }

    @Test
    fun itemsAreLookedAtThenTheTemplatePlays() = runTest {
        analyzer.gate = CompletableDeferred()
        val uris = listOf(video(1), photo(2), video(3))
        val viewModel = viewModel(uris = uris)

        val looking = viewModel.uiState.value.stage
        assertTrue(looking is AutoEditStage.Looking && looking.total == 3, "$looking")
        assertTrue(player.compositions.isEmpty())

        analyzer.gate!!.complete(Unit)

        val state = viewModel.uiState.value
        assertEquals(AutoEditStage.Ready, state.stage)
        assertEquals("Glow Up", state.name)
        assertEquals(glowUp.aspect, state.frame)
        // Fewer items than slots: they are used again, in the order they were picked.
        assertEquals(List(8) { uris[it % 3] }, state.slots.map { it.uri })
        assertEquals(List(8) { it % 3 != 1 }, state.slots.map { it.isVideo })
        assertEquals((1..8).toList(), state.slots.map { it.number })
        assertTrue(state.slots.all { it.replaceable })
        assertEquals(glowUp.texts.map { TextEntry(it.text, it.text) }, state.texts)
        assertEquals(MusicChoice.Library(MusicTrack.PARTY_LIGHTS.id), state.music)
        assertEquals(MusicTrack.PARTY_LIGHTS.title, state.musicName)
        assertEquals(MusicTrack.PARTY_LIGHTS.id, state.templateTrackId)
        assertEquals(MusicStatus.READY, state.musicStatus)
        assertEquals(1f, state.scale)
        assertEquals(16_000_000L, state.durationUs)
        assertEquals(8, state.clipCount)
        assertEquals(0, state.leftOut)
        val played = player.compositions.single().uris()
        assertTrue(played.containsAll(uris), "$played")
        assertTrue(played.any { it.endsWith(musicFile(MusicTrack.PARTY_LIGHTS)) }, "the template's music plays: $played")
        assertTrue(player.state.value.isPlaying)
    }

    @Test
    fun anEditMadeOutOfSightStartsOnlyWhenTheScreenIsBack() = runTest {
        analyzer.gate = CompletableDeferred()
        val viewModel = viewModel(uris = listOf(video(1), photo(2), video(3)))

        viewModel.onStop()
        analyzer.gate!!.complete(Unit)

        assertEquals(AutoEditStage.Ready, viewModel.uiState.value.stage)
        assertTrue(player.compositions.isEmpty(), "a screen out of sight hands its player nothing to prepare")
        assertFalse(player.state.value.isPlaying)
        viewModel.onStart()
        assertNotNull(player.compositions.single())
        assertTrue(player.state.value.isPlaying, "back in sight, the edit starts as it would have")
        viewModel.onStop()
        viewModel.onStart()
        assertFalse(player.state.value.isPlaying, "an edit paused by leaving stays paused")
        assertEquals(1, player.compositions.size, "coming back again hands nothing over again")
    }

    @Test
    fun itemsThatFitNoSlotSayNothingUsable() = runTest {
        // Each slot lasts 2 s and more: 0.2 s of video cannot cover one even slowed to a quarter.
        val viewModel = viewModel(uris = listOf(video(1, durationUs = 200_000), video(2, durationUs = 200_000)))

        assertEquals(AutoEditStage.NothingReadable, viewModel.uiState.value.stage)
        assertFalse(viewModel.uiState.value.missing)
        assertTrue(player.compositions.isEmpty())
        viewModel.effects.test {
            viewModel.edit("Template")
            expectNoEvents()
        }
        assertTrue(repository.entries.value.isEmpty(), "no empty project is made")
    }

    @Test
    fun scaleRebuildsWithTheNewLength() = runTest {
        val viewModel = viewModel()
        assertEquals(16_000_000L, viewModel.uiState.value.durationUs)

        viewModel.setScale(2f)

        assertEquals(2f, viewModel.uiState.value.scale)
        assertEquals(32_000_000L, viewModel.uiState.value.durationUs)
        assertEquals(2, player.compositions.size)

        viewModel.setScale(3f)
        assertEquals(2f, viewModel.uiState.value.scale, "a scale that is not offered changes nothing")
        assertEquals(2, player.compositions.size)
    }

    @Test
    fun scaleLengthsAreShownForEveryScale() = runTest {
        val viewModel = viewModel()

        assertEquals(TemplateBuilder.SCALES, listOf(0.5f, 0.75f, 1f, 1.5f, 2f))
        assertEquals(listOf(8_000_000L, 12_000_000L, 16_000_000L, 24_000_000L, 32_000_000L), viewModel.uiState.value.scaleLengthsUs)

        // Slower music makes every length longer; the one chosen is the edit's own.
        viewModel.setMusic(MusicChoice.Library(MusicTrack.OPEN_ROAD.id))
        val state = viewModel.uiState.value
        assertEquals(TemplateBuilder.SCALES.size, state.scaleLengthsUs.size)
        assertTrue(state.scaleLengthsUs[2] > 16_000_000L, "${state.scaleLengthsUs}")
        assertEquals(state.durationUs, state.scaleLengthsUs[TemplateBuilder.SCALES.indexOf(state.scale)])
    }

    @Test
    fun textsReplaceThePlaceholders() = runTest {
        val viewModel = viewModel()

        viewModel.setText(0, "L")
        advanceTimeBy(300)
        viewModel.setText(0, "Lisbon")

        assertEquals(TextEntry("GLOW UP", "Lisbon"), viewModel.uiState.value.texts[0])
        advanceTimeBy(500)
        assertEquals(1, player.compositions.size, "the edit is made again once typing pauses")
        advanceTimeBy(200)
        assertEquals(2, player.compositions.size)
        assertEquals(listOf("Lisbon", "before", "after", "new era"), viewModel.saved().words())
    }

    @Test
    fun aBlankTextLeavesItOut() = runTest {
        val viewModel = viewModel()

        viewModel.setText(1, "   ")
        viewModel.setText(9, "nowhere")
        advanceTimeBy(700)

        assertEquals(listOf("GLOW UP", "   ", "after", "new era"), viewModel.uiState.value.texts.map { it.value })
        assertEquals(listOf("GLOW UP", "after", "new era"), viewModel.saved().words())
    }

    @Test
    fun musicChoicesRebuild() = runTest {
        val viewModel = viewModel()

        viewModel.setMusic(MusicChoice.None)
        assertEquals(MusicChoice.None, viewModel.uiState.value.music)
        assertNull(viewModel.uiState.value.musicName)
        assertEquals(MusicStatus.NONE, viewModel.uiState.value.musicStatus)
        assertTrue(player.compositions.last().uris().none { it.endsWith(".m4a") }, "${player.compositions.last().uris()}")

        viewModel.setMusic(MusicChoice.Library(MusicTrack.OPEN_ROAD.id))
        assertEquals(MusicTrack.OPEN_ROAD.title, viewModel.uiState.value.musicName)
        assertTrue(player.compositions.last().uris().any { it.endsWith(musicFile(MusicTrack.OPEN_ROAD)) })

        viewModel.effects.test {
            viewModel.pickFromPhone()
            assertEquals(TemplateResultEffect.PickMusic, awaitItem())
        }
        val uri = song(9)
        beats.grids[uri] = BeatGrid(bpm = 120.0, beatsUs = List(160) { 500_000L + it * 500_000L }, downbeatsUs = List(40) { 500_000L + it * 2_000_000L }, confidence = 0.9f)
        viewModel.onMusicPicked(uri, "Holiday")

        assertEquals(MusicChoice.Phone(uri, "Holiday"), viewModel.uiState.value.music)
        assertEquals("Holiday", viewModel.uiState.value.musicName)
        assertEquals(MusicStatus.READY, viewModel.uiState.value.musicStatus)
        assertTrue(uri in player.compositions.last().uris())
        assertEquals(4, player.compositions.size)
    }

    @Test
    fun musicThatCannotBeMadeIsSaidAndTheEditPlaysWithout() = runTest {
        music.failure = IOException("The disk is full")
        val viewModel = viewModel()

        viewModel.effects.test {
            assertEquals(TemplateResultEffect.ShowMessage(TemplateMessage.MUSIC_FAILED), awaitItem())
        }
        assertEquals(MusicStatus.FAILED, viewModel.uiState.value.musicStatus)
        assertEquals(8, viewModel.uiState.value.clipCount)
        assertTrue(player.compositions.single().uris().none { it.endsWith(".m4a") })
        assertTrue(player.state.value.isPlaying)
    }

    @Test
    fun replacingASlotPinsTheNewItem() = runTest {
        val uris = photos(3)
        val viewModel = viewModel(uris = uris)
        viewModel.effects.test {
            viewModel.replaceSlot(1)
            assertEquals(TemplateResultEffect.PickForSlot(1), awaitItem())
        }

        analyzer.gate = CompletableDeferred()
        val picked = video(9)
        viewModel.onSlotPicked(SlotPick(slot = 1, uri = picked, dateMillis = 0))
        assertEquals(setOf(1), viewModel.uiState.value.replacing, "the slot shows its new media is being looked at")
        analyzer.gate!!.complete(Unit)

        val state = viewModel.uiState.value
        assertEquals(emptySet(), state.replacing)
        // Only that slot changes: the others keep what they had.
        assertEquals(List(8) { uris[it % 3] }.toMutableList().also { it[1] = picked }, state.slots.map { it.uri })
        assertTrue(state.slots[1].isVideo)
        assertEquals(0, state.leftOut)
        assertTrue(picked in player.compositions.last().uris())
    }

    @Test
    fun aSlotPickFromTheGalleryReachesItsSlot() = runTest {
        val uris = photos(3)
        val viewModel = viewModel(uris = uris)
        val results = SavedStateHandle()
        backgroundScope.launch { results.collectSlotPicks(viewModel::onSlotPicked) }
        runCurrent()

        // The gallery answers on the result screen's entry; what is not a pick is dropped.
        results[TEMPLATE_SLOT_RESULT] = "not a pick"
        runCurrent()
        assertNull(results.get<String>(TEMPLATE_SLOT_RESULT), "read once")

        val picked = video(9)
        results[TEMPLATE_SLOT_RESULT] = SlotPick(slot = 2, uri = picked, dateMillis = 0).toJson()
        runCurrent()

        assertNull(results.get<String>(TEMPLATE_SLOT_RESULT), "read once")
        assertEquals(List(8) { uris[it % 3] }.toMutableList().also { it[2] = picked }, viewModel.uiState.value.slots.map { it.uri })
    }

    @Test
    fun cardSlotsCannotBeReplaced() = runTest {
        val viewModel = viewModel(templateId = "bold-intro", uris = listOf(photo(1)))

        val (card, clip) = viewModel.uiState.value.slots
        assertFalse(card.replaceable)
        assertEquals(1, card.number)
        assertTrue(card.uri!!.startsWith("file:") && "bg-ember" in card.uri, "${card.uri}")
        assertTrue(clip.replaceable)
        assertEquals(1, clip.number)
        assertEquals(photo(1), clip.uri)
        viewModel.effects.test {
            viewModel.replaceSlot(0)
            viewModel.replaceSlot(7)
            expectNoEvents()
        }
    }

    @Test
    fun anUnreadableReplacementSaysSo() = runTest {
        val viewModel = viewModel()
        val before = viewModel.uiState.value.slots
        val broken = "content://media/external/file/404".also { probe.failing += it }

        viewModel.effects.test {
            viewModel.onSlotPicked(SlotPick(slot = 1, uri = broken, dateMillis = 0))
            assertEquals(TemplateResultEffect.ShowMessage(TemplateMessage.CANNOT_USE), awaitItem())
        }

        assertEquals(before, viewModel.uiState.value.slots)
        assertEquals(1, player.compositions.size)
    }

    @Test
    fun aReplacementTooShortForItsSlotSaysSo() = runTest {
        val savedState = SavedStateHandle()
        val viewModel = viewModel(savedState = savedState)
        val before = viewModel.uiState.value.slots

        viewModel.effects.test {
            viewModel.onSlotPicked(SlotPick(slot = 1, uri = video(9, durationUs = 200_000), dateMillis = 0))
            assertEquals(TemplateResultEffect.ShowMessage(TemplateMessage.TOO_SHORT_FOR_SLOT), awaitItem())
        }

        assertEquals(before, viewModel.uiState.value.slots)
        assertEquals(0, viewModel.uiState.value.leftOut)
        // The pick is let go: the screen made again does not bring it back.
        assertEquals(before.map { it.uri }, viewModel(savedState = savedState).uiState.value.slots.map { it.uri })
    }

    @Test
    fun editSavesAndOpensTheEditor() = runTest {
        val viewModel = viewModel()

        val saved = viewModel.saved()

        assertEquals("Glow Up", saved.name)
        assertEquals(8, saved.timeline.mainTrack!!.clips.size)
        assertEquals(1, thumbnails.generatedFor.size)
        assertFalse(player.state.value.isPlaying, "the preview stops when the editor opens")
        assertFalse(viewModel.uiState.value.saving)
    }

    @Test
    fun exportSavesAndOpensExport() = runTest {
        val viewModel = viewModel()

        viewModel.effects.test {
            viewModel.export("Template")
            val opened = awaitItem() as TemplateResultEffect.OpenExport
            assertEquals("Glow Up", repository.document(opened.projectId).name)
        }

        repository.createFailure = IOException("The disk is full")
        viewModel.effects.test {
            viewModel.export("Template")
            assertEquals(TemplateResultEffect.ShowMessage(TemplateMessage.SAVE_FAILED), awaitItem())
        }
        assertFalse(viewModel.uiState.value.saving)
    }

    @Test
    fun aSecondTapSavesOnce() = runTest {
        val viewModel = viewModel()
        // The new music is still being made, so the first save waits for the edit it brings.
        music.gate = CompletableDeferred()
        viewModel.setMusic(MusicChoice.Library(MusicTrack.OPEN_ROAD.id))

        viewModel.effects.test {
            viewModel.edit("Template")
            viewModel.export("Template")
            viewModel.edit("Template")
            assertTrue(viewModel.uiState.value.saving)
            music.gate!!.complete(Unit)
            val opened = awaitItem() as TemplateResultEffect.OpenEditor
            expectNoEvents()
            val saved = repository.document(opened.projectId)
            assertTrue(saved.assets.any { it.uri == OwnedMedia.musicUri(MusicTrack.OPEN_ROAD.id) }, "the project has the music chosen last")
        }
        assertEquals(1, repository.entries.value.size)
    }

    @Test
    fun choicesSurviveProcessDeath() = runTest {
        val savedState = SavedStateHandle()
        val first = viewModel(savedState = savedState)
        first.setScale(1.5f)
        first.setText(1, "Lisbon")
        first.setMusic(MusicChoice.Library(MusicTrack.OPEN_ROAD.id))
        val picked = photo(9)
        first.onSlotPicked(SlotPick(slot = 2, uri = picked, dateMillis = 0))

        val restored = viewModel(savedState = savedState).uiState.value

        assertEquals(AutoEditStage.Ready, restored.stage)
        assertEquals(1.5f, restored.scale)
        assertEquals("Lisbon", restored.texts[1].value)
        assertEquals(MusicChoice.Library(MusicTrack.OPEN_ROAD.id), restored.music)
        assertEquals(picked, restored.slots[2].uri)
    }

    @Test
    fun onlyTheLatestChoiceReachesThePlayer() = runTest {
        music.gate = CompletableDeferred()
        val viewModel = viewModel()

        viewModel.setScale(2f)
        viewModel.setMusic(MusicChoice.Library(MusicTrack.OPEN_ROAD.id))
        music.gate!!.complete(Unit)

        val composition = player.compositions.single()
        assertTrue(composition.uris().any { it.endsWith(musicFile(MusicTrack.OPEN_ROAD)) }, "${composition.uris()}")
        val state = viewModel.uiState.value
        assertEquals(2f, state.scale)
        assertEquals(state.scaleLengthsUs.last(), state.durationUs)
    }

    @Test
    fun aMissingTemplateSaysSo() = runTest {
        val viewModel = viewModel(templateId = "gone")

        assertEquals(AutoEditStage.NothingReadable, viewModel.uiState.value.stage)
        assertTrue(viewModel.uiState.value.missing)
        viewModel.effects.test {
            assertEquals(TemplateResultEffect.ShowMessage(TemplateMessage.MISSING), awaitItem())
        }
        assertTrue(player.compositions.isEmpty())
    }

    @Test
    fun playPauseSeekAndStop() = runTest {
        val viewModel = viewModel()
        assertTrue(viewModel.uiState.value.isPlaying)

        viewModel.togglePlay()
        assertFalse(viewModel.uiState.value.isPlaying)
        viewModel.seekTo(-5)
        viewModel.seekTo(99_000_000)
        assertEquals(listOf(0L, 16_000_000L), player.seeks)
        viewModel.togglePlay()
        viewModel.onStop()
        assertFalse(viewModel.uiState.value.isPlaying)

        stores.single().clear()
        assertTrue(player.released)
    }

    private companion object {
        const val GLOW_UP = "glow-up"
    }
}
