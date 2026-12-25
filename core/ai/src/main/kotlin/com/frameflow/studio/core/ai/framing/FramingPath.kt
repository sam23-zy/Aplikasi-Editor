package com.frameflow.studio.core.ai.framing

import com.frameflow.studio.core.model.ClipFraming
import com.frameflow.studio.core.model.Easing
import com.frameflow.studio.core.model.FacePoint
import com.frameflow.studio.core.model.Keyframe
import com.frameflow.studio.core.model.LayerPlacement
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min

/**
 * What smart crop saw in one clip: the face [points] (fractions of the shown picture; null where
 * none was found) at content times [timesUs], for a picture of [pictureAspect] going into a frame
 * of [frameAspect] (both width ÷ height).
 */
data class FollowInput(
    val clipId: String,
    val pictureAspect: Float,
    val frameAspect: Float,
    val timesUs: List<Long>,
    val points: List<FacePoint?>,
)

/** Turns the faces seen in a clip into a placement, with keyframes, that keeps them in the frame. */
object FramingPath {
    /** Faces are put this far down the frame. */
    const val FACE_LINE = 0.4f

    /** The path is smoothed by a Gaussian this wide. */
    const val SIGMA_US = 400_000L
    const val MAX_KEYFRAMES = 30

    /** The first error the simplified path may make (frame fractions); doubled until few enough keyframes. */
    const val START_TOLERANCE = 0.01f

    /**
     * The picture is scaled to cover the frame (`max(p/f, f/p)`, at most [LayerPlacement.MAX_SCALE])
     * and moved to put the followed point in the middle across and at [FACE_LINE] down, without the
     * frame leaving the picture or the centre leaving what a placement allows. Frames with no face
     * take their neighbours' (between them) or the nearest one's (at the ends); the path is smoothed
     * over [SIGMA_US] and simplified (Ramer–Douglas–Peucker, the larger axis error) to at most
     * [MAX_KEYFRAMES] LINEAR keyframes, first and last kept. One sample, or a still path, gives a
     * placement and no keyframes; no face anywhere gives the picture centred.
     */
    fun follow(input: FollowInput): ClipFraming {
        val picture = input.pictureAspect
        val frame = input.frameAspect
        if (!(picture.isFinite() && frame.isFinite() && picture > 0f && frame > 0f)) {
            return ClipFraming(input.clipId, LayerPlacement(), emptyList(), followedFaces = false)
        }
        val scale = max(picture / frame, frame / picture).coerceAtMost(LayerPlacement.MAX_SCALE)
        val centred = LayerPlacement(scale = scale)
        // The picture's size in the frame, in frame fractions, at that scale.
        val width = min(1f, picture / frame) * scale
        val height = min(1f, frame / picture) * scale

        val samples = input.timesUs.zip(input.points)
            .filter { (atUs, _) -> atUs >= 0 }
            .sortedBy { it.first }
            .distinctBy { it.first }
        if (samples.none { it.second != null }) return ClipFraming(input.clipId, centred, emptyList(), followedFaces = false)

        val times = LongArray(samples.size) { samples[it].first }
        val xs = filled(times, samples.map { (_, point) -> point?.let { centre(0.5f - (it.x - 0.5f) * width, width) } })
        val ys = filled(times, samples.map { (_, point) -> point?.let { centre(FACE_LINE - (it.y - 0.5f) * height, height) } })
        if (times.size == 1) return ClipFraming(input.clipId, centred.copy(centerX = xs[0], centerY = ys[0]), emptyList(), followedFaces = true)

        val smoothX = smoothed(times, xs)
        val smoothY = smoothed(times, ys)
        var tolerance = START_TOLERANCE
        var kept = simplified(times, smoothX, smoothY, tolerance)
        while (kept.size > MAX_KEYFRAMES) {
            tolerance *= 2
            kept = simplified(times, smoothX, smoothY, tolerance)
        }
        val first = kept.first()
        val last = kept.last()
        if (kept.size == 2 && abs(smoothX[last] - smoothX[first]) <= START_TOLERANCE && abs(smoothY[last] - smoothY[first]) <= START_TOLERANCE) {
            // A face that hardly moves: one placement, where it is on average.
            return ClipFraming(input.clipId, centred.copy(centerX = smoothX.average().toFloat(), centerY = smoothY.average().toFloat()), emptyList(), true)
        }
        val keyframes = kept.map { Keyframe(times[it], centred.copy(centerX = smoothX[it], centerY = smoothY[it]), Easing.LINEAR) }
        return ClipFraming(input.clipId, keyframes.first().placement, keyframes, followedFaces = true)
    }

    /**
     * [wanted] held where the picture of [size] (frame fractions) still covers the frame, and in the
     * range a placement allows; the middle when it cannot cover it.
     */
    private fun centre(wanted: Float, size: Float): Float {
        val low = max(1f - size / 2, LayerPlacement.MIN_CENTER)
        val high = min(size / 2, LayerPlacement.MAX_CENTER)
        return if (low > high) 0.5f else wanted.coerceIn(low, high)
    }

    /** [values] with each gap filled: in time between two values, held from the nearest at the ends. */
    private fun filled(times: LongArray, values: List<Float?>): FloatArray {
        val known = values.indices.filter { values[it] != null }
        return FloatArray(values.size) { i ->
            values[i] ?: run {
                val before = known.lastOrNull { it < i }
                val after = known.firstOrNull { it > i }
                when {
                    before == null -> values[after!!]!!
                    after == null -> values[before]!!
                    else -> {
                        val t = (times[i] - times[before]).toFloat() / (times[after] - times[before])
                        values[before]!! + (values[after]!! - values[before]!!) * t
                    }
                }
            }
        }
    }

    /** [values] smoothed by a Gaussian of [SIGMA_US] over [times] (ascending), to four sigmas. */
    private fun smoothed(times: LongArray, values: FloatArray): FloatArray {
        val reach = 4 * SIGMA_US
        val out = FloatArray(values.size)
        var from = 0
        for (i in values.indices) {
            while (times[i] - times[from] > reach) from++
            var sum = 0.0
            var weight = 0.0
            var j = from
            while (j < values.size && times[j] - times[i] <= reach) {
                val distance = (times[j] - times[i]).toDouble() / SIGMA_US
                val w = exp(-0.5 * distance * distance)
                sum += w * values[j]
                weight += w
                j++
            }
            out[i] = (sum / weight).toFloat()
        }
        return out
    }

    /** The samples Ramer–Douglas–Peucker keeps at [tolerance], measured on each axis against time. */
    private fun simplified(times: LongArray, xs: FloatArray, ys: FloatArray, tolerance: Float): List<Int> {
        val keep = BooleanArray(times.size)
        keep[0] = true
        keep[times.size - 1] = true
        val spans = ArrayDeque<Pair<Int, Int>>()
        spans += 0 to times.size - 1
        while (spans.isNotEmpty()) {
            val (a, b) = spans.removeLast()
            if (b - a < 2) continue
            var worst = -1
            var worstError = 0f
            for (i in a + 1 until b) {
                val t = (times[i] - times[a]).toFloat() / (times[b] - times[a])
                val error = max(abs(xs[i] - (xs[a] + (xs[b] - xs[a]) * t)), abs(ys[i] - (ys[a] + (ys[b] - ys[a]) * t)))
                if (error > worstError) {
                    worstError = error
                    worst = i
                }
            }
            if (worstError > tolerance) {
                keep[worst] = true
                spans += a to worst
                spans += worst to b
            }
        }
        return keep.indices.filter { keep[it] }
    }
}
