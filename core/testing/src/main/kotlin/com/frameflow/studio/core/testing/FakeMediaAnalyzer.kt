package com.frameflow.studio.core.testing

import com.frameflow.studio.core.autoedit.analysis.AnalysisSample
import com.frameflow.studio.core.autoedit.analysis.FrameMetrics
import com.frameflow.studio.core.autoedit.analysis.MediaAnalysis
import com.frameflow.studio.core.media.analysis.MediaAnalyzer
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaKind
import kotlinx.coroutines.CompletableDeferred

/**
 * Gives the analyses in [analyses] by asset id (null for an unreadable one), else an even analysis
 * of the asset ([evenAnalysis]); [analyzed] lists the ids asked for, in order. While [gate] is set,
 * every analysis waits for it, so a test can watch progress and cancel part of the way.
 */
class FakeMediaAnalyzer : MediaAnalyzer {
    val analyses = mutableMapOf<String, MediaAnalysis?>()
    val analyzed = mutableListOf<String>()
    var gate: CompletableDeferred<Unit>? = null

    override suspend fun analyze(asset: MediaAsset): MediaAnalysis? {
        analyzed += asset.id
        gate?.await()
        return if (asset.id in analyses) analyses[asset.id] else evenAnalysis(asset)
    }

    override suspend fun analyzeAll(assets: List<MediaAsset>, onProgress: (done: Int, total: Int) -> Unit): Map<String, MediaAnalysis?> {
        onProgress(0, assets.size)
        val results = LinkedHashMap<String, MediaAnalysis?>()
        assets.forEachIndexed { index, asset ->
            results[asset.id] = analyze(asset)
            onProgress(index + 1, assets.size)
        }
        return results
    }

    companion object {
        /** Unremarkable footage: a sample every second, mid grey, a little motion, no shot change, sound at −20 dBFS. */
        fun evenAnalysis(asset: MediaAsset): MediaAnalysis {
            val metrics = FrameMetrics(
                meanLuma = 0.5f,
                contrast = 0.2f,
                sharpness = 0.02f,
                colourfulness = 0.3f,
                clipped = 0f,
                lumaHistogram = List(16) { if (it == 8) 1f else 0f },
                hueHistogram = List(12) { 1f / 12 },
            )
            if (asset.kind == MediaKind.IMAGE) return MediaAnalysis(durationUs = 0, samples = listOf(AnalysisSample(0, metrics, 0f)))
            val durationUs = asset.durationUs.coerceAtLeast(1)
            return MediaAnalysis(
                durationUs = durationUs,
                frameRate = asset.frameRate,
                samples = (0 until durationUs step 1_000_000L).map { AnalysisSample(it, metrics, motion = 0.3f) },
                loudnessDb = List(((durationUs + 249_999) / 250_000).toInt()) { -20f },
            )
        }
    }
}
