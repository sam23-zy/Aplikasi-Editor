package com.frameflow.studio.core.model

internal fun video(
    id: String,
    durationUs: Long,
    width: Int = 1920,
    height: Int = 1080,
    rotation: Int = 0,
    hasAudio: Boolean = false,
) = MediaAsset(
    id = id,
    uri = "content://media/external/video/media/$id",
    kind = MediaKind.VIDEO,
    displayName = "$id.mp4",
    mimeType = "video/mp4",
    durationUs = durationUs,
    width = width,
    height = height,
    rotationDegrees = rotation,
    hasAudio = hasAudio,
)

internal fun image(id: String, width: Int = 3000, height: Int = 4000) = MediaAsset(
    id = id,
    uri = "content://media/external/images/media/$id",
    kind = MediaKind.IMAGE,
    displayName = "$id.jpg",
    mimeType = "image/jpeg",
    width = width,
    height = height,
)

internal fun audio(id: String, durationUs: Long) = MediaAsset(
    id = id,
    uri = "content://media/external/audio/media/$id",
    kind = MediaKind.AUDIO,
    displayName = "$id.m4a",
    mimeType = "audio/mp4",
    durationUs = durationUs,
    hasAudio = true,
)

internal class SequentialIds(private val prefix: String = "id") {
    private var next = 1
    fun newId(): String = "$prefix${next++}"
}

internal fun emptyDocument(type: ProjectType = ProjectType.VIDEO) = ProjectDocument(
    id = "p1",
    name = "Trip",
    type = type,
    canvas = Canvas(AspectRatio.Portrait9x16, ResolutionPreset.P1080, frameRate = 30),
    createdAtMillis = 1_000,
    updatedAtMillis = 1_000,
)
