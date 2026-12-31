package com.frameflow.studio.core.media.device

import android.util.Log
import java.util.concurrent.ExecutionException
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runners.model.Statement

/**
 * Fails a test that runs longer than [limitSeconds], after logging where each thread of this
 * process is (tag FfDiag, which CI prints for every class): a hang then shows where it waits,
 * instead of running into the script's limit with nothing to show. The test runs on a thread of
 * its own, which is left behind if it hangs.
 */
class HangGuard(private val limitSeconds: Long) : TestRule {
    override fun apply(base: Statement, description: Description): Statement = object : Statement() {
        override fun evaluate() {
            val test = FutureTask { base.evaluate() }
            Thread(test, "guarded ${description.methodName}").apply { isDaemon = true }.start()
            try {
                test.get(limitSeconds, TimeUnit.SECONDS)
            } catch (late: TimeoutException) {
                logThreads("${description.methodName} was still running after $limitSeconds s")
                throw AssertionError("${description.methodName} did not finish within $limitSeconds s; the FfDiag lines show where each thread was")
            } catch (failed: ExecutionException) {
                throw failed.cause ?: failed
            }
        }
    }

    private fun logThreads(why: String) {
        Log.w(TAG, why)
        Thread.getAllStackTraces()
            .filterValues { it.isNotEmpty() }
            .forEach { (thread, frames) -> Log.w(TAG, "thread ${thread.name} (${thread.state}): ${frames.take(FRAMES).joinToString(" < ")}") }
    }

    private companion object {
        const val TAG = "FfDiag"
        const val FRAMES = 14
    }
}
