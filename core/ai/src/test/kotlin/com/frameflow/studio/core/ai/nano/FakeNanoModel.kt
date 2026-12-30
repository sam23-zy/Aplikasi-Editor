package com.frameflow.studio.core.ai.nano

import com.frameflow.studio.core.model.ai.EngineState

/**
 * A scripted Gemini Nano: it is in [state], has [limit] tokens and counts a prompt with
 * [tokenCount]. Each picture takes the next of [describes] (then [described] by default), the plan
 * gets [plan], and a download reports [downloadProgress] and ends with [downloadError]. Every call is
 * recorded: [pictures] holds each describe's prompt and JPEG size, [planPrompts] and [counted] the
 * prompts planned and counted.
 */
internal class FakeNanoModel : NanoModel {
    var state = EngineState.READY
    var limit: Int? = 4_000
    var tokenCount: (String) -> Int? = { it.length / 4 }
    val describes = ArrayDeque<NanoReply>()
    var described: NanoReply = NanoReply.Text("""{"d": "a picture", "s": 5}""", cutShort = false)
    var plan: NanoReply = NanoReply.Text("1 0 2", cutShort = false)
    var downloadProgress = listOf(0.5f, 1f)
    var downloadError: NanoError? = null

    val pictures = mutableListOf<Pair<String, Int>>()
    val planPrompts = mutableListOf<String>()
    val counted = mutableListOf<String>()
    var downloads = 0
        private set

    override suspend fun status(): EngineState = state

    override suspend fun download(onProgress: (Float) -> Unit): NanoError? {
        downloads++
        downloadProgress.forEach(onProgress)
        if (downloadError == null) state = EngineState.READY
        return downloadError
    }

    override suspend fun tokenLimit(): Int? = limit

    override suspend fun countTokens(prompt: String): Int? {
        counted += prompt
        return tokenCount(prompt)
    }

    override suspend fun describe(jpeg: ByteArray, prompt: String): NanoReply {
        pictures += prompt to jpeg.size
        return describes.removeFirstOrNull() ?: described
    }

    override suspend fun plan(prompt: String): NanoReply {
        planPrompts += prompt
        return plan
    }
}
