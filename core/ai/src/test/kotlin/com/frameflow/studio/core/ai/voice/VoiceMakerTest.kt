package com.frameflow.studio.core.ai.voice

import android.speech.tts.Voice
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.ai.engine.AiFailure
import com.frameflow.studio.core.ai.engine.VoiceRequest
import com.frameflow.studio.core.ai.engine.VoiceResult
import com.frameflow.studio.core.ai.speech.TestProbe
import com.frameflow.studio.core.ai.testLocator
import com.frameflow.studio.core.media.files.MediaLocator
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.OwnedMedia
import java.io.File
import java.util.Locale
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class VoiceMakerTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val synthesizer = TestSynthesizer()
    private val probe = TestProbe().apply {
        asset = MediaAsset(id = "a1", uri = "file:///probed.wav", kind = MediaKind.AUDIO, displayName = "probed.wav", mimeType = "audio/x-wav", durationUs = 2_000_000, hasAudio = true)
    }
    private lateinit var locator: MediaLocator
    private lateinit var maker: AndroidVoiceMaker

    @Before
    fun setUp() {
        locator = testLocator(folder.newFolder())
        var next = 0
        maker = AndroidVoiceMaker(synthesizer, locator, probe) { "v${++next}" }
    }

    private fun files(): List<String> = locator.projectMediaDir("p1").list().orEmpty().sorted()

    @Test
    fun aVoiceoverIsAProjectWav() = runTest {
        val result = maker.voiceover("p1", VoiceRequest("Welcome to our summer trip video", voiceId = "us"))

        val asset = assertIs<VoiceResult.Made>(result).asset
        assertEquals(OwnedMedia.projectUri("voiceover-v1.wav"), asset.uri)
        assertEquals("v1", asset.id)
        assertEquals(listOf("voiceover-v1.wav"), files())
        assertEquals(MediaKind.AUDIO, asset.kind)
        assertEquals("Welcome to our summer…", asset.displayName)
        assertEquals(2_000_000, asset.durationUs)
        assertEquals(listOf("Welcome to our summer trip video"), synthesizer.written)
        assertTrue(probe.probed.single().startsWith("file://"), probe.probed.toString())
    }

    @Test
    fun aFailedWriteLeavesNoFile() = runTest {
        synthesizer.writes = false

        assertEquals(VoiceResult.Failed(AiFailure.ENGINE_FAILED), maker.voiceover("p1", VoiceRequest("Hello", voiceId = "us")))
        assertTrue(files().isEmpty())
    }

    @Test
    fun anUnknownVoiceOrNoEngineIsUnavailable() = runTest {
        assertEquals(VoiceResult.Failed(AiFailure.ENGINE_UNAVAILABLE), maker.voiceover("p1", VoiceRequest("Hello", voiceId = "gone")))
        synthesizer.available = false
        assertEquals(VoiceResult.Failed(AiFailure.ENGINE_UNAVAILABLE), maker.voiceover("p1", VoiceRequest("Hello", voiceId = "us")))
        assertTrue(files().isEmpty())
    }

    @Test
    fun invalidRequestsAreRejected() = runTest {
        assertFailsWith<IllegalArgumentException> { maker.voiceover("p1", VoiceRequest("a".repeat(2001), voiceId = "us")) }
        assertFailsWith<IllegalArgumentException> { maker.voiceover("p1", VoiceRequest("Hello", voiceId = "us", speed = 2.5f)) }
        assertFailsWith<IllegalArgumentException> { maker.toFile(VoiceRequest(" ", voiceId = "us"), File(folder.root, "x.wav")) }
    }

    @Test
    fun voicesAreTheOfflineOnes() = runTest {
        val list = maker.voices()

        assertEquals("Test voices", list.engineName)
        assertEquals(listOf("us"), list.voices.map { it.id })
    }

    @Test
    fun releaseClosesTheEngine() = runTest {
        maker.voices()
        maker.release()
        maker.voices()

        assertEquals(1, synthesizer.shutdowns)
        assertEquals(2, synthesizer.opens)
    }
}

/** Offers one offline US voice and one that needs the network; writes a short WAV unless [writes] is false. */
internal class TestSynthesizer : Synthesizer {
    var available = true
    var writes = true
    var opens = 0
    var shutdowns = 0
    val written = mutableListOf<String>()
    private var isOpen = false

    override suspend fun open(): Boolean {
        if (!isOpen && available) {
            opens++
            isOpen = true
        }
        return isOpen && available
    }

    override val engineName: String? get() = "Test voices"

    override fun voices(): List<Voice> = listOf(
        Voice("us", Locale.US, Voice.QUALITY_HIGH, Voice.LATENCY_NORMAL, false, emptySet()),
        Voice("cloud", Locale.US, Voice.QUALITY_VERY_HIGH, Voice.LATENCY_NORMAL, true, emptySet()),
    )

    override suspend fun speak(text: String, voice: Voice, rate: Float, pitch: Float) = Unit

    override suspend fun toFile(text: String, voice: Voice, rate: Float, pitch: Float, file: File): Boolean {
        written += text
        file.writeBytes(ByteArray(100))
        return writes
    }

    override fun stop() = Unit

    override fun shutdown() {
        shutdowns++
        isOpen = false
    }
}
