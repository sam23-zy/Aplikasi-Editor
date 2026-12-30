package com.frameflow.studio.core.ai.autoedit

/** Where an Auto Edit run has got to, as the Working screen shows it (design §9). */
sealed interface RunStage {
    /** Writing the clips' pictures and sound: [done] of [total] clips. */
    data class Preparing(val done: Int, val total: Int) : RunStage

    /** Downloading Gemini Nano first, [progress] from 0 to 1. */
    data class Downloading(val progress: Float) : RunStage

    /** Sending the request to Gemini: [sent] of [total] bytes. */
    data class Sending(val sent: Long, val total: Long) : RunStage

    /** Gemini Nano looking at the pictures: [done] of [total]. */
    data class Looking(val done: Int, val total: Int) : RunStage

    /** Waiting for the AI's edit, since [sinceMillis] by the app's clock. */
    data class Thinking(val sinceMillis: Long) : RunStage
}
