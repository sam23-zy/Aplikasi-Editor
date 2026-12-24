package com.frameflow.studio.core.ai.speech

import com.frameflow.studio.core.model.AspectRatio
import com.frameflow.studio.core.model.Canvas
import com.frameflow.studio.core.model.Clip
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.ProjectDocument
import com.frameflow.studio.core.model.ProjectType
import com.frameflow.studio.core.model.ResolutionPreset
import com.frameflow.studio.core.model.Timeline
import com.frameflow.studio.core.model.Track
import com.frameflow.studio.core.model.TrackKind

internal fun talkingVideo(id: String, hasAudio: Boolean = true, durationUs: Long = 60_000_000) = MediaAsset(
    id = id,
    uri = "content://media/external/video/media/$id",
    kind = MediaKind.VIDEO,
    displayName = "$id.mp4",
    mimeType = "video/mp4",
    durationUs = durationUs,
    width = 1080,
    height = 1920,
    hasAudio = hasAudio,
)

internal fun sound(id: String, uri: String, durationUs: Long = 60_000_000) = MediaAsset(
    id = id,
    uri = uri,
    kind = MediaKind.AUDIO,
    displayName = "$id.m4a",
    mimeType = "audio/mp4",
    durationUs = durationUs,
    hasAudio = true,
)

internal fun clip(id: String, assetId: String, startUs: Long, sourceStartUs: Long = 0, sourceEndUs: Long, speed: Float = 1f, volume: Float = 1f) =
    Clip(id = id, assetId = assetId, startUs = startUs, sourceStartUs = sourceStartUs, sourceEndUs = sourceEndUs, speed = speed, volume = volume)

internal fun track(id: String, kind: TrackKind, vararg clips: Clip, muted: Boolean = false, hidden: Boolean = false) =
    Track(id = id, kind = kind, clips = clips.toList(), muted = muted, hidden = hidden)

internal fun talk(assets: List<MediaAsset>, vararg tracks: Track) = ProjectDocument(
    id = "p1",
    name = "Talk",
    type = ProjectType.VIDEO,
    canvas = Canvas(AspectRatio.Portrait9x16, ResolutionPreset.P1080, frameRate = 30),
    assets = assets,
    timeline = Timeline(tracks.toList()),
    createdAtMillis = 1_000,
    updatedAtMillis = 1_000,
)

/** [text] heard from [startMs] to [endMs] on the timeline. */
internal fun word(text: String, startMs: Long, endMs: Long) = com.frameflow.studio.core.ai.engine.HeardWord(text, startMs * 1000, endMs * 1000)
