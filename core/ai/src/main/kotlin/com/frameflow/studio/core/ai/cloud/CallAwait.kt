package com.frameflow.studio.core.ai.cloud

import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Response

private const val CLEAN_UP_WAIT_MILLIS = 10_000L

/**
 * Runs the call and gives what [read] makes of its response; [read] runs on OkHttp's thread, with
 * the response closed after it. Cancelling the coroutine cancels the call and then waits (briefly)
 * for [read] to finish, so a file it was writing is gone before the caller goes on.
 */
internal suspend fun <T> Call.await(read: (Response) -> T): T {
    val done = CompletableDeferred<T>()
    enqueue(
        object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                done.completeExceptionally(e)
            }

            override fun onResponse(call: Call, response: Response) {
                try {
                    done.complete(response.use(read))
                } catch (e: Throwable) {
                    done.completeExceptionally(e)
                }
            }
        },
    )
    try {
        return done.await()
    } catch (e: CancellationException) {
        cancel()
        withContext(NonCancellable) { withTimeoutOrNull(CLEAN_UP_WAIT_MILLIS) { done.join() } }
        throw e
    }
}
