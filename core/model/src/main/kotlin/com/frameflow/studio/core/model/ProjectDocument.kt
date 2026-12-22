package com.frameflow.studio.core.model

import kotlinx.serialization.Serializable

/** The full, persisted content of one project. */
@Serializable
data class ProjectDocument(
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    val id: String,
    val name: String,
    val type: ProjectType,
    val canvas: Canvas,
    val assets: List<MediaAsset> = emptyList(),
    val timeline: Timeline = Timeline(),
    /** A photo project's edits; empty for video projects. */
    val photo: PhotoEdit = PhotoEdit(),
    val editorState: EditorState = EditorState(),
    val createdAtMillis: Long,
    val updatedAtMillis: Long,
) {
    fun asset(id: String): MediaAsset? = assets.firstOrNull { it.id == id }

    val durationUs: Long get() = timeline.durationUs

    val clipCount: Int get() = timeline.tracks.sumOf { it.clips.size }

    companion object {
        const val CURRENT_SCHEMA_VERSION = 1
    }
}
