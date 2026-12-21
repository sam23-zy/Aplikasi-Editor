package com.frameflow.studio.core.model

/** What lists need to know about a project, without loading its document. */
data class ProjectSummary(
    val id: String,
    val name: String,
    val type: ProjectType,
    val createdAtMillis: Long,
    val updatedAtMillis: Long,
    val lastOpenedAtMillis: Long?,
    val durationUs: Long,
    val aspectRatio: AspectRatio,
    val clipCount: Int,
    val thumbnailPath: String?,
    val exportedAtMillis: Long?,
    val deletedAtMillis: Long?,
) {
    /** A project stays a draft until it has been exported once. */
    val isDraft: Boolean get() = exportedAtMillis == null
}

enum class ProjectSort { LAST_EDITED, NAME, CREATED, DURATION }

enum class ProjectFilter { ALL, VIDEO, PHOTO, DRAFTS }
