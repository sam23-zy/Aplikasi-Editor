package com.frameflow.studio.device

import android.os.Looper
import android.util.Log

/** The log tag of thread stacks: app-tests.sh prints its lines as they are logged. */
const val STACKS_TAG = "FfStuck"

private const val FRAMES = 30
private const val MAX_LINES = 900

/**
 * Logs every thread's stack (tag [STACKS_TAG]), the main thread's first and the others by name,
 * saying [why]: what each thread was doing when the app was found stuck. At most [FRAMES] frames
 * a thread and about [MAX_LINES] lines in all.
 */
fun logThreads(why: String) {
    Log.w(STACKS_TAG, "$why; its threads:")
    val main = Looper.getMainLooper().thread
    val threads = Thread.getAllStackTraces().entries
        .filter { it.value.isNotEmpty() }
        .sortedWith(compareBy({ it.key != main }, { it.key.name }))
    var lines = 0
    for ((thread, frames) in threads) {
        if (lines >= MAX_LINES) {
            Log.w(STACKS_TAG, "more threads not shown")
            break
        }
        Log.w(STACKS_TAG, "thread \"${thread.name}\" ${thread.state}")
        frames.take(FRAMES).forEach { Log.w(STACKS_TAG, "    at $it") }
        lines += 1 + minOf(frames.size, FRAMES)
    }
}
