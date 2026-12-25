package com.frameflow.studio.core.ai.mlkit

import com.google.android.gms.tasks.Task
import java.util.concurrent.Executor
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine

/** Runs listeners on the thread that completes the task. */
private val Direct = Executor { it.run() }

/**
 * Waits for the task: its result, or its failure thrown. Cancelling the coroutine stops the wait,
 * not the task.
 */
suspend fun <T> Task<T>.awaitResult(): T = suspendCancellableCoroutine { continuation ->
    addOnCompleteListener(Direct) { task ->
        val failure = task.exception
        when {
            failure != null -> continuation.resumeWithException(failure)
            task.isCanceled -> continuation.cancel()
            else -> continuation.resume(task.result)
        }
    }
}
