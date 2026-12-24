package com.frameflow.studio.core.autoedit.plan

import kotlin.math.min
import kotlinx.serialization.Serializable

/** How strongly a style is applied: clip lengths, transition chance, effect strength and photo zoom (design §6.1). */
@Serializable
enum class Intensity(val clipScale: Float, val transitionScale: Float, val effectScale: Float, val photoZoom: Float) {
    LOW(clipScale = 1.35f, transitionScale = 0.6f, effectScale = 0.6f, photoZoom = 1.08f),
    MEDIUM(clipScale = 1f, transitionScale = 1f, effectScale = 1f, photoZoom = 1.12f),
    HIGH(clipScale = 0.7f, transitionScale = 1.3f, effectScale = 1.3f, photoZoom = 1.18f),
}

/** The chance that a cut in [style] becomes a transition, at most 0.9. */
fun Intensity.chance(style: AutoEditStyle): Float = min(MAX_CHANCE, style.transitionChance * transitionScale)

/** How strongly [effect] shows, at most 1. */
fun Intensity.strength(effect: StyleEffect): Float = min(1f, effect.strength * effectScale)

private const val MAX_CHANCE = 0.9f
