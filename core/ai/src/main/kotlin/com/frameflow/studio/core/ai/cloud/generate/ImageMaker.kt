package com.frameflow.studio.core.ai.cloud.generate

import com.frameflow.studio.core.ai.cloud.CloudOutcome
import com.frameflow.studio.core.ai.cloud.CloudOutput
import com.frameflow.studio.core.ai.cloud.CloudWork
import com.frameflow.studio.core.ai.cloud.StabilityClient
import com.frameflow.studio.core.model.ai.ImageAspect
import com.frameflow.studio.core.model.ai.ImageStyle
import javax.inject.Inject

/** Makes a picture from words. */
interface ImageMaker {
    /**
     * A picture of [prompt] in [aspect], leaving out [negative], in [style] (none when null),
     * written to a file of [work], so it goes with the job unless it is kept.
     */
    suspend fun make(prompt: String, aspect: ImageAspect, negative: String?, style: ImageStyle?, work: CloudWork): CloudOutcome<CloudOutput>
}

/** Stable Image Core, with the person's own Stability AI key: one PNG a request. */
class StabilityImageMaker @Inject constructor(private val client: StabilityClient) : ImageMaker {
    override suspend fun make(prompt: String, aspect: ImageAspect, negative: String?, style: ImageStyle?, work: CloudWork): CloudOutcome<CloudOutput> =
        when (val made = client.generate(prompt, aspect, negative, style, work.newFile(PNG))) {
            is CloudOutcome.Ok -> CloudOutcome.Ok(CloudOutput.FileResult(made.value, PNG_TYPE))
            is CloudOutcome.Failed -> made
        }

    private companion object {
        const val PNG = "png"
        const val PNG_TYPE = "image/png"
    }
}
