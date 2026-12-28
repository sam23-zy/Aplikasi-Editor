package com.frameflow.studio.core.testing

import com.frameflow.studio.core.ai.cloud.CloudOutcome
import com.frameflow.studio.core.ai.cloud.CloudOutput
import com.frameflow.studio.core.ai.cloud.CloudWork
import com.frameflow.studio.core.ai.cloud.generate.MusicMaker
import kotlinx.coroutines.CompletableDeferred

/** One piece of music [FakeMusicMaker] was asked for. */
data class MusicCall(val prompt: String, val seconds: Int)

/**
 * Answers each request with a few bytes standing for an MP3, written through the job, or with
 * [outcome] when it is set. While [gate] is set, it waits for it first.
 */
class FakeMusicMaker : MusicMaker {
    var outcome: CloudOutcome<CloudOutput>? = null
    var gate: CompletableDeferred<Unit>? = null
    val calls = mutableListOf<MusicCall>()

    override suspend fun make(prompt: String, seconds: Int, work: CloudWork): CloudOutcome<CloudOutput> {
        calls += MusicCall(prompt, seconds)
        gate?.await()
        outcome?.let { return it }
        val file = work.newFile("mp3")
        file.writeBytes(byteArrayOf(0x49, 0x44, 0x33, 0x04))
        return CloudOutcome.Ok(CloudOutput.FileResult(file, "audio/mpeg"))
    }
}
