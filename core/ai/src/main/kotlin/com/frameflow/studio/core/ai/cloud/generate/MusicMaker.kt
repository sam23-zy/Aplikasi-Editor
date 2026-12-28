package com.frameflow.studio.core.ai.cloud.generate

import com.frameflow.studio.core.ai.cloud.CloudOutcome
import com.frameflow.studio.core.ai.cloud.CloudOutput
import com.frameflow.studio.core.ai.cloud.CloudWork
import com.frameflow.studio.core.ai.cloud.StabilityClient
import javax.inject.Inject

/** Music from words, made by a cloud provider with the person's own key. */
interface MusicMaker {
    /** [seconds] of music as [prompt] describes it, as an MP3 (`audio/mpeg`) in [work]'s own file. */
    suspend fun make(prompt: String, seconds: Int, work: CloudWork): CloudOutcome<CloudOutput>
}

/** Stable Audio 2.5, through Stability AI. */
class StabilityMusicMaker @Inject constructor(private val client: StabilityClient) : MusicMaker {
    override suspend fun make(prompt: String, seconds: Int, work: CloudWork): CloudOutcome<CloudOutput> =
        when (val made = client.music(prompt, seconds, work.newFile(MP3))) {
            is CloudOutcome.Ok -> CloudOutcome.Ok(CloudOutput.FileResult(made.value, MPEG))
            is CloudOutcome.Failed -> made
        }

    private companion object {
        const val MP3 = "mp3"
        const val MPEG = "audio/mpeg"
    }
}
