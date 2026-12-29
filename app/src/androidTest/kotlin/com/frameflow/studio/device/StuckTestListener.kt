package com.frameflow.studio.device

import android.os.Process
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import org.junit.runner.Description
import org.junit.runner.notification.RunListener

/**
 * Turns a test that hangs into a failure that explains itself. A test still running after
 * [STACKS_MS] has every thread's stack logged ([logThreads]), the main thread's first; one still
 * running after [STOP_MS] has them logged again and its process ended, so the orchestrator reports
 * that test as failed and the run goes on. Without it, a hung test holds the whole run until CI
 * stops it, and nothing the run kept is printed. The slowest app test takes under a minute on the
 * emulators. Registered as one of the runner's listeners.
 */
class StuckTestListener : RunListener() {
    private val timer = Executors.newSingleThreadScheduledExecutor { task ->
        Thread(task, "stuck-test-watchdog").apply { isDaemon = true }
    }

    @Volatile
    private var pending: List<ScheduledFuture<*>> = emptyList()

    override fun testStarted(description: Description) {
        val name = description.displayName
        pending = listOf(
            timer.schedule({ logThreads("$name is still running after ${STACKS_MS / 1000} s") }, STACKS_MS, TimeUnit.MILLISECONDS),
            timer.schedule(
                {
                    logThreads("$name is still running after ${STOP_MS / 1000} s; its process is ended so the run goes on")
                    Process.killProcess(Process.myPid())
                },
                STOP_MS,
                TimeUnit.MILLISECONDS,
            ),
        )
    }

    override fun testFinished(description: Description) {
        pending.forEach { it.cancel(false) }
        pending = emptyList()
    }

    private companion object {
        const val STACKS_MS = 120_000L
        const val STOP_MS = 240_000L
    }
}
