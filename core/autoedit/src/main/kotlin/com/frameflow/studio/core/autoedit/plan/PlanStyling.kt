package com.frameflow.studio.core.autoedit.plan

import com.frameflow.studio.core.autoedit.analysis.AnalysisSample
import com.frameflow.studio.core.autoedit.music.synth.Rng
import com.frameflow.studio.core.model.Adjustments
import com.frameflow.studio.core.model.ColorGrade
import com.frameflow.studio.core.model.EffectChoice
import com.frameflow.studio.core.model.FilterChoice
import com.frameflow.studio.core.model.Keyframe
import com.frameflow.studio.core.model.LayerPlacement
import com.frameflow.studio.core.model.MediaAsset
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** How each clip looks (design §6.3 steps 7–10): its framing, photo motion, colour and effects. */
internal object PlanStyling {
    private const val FILL_LIMIT = 1.67f
    private const val MAX_DRIFT = 0.03f
    private const val DARK = 0.35f
    private const val BRIGHT = 0.7f
    private const val FLAT = 0.12f
    private const val DULL = 0.15f

    /**
     * The placement scale that fills the canvas when the picture's shape is within ×1.67 of it
     * (its cover scale, since the picture is first fitted inside the frame), else 1: it fits.
     */
    fun fillScale(asset: MediaAsset, canvasAspect: Float): Float {
        if (asset.displayWidth <= 0 || asset.displayHeight <= 0) return 1f
        val ratio = asset.displayWidth.toFloat() / asset.displayHeight / canvasAspect
        val cover = max(ratio, 1f / ratio)
        return if (cover <= FILL_LIMIT) cover else 1f
    }

    /**
     * A photo's slow push in ([zoomIn]) or out over [lengthUs]: from its fill scale to that ×
     * [zoom], or back, with Smooth easing. Only the zoomed keyframe drifts, by up to
     * min(0.03, (zoom − 1)/2) of the frame in a direction drawn from [rng], so the picture still
     * covers the frame.
     */
    fun photoMotion(lengthUs: Long, fill: Float, zoom: Float, zoomIn: Boolean, rng: Rng): List<Keyframe> {
        val angle = rng.nextDouble() * 2 * PI
        val drift = min(MAX_DRIFT, (zoom - 1f) / 2f)
        val still = LayerPlacement(scale = fill)
        val zoomed = LayerPlacement(
            centerX = 0.5f + drift * cos(angle).toFloat(),
            centerY = 0.5f + drift * sin(angle).toFloat(),
            scale = fill * zoom,
        )
        val (from, to) = if (zoomIn) still to zoomed else zoomed to still
        return listOf(Keyframe(0, from), Keyframe(lengthUs, to))
    }

    /**
     * The style's look, plus the [correction] measured from the [samples] the clip shows; Minimal
     * and Memories keep their colours as they are.
     */
    fun grade(style: AutoEditStyle, samples: List<AnalysisSample>): ColorGrade {
        val look = FilterChoice.builtin(style.look, style.lookStrength)
        val correction = correction(samples)
        val keepsColour = style == AutoEditStyle.MINIMAL || style == AutoEditStyle.MEMORIES
        return ColorGrade(adjustments = if (keepsColour) correction.copy(saturation = 0f) else correction, filter = look)
    }

    /**
     * A basic correction measured from [samples]: dark footage is lifted and bright footage
     * lowered, flat footage gains contrast, and dull footage a little saturation. None for none.
     */
    fun correction(samples: List<AnalysisSample>): Adjustments {
        if (samples.isEmpty()) return Adjustments()
        val luma = samples.map { it.metrics.meanLuma }.average().toFloat()
        val contrast = samples.map { it.metrics.contrast }.average().toFloat()
        val colour = samples.map { it.metrics.colourfulness }.average().toFloat()
        val exposure = when {
            luma < DARK -> min(0.6f, (0.45f - luma) * 1.5f)
            luma > BRIGHT -> max(-0.4f, -(luma - 0.6f) * 1.2f)
            else -> 0f
        }
        val lift = if (contrast < FLAT) min(0.3f, (0.18f - contrast) * 2f) else 0f
        return Adjustments(exposure = exposure, contrast = lift, saturation = if (colour < DULL) 0.1f else 0f)
    }

    /** The style's effect at this intensity, on every clip or only on one starting at an accent. */
    fun effects(style: AutoEditStyle, intensity: Intensity, accent: Boolean): List<EffectChoice> {
        val effect = style.effect ?: return emptyList()
        if (effect.accentsOnly && !accent) return emptyList()
        return listOf(EffectChoice(effect.kind, intensity.strength(effect)))
    }

    /** The samples inside [startUs]..[endUs], or the nearest one when none is. */
    fun samplesIn(samples: List<AnalysisSample>, startUs: Long, endUs: Long): List<AnalysisSample> {
        val inside = samples.filter { it.atUs in startUs until endUs }
        if (inside.isNotEmpty() || samples.isEmpty()) return inside
        val middle = (startUs + endUs) / 2
        return listOf(samples.minBy { abs(it.atUs - middle) })
    }
}
