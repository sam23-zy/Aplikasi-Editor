package com.frameflow.studio.core.ai.cloud.generate

import com.frameflow.studio.core.ai.cloud.CloudBed
import com.frameflow.studio.core.ai.cloud.CloudOutcome
import com.frameflow.studio.core.ai.cloud.CloudOutput
import com.frameflow.studio.core.ai.cloud.CloudWork
import com.frameflow.studio.core.ai.cloud.StabilityClient
import com.frameflow.studio.core.ai.cloud.formField
import com.frameflow.studio.core.model.ai.CloudError
import java.io.File
import kotlin.test.assertEquals
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class StabilityMusicMakerTest {
    @get:Rule
    val folder = TemporaryFolder()

    private lateinit var bed: CloudBed
    private lateinit var maker: StabilityMusicMaker
    private lateinit var work: TestWork

    @Before
    fun setUp() {
        bed = CloudBed(folder.newFolder("stores"))
        maker = StabilityMusicMaker(StabilityClient(bed.http))
        work = TestWork(folder.newFolder("results"))
    }

    @After
    fun tearDown() = bed.close()

    private fun audio(body: String) = MockResponse.Builder().code(200).addHeader("Content-Type", "audio/mpeg").body(body).build()

    @Test
    fun theSoundIsWrittenAsMp3() = runBlocking<Unit> {
        bed.server.enqueue(audio("MP3"))

        val out = (maker.make("calm piano", 30, work) as CloudOutcome.Ok).value as CloudOutput.FileResult

        assertEquals("audio/mpeg", out.mimeType)
        assertEquals("mp3", out.file.extension)
        assertEquals("MP3", out.file.readText())
        assertEquals(work.dir, out.file.parentFile, "the job's own file, so it goes with the job")
    }

    @Test
    fun theWordsAndTheLengthAreSent() = runBlocking<Unit> {
        bed.server.enqueue(audio("MP3"))

        maker.make("calm piano with rain", 45, work)

        val body = bed.server.takeRequest().body!!.utf8()
        assertEquals("calm piano with rain", formField(body, "prompt"))
        assertEquals("45", formField(body, "duration"))
        assertEquals("stable-audio-2.5", formField(body, "model"))
    }

    @Test
    fun aRefusalLeavesNothing() = runBlocking<Unit> {
        bed.server.enqueue(MockResponse.Builder().code(401).body("""{"name":"unauthorized"}""").build())

        assertEquals(CloudOutcome.Failed(CloudError.KeyRejected), maker.make("x", 5, work))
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
