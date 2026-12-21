package com.frameflow.studio.core.database

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.frameflow.studio.core.model.ProjectType

/**
 * The project index: what lists need, kept in step with each project's
 * document file. The document on disk is the source of truth.
 */
@Entity(
    tableName = "projects",
    indices = [Index("deletedAt"), Index("updatedAt")],
)
data class ProjectEntity(
    @PrimaryKey val id: String,
    val name: String,
    val type: ProjectType,
    val createdAt: Long,
    val updatedAt: Long,
    val lastOpenedAt: Long?,
    val durationUs: Long,
    val aspectWidth: Int,
    val aspectHeight: Int,
    val clipCount: Int,
    val thumbnailPath: String?,
    val exportedAt: Long?,
    val deletedAt: Long?,
)
