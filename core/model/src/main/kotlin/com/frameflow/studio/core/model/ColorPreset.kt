package com.frameflow.studio.core.model

import kotlinx.serialization.Serializable

/** A whole colour grade the user saved under a name, to apply to other photos and clips. */
@Serializable
data class ColorPreset(
    val id: String,
    val name: String,
    val grade: ColorGrade,
    val savedAtMillis: Long,
)
