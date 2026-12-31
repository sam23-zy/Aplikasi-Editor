package com.frameflow.studio.core.ai.autoedit

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.ai.cloud.CloudBed
import com.frameflow.studio.core.ai.cloud.GeminiEditClient
import com.frameflow.studio.core.ai.cloud.GeminiEditModelChooser
import com.frameflow.studio.core.ai.cloud.GeminiEditModelStore
import com.frameflow.studio.core.ai.cloud.GeminiModel
import com.frameflow.studio.core.ai.nano.FakeNanoModel
import com.frameflow.studio.core.ai.nano.NanoEditor
import com.frameflow.studio.core.ai.nano.NanoError
import com.frameflow.studio.core.ai.nano.NanoMemory
import com.frameflow.studio.core.ai.nano.NanoReply
import com.frameflow.studio.core.ai.nano.fileMemory
import com.frameflow.studio.core.ai.nano.nanoClips
import com.frameflow.studio.core.autoedit.ai.EditChoices
import com.frameflow.studio.core.autoedit.ai.EditClip
import com.frameflow.studio.core.autoedit.ai.EditEngine
import com.frameflow.studio.core.autoedit.ai.EditPrompt
import com.frameflow.studio.core.autoedit.ai.MediaKey
import com.frameflow.studio.core.autoedit.ai.PicturePlan
import com.frameflow.studio.core.autoedit.ai.SoundPlan
import com.frameflow.studio.core.common.AppLocales
import com.frameflow.studio.core.media.files.cacheFolder
import com.frameflow.studio.core.model.ai.AiProviderId
import com.frameflow.studio.core.model.ai.CloudError
import com.frameflow.studio.core.model.ai.CloudUse
import com.frameflow.studio.core.model.ai.EngineState
import java.io.File
import java.util.Collections
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.reflect.KClass
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.float
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DefaultEditRunnerTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val autoEdit = File(context.cacheFolder(), "auto-edit")
    private lateinit var bed: CloudBed
    private lateinit var scope: CoroutineScope
    private lateinit var store: GeminiEditModelStore
    private lateinit var memory: NanoMemory
    private lateinit var cache: AutoEditCache
    private lateinit var runner: DefaultEditRunner
    private val nano = FakeNanoModel()
    private val writer = FakeInputWriter()
    private var appLanguage: String? = null
    private val stages: MutableList<RunStage> = Collections.synchronizedList(mutableListOf())

    @Before
    fun setUp() {
        bed = CloudBed(folder.newFolder("stores"))
        scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        store = GeminiEditModelStore(PreferenceDataStoreFactory.create(scope = scope) { File(folder.root, "models.preferences_pb") }, bed.clock)
        memory = fileMemory(folder.newFolder("nano"), scope)
        cache = AutoEditCache(context, bed.clock)
        runBlocking {
            bed.accounts.allow(AiProviderId.GEMINI, CloudUse.AUTO_EDIT)
            store.save(listOf(FLASH))
        }
        val client = GeminiEditClient(bed.http)
        val locales = object : AppLocales {
            override val appLanguage: String? get() = this@DefaultEditRunnerTest.appLanguage
            override val phone: Locale = Locale.US
        }
        runner = DefaultEditRunner(
            gate = bed.accounts,
            chooser = GeminiEditModelChooser(client, store),
            client = client,
            inputs = writer,
            cache = cache,
            nano = nano,
            memory = memory,
            nanoEditor = NanoEditor(nano, memory, bed.clock, Dispatchers.IO),
            locales = locales,
            clock = bed.clock,
        )
    }

    @After
    fun tearDown() {
        bed.close()
        scope.cancel()
        autoEdit.deleteRecursively()
    }

    private fun request(engine: EditEngine = EditEngine.GEMINI, previous: String? = null) =
        RunRequest(clips = nanoClips, choices = EditChoices(), engine = engine, personMusic = null, previous = previous)

    private fun run(request: RunRequest = request()): RunResult = runBlocking { runner.run(request) { stages += it } }

    private fun answer(text: String, finishReason: String = "STOP") =
        bed.json("""{"candidates":[{"content":{"role":"model","parts":[{"text":${Json.encodeToString(String.serializer(), text)}}]},"finishReason":"$finishReason"}]}""")

    private fun sentBody(): JsonObject = Json.parseToJsonElement(bed.server.takeRequest().body!!.utf8()).jsonObject

    private fun JsonObject.config(): JsonObject = getValue("generationConfig").jsonObject

    private fun JsonObject.system(): String =
        getValue("systemInstruction").jsonObject.getValue("parts").jsonArray.single().jsonObject.getValue("text").jsonPrimitive.content

    /** Every text part of the request's one turn, in order. */
    private fun JsonObject.texts(): List<String> = getValue("contents").jsonArray.single().jsonObject.getValue("parts").jsonArray
        .mapNotNull { it.jsonObject["text"]?.jsonPrimitive?.content }

    /** The kinds of stage in the order they first came, each run of one kind counted once. */
    private fun kinds(): List<KClass<*>> = stages.toList().map { it::class }.fold(emptyList<KClass<*>>()) { kinds, kind ->
        if (kinds.lastOrNull() == kind) kinds else kinds + kind
    }

    private fun answers(): List<File> = File(autoEdit, "answers").listFiles().orEmpty().toList()

    @Test
    fun geminiRunPreparesSendsAndSavesTheAnswer() {
        bed.server.enqueue(answer("""{"title": "Hari pantai"}"""))

        val result = run() as RunResult.Answer

        assertEquals("""{"title": "Hari pantai"}""", result.text)
        assertEquals(result.text, cache.readAnswer(result.answerFile))
        assertEquals(UsedEngine(EditEngine.GEMINI, "Gemini 3.0 Flash"), result.engine)
        assertEquals(listOf(RunStage.Preparing::class, RunStage.Sending::class, RunStage.Thinking::class), kinds())
        val pictures = PicturePlan.forGemini(nanoClips)
        val sound = SoundPlan.forGemini(nanoClips)
        val total = pictures.size + sound.size
        assertEquals((1..total).map { RunStage.Preparing(it, total) }, stages.filterIsInstance<RunStage.Preparing>())
        val sent = stages.filterIsInstance<RunStage.Sending>().last()
        assertEquals(sent.total, sent.sent)
        assertEquals(RunStage.Thinking(bed.nowMillis), stages.last())
        assertEquals(1, stages.count { it is RunStage.Thinking })
        assertEquals(listOf(Written(pictures, sound, 384)), writer.calls)
        assertEquals(1, runBlocking { bed.used(AiProviderId.GEMINI) })
    }

    @Test
    fun geminiSendsThePicturesAndSoundWithTheirLabels() {
        bed.server.enqueue(answer("{}"))

        run()

        val texts = sentBody().texts()
        PicturePlan.forGemini(nanoClips).forEach { assertTrue(EditPrompt.label(it), EditPrompt.label(it) in texts) }
        assertTrue("[clip 1 · sound]" in texts)
        assertTrue(texts.first(), "with sound, pick order 1" in texts.first())
    }

    @Test
    fun picturesAndSoundThatCouldNotBeWrittenAreNotSent() {
        val pictures = PicturePlan.forGemini(nanoClips)
        writer.missing += pictures.first()
        writer.missing += MediaKey(1, null, sound = true)
        bed.server.enqueue(answer("{}"))

        run()

        val texts = sentBody().texts()
        assertFalse(EditPrompt.label(pictures.first()) in texts)
        assertTrue(EditPrompt.label(pictures[1]) in texts)
        assertFalse("[clip 1 · sound]" in texts)
        assertTrue(texts.first(), "with sound (not included here)" in texts.first())
    }

    @Test
    fun withoutAnyPictureNothingIsSent() {
        writer.missing += PicturePlan.forGemini(nanoClips)

        assertEquals(RunResult.Failed(RunFailure.Cloud(CloudError.Unreadable)), run())

        assertEquals(0, bed.server.requestCount)
        assertEquals(0, runBlocking { bed.used(AiProviderId.GEMINI) })
        assertFalse(writer.folders.single().exists())
    }

    @Test
    fun inputsAreDeletedWhateverHappens() {
        bed.server.enqueue(answer("{}"))
        assertTrue(run() is RunResult.Answer)
        bed.server.enqueue(bed.json("""{"error": {"code": 500, "message": "Internal error"}}""", code = 500))
        assertEquals(RunResult.Failed(RunFailure.Cloud(CloudError.ProviderTrouble)), run())
        stages.clear()
        bed.server.enqueue(answer("{}").newBuilder().headersDelay(30, TimeUnit.SECONDS).build())

        runBlocking {
            val job = launch(Dispatchers.IO) { runner.run(request()) { stages += it } }
            withTimeout(10_000) { while (stages.none { it is RunStage.Thinking }) delay(10) }
            job.cancelAndJoin()
        }

        assertEquals(3, writer.folders.size)
        writer.folders.forEach { assertFalse(it.path, it.exists()) }
        assertEquals(emptyList<File>(), File(autoEdit, "inputs").listFiles().orEmpty().toList())
    }

    @Test
    fun aRefusalStopsBeforePreparing() {
        runBlocking { bed.accounts.takeBack(AiProviderId.GEMINI, CloudUse.AUTO_EDIT) }

        assertEquals(RunResult.Failed(RunFailure.Cloud(CloudError.NeedsConsent)), run())

        assertEquals(emptyList<Written>(), writer.calls)
        assertEquals(emptyList<RunStage>(), stages.toList())
        assertEquals(0, bed.server.requestCount)
    }

    @Test
    fun aModelListThatCannotBeReadStopsBeforePreparing() {
        runBlocking { store.save(emptyList()) }
        bed.online = false

        assertEquals(RunResult.Failed(RunFailure.Cloud(CloudError.NoInternet)), run())

        assertEquals(emptyList<Written>(), writer.calls)
    }

    @Test
    fun aRunWithNoRoomForItsInputsSaysSo() {
        File(autoEdit, "inputs").apply { parentFile!!.mkdirs() }.writeText("not a folder")

        assertEquals(RunResult.Failed(RunFailure.Cloud(CloudError.NoSpace)), run())
        assertEquals(RunResult.Failed(RunFailure.Cloud(CloudError.NoSpace)), run(request(engine = EditEngine.NANO)))

        assertEquals(0, bed.server.requestCount)
        assertEquals(emptyList<Written>(), writer.calls)
    }

    @Test
    fun aCutShortAnswerIsUnusable() {
        bed.server.enqueue(answer("""{"segments": [""", finishReason = "MAX_TOKENS"))

        assertEquals(RunResult.Failed(RunFailure.Unusable), run())

        assertEquals(emptyList<File>(), answers())
    }

    @Test
    fun outputCapIsTheModelsWhenLower() {
        for ((limit, cap) in listOf(8_192 to 8_192, 65_536 to 32_768, null to 32_768)) {
            runBlocking { store.save(listOf(FLASH.copy(outputTokenLimit = limit))) }
            bed.server.enqueue(answer("{}"))

            run()

            assertEquals("limit $limit", cap, sentBody().config().getValue("maxOutputTokens").jsonPrimitive.int)
        }
    }

    @Test
    fun tryAgainUsesTemperatureOneAndANewSeed() {
        bed.server.enqueue(answer("{}"))
        bed.server.enqueue(answer("{}"))

        run()
        run(request(previous = "A calm walk on the beach."))

        val first = sentBody()
        val second = sentBody()
        assertEquals(0.9f, first.config().getValue("temperature").jsonPrimitive.float)
        assertEquals(1.0f, second.config().getValue("temperature").jsonPrimitive.float)
        assertNotEquals(first.config().getValue("seed"), second.config().getValue("seed"))
        assertFalse(first.texts().first().contains("Last time you made"))
        assertTrue(second.texts().first().contains("Last time you made: A calm walk on the beach."))
    }

    @Test
    fun theSeedIsNeverNegative() {
        // The API types the seed as int32 with no range given: a seed at or above zero is valid either way.
        repeat(SEEDS) { bed.server.enqueue(answer("{}")) }

        val seeds = List(SEEDS) {
            run()
            sentBody().config().getValue("seed").jsonPrimitive.int
        }

        assertTrue("seeds $seeds", seeds.all { it >= 0 })
        assertTrue("a new seed each time", seeds.toSet().size > 1)
    }

    @Test
    fun theAppLanguageIsNamedInEnglish() {
        appLanguage = "ms"
        bed.server.enqueue(answer("{}"))
        run()
        assertTrue("Write the title, the texts and the summary in Malay." in sentBody().system())

        appLanguage = null
        bed.server.enqueue(answer("{}"))
        run()
        assertTrue("Write the title, the texts and the summary in English." in sentBody().system())

        appLanguage = "in"
        run(request(engine = EditEngine.NANO))
        assertTrue("Write the title, the texts and the summary in Indonesian." in nano.planPrompts.single())
    }

    @Test
    fun nanoDownloadsFirstWhenNeeded() {
        nano.state = EngineState.DOWNLOADABLE
        nano.plan = NanoReply.Text("TITLE: Hari pantai\n1 0 3\n2 4", cutShort = false)

        val result = run(request(engine = EditEngine.NANO)) as RunResult.Answer

        assertEquals("TITLE: Hari pantai\n1 0 3\n2 4", result.text)
        assertEquals(result.text, cache.readAnswer(result.answerFile))
        assertEquals(UsedEngine(EditEngine.NANO, null), result.engine)
        assertEquals(1, nano.downloads)
        assertEquals(
            listOf(RunStage.Downloading::class, RunStage.Preparing::class, RunStage.Looking::class, RunStage.Thinking::class),
            kinds(),
        )
        assertEquals(listOf(RunStage.Downloading(0.5f), RunStage.Downloading(1f)), stages.filterIsInstance<RunStage.Downloading>())
        val pictures = PicturePlan.forNano(nanoClips)
        assertEquals(listOf(Written(pictures, emptySet(), 256)), writer.calls)
        assertEquals(pictures.size, nano.pictures.size)
        assertEquals(0, bed.server.requestCount)
        assertFalse(writer.folders.single().exists())
    }

    @Test
    fun aReadyNanoIsNotDownloaded() {
        assertTrue(run(request(engine = EditEngine.NANO)) is RunResult.Answer)

        assertEquals(0, nano.downloads)
        assertEquals(listOf(RunStage.Preparing::class, RunStage.Looking::class, RunStage.Thinking::class), kinds())
    }

    @Test
    fun nanoNotOnThePhoneFailsAtOnce() {
        nano.state = EngineState.UNAVAILABLE
        assertEquals(RunResult.Failed(RunFailure.Nano(NanoError.NOT_AVAILABLE)), run(request(engine = EditEngine.NANO)))

        nano.state = EngineState.READY
        runBlocking { memory.rememberRefusesPictures() }
        assertEquals(RunResult.Failed(RunFailure.Nano(NanoError.NOT_AVAILABLE)), run(request(engine = EditEngine.NANO)))

        assertEquals(emptyList<Written>(), writer.calls)
        assertEquals(0, nano.downloads)
        assertEquals(emptyList<RunStage>(), stages.toList())
    }

    @Test
    fun aNanoDownloadThatFailsSaysSo() {
        nano.state = EngineState.DOWNLOADABLE
        nano.downloadError = NanoError.DOWNLOAD_FAILED
        assertEquals(RunResult.Failed(RunFailure.Nano(NanoError.DOWNLOAD_FAILED)), run(request(engine = EditEngine.NANO)))

        nano.downloadError = NanoError.NOT_AVAILABLE
        assertEquals(RunResult.Failed(RunFailure.Nano(NanoError.NOT_AVAILABLE)), run(request(engine = EditEngine.NANO)))

        assertEquals(emptyList<Written>(), writer.calls)
    }

    @Test
    fun aDownloadingNanoIsFollowedToTheEnd() {
        nano.state = EngineState.DOWNLOADING

        assertTrue(run(request(engine = EditEngine.NANO)) is RunResult.Answer)

        assertEquals(1, nano.downloads)
    }

    @Test
    fun aNanoThatFailsIsPassedOnAndKeepsNothing() {
        nano.plan = NanoReply.Failed(NanoError.BUSY)

        assertEquals(RunResult.Failed(RunFailure.Nano(NanoError.BUSY)), run(request(engine = EditEngine.NANO)))

        assertEquals(emptyList<File>(), answers())
        assertFalse(writer.folders.single().exists())
    }

    @Test
    fun nanoWithoutAnyPictureMakesNoPlan() {
        writer.missing += PicturePlan.forNano(nanoClips)

        assertEquals(RunResult.Failed(RunFailure.Cloud(CloudError.Unreadable)), run(request(engine = EditEngine.NANO)))

        assertEquals(emptyList<String>(), nano.planPrompts)
    }

    @Test
    fun anEmptyNanoPlanIsUnusable() {
        nano.plan = NanoReply.Text("1 0", cutShort = true)

        assertEquals(RunResult.Failed(RunFailure.Unusable), run(request(engine = EditEngine.NANO)))

        assertEquals(emptyList<File>(), answers())
    }

    private data class Written(val pictures: List<MediaKey>, val sound: Set<Int>, val side: Int)

    /** Writes a few bytes for every picture and sound but those in [missing], into the run's folder. */
    private class FakeInputWriter : InputWriter {
        val calls = mutableListOf<Written>()
        val folders = mutableListOf<File>()
        val missing = mutableSetOf<MediaKey>()

        override suspend fun write(
            clips: List<EditClip>,
            pictures: List<MediaKey>,
            sound: Set<Int>,
            side: Int,
            folder: File,
            onWritten: (done: Int, total: Int) -> Unit,
        ): WrittenInputs {
            calls += Written(pictures, sound, side)
            folders += folder
            val keys = pictures + sound.map { MediaKey(it, null, sound = true) }
            val files = linkedMapOf<MediaKey, File>()
            for ((index, key) in keys.withIndex()) {
                if (key !in missing) {
                    files[key] = File(folder, "input-$index").apply { writeBytes(byteArrayOf(-1, -40, -1, index.toByte())) }
                }
                onWritten(index + 1, keys.size)
            }
            return WrittenInputs(
                files = files,
                missing = keys.filter { it in missing }.toSet(),
                pictureBytes = files.filterKeys { !it.sound }.values.sumOf { it.length() },
                soundBytes = files.filterKeys { it.sound }.values.sumOf { it.length() },
            )
        }
    }

    private companion object {
        val FLASH = GeminiModel("models/gemini-3.0-flash", "Gemini 3.0 Flash", 65_536)

        /** Enough requests that a seed drawn from every int would be negative at least once (all but 1 in 16 million). */
        const val SEEDS = 24
    }
}
