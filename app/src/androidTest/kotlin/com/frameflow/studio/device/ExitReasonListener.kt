package com.frameflow.studio.device

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.runner.Description
import org.junit.runner.notification.RunListener

/**
 * Logs, as each test's process starts, how the app's process before it ended, when that was not
 * the usual end of a test (stopped once the test finished). Each test runs in a process of its
 * own, so the one before is the previous test's: a test whose process ended with no crash logged
 * is explained by the next test's log. The system keeps only the last 16 of these records, so
 * they cannot be read once the run is over. Android 11 and up; registered as the runner's listener.
 */
class ExitReasonListener : RunListener() {
    override fun testRunStarted(description: Description?) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        runCatching { logLastExit() }.onFailure { Log.w(TAG, "earlier process: its end could not be read: $it") }
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private fun logLastExit() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val exit = context.getSystemService(ActivityManager::class.java)
            .getHistoricalProcessExitReasons(null, 0, 1)
            .firstOrNull() ?: return
        if (exit.reason == ApplicationExitInfo.REASON_USER_REQUESTED && exit.description.orEmpty().endsWith(TEST_FINISHED)) return
        Log.w(
            TAG,
            "earlier process ${exit.pid} (${exit.processName}) ended at ${exit.timestamp}: reason ${exit.reason}, " +
                "status ${exit.status}, importance ${exit.importance}, pss ${exit.pss} kB, rss ${exit.rss} kB, " +
                "description ${exit.description}",
        )
        // A process that stopped answering or crashed in native code leaves a trace.
        val trace = runCatching { exit.traceInputStream?.bufferedReader()?.use { it.readLines() } }.getOrNull().orEmpty()
        trace.take(TRACE_LINES).forEach { Log.w(TAG, "earlier process trace | $it") }
    }

    private companion object {
        const val TAG = "FfDiag"
        const val TEST_FINISHED = "finished inst"
        const val TRACE_LINES = 120
    }
}
