package com.frameflow.studio.core.ai.cloud

import com.frameflow.studio.core.model.ai.AiProviderId
import com.frameflow.studio.core.model.ai.CloudError
import com.frameflow.studio.core.model.ai.ImageAspect
import com.frameflow.studio.core.model.ai.ImageStyle
import java.io.File
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class StabilityClientTest {
    @get:Rule
    val folder = TemporaryFolder()

    private lateinit var bed: CloudBed
    private lateinit var stability: StabilityClient
    private lateinit var tmp: File
    private val jpeg = "JPEGDATA".encodeToByteArray()
    private val pngImage = "PNGDATA".encodeToByteArray()
    private val mask = "MASKDATA".encodeToByteArray()

    @Before
    fun setUp() {
        bed = CloudBed(folder.newFolder("stores"))
        tmp = folder.newFolder("out")
        stability = StabilityClient(bed.http, pollMillis = 10, maxWaitMillis = 2_000)
    }

    @After
    fun tearDown() = bed.close()

    private fun png(body: String) = MockResponse.Builder().code(200).addHeader("Content-Type", "image/png").body(body).build()

    private fun audio(body: String) = MockResponse.Builder().code(200).addHeader("Content-Type", "audio/mpeg").body(body).build()

    @Test
    fun eraseSendsTheTileAndTheMask() = runBlocking<Unit> {
        bed.server.enqueue(png("ERASED"))
        val out = File(tmp, "e.png")

        assertEquals(CloudOutcome.Ok(out), stability.erase(jpeg, "image/jpeg", mask, out))

        val request = bed.server.takeRequest()
        val body = request.body!!.utf8()
        assertEquals("POST", request.method)
        assertEquals("/v2beta/stable-image/edit/erase", request.url.encodedPath)
        assertEquals("image/*", request.headers["Accept"])
        assertEquals("Bearer sk-abcdefgh", request.headers["Authorization"])
        assertTrue(request.headers["Content-Type"]!!.startsWith("multipart/form-data"))
        assertTrue(body.contains("""name="image"; filename="tile.jpg""""))
        assertTrue(formPartHeaders(body, "image")!!.contains("Content-Type: image/jpeg"))
        assertEquals("JPEGDATA", formField(body, "image"))
        assertTrue(body.contains("""name="mask"; filename="mask.png""""))
        assertEquals("MASKDATA", formField(body, "mask"))
        assertEquals("png", formField(body, "output_format"))
        assertEquals("ERASED", out.readText())
        assertEquals(1, bed.used(AiProviderId.STABILITY))
    }

    @Test
    fun upscaleFastSendsTheImage() = runBlocking<Unit> {
        bed.server.enqueue(png("BIG"))
        val out = File(tmp, "u.png")

        assertEquals(CloudOutcome.Ok(out), stability.upscaleFast(pngImage, "image/png", out))

        val request = bed.server.takeRequest()
        val body = request.body!!.utf8()
        assertEquals("/v2beta/stable-image/upscale/fast", request.url.encodedPath)
        assertTrue(body.contains("""name="image"; filename="image.png""""))
        assertEquals("png", formField(body, "output_format"))
        assertEquals("BIG", out.readText())
    }

    @Test
    fun enhanceSendsTheDescription() = runBlocking<Unit> {
        bed.server.enqueue(png("SHARP"))

        stability.upscaleConservative(pngImage, "image/png", "a cat on a sofa", File(tmp, "c.png"))

        val request = bed.server.takeRequest()
        assertEquals("/v2beta/stable-image/upscale/conservative", request.url.encodedPath)
        assertEquals("a cat on a sofa", formField(request.body!!.utf8(), "prompt"))
        assertEquals("png", formField(request.body!!.utf8(), "output_format"))
    }

    @Test
    fun generateSendsAFormEvenWithoutFiles() = runBlocking<Unit> {
        bed.server.enqueue(png("ART"))
        bed.server.enqueue(png("ART"))

        stability.generate("a lighthouse", ImageAspect.WIDE, "fog", ImageStyle.CINEMATIC, File(tmp, "g.png"))
        val first = bed.server.takeRequest()
        val body = first.body!!.utf8()
        assertEquals("/v2beta/stable-image/generate/core", first.url.encodedPath)
        assertTrue(first.headers["Content-Type"]!!.startsWith("multipart/form-data"))
        assertEquals("a lighthouse", formField(body, "prompt"))
        assertEquals("16:9", formField(body, "aspect_ratio"))
        assertEquals("fog", formField(body, "negative_prompt"))
        assertEquals("cinematic", formField(body, "style_preset"))
        assertEquals("png", formField(body, "output_format"))

        stability.generate("a lighthouse", ImageAspect.SQUARE, null, null, File(tmp, "h.png"))
        val plain = bed.server.takeRequest().body!!.utf8()
        assertEquals("1:1", formField(plain, "aspect_ratio"))
        assertNull(formField(plain, "negative_prompt"))
        assertNull(formField(plain, "style_preset"))
    }

    @Test
    fun aFilteredImageIsNotKept() = runBlocking<Unit> {
        bed.server.enqueue(png("BLURRED").newBuilder().addHeader("finish-reason", "CONTENT_FILTERED").build())
        val out = File(tmp, "f.png")

        assertEquals(CloudOutcome.Failed(CloudError.ContentFiltered), stability.generate("x", ImageAspect.SQUARE, null, null, out))
        assertFalse(out.exists())
    }

    @Test
    fun aModeratedRequestIsAContentFilter() = runBlocking<Unit> {
        bed.server.enqueue(bed.json("""{"name":"content_moderation","errors":["flagged"]}""", code = 403))
        assertEquals(CloudOutcome.Failed(CloudError.ContentFiltered), stability.generate("x", ImageAspect.SQUARE, null, null, File(tmp, "f.png")))
    }

    @Test
    fun outOfCreditsIsNamed() = runBlocking<Unit> {
        bed.server.enqueue(bed.json("""{"name":"payment_required","errors":["no credits"]}""", code = 402))
        assertEquals(CloudOutcome.Failed(CloudError.NoCredits), stability.upscaleFast(pngImage, "image/png", File(tmp, "u.png")))
    }

    @Test
    fun aJsonAnswerToAPictureRequestIsUnexpected() = runBlocking<Unit> {
        bed.server.enqueue(bed.json("""{"what":"no"}"""))
        assertEquals(CloudOutcome.Failed(CloudError.UnexpectedAnswer), stability.upscaleFast(pngImage, "image/png", File(tmp, "u.png")))
    }

    @Test
    fun musicThatComesAtOnceIsSaved() = runBlocking<Unit> {
        bed.server.enqueue(audio("MP3"))
        val out = File(tmp, "m.mp3")

        assertEquals(CloudOutcome.Ok(out), stability.music("calm piano", 30, out))

        val request = bed.server.takeRequest()
        val body = request.body!!.utf8()
        assertEquals("/v2beta/audio/stable-audio-2/text-to-audio", request.url.encodedPath)
        assertEquals("audio/*", request.headers["Accept"])
        assertEquals("calm piano", formField(body, "prompt"))
        assertEquals("30", formField(body, "duration"))
        assertEquals("mp3", formField(body, "output_format"))
        assertEquals("MP3", out.readText())
    }

    @Test
    fun musicThatComesLaterIsAskedForUntilReady() = runBlocking<Unit> {
        bed.server.enqueue(bed.json("""{"id":"job1"}"""))
        bed.server.enqueue(MockResponse.Builder().code(202).body("""{"id":"job1","status":"in-progress"}""").build())
        bed.server.enqueue(audio("MP3"))
        val out = File(tmp, "m.mp3")

        assertEquals(CloudOutcome.Ok(out), stability.music("calm piano", 30, out))

        bed.server.takeRequest()
        val poll = bed.server.takeRequest()
        assertEquals("/v2beta/audio/results/job1", poll.url.encodedPath)
        assertEquals("GET", poll.method)
        assertEquals("audio/*", poll.headers["Accept"])
        assertEquals("/v2beta/audio/results/job1", bed.server.takeRequest().url.encodedPath)
        assertEquals("MP3", out.readText())
        assertEquals(1, bed.used(AiProviderId.STABILITY))
    }

    @Test
    fun musicThatNeverComesTimesOut() = runBlocking<Unit> {
        bed.server.enqueue(bed.json("""{"id":"job1"}"""))
        repeat(400) { bed.server.enqueue(MockResponse.Builder().code(202).body("{}").build()) }
        val out = File(tmp, "m.mp3")

        assertEquals(CloudOutcome.Failed(CloudError.TimedOut), stability.music("x", 5, out))
        assertFalse(out.exists())
    }

    @Test
    fun creditsAreReadAndNotCounted() = runBlocking<Unit> {
        bed.server.enqueue(bed.json("""{"credits":12.5}"""))

        assertEquals(CloudOutcome.Ok(12.5), stability.credits())

        val request = bed.server.takeRequest()
        assertEquals("/v1/user/balance", request.url.encodedPath)
        assertEquals("GET", request.method)
        assertEquals(0, bed.used(AiProviderId.STABILITY))
    }
}
