package com.frameflow.studio.core.model

import kotlinx.serialization.Serializable

/** Where the user was in the editor, restored when the project is reopened. */
@Serializable
data class EditorState(
    val playheadUs: Long = 0,
    val selectedClipId: String? = null,
    /** Timeline zoom; 0 shows the whole project. */
    val timelineDpPerSecond: Float = 0f,
)
