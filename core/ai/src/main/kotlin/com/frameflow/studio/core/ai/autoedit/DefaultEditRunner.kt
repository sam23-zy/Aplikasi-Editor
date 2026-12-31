package com.frameflow.studio.core.ai.autoedit

import android.os.SystemClock
import android.util.Log
import com.frameflow.studio.core.ai.cloud.CloudGate
import com.frameflow.studio.core.ai.cloud.CloudOutcome
import com.frameflow.studio.core.ai.cloud.EditModelChooser
import com.frameflow.studio.core.ai.cloud.GeminiEditClient
import com.frameflow.studio.core.ai.nano.NanoEditor
import com.frameflow.studio.core.ai.nano.NanoError
import com.frameflow.studio.core.ai.nano.NanoMemory
import com.frameflow.studio.core.ai.nano.NanoModel
import com.frameflow.studio.core.ai.nano.NanoOutcome
import com.frameflow.studio.core.autoedit.ai.EditEngine
import com.frameflow.studio.core.autoedit.ai.EditPrompt
import com.frameflow.studio.core.autoedit.ai.MediaKey
import com.frameflow.studio.core.autoedit.ai.PicturePlan
import com.frameflow.studio.core.autoedit.ai.PromptInput
import com.frameflow.studio.core.autoedit.ai.SoundPlan
import com.frameflow.studio.core.common.AppLocales
import com.frameflow.studio.core.common.Clock
import com.frameflow.studio.core.model.ai.AiProviderId
import com.frameflow.studio.core.model.ai.CloudError
import com.frameflow.studio.core.model.ai.CloudUse
import com.frameflow.studio.core.model.ai.EngineState
import java.io.File
import java.io.IOException
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import kotlin.math.min
import kotlin.random.Random
import kotlinx.coroutines.flow.first

/**
 * The phone's [EditRunner] (design §5, §6 and §9):
 * - **Gemini:** the gate is asked first and then the model, so a refusal costs no preparing. The
 *   pictures and sound are written into a run folder, and one counted request goes with them, at
 *   temperature 0.9 (1.0 to try again) with a new seed (never negative) each time.
 * - **Gemini Nano:** it is downloaded first when it must be. The pictures are written, without
 *   sound, and [NanoEditor] makes the edit on the phone.
 *
 * Nothing is asked when not one picture could be written. The answer is saved in [cache] as it
 * arrives, and the run folder is deleted however the run ends. Logs hold counts, sizes and timings
 * only (tag FfAutoEdit).
 */
class DefaultEditRunner @Inject constructor(
    private val gate: CloudGate,
    private val chooser: EditModelChooser,
    private val client: GeminiEditClient,
    private val inputs: InputWriter,
    private val cache: AutoEditCache,
    private val nano: NanoModel,
    private val memory: NanoMemory,
    private val nanoEditor: NanoEditor,
    private val locales: AppLocales,
    private val clock: Clock,
) : EditRunner {
    override suspend fun run(request: RunRequest, onStage: (RunStage) -> Unit): RunResult {
        val started = SystemClock.elapsedRealtime()
        val result = when (request.engine) {
            EditEngine.GEMINI -> gemini(request, onStage)
            EditEngine.NANO -> nano(request, onStage)
        }
        val ended = when (result) {
            is RunResult.Answer -> "answer of ${result.text.length} chars"
            is RunResult.Failed -> "failed: " + when (val failure = result.failure) {
                is RunFailure.Cloud -> failure.error::class.simpleName
                is RunFailure.Nano -> failure.error.name
                RunFailure.Unusable -> "unusable"
            }
        }
        Log.i(TAG, "run ${request.engine}: $ended, ${SystemClock.elapsedRealtime() - started} ms")
        return result
    }

    private suspend fun gemini(request: RunRequest, onStage: (RunStage) -> Unit): RunResult {
        gate.refusal(AiProviderId.GEMINI, counts = true, use = CloudUse.AUTO_EDIT)?.let { return failed(it) }
        val model = when (val chosen = chooser.current()) {
            is CloudOutcome.Failed -> return failed(chosen.error)
            is CloudOutcome.Ok -> chosen.value
        }
        val cap = min(GeminiEditClient.MAX_OUTPUT_TOKENS, model.outputTokenLimit?.takeIf { it > 0 } ?: GeminiEditClient.MAX_OUTPUT_TOKENS)
        val clips = request.clips
        return withInputs(request, PicturePlan.forGemini(clips), SoundPlan.forGemini(clips), GEMINI_SIDE, onStage) { input, files ->
            val thinking = AtomicBoolean(false)
            val outcome = client.edit(
                model = model.name,
                prompt = EditPrompt.build(input),
                files = files,
                temperature = if (request.previous.isNullOrBlank()) TEMPERATURE else TRY_AGAIN_TEMPERATURE,
                // int32 with no range given: one at or above zero is valid either way.
                seed = Random.nextInt(0, Int.MAX_VALUE),
                maxOutputTokens = cap,
            ) { sent, total ->
                onStage(RunStage.Sending(sent, total))
                if (sent == total && thinking.compareAndSet(false, true)) onStage(RunStage.Thinking(clock.nowMillis()))
            }
            when (outcome) {
                is CloudOutcome.Ok -> answer(outcome.value, UsedEngine(EditEngine.GEMINI, model.displayName))
                is CloudOutcome.Failed ->
                    if (outcome.error == CloudError.UnexpectedAnswer) RunResult.Failed(RunFailure.Unusable) else failed(outcome.error)
            }
        }
    }

    private suspend fun nano(request: RunRequest, onStage: (RunStage) -> Unit): RunResult {
        if (memory.refusesPictures.first()) return nanoFailed(NanoError.NOT_AVAILABLE)
        when (nano.status()) {
            EngineState.UNAVAILABLE -> return nanoFailed(NanoError.NOT_AVAILABLE)
            // A download already under way is followed to its end the same way.
            EngineState.DOWNLOADABLE, EngineState.DOWNLOADING -> nano.download { onStage(RunStage.Downloading(it)) }?.let { error ->
                return nanoFailed(if (error == NanoError.NOT_AVAILABLE) NanoError.NOT_AVAILABLE else NanoError.DOWNLOAD_FAILED)
            }
            EngineState.READY -> Unit
        }
        return withInputs(request, PicturePlan.forNano(request.clips), emptySet(), NANO_SIDE, onStage) { input, files ->
            when (val outcome = nanoEditor.edit(input, files, onStage)) {
                is NanoOutcome.Plan ->
                    if (outcome.text.isBlank()) RunResult.Failed(RunFailure.Unusable) else answer(outcome.text, UsedEngine(EditEngine.NANO, null))
                is NanoOutcome.Failed -> nanoFailed(outcome.error)
            }
        }
    }

    /**
     * Writes [pictures] and the [sound] of the clips into a new run folder and gives [ask] the
     * prompt's input with what was written, deleting the folder however it ends.
     */
    private suspend fun withInputs(
        request: RunRequest,
        pictures: List<MediaKey>,
        sound: Set<Int>,
        side: Int,
        onStage: (RunStage) -> Unit,
        ask: suspend (input: PromptInput, files: Map<MediaKey, File>) -> RunResult,
    ): RunResult {
        val folder = try {
            cache.newRun()
        } catch (e: IOException) {
            return failed(CloudError.NoSpace)
        }
        try {
            val written = try {
                inputs.write(request.clips, pictures, sound, side, folder) { done, total -> onStage(RunStage.Preparing(done, total)) }
            } catch (e: IOException) {
                return failed(CloudError.NoSpace)
            }
            val picturesWritten = written.files.keys.filter { !it.sound }
            // Without a picture the AI could only guess, so nothing is asked.
            if (picturesWritten.isEmpty()) return failed(CloudError.Unreadable)
            val input = PromptInput(
                clips = request.clips,
                pictures = picturesWritten,
                sound = written.files.keys.filter { it.sound }.map { it.clip }.toSet(),
                choices = request.choices,
                personMusic = request.personMusic,
                appLanguage = appLanguage(),
                previous = request.previous,
            )
            return ask(input, written.files)
        } finally {
            cache.deleteRun(folder)
        }
    }

    private fun answer(text: String, engine: UsedEngine): RunResult = RunResult.Answer(text, cache.saveAnswer(text), engine)

    /** The app's language named in English ("Malay"), or the phone's while the app follows it. */
    private fun appLanguage(): String {
        val tag = locales.appLanguage?.takeIf { it.isNotBlank() } ?: locales.phone.toLanguageTag()
        return Locale.forLanguageTag(tag).getDisplayLanguage(Locale.ENGLISH).ifBlank { FALLBACK_LANGUAGE }
    }

    private fun failed(error: CloudError): RunResult = RunResult.Failed(RunFailure.Cloud(error))

    private fun nanoFailed(error: NanoError): RunResult = RunResult.Failed(RunFailure.Nano(error))

    private companion object {
        const val TAG = "FfAutoEdit"

        /** Gemini's pictures fit a 384-pixel square, Gemini Nano's a 256-pixel one (design §5.1, §9). */
        const val GEMINI_SIDE = 384
        const val NANO_SIDE = 256

        const val TEMPERATURE = 0.9f
        const val TRY_AGAIN_TEMPERATURE = 1.0f
        const val FALLBACK_LANGUAGE = "English"
    }
}
