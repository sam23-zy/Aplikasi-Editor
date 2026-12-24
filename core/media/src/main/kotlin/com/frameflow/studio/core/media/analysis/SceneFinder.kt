package com.frameflow.studio.core.media.analysis

import com.frameflow.studio.core.autoedit.analysis.FrameMeasure
import com.frameflow.studio.core.autoedit.analysis.FrameMetrics
import com.frameflow.studio.core.autoedit.analysis.FrameProbe
import com.frameflow.studio.core.autoedit.analysis.SampleTimes
import com.frameflow.studio.core.autoedit.analysis.SceneCuts
import com.frameflow.studio.core.autoedit.analysis.TimedFrame
import com.frameflow.studio.core.common.IoDispatcher
import com.frameflow.studio.core.media.files.MediaLocator
import com.frameflow.studio.core.model.MediaAsset
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

/** Finds where a video's shots change, to the frame, by comparing frames on the phone. */
interface SceneFinder {
    /**
     * The cut times in [fromUs]..[toUs] of [asset]'s source, in order, each the first frame of a
     * new shot. [onProgress] hears 0..1. Throws [IOException] when the video cannot be read;
     * cancelling stops it between frames.
     */
    suspend fun find(asset: MediaAsset, projectId: String, fromUs: Long, toUs: Long, onProgress: (Float) -> Unit): List<Long>
}

/**
 * Reads a coarse series at 64 px (the key frames in the range and a frame every 0.5 s, each with
 * a partner 120 ms on), then bisects each candidate with exact frames ([SceneCuts]). The coarse
 * pass is the first 70% of the progress.
 */
class RetrieverSceneFinder @Inject constructor(
    private val sampler: FrameSampler,
    private val locator: MediaLocator,
    @param:IoDispatcher private val io: CoroutineDispatcher,
) : SceneFinder {

    override suspend fun find(asset: MediaAsset, projectId: String, fromUs: Long, toUs: Long, onProgress: (Float) -> Unit): List<Long> =
        withContext(io) {
            val uri = locator.uriOf(asset, projectId)
            val fps = (asset.frameRate?.takeIf { it > 0f } ?: DEFAULT_FPS).toDouble()
            val keyFrames = sampler.keyFrameTimes(uri)
            val times = SceneCuts.coarseTimes(fromUs, toUs, keyFrames)
            val keySet = keyFrames.toHashSet()
            sampler.open(uri).use { reader ->
                val series = ArrayList<TimedFrame>(times.size * 2)
                times.forEachIndexed { done, atUs ->
                    ensureActive()
                    val frame = if (atUs in keySet) reader.keyFrame(atUs, WIDTH_PX) else reader.exactFrame(atUs, WIDTH_PX)
                    frame?.let { series += TimedFrame(atUs, it.metrics()) }
                    ensureActive()
                    val partnerUs = atUs + SampleTimes.PARTNER_US
                    if (partnerUs < toUs) reader.exactFrame(partnerUs, WIDTH_PX)?.let { series += TimedFrame(partnerUs, it.metrics()) }
                    onProgress(COARSE_SHARE * (done + 1) / times.size)
                }
                if (times.isNotEmpty() && series.isEmpty()) throw IOException("No frame of ${asset.id} could be read")
                val probe = FrameProbe { index -> reader.exactFrame(SceneCuts.timeOf(index, fps), WIDTH_PX)?.metrics() }
                val cuts = SceneCuts.find(
                    series = series,
                    fps = fps,
                    probe = probe,
                    onProgress = { onProgress(COARSE_SHARE + (1 - COARSE_SHARE) * it) },
                    isActive = { isActive },
                )
                ensureActive()
                cuts.filter { it > fromUs && it < toUs }
            }
        }

    private fun IntFrame.metrics(): FrameMetrics = FrameMeasure.measure(argb, width, height)

    private companion object {
        const val WIDTH_PX = 64
        const val DEFAULT_FPS = 30f
        const val COARSE_SHARE = 0.7f
    }
}
