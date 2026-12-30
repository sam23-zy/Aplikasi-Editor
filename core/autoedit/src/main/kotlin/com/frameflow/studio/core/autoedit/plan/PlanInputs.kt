package com.frameflow.studio.core.autoedit.plan

import com.frameflow.studio.core.autoedit.analysis.MediaAnalysis
import com.frameflow.studio.core.autoedit.beat.BeatGrid
import com.frameflow.studio.core.model.MediaAsset
import kotlin.math.roundToLong

/** A picked video or photo, with what analysis measured: null when the file could not be read. */
data class PlanItem(val asset: MediaAsset, val analysis: MediaAnalysis?)

/** The edit's music: its asset, its beats, and where in the file the edit starts. */
data class PlanMusic(val asset: MediaAsset, val grid: BeatGrid, val startUs: Long)

enum class LeftOutReason { UNREADABLE, TOO_SHORT, NO_ROOM }

data class LeftOut(val assetId: String, val reason: LeftOutReason)

/** The source footage a run of [runUs] on the timeline plays at [speed]. */
internal fun sourceUs(runUs: Long, speed: Float): Long = (runUs * speed.toDouble()).roundToLong()

internal const val MIN_RUN_US = 400_000L
