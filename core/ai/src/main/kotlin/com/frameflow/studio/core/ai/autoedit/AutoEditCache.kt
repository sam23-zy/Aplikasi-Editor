package com.frameflow.studio.core.ai.autoedit

import android.content.Context
import android.util.Log
import com.frameflow.studio.core.common.Clock
import com.frameflow.studio.core.media.files.cacheFolder
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * AI Auto Edit's files in the app's cache, apart from the temporary files every start clears:
 * - `auto-edit/inputs/`: a folder for each run's pictures and sound, deleted when the run ends,
 *   and anything an earlier start left behind at the next one;
 * - `auto-edit/answers/`: the AI's answers, so a restart can rebuild a result without asking again,
 *   kept a day.
 *
 * Answers are named by the cache, with the time they were saved in the name; a name it did not
 * make reads as nothing and deletes nothing, so a saved value can never point outside `answers/`.
 */
@Singleton
class AutoEditCache @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val clock: Clock,
) {
    private val root: File get() = File(context.cacheFolder(), FOLDER)
    private val inputs: File get() = File(root, INPUTS)
    private val answers: File get() = File(root, ANSWERS)

    /** The runs this start has made and not yet deleted: never swept from under them. */
    private val running = mutableSetOf<File>()

    /** A new, empty folder for one run's inputs. @throws IOException when it cannot be made. */
    fun newRun(): File {
        val folder = File(inputs, "$RUN_PREFIX${UUID.randomUUID()}")
        if (!folder.mkdirs()) throw IOException("Cannot make a folder for the run")
        synchronized(running) { running += folder }
        return folder
    }

    /** Deletes [folder] and its files, when it is one of the run folders. */
    fun deleteRun(folder: File) {
        synchronized(running) { running -= folder }
        if (folder.parentFile == inputs && folder.name.startsWith(RUN_PREFIX)) folder.deleteRecursively()
    }

    /**
     * Keeps [text] and gives the name to read it back by. A save that fails is only logged: the
     * answer still serves the run, and a restart then finds nothing to rebuild from.
     */
    fun saveAnswer(text: String): String {
        val name = "$ANSWER_PREFIX${clock.nowMillis()}-${UUID.randomUUID().toString().replace("-", "").take(ID_LENGTH)}$ANSWER_SUFFIX"
        try {
            if (!answers.isDirectory && !answers.mkdirs()) throw IOException("Cannot make the answers folder")
            val part = File(answers, "$name$PART_SUFFIX")
            part.writeText(text)
            if (!part.renameTo(File(answers, name))) {
                part.delete()
                throw IOException("Cannot keep the answer")
            }
        } catch (e: IOException) {
            Log.w(TAG, "Could not keep the answer: ${e.javaClass.simpleName}")
        }
        return name
    }

    /** The answer saved as [name]; null when it is gone or [name] is not one this cache made. */
    fun readAnswer(name: String): String? {
        if (!ANSWER_NAME.matches(name)) return null
        val file = File(answers, name)
        return try {
            if (file.isFile) file.readText() else null
        } catch (e: IOException) {
            null
        }
    }

    fun deleteAnswer(name: String) {
        if (ANSWER_NAME.matches(name)) File(answers, name).delete()
    }

    /**
     * At start-up: empties `inputs/` of every run but those this start is making, and deletes the
     * answers saved more than a day ago, with anything in `answers/` the cache did not name.
     */
    fun sweep() {
        val keep = synchronized(running) { running.toSet() }
        inputs.listFiles().orEmpty().forEach { if (it !in keep) it.deleteRecursively() }
        val now = clock.nowMillis()
        answers.listFiles().orEmpty().forEach { file ->
            val savedAt = ANSWER_NAME.matchEntire(file.name)?.groupValues?.get(1)?.toLongOrNull()
            if (savedAt == null || now - savedAt > KEEP_MILLIS) file.deleteRecursively()
        }
    }

    private companion object {
        const val TAG = "FfAutoEdit"
        const val FOLDER = "auto-edit"
        const val INPUTS = "inputs"
        const val ANSWERS = "answers"
        const val RUN_PREFIX = "run-"
        const val ANSWER_PREFIX = "answer-"
        const val ANSWER_SUFFIX = ".txt"
        const val PART_SUFFIX = ".part"
        const val ID_LENGTH = 16
        const val KEEP_MILLIS = 24L * 60 * 60 * 1_000
        val ANSWER_NAME = Regex("$ANSWER_PREFIX(\\d{1,19})-[0-9a-f]{$ID_LENGTH}\\.txt")
    }
}
