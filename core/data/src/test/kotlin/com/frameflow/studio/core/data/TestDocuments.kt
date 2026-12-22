package com.frameflow.studio.core.data

import com.frameflow.studio.core.model.AspectRatio
import com.frameflow.studio.core.model.Canvas
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.ProjectDocument
import com.frameflow.studio.core.model.ProjectType
import com.frameflow.studio.core.model.ResolutionPreset

internal fun testDocument(
    id: String = "p1",
    name: String = "Trip",
    updatedAt: Long = 1_000,
    type: ProjectType = ProjectType.VIDEO,
) = ProjectDocument(
    id = id,
    name = name,
    type = type,
    canvas = Canvas(AspectRatio.Portrait9x16, ResolutionPreset.P1080, frameRate = 30),
    createdAtMillis = 1_000,
    updatedAtMillis = updatedAt,
)

internal fun testVideo(id: String, durationUs: Long = 5_000_000, uri: String = "content://media/external/video/media/$id") =
    MediaAsset(
        id = id,
        uri = uri,
        kind = MediaKind.VIDEO,
        displayName = "$id.mp4",
        mimeType = "video/mp4",
        durationUs = durationUs,
        width = 1920,
        height = 1080,
    )

internal fun testImage(id: String, uri: String = "content://media/external/images/media/$id") = MediaAsset(
    id = id,
    uri = uri,
    kind = MediaKind.IMAGE,
    displayName = "$id.jpg",
    mimeType = "image/jpeg",
    width = 3000,
    height = 4000,
)

internal fun testAudio(id: String, durationUs: Long = 60_000_000, uri: String = "content://media/external/audio/media/$id") = MediaAsset(
    id = id,
    uri = uri,
    kind = MediaKind.AUDIO,
    displayName = "$id.m4a",
    mimeType = "audio/mp4",
    durationUs = durationUs,
    hasAudio = true,
)
