package com.frameflow.studio.core.ai.cloud

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.frameflow.studio.core.model.ai.CloudError
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class GeminiEditModelChooserTest {
    @get:Rule
    val folder = TemporaryFolder()

    private lateinit var bed: CloudBed
    private lateinit var store: GeminiEditModelStore
    private lateinit var chooser: GeminiEditModelChooser
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    private val flash = GeminiModel("models/gemini-3.0-flash", "Gemini 3.0 Flash", 65_536)
    private val pro = GeminiModel("models/gemini-2.5-pro", "Gemini 2.5 Pro", 65_536)

    private val list = """{"models":[
        {"name":"models/gemini-2.5-pro","displayName":"Gemini 2.5 Pro","supportedGenerationMethods":["generateContent"],"outputTokenLimit":65536},
        {"name":"models/gemini-3.0-flash","displayName":"Gemini 3.0 Flash","supportedGenerationMethods":["generateContent"],"outputTokenLimit":65536},
        {"name":"models/gemini-embedding-001","displayName":"Embedding","supportedGenerationMethods":["embedContent"]}]}"""

    @Before
    fun setUp() {
        bed = CloudBed(folder.newFolder("stores"))
        val dir = folder.newFolder("models")
        store = GeminiEditModelStore(PreferenceDataStoreFactory.create(scope = scope) { File(dir, "ai_cloud.preferences_pb") }, bed.clock)
        chooser = GeminiEditModelChooser(GeminiEditClient(bed.http), store)
    }

    @After
    fun tearDown() {
        bed.close()
        scope.coroutineContext[Job]?.cancel()
    }

    @Test
    fun currentReadsTheListBeforeTheFirstRequest() = runBlocking<Unit> {
        bed.server.enqueue(bed.json(list))

        assertEquals(CloudOutcome.Ok(flash), chooser.current())

        assertEquals(1, bed.server.requestCount)
        assertEquals(listOf(pro, flash), store.models.first())
        assertTrue(store.fresh())
    }

    @Test
    fun currentUsesTheSavedListWithinADay() = runBlocking<Unit> {
        store.save(listOf(pro, flash))
        store.choose(pro.name)
        bed.nowMillis += 23 * 60 * 60 * 1000L

        assertEquals(CloudOutcome.Ok(pro), chooser.current())
        assertEquals(0, bed.server.requestCount)
    }

    @Test
    fun aListOlderThanADayIsReadAgain() = runBlocking<Unit> {
        store.save(listOf(pro))
        bed.nowMillis += 25 * 60 * 60 * 1000L
        bed.server.enqueue(bed.json(list))

        assertEquals(CloudOutcome.Ok(flash), chooser.current())
        assertEquals(1, bed.server.requestCount)
    }

    @Test
    fun listIsAlwaysReadFresh() = runBlocking<Unit> {
        store.save(listOf(pro))
        bed.server.enqueue(bed.json(list))

        assertEquals(CloudOutcome.Ok(listOf(pro, flash)), chooser.list())
        assertEquals(1, bed.server.requestCount)
        assertEquals(listOf(pro, flash), store.models.first())
    }

    @Test
    fun aFailedListIsPassedOn() = runBlocking<Unit> {
        bed.server.enqueue(MockResponse.Builder().code(401).body("{}").build())

        assertEquals(CloudOutcome.Failed(CloudError.KeyRejected), chooser.current())
        assertFalse(store.fresh())
    }

    @Test
    fun noEligibleModelIsUnexpected() = runBlocking<Unit> {
        bed.server.enqueue(bed.json("""{"models":[{"name":"models/gemini-embedding-001","supportedGenerationMethods":["embedContent"]}]}"""))

        assertEquals(CloudOutcome.Failed(CloudError.UnexpectedAnswer), chooser.current())
        // An empty list is read again next time: the key may have a model by then.
        bed.server.enqueue(bed.json(list))
        assertEquals(CloudOutcome.Ok(flash), chooser.current())
        assertEquals(2, bed.server.requestCount)
    }
}
