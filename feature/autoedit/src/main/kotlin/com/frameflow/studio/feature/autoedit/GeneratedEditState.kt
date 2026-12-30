package com.frameflow.studio.feature.autoedit

/** Where Auto Edit is: looking through the picked media, ready with a plan, or with nothing usable. */
sealed interface AutoEditStage {
    /** [done] of the [total] picked items have been looked through; unreadable ones count as done. */
    data class Looking(val done: Int, val total: Int) : AutoEditStage

    data object Ready : AutoEditStage

    /** None of the picked items can be used: none could be read, or every video is too short. */
    data object NothingReadable : AutoEditStage
}

/** How the edit's music is coming along. */
enum class MusicStatus {
    /** The edit has no music. */
    NONE,

    /** A library track is being rendered on the phone. */
    PREPARING,

    /** A song from the phone is being read for its beat. */
    FINDING_BEAT,
    READY,

    /** The music could not be made or read: the edit goes on without it. */
    FAILED,
}
