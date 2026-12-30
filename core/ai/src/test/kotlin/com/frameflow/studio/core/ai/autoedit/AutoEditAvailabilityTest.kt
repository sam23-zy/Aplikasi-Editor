package com.frameflow.studio.core.ai.autoedit

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.ai.cloud.CloudBed
import com.frameflow.studio.core.ai.cloud.GeminiEditModelStore
import com.frameflow.studio.core.ai.cloud.GeminiModel
import com.frameflow.studio.core.ai.engine.AiEngines
import com.frameflow.studio.core.ai.engine.EngineStatus
import com.frameflow.studio.core.ai.engine.UnavailableReason
import com.frameflow.studio.core.model.ai.AiEngine
import com.frameflow.studio.core.model.ai.AiProviderId
import com.frameflow.studio.core.model.ai.EngineState
import java.io.File
import java.util.Collections
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AutoEditAvailabilityTest {
    @get:Rule
    val folder = TemporaryFolder()

    private lateinit var bed: CloudBed
    private lateinit var scope: CoroutineScope
    private lateinit var store: GeminiEditModelStore
    private lateinit var availability: DefaultAutoEditAvailability
    private var nano = EngineStatus(EngineState.UNAVAILABLE, UnavailableReason.NOT_SUPPORTED)
    private var checks = 0
    private val engines = object : AiEngines {
        override suspend fun states(): Map<AiEngine, EngineStatus> {
            checks++
            return AiEngine.entries.associateWith { if (it == AiEngine.GEMINI_NANO) nano else EngineStatus(EngineState.READY) }
        }
    }

    @Before
    fun setUp() {
        bed = CloudBed(folder.newFolder("stores"))
        scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        store = GeminiEditModelStore(PreferenceDataStoreFactory.create(scope = scope) { File(folder.root, "models.preferences_pb") }, bed.clock)
        availability = DefaultAutoEditAvailability(bed.accounts, engines, store)
    }

    @After
    fun tearDown() {
        bed.close()
        scope.cancel()
    }

    private fun now(): AutoEditEngines = runBlocking { availability.engines.first() }

    @Test
    fun noKeyAndNoNanoIsNoAi() {
        runBlocking {
            store.save(listOf(FLASH))
            bed.vault.remove(AiProviderId.GEMINI)
        }

        val engines = now()

        assertEquals(AutoEditEngines(gemini = false, geminiModel = null, nano = NanoAvailability.NOT_ON_THIS_PHONE), engines)
        assertFalse(engines.any)
    }

    @Test
    fun aKeyIsGemini() {
        runBlocking { store.save(listOf(PRO, FLASH)) }

        val engines = now()

        assertEquals(AutoEditEngines(gemini = true, geminiModel = "Gemini 3.0 Flash", nano = NanoAvailability.NOT_ON_THIS_PHONE), engines)
        assertTrue(engines.any)
    }

    @Test
    fun theModelNamedIsThePersonsPickWhileItIsListed() {
        runBlocking { store.save(listOf(PRO, FLASH)) }

        runBlocking { store.choose(PRO.name) }
        assertEquals("Gemini 3.0 Pro", now().geminiModel)

        runBlocking { store.choose("models/gemini-gone") }
        assertEquals("Gemini 3.0 Flash", now().geminiModel)
    }

    @Test
    fun aKeyWhoseModelsAreNotReadYetIsStillGemini() {
        assertEquals(AutoEditEngines(gemini = true, geminiModel = null, nano = NanoAvailability.NOT_ON_THIS_PHONE), now())
    }

    @Test
    fun aKeyToEnterAgainIsNotGemini() {
        bed.cipher.failOpen = true

        assertFalse(now().gemini)
    }

    @Test
    fun downloadableNanoCanBeDownloadedFirst() {
        runBlocking { bed.vault.remove(AiProviderId.GEMINI) }

        nano = EngineStatus(EngineState.DOWNLOADABLE)
        assertEquals(NanoAvailability.DOWNLOAD_FIRST, now().nano)
        assertTrue(now().any)

        nano = EngineStatus(EngineState.DOWNLOADING)
        assertEquals(NanoAvailability.DOWNLOAD_FIRST, now().nano)

        nano = EngineStatus(EngineState.READY)
        assertEquals(AutoEditEngines(gemini = false, geminiModel = null, nano = NanoAvailability.READY), now())
    }

    @Test
    fun theEnginesFollowTheKeyAndAskNanoOnce() = runBlocking {
        val seen = Collections.synchronizedList(mutableListOf<AutoEditEngines>())
        val job = launch(Dispatchers.IO) { availability.engines.collect { seen += it } }
        withTimeout(5_000) { while (seen.isEmpty()) delay(10) }
        assertTrue(seen.first().gemini)

        bed.vault.remove(AiProviderId.GEMINI)

        withTimeout(5_000) { while (seen.last().gemini) delay(10) }
        job.cancelAndJoin()
        assertEquals(1, checks)
    }

    private companion object {
        val FLASH = GeminiModel("models/gemini-3.0-flash", "Gemini 3.0 Flash", 65_536)
        val PRO = GeminiModel("models/gemini-3.0-pro", "Gemini 3.0 Pro", 65_536)
    }
}
