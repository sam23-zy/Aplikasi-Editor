package com.frameflow.studio.core.ai.cloud

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.ai.engine.HeardResult
import com.frameflow.studio.core.ai.engine.HeardWord
import com.frameflow.studio.core.ai.speech.SpeechAudio
import com.frameflow.studio.core.ai.speech.TestProbe
import com.frameflow.studio.core.ai.speech.TonePcm
import com.frameflow.studio.core.ai.speech.clip
import com.frameflow.studio.core.ai.speech.sound
import com.frameflow.studio.core.ai.speech.talk
import com.frameflow.studio.core.ai.speech.talkingVideo
import com.frameflow.studio.core.ai.speech.track
import com.frameflow.studio.core.ai.testLocator
import com.frameflow.studio.core.common.Clock
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.TrackKind
import com.frameflow.studio.core.model.ai.AiProviderId
import com.frameflow.studio.core.model.ai.CloudError
import com.frameflow.studio.core.model.ai.GroqModel
import java.io.File
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith

/** Windows here are 3 s long, so 7.5 s of sound is three windows: 3, 3 and 1.5 s. */
@RunWith(AndroidJUnit4::class)
class GroqTranscriberTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val server = MockWebServer()
    private val cipher = TestKeyCipher()
    private val pcm = TonePcm()
    private val probe = TestProbe()
    private lateinit var scope: CoroutineScope
    private lateinit var vault: KeyVault
    private lateinit var accounts: CloudAccounts
    private lateinit var cacheDir: File
    private lateinit var groq: GroqTranscriber

    @Before
    fun setUp() {
        server.start()
        scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        val keyStore = PreferenceDataStoreFactory.create(scope = scope) { File(folder.root, "ai_keys.preferences_pb") }
        val cloudStore = PreferenceDataStoreFactory.create(scope = scope) { File(folder.root, "ai_cloud.preferences_pb") }
        val clock = Clock { Instant.parse("2026-12-25T10:00:00Z").toEpochMilli() }
        vault = KeyVault(keyStore, cipher, Dispatchers.IO)
        accounts = CloudAccounts(cloudStore, vault, clock) { ZoneOffset.UTC }
        runBlocking {
            vault.save(AiProviderId.GROQ, "gsk_abcdefgh")
            accounts.allow(AiProviderId.GROQ)
        }
        val hosts = CloudHosts(AiProviderId.entries.associateWith { server.url("/") }, listOf(server.hostName), requireHttps = false)
        val http = CloudHttp(CloudHttp.newClient("test"), accounts, vault, accounts, { true }, hosts, clock)
        cacheDir = File(folder.root, "speech-cloud")
        groq = GroqTranscriber(http, accounts, accounts, testLocator(folder.newFolder()), probe, SpeechAudio(pcm, windowUs = 3_000_000), cacheDir, Dispatchers.IO)
    }

    @After
    fun tearDown() {
        server.close()
        scope.cancel()
    }

    private fun json(body: String) = MockResponse.Builder().code(200).addHeader("Content-Type", "application/json").body(body).build()

    /** A sound file of [lengthUs], as the probe reads it. */
    private fun soundFile(lengthUs: Long): String {
        probe.asset = MediaAsset(id = "f", uri = "content://talk", kind = MediaKind.AUDIO, displayName = "talk.m4a", mimeType = "audio/mp4", durationUs = lengthUs, hasAudio = true)
        return "content://talk"
    }

    private val speech get() = soundFile(2_500_000)
    private val long get() = soundFile(7_500_000)

    /** A talking clip of 2.5 s at 2 s on the timeline, after a silent one. */
    private val speechAt2s = talk(
        listOf(talkingVideo("quiet", hasAudio = false), talkingVideo("v1")),
        track("main", TrackKind.MAIN, clip("c0", "quiet", startUs = 0, sourceEndUs = 2_000_000), clip("c1", "v1", startUs = 2_000_000, sourceEndUs = 2_500_000)),
    )

    private val musicOnly = talk(
        listOf(talkingVideo("quiet", hasAudio = false), sound("m1", "content://music/1")),
        track("main", TrackKind.MAIN, clip("c0", "quiet", startUs = 0, sourceEndUs = 5_000_000)),
        track("music", TrackKind.AUDIO, clip("a1", "m1", startUs = 0, sourceEndUs = 5_000_000)),
    )

    private val seventyMinutesOfSpeech = talk(
        listOf(talkingVideo("v1", durationUs = 4_200_000_000)),
        track("main", TrackKind.MAIN, clip("c1", "v1", startUs = 0, sourceEndUs = 4_200_000_000)),
    )

    @Test
    fun theRequestCarriesTheWavAndWordTimestamps() = runBlocking<Unit> {
        server.enqueue(json("""{"text":"hi","words":[{"word":"hi","start":0.1,"end":0.4}]}"""))

        groq.transcribe(speech, "ms-MY") {}

        val request = server.takeRequest()
        val body = request.body!!.utf8()
        assertEquals("POST", request.method)
        assertEquals("/openai/v1/audio/transcriptions", request.url.encodedPath)
        assertEquals("Bearer gsk_abcdefgh", request.headers["Authorization"])
        assertEquals("whisper-large-v3-turbo", formField(body, "model"))
        assertEquals("verbose_json", formField(body, "response_format"))
        assertEquals(listOf("word", "segment"), formFields(body, "timestamp_granularities[]"))
        assertEquals("0", formField(body, "temperature"))
        assertEquals("ms", formField(body, "language"))
        assertTrue(body.contains("""name="file"; filename="audio.wav""""))
        assertTrue(formPartHeaders(body, "file")!!.contains("Content-Type: audio/wav"))
        assertTrue(body.contains("RIFF"))
    }

    @Test
    fun indonesianIsSentAsId() = runBlocking<Unit> {
        server.enqueue(json("""{"words":[]}"""))
        groq.transcribe(speech, "id-ID") {}
        assertEquals("id", formField(server.takeRequest().body!!.utf8(), "language"))
    }

    @Test
    fun noLanguageSendsNone() = runBlocking<Unit> {
        server.enqueue(json("""{"words":[]}"""))
        accounts.setGroqModel(GroqModel.LARGE)
        groq.transcribe(speech, null) {}
        val body = server.takeRequest().body!!.utf8()
        assertNull(formField(body, "language"))
        assertEquals("whisper-large-v3", formField(body, "model"))
    }

    @Test
    fun wordsLandOnTheTimeline() = runBlocking<Unit> {
        server.enqueue(json("""{"words":[{"word":"hello","start":0.5,"end":0.9},{"word":"world","start":1.0,"end":1.4}]}"""))

        val heard = ((groq.captions("p", speechAt2s, null) {} as CloudOutcome.Ok).value as HeardResult.Heard)

        assertEquals(listOf(HeardWord("hello", 2_500_000, 2_900_000), HeardWord("world", 3_000_000, 3_400_000)), heard.words)
        assertEquals(speechAt2s.durationUs, heard.lengthUs)
    }

    @Test
    fun segmentsAloneAreSpreadOverTheirTime() = runBlocking<Unit> {
        server.enqueue(json("""{"segments":[{"start":0.0,"end":2.0,"text":" one two "}]}"""))

        val heard = ((groq.transcribe(speech, null) {} as CloudOutcome.Ok).value as HeardResult.Heard)

        assertEquals(listOf(HeardWord("one", 0, 1_000_000), HeardWord("two", 1_000_000, 2_000_000)), heard.words)
    }

    @Test
    fun eachWindowIsOneCountedRequest() = runBlocking<Unit> {
        repeat(3) { server.enqueue(json("""{"words":[]}""")) }

        assertEquals(CloudOutcome.Ok(HeardResult.NoSpeech), groq.transcribe(long, null) {})

        assertEquals(3, server.requestCount)
        assertEquals(3, accounts.accounts.first().getValue(AiProviderId.GROQ).usedThisMonth)
    }

    @Test
    fun theLimitMidRunStopsBeforeTheNextWindow() = runBlocking<Unit> {
        accounts.setLimit(AiProviderId.GROQ, 10)
        repeat(9) { accounts.recordRequest(AiProviderId.GROQ) }
        server.enqueue(json("""{"words":[{"word":"a","start":0,"end":0.2}]}"""))

        assertEquals(CloudOutcome.Failed(CloudError.LimitReached(10)), groq.transcribe(long, null) {})

        assertEquals(1, server.requestCount)
        assertTrue(cacheDir.walkTopDown().none { it.isFile })
    }

    @Test
    fun aFileGroqRefusesAsLargeSaysSo() = runBlocking<Unit> {
        server.enqueue(MockResponse.Builder().code(413).build())
        assertEquals(CloudOutcome.Failed(CloudError.TooLarge), groq.transcribe(speech, null) {})
    }

    @Test
    fun anAnswerThatIsNotJsonIsUnexpected() = runBlocking<Unit> {
        server.enqueue(MockResponse.Builder().code(200).addHeader("Content-Type", "application/json").body("<html>").build())
        assertEquals(CloudOutcome.Failed(CloudError.UnexpectedAnswer), groq.transcribe(speech, null) {})
    }

    @Test
    fun musicOnlyIsNoSpeechWithoutARequest() = runBlocking<Unit> {
        assertEquals(CloudOutcome.Ok(HeardResult.NoSpeech), groq.captions("p", musicOnly, null) {})
        assertEquals(0, server.requestCount)
    }

    @Test
    fun moreThanAnHourIsTooLongWithoutARequest() = runBlocking<Unit> {
        assertEquals(CloudOutcome.Ok(HeardResult.TooLong), groq.captions("p", seventyMinutesOfSpeech, null) {})
        assertEquals(0, server.requestCount)
        assertTrue(pcm.asked.isEmpty())
    }

    @Test
    fun noKeyIsRefusedBeforeAnythingIsRead() = runBlocking<Unit> {
        vault.remove(AiProviderId.GROQ)
        assertEquals(CloudOutcome.Failed(CloudError.NoKey), groq.transcribe(speech, null) {})
        assertTrue(pcm.asked.isEmpty())
        assertTrue(probe.probed.isEmpty())
    }

    @Test
    fun windowFilesAreDeletedAsTheyGo() = runBlocking<Unit> {
        repeat(3) { server.enqueue(json("""{"words":[]}""")) }
        groq.transcribe(long, null) {}
        assertTrue(cacheDir.walkTopDown().none { it.isFile })
    }
}
