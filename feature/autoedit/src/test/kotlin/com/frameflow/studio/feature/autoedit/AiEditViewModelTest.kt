package com.frameflow.studio.feature.autoedit

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.media3.common.util.UnstableApi
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.cash.turbine.test
import com.frameflow.studio.core.ai.autoedit.AutoEditCache
import com.frameflow.studio.core.ai.autoedit.AutoEditEngines
import com.frameflow.studio.core.ai.autoedit.NanoAvailability
import com.frameflow.studio.core.ai.autoedit.RunFailure
import com.frameflow.studio.core.ai.autoedit.EditRunner
import com.frameflow.studio.core.ai.autoedit.RunRequest
import com.frameflow.studio.core.ai.autoedit.RunResult
import com.frameflow.studio.core.ai.autoedit.RunStage
import com.frameflow.studio.core.ai.autoedit.UsedEngine
import com.frameflow.studio.core.autoedit.ai.EditChoices
import com.frameflow.studio.core.autoedit.ai.EditEngine
import com.frameflow.studio.core.autoedit.ai.PersonMusic
import com.frameflow.studio.core.autoedit.beat.BeatGrid
import com.frameflow.studio.core.autoedit.music.MusicTrack
import com.frameflow.studio.core.autoedit.plan.AutoEditStyle
import com.frameflow.studio.core.autoedit.plan.MusicChoice
import com.frameflow.studio.core.common.Clock
import com.frameflow.studio.core.common.IdGenerator
import com.frameflow.studio.core.data.importing.ImportMediaUseCase
import com.frameflow.studio.core.media.color.BuiltInLutSource
import com.frameflow.studio.core.media.preview.CompositionFactory
import com.frameflow.studio.core.media.text.TextRenderer
import com.frameflow.studio.core.model.AppSettings
import com.frameflow.studio.core.model.AspectChoice
import com.frameflow.studio.core.model.AspectRatio
import com.frameflow.studio.core.model.ResolutionPreset
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.OwnedMedia
import com.frameflow.studio.core.model.ProjectDocument
import com.frameflow.studio.core.model.TrackKind
import com.frameflow.studio.core.model.ai.AiProviderId
import com.frameflow.studio.core.model.ai.CloudError
import com.frameflow.studio.core.model.ai.CloudUse
import com.frameflow.studio.core.testing.FakeAutoEditAvailability
import com.frameflow.studio.core.testing.FakeCloudGate
import com.frameflow.studio.core.testing.FakeEditRunner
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
import com.frameflow.studio.feature.autoedit.navigation.AutoEditRoute
import java.io.IOException
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith

@androidx.annotation.OptIn(UnstableApi::class)
@RunWith(AndroidJUnit4::class)
class AiEditViewModelTest {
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
    private val runner = FakeEditRunner()
    private val availability = FakeAutoEditAvailability(GEMINI_ONLY)
    private val gate = FakeCloudGate()
    private val clock = Clock { 5_000 }
    private val fonts = FakeFontLibrary()
    private val cache by lazy { AutoEditCache(ApplicationProvider.getApplicationContext(), clock) }
    private val players = mutableListOf<FakePreviewPlayer>()
    private val player: FakePreviewPlayer get() = players.last()
    private val stores = mutableListOf<ViewModelStore>()
    private var nextId = 0

    private fun videoUri(n: Int) = "content://media/external/video/media/$n"

    private fun video(n: Int, seconds: Int = 8) = videoUri(n).also { uri ->
        probe.assets[uri] = MediaAsset("probed$n", uri, MediaKind.VIDEO, "VID_$n.mp4", "video/mp4", seconds * 1_000_000L, 1920, 1080, hasAudio = true)
    }

    private fun photo(n: Int) = "content://media/external/images/media/$n".also { uri ->
        probe.assets[uri] = MediaAsset("probed$n", uri, MediaKind.IMAGE, "IMG_$n.jpg", "image/jpeg", 0, 4000, 3000)
    }

    private fun song(n: Int, seconds: Int = 90) = "content://media/external/audio/media/$n".also { uri ->
        probe.assets[uri] = MediaAsset("probed$n", uri, MediaKind.AUDIO, "Song $n.mp3", "audio/mpeg", seconds * 1_000_000L, hasAudio = true)
    }

    /** Two eight-second videos and a photo: clips 1, 2 and 3. */
    private fun threeItems() = listOf(video(1), video(2), photo(3))

    /** A view model held by a store of [stores], as a screen's would be. */
    private fun viewModel(
        uris: List<String> = threeItems(),
        savedState: SavedStateHandle = SavedStateHandle(),
        editRunner: EditRunner = runner,
    ): AiEditViewModel {
        val ids = IdGenerator { "n${++nextId}" }
        val factory = viewModelFactory {
            initializer {
                AiEditViewModel(
                    route = AutoEditRoute(uris, List(uris.size) { 0L }),
                    savedState = savedState,
                    materials = EditMaterials(probe, analyzer, music, beats, ids, clock),
                    runner = editRunner,
                    availability = availability,
                    gate = gate,
                    cache = cache,
                    compositions = CompositionFactory(BuiltInLutSource(), testMediaLocator(tmp.root), TextRenderer(fonts), Dispatchers.Unconfined),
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
        return ViewModelProvider.create(store, factory)[AiEditViewModel::class]
    }

    /** The runner answers [text] from [used], saved in the cache as the real runner saves it; returns its name. */
    private fun answers(text: String = ANSWER, used: UsedEngine = FLASH): String {
        val name = cache.saveAnswer(text)
        runner.result = RunResult.Answer(text, name, used)
        return name
    }

    /** Makes the edit with the runner answering [text]; returns the answer's name in the cache. */
    private fun AiEditViewModel.made(text: String = ANSWER, used: UsedEngine = FLASH): String = answers(text, used).also { make() }

    /** Taps Edit and returns the project it opened. */
    private suspend fun AiEditViewModel.saved(fallbackName: String = "Edit 30 Dec"): ProjectDocument {
        var projectId: String? = null
        effects.test {
            edit(fallbackName)
            projectId = (awaitItem() as AiEditEffect.OpenEditor).projectId
        }
        return repository.document(checkNotNull(projectId))
    }

    private fun ProjectDocument.musicTrack() = timeline.tracks.singleOrNull { it.kind == TrackKind.AUDIO }

    private fun ProjectDocument.videoClips() = timeline.mainTrack!!.clips.filter { asset(it.assetId)!!.kind == MediaKind.VIDEO }

    @Test
    fun looksThroughTheClipsThenShowsSetup() = runTest {
        analyzer.gate = CompletableDeferred()
        val uris = listOf(video(1), "content://media/external/video/media/9", photo(3))
        probe.failing += uris[1]
        val viewModel = viewModel(uris)

        assertEquals(AiEditStage.Looking(1, 3), viewModel.uiState.value.stage, "an unreadable clip counts as looked through")
        analyzer.gate!!.complete(Unit)

        val state = viewModel.uiState.value
        assertEquals(AiEditStage.Setup, state.stage)
        assertEquals(2, state.itemCount)
        assertEquals(8_000_000L, state.totalUs)
        assertEquals(1, state.unreadable)
        assertTrue(runner.requests.isEmpty(), "nothing is asked before Make")
    }

    @Test
    fun setupShowsTheFirstFiveReadableClips() = runTest {
        val uris = listOf(video(1), "content://media/external/video/media/9", photo(2), video(3), video(4), video(5), video(6))
        probe.failing += uris[1]
        probe.assets[uris[2]] = probe.assets.getValue(uris[2]).copy(rotationDegrees = 90)

        val viewModel = viewModel(uris)

        assertEquals(
            listOf(
                ClipThumbnail(uris[0], MediaKind.VIDEO, 0),
                ClipThumbnail(uris[2], MediaKind.IMAGE, 90),
                ClipThumbnail(uris[3], MediaKind.VIDEO, 0),
                ClipThumbnail(uris[4], MediaKind.VIDEO, 0),
                ClipThumbnail(uris[5], MediaKind.VIDEO, 0),
            ),
            viewModel.uiState.value.thumbnails,
        )
    }

    @Test
    fun nothingReadableSaysSo() = runTest {
        val uris = listOf(videoUri(1), videoUri(2))
        probe.failing += uris

        val viewModel = viewModel(uris)

        assertEquals(AiEditStage.NothingReadable, viewModel.uiState.value.stage)
        viewModel.make()
        assertTrue(runner.requests.isEmpty())
    }

    @Test
    fun setupDefaultsToGeminiWithAKeyElseNano() = runTest {
        val viewModel = viewModel()
        assertEquals(EditEngine.GEMINI, viewModel.uiState.value.engine)
        assertEquals(GEMINI_ONLY, viewModel.uiState.value.engines)

        viewModel.setEngine(EditEngine.NANO)
        assertNull(viewModel.uiState.value.choices.engine, "Gemini Nano is not on this phone")

        availability.state.value = NANO_ONLY
        assertEquals(EditEngine.NANO, viewModel.uiState.value.engine)
        availability.state.value = NANO_ONLY.copy(nano = NanoAvailability.DOWNLOAD_FIRST)
        assertEquals(EditEngine.NANO, viewModel.uiState.value.engine, "a Nano to download first can be chosen")

        availability.state.value = GEMINI_ONLY.copy(nano = NanoAvailability.READY)
        assertEquals(EditEngine.GEMINI, viewModel.uiState.value.engine)
        viewModel.setEngine(EditEngine.NANO)
        assertEquals(EditEngine.NANO, viewModel.uiState.value.engine)

        // A chosen AI that is no longer usable gives way to the one that is.
        availability.state.value = GEMINI_ONLY
        assertEquals(EditEngine.GEMINI, viewModel.uiState.value.engine)
        assertEquals(EditEngine.NANO, viewModel.uiState.value.choices.engine, "the choice is kept for when Nano is back")
    }

    @Test
    fun noAiShowsTheNeedsAiState() = runTest {
        availability.state.value = NO_AI
        val viewModel = viewModel()

        assertTrue(viewModel.uiState.value.needsAi)
        assertNull(viewModel.uiState.value.engine)
        viewModel.make()
        assertTrue(runner.requests.isEmpty())

        availability.state.value = GEMINI_ONLY
        assertFalse(viewModel.uiState.value.needsAi)
    }

    @Test
    fun choicesSurviveARestart() = runTest {
        val savedState = SavedStateHandle()
        val first = viewModel(savedState = savedState)
        first.setDescription("holiday vlog, cheerful")
        first.setStyle(AutoEditStyle.TRAVEL)
        first.setAspect(AspectChoice.R4_5)
        first.setLength(30)
        first.setMusic(MusicChoice.Library(MusicTrack.OPEN_ROAD.id))

        val restored = viewModel(savedState = savedState)

        val expected = EditChoices("holiday vlog, cheerful", AutoEditStyle.TRAVEL, AspectChoice.R4_5, 30, MusicChoice.Library(MusicTrack.OPEN_ROAD.id))
        assertEquals(expected, restored.uiState.value.choices)
        assertEquals(AiEditStage.Setup, restored.uiState.value.stage)
    }

    @Test
    fun choicesStayWithinWhatSetupOffers() = runTest {
        val viewModel = viewModel()

        viewModel.setDescription("x".repeat(320))
        assertEquals(EditChoices.DESCRIPTION_MAX, viewModel.uiState.value.choices.description.length)
        viewModel.setLength(31)
        assertNull(viewModel.uiState.value.choices.lengthS)
        viewModel.setAspect(AspectChoice.AUTO)
        assertNull(viewModel.uiState.value.choices.aspect)
        viewModel.setLength(15)
        viewModel.setLength(null)
        assertNull(viewModel.uiState.value.choices.lengthS, "null is AI chooses")
    }

    @Test
    fun makeSendsTheClipsAndChoices() = runTest {
        val viewModel = viewModel()
        viewModel.setDescription("a calm beach day")
        viewModel.setStyle(AutoEditStyle.TRAVEL)

        viewModel.made()

        val request = runner.requests.single()
        assertEquals(listOf(1, 2, 3), request.clips.map { it.number })
        assertEquals(viewModel.uiState.value.choices, request.choices)
        assertEquals(EditEngine.GEMINI, request.engine)
        assertNull(request.personMusic, "the AI chooses the music")
        assertNull(request.previous)
        assertTrue(gate.uses.isEmpty(), "consent was already given")
    }

    @Test
    fun aChosenTrackIsMadeReadyFirstAndToldToTheAi() = runTest {
        val viewModel = viewModel()
        viewModel.setMusic(MusicChoice.Library(MusicTrack.NEON_RUSH.id))
        music.gate = CompletableDeferred()

        viewModel.made()

        assertEquals(MusicStatus.PREPARING, viewModel.uiState.value.musicStatus)
        assertEquals(AiEditStage.Setup, viewModel.uiState.value.stage)
        assertTrue(runner.requests.isEmpty(), "nothing is asked before the music is ready")
        music.gate!!.complete(Unit)

        val sent = assertNotNull(runner.requests.single().personMusic)
        assertEquals(PersonMusic(sent.lengthUs, MusicTrack.NEON_RUSH.bpm.toFloat()), sent)
        assertTrue(sent.lengthUs > 0)
        assertEquals(AiEditStage.Result, viewModel.uiState.value.stage)
        assertEquals("Neon Rush", viewModel.uiState.value.result?.musicTitle, "the person's track, not the AI's")
    }

    @Test
    fun makeAsksConsentFirst() = runTest {
        gate.refusals[CloudUse.AUTO_EDIT] = CloudError.NeedsConsent
        val viewModel = viewModel()

        viewModel.made()

        assertTrue(viewModel.uiState.value.asking)
        assertTrue(runner.requests.isEmpty())
        viewModel.allow()
        assertFalse(viewModel.uiState.value.asking)
        assertEquals(listOf(AiProviderId.GEMINI to CloudUse.AUTO_EDIT), gate.uses)
        assertEquals(1, runner.requests.size)
        assertEquals(AiEditStage.Result, viewModel.uiState.value.stage)
    }

    @Test
    fun refusingConsentStaysInSetup() = runTest {
        gate.refusals[CloudUse.AUTO_EDIT] = CloudError.NeedsConsent
        val viewModel = viewModel()

        viewModel.made()
        viewModel.refuse()

        assertFalse(viewModel.uiState.value.asking)
        assertEquals(AiEditStage.Setup, viewModel.uiState.value.stage)
        assertTrue(runner.requests.isEmpty())
        assertTrue(gate.uses.isEmpty())
    }

    @Test
    fun nanoAsksNoConsent() = runTest {
        gate.refusals[CloudUse.AUTO_EDIT] = CloudError.NeedsConsent
        availability.state.value = NANO_ONLY
        val viewModel = viewModel()

        viewModel.made(NANO_ANSWER, NANO)

        assertFalse(viewModel.uiState.value.asking)
        assertEquals(EditEngine.NANO, runner.requests.single().engine)
    }

    @Test
    fun stagesShowRealCounts() = runTest {
        val viewModel = viewModel()
        val seen = mutableListOf<AiEditStage>()
        runner.afterEach = { seen += viewModel.uiState.value.stage }
        runner.stages = listOf(
            RunStage.Preparing(37, 120),
            RunStage.Sending(3_100_000, 8_400_000),
            RunStage.Sending(8_400_000, 8_400_000),
            RunStage.Thinking(4_000),
        )
        runner.hold = CompletableDeferred()

        viewModel.made()

        // The request counts as sent once its last byte has gone, when Google counts it.
        assertEquals(
            listOf<AiEditStage>(
                AiEditStage.Working(WorkStep.Run(RunStage.Preparing(37, 120)), sent = false),
                AiEditStage.Working(WorkStep.Run(RunStage.Sending(3_100_000, 8_400_000)), sent = false),
                AiEditStage.Working(WorkStep.Run(RunStage.Sending(8_400_000, 8_400_000)), sent = true),
                AiEditStage.Working(WorkStep.Run(RunStage.Thinking(4_000)), sent = true),
            ),
            seen,
        )
        runner.hold!!.complete(Unit)
        assertEquals(AiEditStage.Result, viewModel.uiState.value.stage)
    }

    @Test
    fun anAnswerIsBuiltIntoTheResult() = runTest {
        val viewModel = viewModel()

        viewModel.made()

        val state = viewModel.uiState.value
        assertEquals(AiEditStage.Result, state.stage)
        val result = assertNotNull(state.result)
        assertEquals(3, result.moments)
        assertEquals(3, result.clipsUsed)
        assertEquals(SUMMARY, result.summary)
        assertEquals(FLASH, result.engine)
        assertEquals(AutoEditStyle.TRAVEL, result.style)
        assertEquals("warm", result.look)
        assertEquals("Open Road", result.musicTitle)
        assertEquals(0, result.unusedClips)
        assertNull(result.askedUs)
        assertFalse(result.withoutSound)
        assertFalse(result.musicFailed)
        assertEquals(AspectChoice.R9_16, state.resultAspect, "the AI's aspect")
        assertEquals(MusicChoice.Library(MusicTrack.OPEN_ROAD.id), state.resultMusic)
        assertTrue(result.durationUs > 0)
        assertEquals(result.durationUs, state.durationUs)
        assertNotNull(player.compositions.single())
        assertTrue(state.playing)

        val document = viewModel.saved()
        assertEquals(result.durationUs, document.durationUs)
        assertEquals(AspectRatio.Portrait9x16, document.canvas.aspectRatio)
        assertTrue(document.assets.any { it.uri == OwnedMedia.musicUri(MusicTrack.OPEN_ROAD.id) })
    }

    @Test
    fun theResultSaysWhatWasLeftOutAndHowLongItCameOut() = runTest {
        val viewModel = viewModel()
        viewModel.setLength(30)

        viewModel.made(TWO_CLIPS)

        val result = assertNotNull(viewModel.uiState.value.result)
        assertEquals(1, result.unusedClips)
        assertEquals(2, result.clipsUsed)
        assertEquals(30_000_000L, result.askedUs)
    }

    @Test
    fun anUnusableAnswerFails() = runTest {
        val savedState = SavedStateHandle()
        val viewModel = viewModel(savedState = savedState)

        val name = viewModel.made("""{"summary": "Nothing", "segments": [{"clip": 9, "start": 0, "end": 2}]}""")

        assertEquals(AiEditStage.Failed(RunFailure.Unusable), viewModel.uiState.value.stage)
        assertNull(cache.readAnswer(name), "the answer is deleted")
        assertNull(viewModel.uiState.value.result)
        assertEquals(AiEditStage.Setup, viewModel(savedState = savedState).uiState.value.stage, "nothing is rebuilt after a restart")

        answers("I can't help with that.")
        viewModel.tryAgain()
        assertEquals(AiEditStage.Failed(RunFailure.Unusable), viewModel.uiState.value.stage)
    }

    @Test
    fun aFailedRunSaysWhyAndCanBeTriedAgain() = runTest {
        val savedState = SavedStateHandle()
        val viewModel = viewModel(savedState = savedState)
        runner.result = RunResult.Failed(RunFailure.Cloud(CloudError.NoInternet))

        viewModel.make()

        assertEquals(AiEditStage.Failed(RunFailure.Cloud(CloudError.NoInternet)), viewModel.uiState.value.stage)
        assertEquals(AiEditStage.Setup, viewModel(savedState = savedState).uiState.value.stage, "a failure is not an interruption")
        answers()
        viewModel.tryAgain()
        assertEquals(2, runner.requests.size)
        assertNull(runner.requests.last().previous)
        assertEquals(AiEditStage.Result, viewModel.uiState.value.stage)
    }

    @Test
    fun cancelWhileTheRequestIsStillGoingSaysNothingAboutCounting() = runTest {
        val viewModel = viewModel()
        runner.stages = listOf(RunStage.Preparing(120, 120), RunStage.Sending(1_000, 8_400_000))
        runner.hold = CompletableDeferred()
        viewModel.made()

        viewModel.effects.test {
            viewModel.cancel()
            expectNoEvents()
        }
        assertEquals(AiEditStage.Setup, viewModel.uiState.value.stage)
    }

    @Test
    fun cancelAfterSendingSaysGoogleStillCountsIt() = runTest {
        val viewModel = viewModel()
        runner.stages = listOf(RunStage.Preparing(120, 120), RunStage.Sending(1_000, 8_400_000), RunStage.Sending(8_400_000, 8_400_000))
        runner.hold = CompletableDeferred()
        viewModel.made()

        viewModel.effects.test {
            viewModel.cancel()
            assertEquals(AiEditEffect.ShowMessage(AiEditMessage.STOPPED_AFTER_SENDING), awaitItem())
        }
        assertEquals(AiEditStage.Setup, viewModel.uiState.value.stage)

        runner.stages = listOf(RunStage.Preparing(3, 120))
        viewModel.make()
        viewModel.effects.test {
            viewModel.cancel()
            expectNoEvents()
        }
        assertEquals(AiEditStage.Setup, viewModel.uiState.value.stage)

        // The run that was stopped never comes back.
        runner.hold!!.complete(Unit)
        assertEquals(AiEditStage.Setup, viewModel.uiState.value.stage)
        assertNull(viewModel.uiState.value.result)
    }

    @Test
    fun cancellingNanoSaysNothingWasSent() = runTest {
        availability.state.value = NANO_ONLY
        val viewModel = viewModel()
        runner.stages = listOf(RunStage.Preparing(40, 40), RunStage.Looking(12, 40))
        runner.hold = CompletableDeferred()
        viewModel.made(NANO_ANSWER, NANO)
        assertEquals(AiEditStage.Working(WorkStep.Run(RunStage.Looking(12, 40)), sent = false), viewModel.uiState.value.stage)

        viewModel.effects.test {
            viewModel.cancel()
            expectNoEvents()
        }
    }

    @Test
    fun tryAgainAsksForADifferentVersion() = runTest {
        val viewModel = viewModel()
        viewModel.made()

        answers(ANSWER.replace(SUMMARY, "Another day at the beach."))
        viewModel.tryAgain()

        assertEquals(listOf(null, SUMMARY), runner.requests.map { it.previous })
        assertEquals("Another day at the beach.", viewModel.uiState.value.result?.summary)
    }

    @Test
    fun aTryAgainThatFailsCanGoBackToTheEditItWouldHaveReplaced() = runTest {
        val viewModel = viewModel()
        viewModel.made()
        viewModel.setResultAspect(AspectChoice.R1_1)
        runner.result = RunResult.Failed(RunFailure.Cloud(CloudError.NoInternet))

        viewModel.tryAgain()

        assertEquals(AiEditStage.Failed(RunFailure.Cloud(CloudError.NoInternet)), viewModel.uiState.value.stage)
        assertTrue(viewModel.uiState.value.keptEdit)
        viewModel.backToEdit()
        val state = viewModel.uiState.value
        assertEquals(AiEditStage.Result, state.stage)
        assertEquals(SUMMARY, state.result?.summary)
        assertEquals(AspectChoice.R1_1, state.resultAspect)
        assertFalse(state.keptEdit)
        assertEquals(2, runner.requests.size, "nothing is asked again")
        assertEquals(AspectRatio.Square, viewModel.saved().canvas.aspectRatio)
    }

    @Test
    fun aTryAgainWithAnUnusableAnswerCanGoBackToTheEditItWouldHaveReplaced() = runTest {
        val viewModel = viewModel()
        viewModel.made()
        answers("I can't help with that.")

        viewModel.tryAgain()

        assertEquals(AiEditStage.Failed(RunFailure.Unusable), viewModel.uiState.value.stage)
        assertTrue(viewModel.uiState.value.keptEdit)
        viewModel.backToEdit()
        assertEquals(AiEditStage.Result, viewModel.uiState.value.stage)
        assertEquals(SUMMARY, viewModel.uiState.value.result?.summary)
    }

    @Test
    fun cancellingATryAgainGoesBackToTheEditItWouldHaveReplaced() = runTest {
        val viewModel = viewModel()
        viewModel.made()
        runner.hold = CompletableDeferred()
        viewModel.tryAgain()

        viewModel.cancel()

        assertEquals(AiEditStage.Result, viewModel.uiState.value.stage)
        assertEquals(SUMMARY, viewModel.uiState.value.result?.summary)
        assertNotNull(player.compositions.last(), "its preview is made again")
        assertEquals("Beach day", viewModel.saved().name)
    }

    @Test
    fun stoppingATryAgainOnBackGoesBackToTheEditInsteadOfLeaving() = runTest {
        val viewModel = viewModel()
        viewModel.made()
        runner.hold = CompletableDeferred()
        viewModel.tryAgain()

        viewModel.effects.test {
            viewModel.back()
            assertTrue(viewModel.uiState.value.confirmingLeave)
            viewModel.confirmLeave()
            expectNoEvents()
        }
        assertEquals(AiEditStage.Result, viewModel.uiState.value.stage)
        assertFalse(viewModel.uiState.value.confirmingLeave)
    }

    @Test
    fun aTryAgainThatWorksDropsTheEditItReplaced() = runTest {
        val viewModel = viewModel()
        val first = viewModel.made()
        answers(ANSWER.replace(SUMMARY, "Another day at the beach."))

        viewModel.tryAgain()

        assertEquals("Another day at the beach.", viewModel.uiState.value.result?.summary)
        assertFalse(viewModel.uiState.value.keptEdit)
        assertNull(cache.readAnswer(first), "the answer it replaced is deleted")
    }

    @Test
    fun aRestartDuringTryAgainCanGoBackToTheEditItWouldHaveReplaced() = runTest {
        val savedState = SavedStateHandle()
        val first = viewModel(savedState = savedState)
        first.made()
        first.setResultAspect(AspectChoice.R1_1)
        runner.hold = CompletableDeferred()
        first.tryAgain()

        val restored = viewModel(savedState = savedState)

        assertEquals(AiEditStage.Interrupted, restored.uiState.value.stage)
        assertTrue(restored.uiState.value.keptEdit)
        restored.backToEdit()
        assertEquals(AiEditStage.Result, restored.uiState.value.stage)
        assertEquals(SUMMARY, restored.uiState.value.result?.summary)
        assertEquals(AspectChoice.R1_1, restored.uiState.value.resultAspect)
        assertEquals(2, runner.requests.size, "nothing is asked again")
    }

    @Test
    fun aRestartAfterAFailedTryAgainShowsTheEditItWouldHaveReplaced() = runTest {
        val savedState = SavedStateHandle()
        val first = viewModel(savedState = savedState)
        first.made()
        runner.result = RunResult.Failed(RunFailure.Cloud(CloudError.NoInternet))
        first.tryAgain()

        val restored = viewModel(savedState = savedState)

        assertEquals(AiEditStage.Result, restored.uiState.value.stage)
        assertEquals(SUMMARY, restored.uiState.value.result?.summary)
        assertEquals(2, runner.requests.size, "nothing is asked again")
    }

    @Test
    fun changingSettingsAfterAFailedTryAgainDropsTheEditItWouldHaveReplaced() = runTest {
        val viewModel = viewModel()
        val name = viewModel.made()
        runner.result = RunResult.Failed(RunFailure.Cloud(CloudError.NoInternet))
        viewModel.tryAgain()

        viewModel.changeSettings()

        assertEquals(AiEditStage.Setup, viewModel.uiState.value.stage)
        assertFalse(viewModel.uiState.value.keptEdit)
        assertNull(cache.readAnswer(name))
    }

    @Test
    fun clearingDeletesTheEditATryAgainSetAside() = runTest {
        val viewModel = viewModel()
        val name = viewModel.made()
        runner.hold = CompletableDeferred()
        viewModel.tryAgain()

        stores.single().clear()

        assertNull(cache.readAnswer(name))
    }

    @Test
    fun resultAspectRebuildsWithoutANewRequest() = runTest {
        val viewModel = viewModel()
        viewModel.made()

        viewModel.setResultAspect(AspectChoice.R16_9)

        assertEquals(1, runner.requests.size)
        assertEquals(AspectChoice.R16_9, viewModel.uiState.value.resultAspect)
        assertEquals(2, player.compositions.size)
        assertEquals(AspectRatio.Landscape16x9, viewModel.saved().canvas.aspectRatio)
        assertEquals(3, viewModel.uiState.value.result?.moments, "the AI's moments are kept")
    }

    @Test
    fun resultMusicRebuildsWithoutANewRequest() = runTest {
        val viewModel = viewModel()
        viewModel.made()

        viewModel.setResultMusic(MusicChoice.Library(MusicTrack.NEON_RUSH.id))

        assertEquals(1, runner.requests.size)
        assertEquals("Neon Rush", viewModel.uiState.value.result?.musicTitle)
        assertEquals(MusicChoice.Library(MusicTrack.NEON_RUSH.id), viewModel.uiState.value.resultMusic)
        assertTrue(viewModel.saved().assets.any { it.uri == OwnedMedia.musicUri(MusicTrack.NEON_RUSH.id) })

        viewModel.setResultMusic(MusicChoice.None)
        assertNull(viewModel.uiState.value.result?.musicTitle)
        assertNull(viewModel.saved().musicTrack())

        // Music that fails keeps the music the edit had.
        music.failure = IOException("No room")
        viewModel.effects.test {
            viewModel.setResultMusic(MusicChoice.Library(MusicTrack.WIDE_HORIZONS.id))
            assertEquals(AiEditEffect.ShowMessage(AiEditMessage.MUSIC_FAILED), awaitItem())
        }
        assertEquals(MusicChoice.None, viewModel.uiState.value.resultMusic)
        assertEquals(1, runner.requests.size)
    }

    @Test
    fun anAspectChosenWhileTheMusicIsMadeKeepsBoth() = runTest {
        val viewModel = viewModel()
        viewModel.made()
        music.gate = CompletableDeferred()

        viewModel.setResultMusic(MusicChoice.Library(MusicTrack.NEON_RUSH.id))
        viewModel.setResultAspect(AspectChoice.R1_1)
        music.gate?.complete(Unit)

        val state = viewModel.uiState.value
        assertEquals(AspectChoice.R1_1, state.resultAspect)
        assertEquals(MusicChoice.Library(MusicTrack.NEON_RUSH.id), state.resultMusic)
        assertEquals("Neon Rush", state.result?.musicTitle)
    }

    @Test
    fun musicThatFailsOnTheResultLeavesThePreviewAsItWas() = runTest {
        val viewModel = viewModel()
        viewModel.made()
        val shown = player.compositions.size

        music.failure = IOException("No room")
        viewModel.setResultMusic(MusicChoice.Library(MusicTrack.WIDE_HORIZONS.id))

        assertEquals(shown, player.compositions.size, "nothing is built again")
        assertEquals(MusicChoice.Library(MusicTrack.OPEN_ROAD.id), viewModel.uiState.value.resultMusic)
        assertEquals(MusicStatus.READY, viewModel.uiState.value.musicStatus, "the result's own music")
    }

    @Test
    fun aPhoneSongPickedOnTheResultBecomesItsMusic() = runTest {
        val viewModel = viewModel()
        viewModel.made()
        val uri = song(9)

        viewModel.effects.test {
            viewModel.pickFromPhone()
            assertEquals(AiEditEffect.PickMusic, awaitItem())
        }
        viewModel.onMusicPicked(uri, "Holiday")

        assertEquals(MusicChoice.Phone(uri, "Holiday"), viewModel.uiState.value.resultMusic)
        assertEquals("Holiday", viewModel.uiState.value.result?.musicTitle)
        assertNull(viewModel.uiState.value.choices.music, "Setup's music is left as it was")
        assertEquals(1, runner.requests.size)
    }

    @Test
    fun aSavedAnswerIsRebuiltAfterARestart() = runTest {
        val savedState = SavedStateHandle()
        val first = viewModel(savedState = savedState)
        first.setLength(30)
        first.made()
        first.setResultAspect(AspectChoice.R1_1)

        val restored = viewModel(savedState = savedState)

        val state = restored.uiState.value
        assertEquals(AiEditStage.Result, state.stage)
        assertEquals(1, runner.requests.size, "nothing is sent again")
        assertEquals(SUMMARY, state.result?.summary)
        assertEquals(FLASH, state.result?.engine)
        assertEquals(30, state.choices.lengthS)
        assertEquals(AspectChoice.R1_1, state.resultAspect)
        assertEquals(AspectRatio.Square, restored.saved().canvas.aspectRatio)
    }

    @Test
    fun aRestartBeforeTheAnswerShowsInterrupted() = runTest {
        val savedState = SavedStateHandle()
        runner.hold = CompletableDeferred()
        viewModel(savedState = savedState).made()

        val restored = viewModel(savedState = savedState)

        assertEquals(AiEditStage.Interrupted, restored.uiState.value.stage)
        assertEquals(1, runner.requests.size, "nothing is resent on its own")
        runner.hold = null
        answers()
        restored.tryAgain()
        assertEquals(2, runner.requests.size)
        assertNull(runner.requests.last().previous)
        assertEquals(AiEditStage.Result, restored.uiState.value.stage)
    }

    @Test
    fun aRestartDuringTryAgainKeepsWhatItWasTrying() = runTest {
        val savedState = SavedStateHandle()
        val first = viewModel(savedState = savedState)
        first.made()
        runner.hold = CompletableDeferred()
        first.tryAgain()

        val restored = viewModel(savedState = savedState)

        assertEquals(AiEditStage.Interrupted, restored.uiState.value.stage, "the earlier result was being replaced")
        runner.hold = null
        answers()
        restored.tryAgain()
        assertEquals(listOf(null, SUMMARY, SUMMARY), runner.requests.map { it.previous })
    }

    @Test
    fun musicThatFailsBuildsWithoutItAndKeepsSound() = runTest {
        music.failure = IOException("The track could not be made")
        val viewModel = viewModel()

        viewModel.effects.test {
            viewModel.made(ANSWER.replace("\"sound\": true", "\"sound\": false"))
            assertEquals(AiEditEffect.ShowMessage(AiEditMessage.MUSIC_FAILED), awaitItem())
        }

        val state = viewModel.uiState.value
        assertEquals(AiEditStage.Result, state.stage)
        val result = assertNotNull(state.result)
        assertTrue(result.musicFailed)
        assertNull(result.musicTitle)
        assertEquals(MusicChoice.None, state.resultMusic)
        val document = viewModel.saved()
        assertNull(document.musicTrack())
        assertTrue(document.videoClips().isNotEmpty())
        assertTrue(document.videoClips().all { it.volume == 1f }, "never silent")
    }

    @Test
    fun thePersonsSongThatFailsStaysInSetupWithoutARequest() = runTest {
        val viewModel = viewModel()
        val uri = song(9)
        beats.grids[uri] = null
        viewModel.onMusicPicked(uri, "Holiday")
        assertEquals(MusicChoice.Phone(uri, "Holiday"), viewModel.uiState.value.choices.music)

        viewModel.effects.test {
            viewModel.made()
            assertEquals(AiEditEffect.ShowMessage(AiEditMessage.MUSIC_FAILED), awaitItem())
        }

        assertEquals(AiEditStage.Setup, viewModel.uiState.value.stage)
        assertEquals(MusicStatus.FAILED, viewModel.uiState.value.musicStatus)
        assertTrue(runner.requests.isEmpty())
    }

    @Test
    fun leavingWhileWorkingAsksFirst() = runTest {
        val viewModel = viewModel()
        runner.hold = CompletableDeferred()
        viewModel.made()

        viewModel.effects.test {
            viewModel.back()
            expectNoEvents()
            assertTrue(viewModel.uiState.value.confirmingLeave)
            viewModel.stay()
            assertFalse(viewModel.uiState.value.confirmingLeave)
            assertTrue(viewModel.uiState.value.stage is AiEditStage.Working)

            viewModel.back()
            viewModel.confirmLeave()
            assertEquals(AiEditEffect.Leave, awaitItem())
        }
        runner.hold!!.complete(Unit)
        assertNull(viewModel.uiState.value.result, "the stopped run never comes back")
    }

    @Test
    fun leavingSetupOrAFailureWithNoEditIsAtOnce() = runTest {
        val viewModel = viewModel()

        viewModel.effects.test {
            viewModel.back()
            assertEquals(AiEditEffect.Leave, awaitItem())
            runner.result = RunResult.Failed(RunFailure.Cloud(CloudError.NoInternet))
            viewModel.make()
            viewModel.back()
            assertEquals(AiEditEffect.Leave, awaitItem())
        }
        assertFalse(viewModel.uiState.value.confirmingLeave)
        assertFalse(viewModel.uiState.value.confirmingDiscard)
    }

    @Test
    fun leavingAnUnsavedEditAsksFirst() = runTest {
        val viewModel = viewModel()
        viewModel.made()

        viewModel.effects.test {
            viewModel.back()
            assertTrue(viewModel.uiState.value.confirmingDiscard)
            viewModel.keepEdit()
            expectNoEvents()
            assertFalse(viewModel.uiState.value.confirmingDiscard)
            assertEquals(AiEditStage.Result, viewModel.uiState.value.stage)

            viewModel.back()
            viewModel.confirmDiscard()
            assertEquals(AiEditEffect.Leave, awaitItem())
        }
        assertFalse(viewModel.uiState.value.confirmingDiscard)
    }

    @Test
    fun leavingWithAnEditTryAgainSetAsideAsksFirst() = runTest {
        val viewModel = viewModel()
        viewModel.made()
        runner.result = RunResult.Failed(RunFailure.Cloud(CloudError.NoInternet))
        viewModel.tryAgain()

        viewModel.effects.test {
            viewModel.back()
            expectNoEvents()
        }
        assertTrue(viewModel.uiState.value.confirmingDiscard)
    }

    @Test
    fun aStoppedRunsLateStagesAreNotShown() = runTest {
        val told = mutableListOf<(RunStage) -> Unit>()
        val waiting = object : EditRunner {
            override suspend fun run(request: RunRequest, onStage: (RunStage) -> Unit): RunResult {
                told += onStage
                awaitCancellation()
            }
        }
        val viewModel = viewModel(editRunner = waiting)
        viewModel.make()
        viewModel.cancel()
        viewModel.make()

        // The stopped run's request was still being written on OkHttp's thread.
        told.first()(RunStage.Sending(1_000, 2_000))

        assertEquals(AiEditStage.Working(WorkStep.Run(RunStage.Preparing(0, 0)), sent = false), viewModel.uiState.value.stage)
    }

    @Test
    fun aPhoneSongIsToldFromItsFirstBeatAndOnlyASteadyTempo() = runTest {
        val uri = song(9, seconds = 90)
        beats.grids[uri] = BeatGrid(bpm = 96.0, beatsUs = listOf(500_000L, 1_125_000L), downbeatsUs = listOf(500_000L), confidence = 0.1f)
        val viewModel = viewModel()
        viewModel.onMusicPicked(uri, "Holiday")

        viewModel.made()

        assertEquals(PersonMusic(lengthUs = 89_500_000, bpm = null), runner.requests.single().personMusic)
    }

    @Test
    fun theEditFollowsTheSettingsForWhatTheAiLeavesOpen() = runTest {
        settings.settings.value = AppSettings(defaultAspect = AspectChoice.R4_5, defaultResolution = ResolutionPreset.P720, defaultFrameRate = 24)
        availability.state.value = NANO_ONLY
        val viewModel = viewModel()

        viewModel.made(NANO_ANSWER, NANO)

        val canvas = viewModel.saved().canvas
        assertEquals(AspectRatio.Portrait4x5, canvas.aspectRatio, "Gemini Nano gives no aspect")
        assertEquals(ResolutionPreset.P720, canvas.resolution)
        assertEquals(24, canvas.frameRate)
    }

    @Test
    fun nanoResultsSayWithoutSound() = runTest {
        availability.state.value = NANO_ONLY
        val viewModel = viewModel()

        viewModel.made(NANO_ANSWER, NANO)

        val result = assertNotNull(viewModel.uiState.value.result)
        assertTrue(result.withoutSound)
        assertEquals(NANO, result.engine)
        assertEquals(3, result.moments)
        assertEquals("Hari pantai", viewModel.saved().name)
    }

    @Test
    fun changeSettingsGoesBackWithEverythingKept() = runTest {
        val viewModel = viewModel()
        viewModel.setStyle(AutoEditStyle.TRAVEL)
        val name = viewModel.made()

        viewModel.changeSettings()

        val state = viewModel.uiState.value
        assertEquals(AiEditStage.Setup, state.stage)
        assertEquals(AutoEditStyle.TRAVEL, state.choices.style)
        assertNull(state.result)
        assertNull(cache.readAnswer(name))
        assertNull(player.compositions.last(), "the preview is cleared")
        viewModel.made()
        assertNull(runner.requests.last().previous, "Make sends a new request")
    }

    @Test
    fun changingSettingsWhileThePreviewIsMadeShowsNoOldEdit() = runTest {
        fonts.warmGate = CompletableDeferred()
        val viewModel = viewModel()
        viewModel.made()
        assertEquals(AiEditStage.Result, viewModel.uiState.value.stage, "the result shows while its preview is made")

        viewModel.changeSettings()
        fonts.warmGate?.complete(Unit)

        assertEquals(AiEditStage.Setup, viewModel.uiState.value.stage)
        assertTrue(player.compositions.filterNotNull().isEmpty(), "${player.compositions}")
    }

    @Test
    fun changingSettingsWhileTheMusicIsMadeLeavesNoMusicStatus() = runTest {
        val viewModel = viewModel()
        viewModel.made()
        music.gate = CompletableDeferred()
        viewModel.setResultMusic(MusicChoice.Library(MusicTrack.WIDE_HORIZONS.id))
        assertEquals(MusicStatus.PREPARING, viewModel.uiState.value.musicStatus)

        viewModel.changeSettings()
        music.gate?.complete(Unit)

        assertEquals(AiEditStage.Setup, viewModel.uiState.value.stage)
        assertEquals(MusicStatus.NONE, viewModel.uiState.value.musicStatus, "Setup's music is not being made")
    }

    @Test
    fun tryAgainWhileThePreviewIsMadeAsksAgain() = runTest {
        fonts.warmGate = CompletableDeferred()
        val viewModel = viewModel()
        viewModel.made()

        viewModel.tryAgain()

        assertEquals(listOf(null, SUMMARY), runner.requests.map { it.previous })
        fonts.warmGate?.complete(Unit)
        assertEquals(AiEditStage.Result, viewModel.uiState.value.stage)
        assertEquals(1, player.compositions.filterNotNull().size, "only the new result's preview")
    }

    @Test
    fun changingSettingsWhileSavingSavesNothing() = runTest {
        fonts.warmGate = CompletableDeferred()
        val viewModel = viewModel()
        viewModel.made()
        viewModel.edit("Edit 30 Dec")
        assertTrue(viewModel.uiState.value.saving, "saving waits for the preview being made")

        viewModel.changeSettings()
        fonts.warmGate?.complete(Unit)

        assertTrue(repository.entries.value.isEmpty())
        assertFalse(viewModel.uiState.value.saving)
        assertEquals(AiEditStage.Setup, viewModel.uiState.value.stage)
    }

    @Test
    fun editSavesAndOpensTheProject() = runTest {
        val viewModel = viewModel()
        viewModel.made()

        val document = viewModel.saved("Edit 30 Dec")

        assertEquals("Beach day", document.name, "the AI's title")
        assertEquals(1, repository.entries.value.size)
        assertEquals(1, thumbnails.generatedFor.size)
        assertFalse(player.state.value.isPlaying, "the preview stops when the editor opens")

        answers(ANSWER.replace("\"title\": \"Beach day\", ", ""))
        viewModel.tryAgain()
        assertEquals("Edit 30 Dec", viewModel.saved("Edit 30 Dec").name, "no title from the AI")
    }

    @Test
    fun exportSavesAndOpensExport() = runTest {
        val viewModel = viewModel()
        viewModel.made()

        viewModel.effects.test {
            viewModel.export("Edit 30 Dec")
            val opened = awaitItem() as AiEditEffect.OpenExport
            assertEquals("Beach day", repository.document(opened.projectId).name)
        }

        repository.createFailure = IOException("The disk is full")
        viewModel.effects.test {
            viewModel.export("Edit 30 Dec")
            assertEquals(AiEditEffect.ShowMessage(AiEditMessage.SAVE_FAILED), awaitItem())
        }
        assertFalse(viewModel.uiState.value.saving)
    }

    @Test
    fun leavingTheScreenPausesAndClearingDeletesTheAnswer() = runTest {
        val viewModel = viewModel()
        val name = viewModel.made()

        viewModel.onStop()
        assertFalse(player.state.value.isPlaying)
        stores.single().clear()

        assertTrue(player.released)
        assertNull(cache.readAnswer(name))
    }

    private companion object {
        val FLASH = UsedEngine(EditEngine.GEMINI, "Gemini 3.0 Flash")
        val NANO = UsedEngine(EditEngine.NANO, null)
        val GEMINI_ONLY = AutoEditEngines(gemini = true, geminiModel = "Gemini 3.0 Flash", nano = NanoAvailability.NOT_ON_THIS_PHONE)
        val NANO_ONLY = AutoEditEngines(gemini = false, geminiModel = null, nano = NanoAvailability.READY)
        val NO_AI = AutoEditEngines(gemini = false, geminiModel = null, nano = NanoAvailability.NOT_ON_THIS_PHONE)

        const val SUMMARY = "A calm day at the beach."

        /** Gemini's answer for [threeItems]: every clip, the AI's own aspect, look and track. */
        val ANSWER = """
            {"title": "Beach day", "summary": "A calm day at the beach.", "style": "travel", "look": "warm", "music": "open-road", "aspect": "9:16",
             "segments": [
              {"clip": 1, "start": 0.5, "end": 3.5, "speed": "1", "transition": "cut", "sound": true, "text": "Morning"},
              {"clip": 2, "start": 1, "end": 4, "speed": "1", "transition": "dissolve", "sound": false},
              {"clip": 3, "seconds": 2.5, "transition": "dissolve", "sound": false, "motion": "zoom_in"}
             ]}
        """.trimIndent()

        /** Clips 1 and 2 only. */
        val TWO_CLIPS = """
            {"summary": "Two clips.", "style": "travel", "music": "open-road",
             "segments": [
              {"clip": 1, "start": 0, "end": 3, "sound": true},
              {"clip": 2, "start": 0, "end": 3, "sound": true}
             ]}
        """.trimIndent()

        /** Gemini Nano's lines for [threeItems]. */
        val NANO_ANSWER = "TITLE: Hari pantai\nSUMMARY: Sehari di pantai.\n1 0 3\n2 1 4\n3 2"
    }
}
