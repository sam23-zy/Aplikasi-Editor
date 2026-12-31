package com.frameflow.studio.core.ai.nano

import android.os.SystemClock
import android.util.Log
import com.frameflow.studio.core.ai.autoedit.RunStage
import com.frameflow.studio.core.autoedit.ai.MediaKey
import com.frameflow.studio.core.autoedit.ai.PictureNote
import com.frameflow.studio.core.autoedit.ai.PictureNotes
import com.frameflow.studio.core.autoedit.ai.PromptInput
import com.frameflow.studio.core.common.Clock
import com.frameflow.studio.core.common.IoDispatcher
import java.io.File
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

/** What Gemini Nano gave for an edit: its plan in `NanoLines`, or why it stopped. */
sealed interface NanoOutcome {
    /** The plan, for `NanoLines.read`. */
    data class Plan(val text: String) : NanoOutcome

    data class Failed(val error: NanoError) : NanoOutcome
}

/**
 * An edit by Gemini Nano, in two steps (design §6.2): each picture is described alone, then one plan
 * is asked from the notes, trimmed to what the model can read. Only counts and timings are logged
 * (tag FfAutoEdit), never the pictures, the notes, the prompt or the plan.
 *
 * A refusal before any picture was read means the phone refuses pictures, and it is remembered
 * (§9); once one was read, a refusal is that picture's own failure and the others go on.
 */
class NanoEditor @Inject constructor(
    private val model: NanoModel,
    private val memory: NanoMemory,
    private val clock: Clock,
    @param:IoDispatcher private val io: CoroutineDispatcher,
) {
    suspend fun edit(input: PromptInput, files: Map<MediaKey, File>, onStage: (RunStage) -> Unit): NanoOutcome {
        val pictures = input.pictures.filter { !it.sound && it in files }.distinct()
        val notes = mutableMapOf<MediaKey, PictureNote>()
        val describe = NanoPrompt.describe()
        val looking = SystemClock.elapsedRealtime()
        var anyRead = false
        for ((index, key) in pictures.withIndex()) {
            val jpeg = read(files.getValue(key))
            val reply = if (jpeg == null) NanoReply.Failed(NanoError.FAILED) else model.describe(jpeg, describe)
            when (reply) {
                is NanoReply.Text -> {
                    anyRead = true
                    PictureNotes.read(reply.text)?.let { notes[key] = it }
                }
                is NanoReply.Failed -> when (reply.error) {
                    NanoError.REFUSES_PICTURES -> if (!anyRead) {
                        remember()
                        return stopped(reply.error, index, pictures.size)
                    }
                    NanoError.BUSY, NanoError.NOT_AVAILABLE -> return stopped(reply.error, index, pictures.size)
                    NanoError.FAILED, NanoError.DOWNLOAD_FAILED -> Unit
                }
            }
            onStage(RunStage.Looking(index + 1, pictures.size))
        }
        Log.i(TAG, "Nano: ${notes.size} of ${pictures.size} pictures described in ${SystemClock.elapsedRealtime() - looking} ms")

        onStage(RunStage.Thinking(clock.nowMillis()))
        val limit = model.tokenLimit()?.takeIf { it > 0 } ?: NanoPrompt.DEFAULT_TOKEN_LIMIT
        val keep = pictures.toMutableSet()
        // Lowest score first; on a tie, the later picture first. A picture without a note scores 0.
        val drops = ArrayDeque(
            pictures.withIndex()
                .sortedWith(compareBy<IndexedValue<MediaKey>> { notes[it.value]?.score ?: 0 }.thenByDescending { it.index })
                .map { it.value },
        )
        var prompt = NanoPrompt.plan(input, notes, keep)
        var tokens = tokens(prompt)
        while (tokens > limit && drops.isNotEmpty()) {
            keep -= drops.removeFirst()
            prompt = NanoPrompt.plan(input, notes, keep)
            tokens = tokens(prompt)
        }
        Log.i(TAG, "Nano: plan asked with ${keep.size} of ${pictures.size} pictures, $tokens of $limit tokens")

        val planning = SystemClock.elapsedRealtime()
        return when (val reply = model.plan(prompt)) {
            is NanoReply.Text -> {
                Log.i(TAG, "Nano: plan of ${reply.text.length} characters in ${SystemClock.elapsedRealtime() - planning} ms${if (reply.cutShort) ", cut short" else ""}")
                NanoOutcome.Plan(if (reply.cutShort) reply.text.lines().dropLast(1).joinToString("\n") else reply.text)
            }
            is NanoReply.Failed -> {
                Log.w(TAG, "Nano: plan failed (${reply.error})")
                NanoOutcome.Failed(reply.error)
            }
        }
    }

    /** [prompt]'s tokens as the model counts them, else about one for every three characters. */
    private suspend fun tokens(prompt: String): Int = model.countTokens(prompt) ?: ((prompt.length + 2) / 3)

    private suspend fun read(file: File): ByteArray? = withContext(io) {
        try {
            file.readBytes()
        } catch (e: IOException) {
            null
        }
    }

    private suspend fun remember() {
        try {
            memory.rememberRefusesPictures()
        } catch (e: IOException) {
            Log.w(TAG, "Nano: could not keep that pictures are refused")
        }
    }

    private fun stopped(error: NanoError, index: Int, total: Int): NanoOutcome {
        Log.w(TAG, "Nano: stopped at picture ${index + 1} of $total ($error)")
        return NanoOutcome.Failed(error)
    }

    private companion object {
        const val TAG = "FfAutoEdit"
    }
}
