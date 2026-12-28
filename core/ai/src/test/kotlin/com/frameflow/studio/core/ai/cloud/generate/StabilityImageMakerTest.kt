package com.frameflow.studio.core.ai.cloud.generate

import com.frameflow.studio.core.ai.cloud.CloudBed
import com.frameflow.studio.core.ai.cloud.CloudOutcome
import com.frameflow.studio.core.ai.cloud.CloudOutput
import com.frameflow.studio.core.ai.cloud.CloudWork
import com.frameflow.studio.core.ai.cloud.StabilityClient
import com.frameflow.studio.core.ai.cloud.formField
import com.frameflow.studio.core.model.ai.CloudError
import com.frameflow.studio.core.model.ai.ImageAspect
import com.frameflow.studio.core.model.ai.ImageStyle
import java.io.File
import kotlin.test.assertEquals
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class StabilityImageMakerTest {
    @get:Rule
    val folder = TemporaryFolder()

    private lateinit var bed: CloudBed
    private lateinit var maker: StabilityImageMaker
    private lateinit var work: TestWork

    @Before
    fun setUp() {
        bed = CloudBed(folder.newFolder("stores"))
        maker = StabilityImageMaker(StabilityClient(bed.http))
        work = TestWork(folder.newFolder("results"))
    }

    @After
    fun tearDown() = bed.close()

    private fun png(body: String) = MockResponse.Builder().code(200).addHeader("Content-Type", "image/png").body(body).build()

    @Test
    fun aPictureIsWrittenToTheJobsFile() = runBlocking<Unit> {
        bed.server.enqueue(png("ART"))

        val out = (maker.make("a lighthouse", ImageAspect.WIDE, null, null, work) as CloudOutcome.Ok).value as CloudOutput.FileResult

        assertEquals("image/png", out.mimeType)
        assertEquals("ART", out.file.readText())
        assertEquals(work.dir, out.file.parentFile, "the job's own file, so it goes with the job")
    }

    @Test
    fun whatWasChosenIsSent() = runBlocking<Unit> {
        bed.server.enqueue(png("ART"))

        maker.make("a lighthouse", ImageAspect.UPRIGHT, "fog", ImageStyle.ANALOG_FILM, work)

        val request = bed.server.takeRequest()
        val body = request.body!!.utf8()
        assertEquals("/v2beta/stable-image/generate/core", request.url.encodedPath)
        assertEquals("a lighthouse", formField(body, "prompt"))
        assertEquals("2:3", formField(body, "aspect_ratio"))
        assertEquals("fog", formField(body, "negative_prompt"))
        assertEquals("analog-film", formField(body, "style_preset"))
    }

    @Test
    fun aFilteredPictureLeavesNothing() = runBlocking<Unit> {
        bed.server.enqueue(png("BLURRED").newBuilder().addHeader("finish-reason", "CONTENT_FILTERED").build())

        assertEquals(CloudOutcome.Failed(CloudError.ContentFiltered), maker.make("x", ImageAspect.SQUARE, null, null, work))
        assertEquals(emptyList(), work.dir.list()!!.toList())
    }

    private class TestWork(val dir: File) : CloudWork {
        private var next = 0
        override val jobId = "job1"

        override fun progress(fraction: Float?) = Unit

        override fun newFile(extension: String): File = File(dir, "job1-${++next}.$extension")

        override suspend fun remember(operation: String, model: String) = Unit
    }
}
