package com.frameflow.studio.core.autoedit.plan

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** The Music row: a library track, a song from the phone, or none. */
@Serializable
sealed interface MusicChoice {
    @Serializable
    @SerialName("library")
    data class Library(val trackId: String) : MusicChoice

    @Serializable
    @SerialName("phone")
    data class Phone(val uri: String, val name: String) : MusicChoice

    @Serializable
    @SerialName("none")
    data object None : MusicChoice
}
