package com.frameflow.studio.core.media.device

import android.os.Process
import android.util.Log
import java.util.UUID

/**
 * This process's own lines in the device log, read back by a test to see what the platform said
 * while it ran (an app reads its own lines without any permission).
 */
object DeviceLog {
    /** Logs a line no other line has, and returns it for [linesAfter]. */
    fun mark(): String = "mark ${UUID.randomUUID()}".also { Log.i("FfTestMark", it) }

    /** This process's log lines after [mark], informational and above. */
    fun linesAfter(mark: String): List<String> {
        val logcat = ProcessBuilder("logcat", "-d", "-v", "threadtime", "--pid", Process.myPid().toString(), "*:I")
            .redirectErrorStream(true)
            .start()
        val lines = logcat.inputStream.bufferedReader().use { it.readLines() }
        logcat.waitFor()
        val at = lines.indexOfLast { mark in it }
        check(at >= 0) { "The device log no longer holds the mark (${lines.size} lines read)" }
        return lines.drop(at + 1)
    }
}
