package com.frameflow.studio.core.media.analysis

import android.content.Context
import androidx.core.net.toUri
import com.frameflow.studio.core.autoedit.analysis.AnalysisSample
import com.frameflow.studio.core.autoedit.analysis.FrameMeasure
import com.frameflow.studio.core.autoedit.analysis.LoudnessMeter
import com.frameflow.studio.core.autoedit.analysis.MediaAnalysis
import com.frameflow.studio.core.autoedit.analysis.SampleTimes
import com.frameflow.studio.core.autoedit.analysis.ShotBoundaries
import com.frameflow.studio.core.autoedit.analysis.TimedFrame
import com.frameflow.studio.core.common.IoDispatcher
import com.frameflow.studio.core.media.analysis.FrameSampler.Companion.toIntFrame
import com.frameflow.studio.core.media.audio.PcmDecoder
import com.frameflow.studio.core.media.thumbnail.MediaBitmaps
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaKind
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/** Measures picked videos and photos for Auto Edit (design §4): pixels and sound, nothing more. */
interface MediaAnalyzer {
    /** What [asset] shows and sounds like; null when it cannot be read. */
    suspend fun analyze(asset: MediaAsset): MediaAnalysis?

    /**
     * Every one of [assets], by id, a few at a time; [onProgress] hears how many are done, in
     * order, from 0. An item that cannot be read is null and never stops the rest.
     */
    suspend fun analyzeAll(assets: List<MediaAsset>, onProgress: (done: Int, total: Int) -> Unit): Map<String, MediaAnalysis?>
}

/**
 * Samples key frames at 160 px, each with a partner 120 ms on, plus exact frames where key frames
 * are far apart; finds shot boundaries in the series of both; measures the sound's loudness for
 * the first 10 minutes. Motion compares a sample and its partner area-averaged to 64 px; both are
 * read at 160 px, through the same scaling, so a still picture full of detail reads as still. A
 * photo is one decode at 160 px. Analyses are kept in the [cache]; cancelling stops between frames.
 */
class RetrieverMediaAnalyzer @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val sampler: FrameSampler,
    private val cache: AnalysisCache,
    @param:IoDispatcher private val io: CoroutineDispatcher,
) : MediaAnalyzer {
    private val decoder = PcmDecoder(context)

    override suspend fun analyze(asset: MediaAsset): MediaAnalysis? = withContext(io) {
        val key = cache.keyOf(asset)
        cache.get(key) ?: measure(asset)?.also { cache.put(key, it) }
    }

    override suspend fun analyzeAll(assets: List<MediaAsset>, onProgress: (done: Int, total: Int) -> Unit): Map<String, MediaAnalysis?> =
        coroutineScope {
            val total = assets.size
            val done = AtomicInteger()
            val told = Mutex()
            val lanes = Semaphore(AT_A_TIME)
            onProgress(0, total)
            val analyses = assets.map { asset ->
                async {
                    lanes.withPermit { analyze(asset) }.also { told.withLock { onProgress(done.incrementAndGet(), total) } }
                }
            }.awaitAll()
            assets.indices.associate { assets[it].id to analyses[it] }
        }

    private suspend fun measure(asset: MediaAsset): MediaAnalysis? = when (asset.kind) {
        MediaKind.IMAGE -> photo(asset)
        MediaKind.VIDEO -> video(asset)
        MediaKind.AUDIO -> null
    }

    private fun photo(asset: MediaAsset): MediaAnalysis? {
        val frame = MediaBitmaps.photo(context, asset.uri.toUri(), KEY_WIDTH_PX, rotationDegrees = 0)?.toIntFrame() ?: return null
        val metrics = FrameMeasure.measure(frame.argb, frame.width, frame.height)
        return MediaAnalysis(durationUs = 0, samples = listOf(AnalysisSample(0, metrics, motion = 0f)))
    }

    private suspend fun video(asset: MediaAsset): MediaAnalysis? {
        val durationUs = asset.durationUs
        val times = SampleTimes.choose(sampler.keyFrameTimes(asset.uri), durationUs)
        val samples = ArrayList<AnalysisSample>(times.size)
        val series = ArrayList<TimedFrame>(times.size * 2)
        val reader = try {
            sampler.open(asset.uri)
        } catch (e: IOException) {
            return null
        }
        reader.use {
            for (time in times) {
                currentCoroutineContext().ensureActive()
                val frame = (if (time.keyFrame) reader.keyFrame(time.atUs, KEY_WIDTH_PX) else reader.exactFrame(time.atUs, KEY_WIDTH_PX))
                    ?: continue
                val metrics = FrameMeasure.measure(frame.argb, frame.width, frame.height)
                series += TimedFrame(time.atUs, metrics)
                currentCoroutineContext().ensureActive()
                val partnerUs = partnerOf(time.atUs, durationUs)
                val partner = reader.exactFrame(partnerUs, KEY_WIDTH_PX)
                val motion = if (partner == null) {
                    0f
                } else {
                    series += TimedFrame(partnerUs, FrameMeasure.measure(partner.argb, partner.width, partner.height))
                    motionOf(frame, partner)
                }
                samples += AnalysisSample(time.atUs, metrics, motion)
            }
        }
        if (samples.isEmpty()) return null
        return MediaAnalysis(
            durationUs = durationUs,
            frameRate = asset.frameRate,
            samples = samples,
            boundariesUs = ShotBoundaries.find(series),
            loudnessDb = loudness(asset),
        )
    }

    /** 250 ms windows of the sound's loudness for its first 10 minutes; empty without sound. */
    private suspend fun loudness(asset: MediaAsset): List<Float> {
        val meter = LoudnessMeter()
        val result = decoder.decode(asset.uri.toUri(), fromUs = 0, toUs = LoudnessMeter.LIMIT_US) { samples, count, rate, channels ->
            meter.add(samples, count, rate, channels)
        }
        return if (result == PcmDecoder.Result.DECODED) meter.finish() else emptyList()
    }

    /** How much [a] and [b] differ, both area-averaged to fit a [MOTION_PX] square. */
    private fun motionOf(a: IntFrame, b: IntFrame): Float {
        val scale = MOTION_PX.toFloat() / maxOf(a.width, a.height)
        val width = (a.width * scale).roundToInt().coerceIn(1, MOTION_PX)
        val height = (a.height * scale).roundToInt().coerceIn(1, MOTION_PX)
        return FrameMeasure.motion(
            FrameMeasure.luma(a.argb, a.width, a.height, width, height),
            FrameMeasure.luma(b.argb, b.width, b.height, width, height),
        )
    }

    /** 120 ms on, or back when that is past the end. */
    private fun partnerOf(atUs: Long, durationUs: Long): Long {
        val after = atUs + SampleTimes.PARTNER_US
        return if (durationUs <= 0 || after < durationUs) after else (atUs - SampleTimes.PARTNER_US).coerceAtLeast(0)
    }

    private companion object {
        const val AT_A_TIME = 2
        const val KEY_WIDTH_PX = 160
        const val MOTION_PX = 64
    }
}
