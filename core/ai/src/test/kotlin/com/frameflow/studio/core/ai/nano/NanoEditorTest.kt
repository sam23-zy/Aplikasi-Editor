package com.frameflow.studio.core.ai.nano

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.ai.autoedit.RunStage
import com.frameflow.studio.core.autoedit.ai.MediaKey
import com.frameflow.studio.core.autoedit.ai.PictureNote
import com.frameflow.studio.core.common.Clock
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NanoEditorTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val model = FakeNanoModel()
    private lateinit var memory: NanoMemory
    private lateinit var editor: NanoEditor

    private val first = MediaKey(1, 0)
    private val second = MediaKey(1, 4_000_000)
    private val third = MediaKey(1, 8_000_000)
    private val photo = MediaKey(2, null)

    @Before
    fun setUp() {
        memory = fileMemory(folder.newFolder("store"), scope)
        editor = NanoEditor(model, memory, Clock { 1_000L }, Dispatchers.IO)
    }

    @After
    fun tearDown() {
        scope.coroutineContext[Job]?.cancel()
    }

    /** A JPEG-sized file for each key: 10 bytes for the first, 20 for the second, and so on. */
    private fun files(vararg keys: MediaKey): Map<MediaKey, File> = keys.withIndex().associate { (index, key) ->
        key to folder.newFile("picture$index.jpg").apply { writeBytes(ByteArray(10 * (index + 1))) }
    }

    private fun note(text: String, score: Int) = NanoReply.Text("""{"d": "$text", "s": $score}""", cutShort = false)

    @Test
    fun eachPictureIsDescribedAloneThenOnePlanIsAsked() = runBlocking {
        model.describes += listOf(note("a beach", 8), note("a dog running", 6), note("two friends", 9))
        model.plan = NanoReply.Text("TITLE: Hari pantai\n1 0 3\n2 4", cutShort = false)
        val stages = mutableListOf<RunStage>()

        val outcome = editor.edit(nanoInput(listOf(first, second, photo)), files(first, second, photo), stages::add)

        assertEquals(NanoOutcome.Plan("TITLE: Hari pantai\n1 0 3\n2 4"), outcome)
        assertEquals(listOf(10, 20, 30), model.pictures.map { it.second }, "one JPEG each, in order")
        assertTrue(model.pictures.all { it.first == NanoPrompt.describe() })
        val plan = model.planPrompts.single()
        assertTrue("[clip 1 · 0.0 s] a beach (8)" in plan, plan)
        assertTrue("[clip 1 · 4.0 s] a dog running (6)" in plan, plan)
        assertTrue("[clip 2 · photo] two friends (9)" in plan, plan)
        assertEquals(
            listOf(RunStage.Looking(1, 3), RunStage.Looking(2, 3), RunStage.Looking(3, 3), RunStage.Thinking(1_000L)),
            stages,
        )
    }

    @Test
    fun aPhoneThatRefusesPicturesIsRemembered() = runBlocking {
        model.describes += NanoReply.Failed(NanoError.REFUSES_PICTURES)

        val outcome = editor.edit(nanoInput(listOf(first, second)), files(first, second)) {}

        assertEquals(NanoOutcome.Failed(NanoError.REFUSES_PICTURES), outcome)
        assertTrue(memory.refusesPictures.first())
        assertEquals(1, model.pictures.size, "no more pictures are tried")
        assertTrue(model.planPrompts.isEmpty())
    }

    @Test
    fun aRefusalAfterAPictureWasReadIsThatPicturesFailureNotThePhones() = runBlocking {
        // The phone read the first picture, so a refusal of the second is about that picture alone.
        model.describes += listOf(note("a beach", 8), NanoReply.Failed(NanoError.REFUSES_PICTURES), note("a dog", 7))
        model.plan = NanoReply.Text("1 0 8", cutShort = false)

        val outcome = editor.edit(nanoInput(listOf(first, second, third)), files(first, second, third)) {}

        assertEquals(NanoOutcome.Plan("1 0 8"), outcome)
        assertEquals(3, model.pictures.size, "every picture is tried")
        assertFalse(memory.refusesPictures.first())
        val plan = model.planPrompts.single()
        assertTrue("a beach (8)" in plan && "a dog (7)" in plan, plan)
    }

    @Test
    fun busyStopsTheEdit() = runBlocking {
        model.describes += listOf(note("a beach", 8), NanoReply.Failed(NanoError.BUSY))

        val outcome = editor.edit(nanoInput(listOf(first, second, third)), files(first, second, third)) {}

        assertEquals(NanoOutcome.Failed(NanoError.BUSY), outcome)
        assertEquals(2, model.pictures.size)
        assertTrue(model.planPrompts.isEmpty())
        assertFalse(memory.refusesPictures.first())
    }

    @Test
    fun aPictureThatFailsIsLeftWithoutANote() = runBlocking {
        model.describes += listOf(NanoReply.Failed(NanoError.FAILED), NanoReply.Text("I can't tell.", cutShort = false), note("a dog", 7))

        val outcome = editor.edit(nanoInput(listOf(first, second, third)), files(first, second, third)) {}

        assertTrue(outcome is NanoOutcome.Plan)
        val plan = model.planPrompts.single()
        assertTrue("[clip 1 · 0.0 s] (not described)" in plan, plan)
        assertTrue("[clip 1 · 4.0 s] (not described)" in plan, plan)
        assertTrue("[clip 1 · 8.0 s] a dog (7)" in plan, plan)
    }

    @Test
    fun aPictureWithoutAFileIsNotLookedAt() = runBlocking {
        val stages = mutableListOf<RunStage>()

        editor.edit(nanoInput(listOf(first, second)), files(second), stages::add)

        assertEquals(listOf(10), model.pictures.map { it.second })
        assertFalse("[clip 1 · 0.0 s]" in model.planPrompts.single())
        assertEquals(listOf(RunStage.Looking(1, 1), RunStage.Thinking(1_000L)), stages)
    }

    @Test
    fun promptIsTrimmedToTheTokenLimitDroppingLowScoresFirst() = runBlocking {
        val keys = listOf(first, second, third, photo)
        val notes = mapOf(first to PictureNote("a", 9), second to PictureNote("b", 2), third to PictureNote("c", 7), photo to PictureNote("d", 5))
        model.describes += keys.map { note(notes.getValue(it).description, notes.getValue(it).score) }
        model.tokenCount = { it.length / 10 }
        // Room for the two best pictures: the prompt's own words are well over 1,000 characters, so
        // the limit is set from the prompt rather than at a round 100.
        val limit = NanoPrompt.plan(nanoInput(keys), notes, keep = setOf(first, third)).length / 10
        model.limit = limit

        editor.edit(nanoInput(keys), files(*keys.toTypedArray())) {}

        assertEquals(3, model.counted.size, "counted whole, without the 2, then without the 5")
        val secondCount = model.counted[1]
        assertFalse("(2)" in secondCount, "the lowest score goes first")
        assertTrue("(9)" in secondCount && "(7)" in secondCount && "(5)" in secondCount, secondCount)
        val plan = model.planPrompts.single()
        assertTrue("(9)" in plan && "(7)" in plan, plan)
        assertFalse("(2)" in plan || "(5)" in plan, plan)
        assertTrue(plan.length / 10 <= limit)
    }

    @Test
    fun equalScoresDropTheLaterPictureFirst() = runBlocking {
        val notes = mapOf(first to PictureNote("a", 5), second to PictureNote("b", 5))
        model.describes += listOf(note("a", 5), note("b", 5))
        model.tokenCount = { it.length / 10 }
        model.limit = NanoPrompt.plan(nanoInput(listOf(first, second)), notes, keep = setOf(first)).length / 10

        editor.edit(nanoInput(listOf(first, second)), files(first, second)) {}

        val plan = model.planPrompts.single()
        assertTrue("[clip 1 · 0.0 s] a (5)" in plan, plan)
        assertFalse("[clip 1 · 4.0 s]" in plan, plan)
    }

    @Test
    fun aPromptThatCantBeCountedIsMeasuredByItsLength() = runBlocking {
        val notes = mapOf(first to PictureNote("a", 9), second to PictureNote("b", 2))
        model.describes += listOf(note("a", 9), note("b", 2))
        model.tokenCount = { null }
        // Room by the estimate (a token for every 3 characters) for the best picture only.
        model.limit = (NanoPrompt.plan(nanoInput(listOf(first, second)), notes, keep = setOf(first)).length + 2) / 3

        editor.edit(nanoInput(listOf(first, second)), files(first, second)) {}

        val plan = model.planPrompts.single()
        assertTrue("(9)" in plan, plan)
        assertFalse("(2)" in plan, plan)
    }

    @Test
    fun aPlanCutShortDropsItsLastLine() = runBlocking {
        model.plan = NanoReply.Text("1 0 3\n2 4 7\n3 1", cutShort = true)

        assertEquals(NanoOutcome.Plan("1 0 3\n2 4 7"), editor.edit(nanoInput(listOf(first)), files(first)) {})
    }

    @Test
    fun aPlanThatFailsIsPassedOn() = runBlocking {
        model.plan = NanoReply.Failed(NanoError.BUSY)

        assertEquals(NanoOutcome.Failed(NanoError.BUSY), editor.edit(nanoInput(listOf(first)), files(first)) {})
    }
}
