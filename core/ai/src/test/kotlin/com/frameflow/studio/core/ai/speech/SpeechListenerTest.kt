package com.frameflow.studio.core.ai.speech

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.ai.engine.AiFailure
import com.frameflow.studio.core.ai.engine.AiProgress
import com.frameflow.studio.core.ai.engine.HeardResult
import com.frameflow.studio.core.ai.testLocator
import com.frameflow.studio.core.media.probe.MediaProbe
import com.frameflow.studio.core.media.store.DeviceMedia
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.TrackKind
import com.frameflow.studio.core.model.ai.EngineState
import java.io.File
import java.io.IOException
import java.util.Locale
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
class SpeechListenerTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val pcm = TonePcm()
    private val model = TestSpeechModel()
    private val probe = TestProbe()
    private lateinit var cache: File
    private lateinit var listener: MlKitSpeechListener

    @Before
    fun setUp() {
        cache = File(folder.root, "speech")
        listener = MlKitSpeechListener(testLocator(folder.newFolder()), probe, SpeechAudio(pcm, windowUs = 1_000_000), model, cache, { Locale.US }, Dispatchers.Unconfined)
    }

    /** A project whose main track is one talking video at [atUs], heard from its start for [lengthUs]. */
    private fun oneTalk(atUs: Long = 0, lengthUs: Long = 2_500_000) =
        talk(listOf(talkingVideo("v1")), track("main", TrackKind.MAIN, clip("c1", "v1", startUs = atUs, sourceEndUs = lengthUs)))

    @Test
    fun wordsLandOnTheTimeline() = runTest {
        model.words = { listOf(TimedText("hello", 1_000)) }
        // The talking clip starts at 5 s, after a silent one; its second window's word is past its end.
        val doc = talk(
            listOf(talkingVideo("quiet", hasAudio = false), talkingVideo("v1")),
            track("main", TrackKind.MAIN, clip("c0", "quiet", startUs = 0, sourceEndUs = 5_000_000), clip("c1", "v1", startUs = 5_000_000, sourceEndUs = 2_000_000)),
        )

        val heard = assertIs<HeardResult.Heard>(listener.captions("p1", doc, "en-US") {})

        assertEquals(listOf("hello"), heard.words.map { it.text })
        assertEquals(6_000_000, heard.words.single().startUs)
        assertEquals(doc.durationUs, heard.lengthUs)
    }

    @Test
    fun moreThanAnHourIsRefusedBeforeListening() = runTest {
        val doc = talk(
            listOf(talkingVideo("quiet", hasAudio = false, durationUs = 3_800_000_000), sound("r1", "ff-project:rec-a1.m4a", 1_830_000_000), sound("r2", "ff-project:rec-b2.m4a", 1_830_000_000)),
            track("main", TrackKind.MAIN, clip("c0", "quiet", startUs = 0, sourceEndUs = 3_800_000_000)),
            track("voice", TrackKind.AUDIO, clip("a1", "r1", startUs = 0, sourceEndUs = 1_830_000_000), clip("a2", "r2", startUs = 1_830_000_000, sourceEndUs = 1_830_000_000)),
        )

        assertEquals(HeardResult.TooLong, listener.captions("p1", doc, "en-US") {})
        assertTrue(pcm.asked.isEmpty())
        assertTrue(model.heard.isEmpty())
    }

    @Test
    fun noItemsIsNoSpeech() = runTest {
        val doc = talk(listOf(talkingVideo("quiet", hasAudio = false)), track("main", TrackKind.MAIN, clip("c0", "quiet", startUs = 0, sourceEndUs = 5_000_000)))

        assertEquals(HeardResult.NoSpeech, listener.captions("p1", doc, "en-US") {})
        assertTrue(pcm.asked.isEmpty())
    }

    @Test
    fun silenceIsNoSpeech() = runTest {
        model.words = { emptyList() }

        assertEquals(HeardResult.NoSpeech, listener.captions("p1", oneTalk(), "en-US") {})
        assertEquals(3, model.heard.size)
    }

    @Test
    fun wavsAreDeletedAfterHearing() = runTest {
        val progress = mutableListOf<AiProgress>()
        model.words = { wav ->
            // Every window heard before this one is gone already, and the run keeps its windows in the cache.
            assertEquals(listOf(wav.name), wav.parentFile!!.list()!!.toList())
            assertEquals(cache, wav.parentFile!!.parentFile)
            listOf(TimedText("word", 100))
        }

        val heard = assertIs<HeardResult.Heard>(listener.captions("p1", oneTalk(), "en-US") { progress += it })

        assertEquals(3, model.heard.size)
        assertTrue(cache.walk().none { it.isFile })
        assertTrue(cache.list().orEmpty().isEmpty())
        // One word in each window, each at 0.1 s into its window.
        assertEquals(listOf(100_000L, 1_100_000L, 2_100_000L), heard.words.map { it.startUs })
        assertTrue(progress.filterIsInstance<AiProgress.Working>().all { it.part == 1 && it.of == 1 })
    }

    @Test
    fun aDownloadableLanguageIsDownloadedFirst() = runTest {
        model.states["en-US"] = EngineState.DOWNLOADABLE
        model.words = { listOf(TimedText("hi", 0)) }
        val progress = mutableListOf<AiProgress>()

        assertIs<HeardResult.Heard>(listener.captions("p1", oneTalk(), "en-US") { progress += it })

        assertEquals(listOf("en-US"), model.downloads)
        val firstWorking = progress.indexOfFirst { it is AiProgress.Working }
        assertTrue(AiProgress.Downloading(0.5f) in progress.subList(0, firstWorking), "$progress")
    }

    @Test
    fun aFailedDownloadFails() = runTest {
        model.states["en-US"] = EngineState.DOWNLOADABLE
        model.downloadFails = true

        assertEquals(HeardResult.Failed(AiFailure.DOWNLOAD_FAILED), listener.captions("p1", oneTalk(), "en-US") {})
        assertTrue(model.heard.isEmpty())
    }

    @Test
    fun anEngineErrorFails() = runTest {
        model.words = { throw IOException("The recognizer failed") }

        assertEquals(HeardResult.Failed(AiFailure.ENGINE_FAILED), listener.captions("p1", oneTalk(), "en-US") {})
        assertTrue(cache.walk().none { it.isFile })
    }

    @Test
    fun unreadableSoundFails() = runTest {
        pcm.readable = false

        assertEquals(HeardResult.Failed(AiFailure.UNREADABLE), listener.captions("p1", oneTalk(), "en-US") {})
    }

    @Test
    fun aFileIsTranscribedOnItsOwnTime() = runTest {
        probe.asset = MediaAsset(id = "f", uri = "content://talk", kind = MediaKind.AUDIO, displayName = "talk.m4a", mimeType = "audio/mp4", durationUs = 1_500_000, hasAudio = true)
        model.words = { listOf(TimedText("one", 200)) }

        val heard = assertIs<HeardResult.Heard>(listener.transcribe("content://talk", "en-US") {})

        assertEquals(listOf(200_000L, 1_200_000L), heard.words.map { it.startUs })
        assertEquals(1_500_000, heard.lengthUs)
        assertEquals(listOf(Triple("content://talk", 0L, 1_000_000L), Triple("content://talk", 1_000_000L, 1_500_000L)), pcm.asked)
    }

    @Test
    fun aCancelledRunLeavesNoFolder() = runTest {
        probe.asset = MediaAsset(id = "f", uri = "content://talk", kind = MediaKind.AUDIO, displayName = "talk.m4a", mimeType = "audio/mp4", durationUs = 2_500_000, hasAudio = true)
        model.hold = CompletableDeferred()

        val job = launch { listener.transcribe("content://talk", "en-US") {} }
        model.firstHeard.await()
        job.cancelAndJoin()

        assertTrue(cache.listFiles().orEmpty().isEmpty())
    }

    @Test
    fun theLanguagesOfferedCarryTheirState() = runTest {
        model.states["ms-MY"] = EngineState.DOWNLOADABLE

        assertEquals(
            listOf("en-US" to EngineState.READY, "ms-MY" to EngineState.DOWNLOADABLE, "id-ID" to EngineState.READY),
            listener.languages().map { it.tag to it.state },
        )
    }

    @Test
    @Config(sdk = [28])
    fun oldAndroidOffersNothing() = runTest {
        assertTrue(listener.languages().all { it.state == EngineState.UNAVAILABLE })
        assertEquals(HeardResult.Failed(AiFailure.ENGINE_UNAVAILABLE), listener.captions("p1", oneTalk(), "en-US") {})
        assertEquals(EngineState.UNAVAILABLE, listener.download("en-US") {})
        assertTrue(model.checked.isEmpty())
    }
}

/** READY unless [states] says otherwise; a download reports half, then makes the language ready. */
internal class TestSpeechModel : SpeechModel {
    val states = mutableMapOf<String, EngineState>()
    var words: (File) -> List<TimedText> = { emptyList() }
    var downloadFails = false
    val heard = mutableListOf<File>()
    val downloads = mutableListOf<String>()
    val checked = mutableListOf<String>()

    /** While set, hearing waits for it; [firstHeard] completes when the first window is being heard. */
    var hold: CompletableDeferred<Unit>? = null
    val firstHeard = CompletableDeferred<Unit>()

    override suspend fun state(tag: String): EngineState {
        checked += tag
        return states[tag] ?: EngineState.READY
    }

    override fun download(tag: String): Flow<Float> = flow {
        downloads += tag
        emit(0.5f)
        if (downloadFails) throw IOException("No network")
        states[tag] = EngineState.READY
        emit(1f)
    }

    override suspend fun hear(wav: File, tag: String): List<TimedText> {
        assertTrue(wav.exists())
        heard += wav
        firstHeard.complete(Unit)
        hold?.await()
        return words(wav)
    }
}

/** Gives [asset] for any URI, recording each; fails when there is none. */
internal class TestProbe : MediaProbe {
    var asset: MediaAsset? = null
    val probed = mutableListOf<String>()

    override suspend fun probe(uri: String, hint: DeviceMedia?): Result<MediaAsset> {
        probed += uri
        return asset?.let { Result.success(it) } ?: Result.failure(IOException("Cannot open $uri"))
    }
}
