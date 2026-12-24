package com.frameflow.studio.core.model

import kotlin.math.abs
import kotlin.math.roundToInt

private val TEMPLATE_ID = Regex("^[a-z0-9-]{1,64}$")

/** Small enough to forgive a float written by hand, too small to change a cut. */
private const val BEAT_TOLERANCE = 1e-3f

/**
 * Whether the app can fill this template: a known version, a lowercase id, a name of 1 to 60
 * characters, a tempo of 40 to 240, 1 to 16 slots with at least one for the person's media, and
 * slots, texts, overlays, sounds and music each within their limits (section 9 of the Phase 5
 * design).
 */
val Template.isValid: Boolean
    get() {
        val length = beats
        return version in 1..Template.VERSION &&
            TEMPLATE_ID.matches(id) &&
            name.trim().length in 1..Template.MAX_NAME &&
            tempoBpm.isFinite() && tempoBpm in Template.MIN_BPM..Template.MAX_BPM &&
            slots.size in 1..Template.MAX_SLOTS &&
            mediaSlots >= 1 &&
            slots.withIndex().all { (index, slot) -> slot.isValid(first = index == 0) } &&
            texts.size <= Template.MAX_TEXTS &&
            texts.all { it.isValidWithin(length) } &&
            texts.groupBy { it.lane }.values.all { lane -> lane.doNotOverlap() } &&
            overlays.size <= Template.MAX_OVERLAYS &&
            overlays.all { it.isValid } &&
            sounds.size <= Template.MAX_SOUNDS &&
            sounds.all { it.isValidWithin(length) } &&
            music?.isValid != false &&
            colors.top.isColour() && colors.bottom.isColour() &&
            canvasArgb in 0xFF000000..0xFFFFFFFF
    }

private fun TemplateSlot.isValid(first: Boolean): Boolean =
    beats.isHalfBeat() && beats in 0.5f..Template.MAX_SLOT_BEATS &&
        speed.isFinite() && speed in MIN_SPEED..MAX_SPEED &&
        grade.isValid &&
        effects.areValidEffects(forPhoto = false) &&
        placement?.isValid != false &&
        (if (first) transition == null else transition?.isValid != false) &&
        (art == null || OwnedMedia.background(art) != null)

private val TemplateTransition.isValid: Boolean
    get() = beats.isFinite() && beats in Template.MIN_TRANSITION_BEATS..Template.MAX_TRANSITION_BEATS

private fun TemplateText.isValidWithin(length: Float): Boolean =
    startBeat.isFinite() && beats.isFinite() &&
        startBeat >= 0f && beats >= Template.MIN_TEXT_BEATS &&
        startBeat + beats <= length + BEAT_TOLERANCE &&
        text.isNotBlank() && text.codePointCount(0, text.length) <= TextClip.MAX_TEXT &&
        style.isValid && animation.isValid && placement.isValid &&
        lane in 0 until TrackKind.TEXT.maxTracks

/** Texts on one lane, each ending at or before the next one starts. */
private fun List<TemplateText>.doNotOverlap(): Boolean =
    sortedBy { it.startBeat }.zipWithNext().all { (a, b) -> a.startBeat + a.beats <= b.startBeat + BEAT_TOLERANCE }

private val TemplateOverlay.isValid: Boolean
    get() = OwnedMedia.isOverlayArt(uri) &&
        startBeat.isFinite() && beats.isFinite() && startBeat >= 0f && beats > 0f &&
        placement.isValid && effects.areValidEffects(forPhoto = false)

private fun TemplateSound.isValidWithin(length: Float): Boolean =
    OwnedMedia.soundId(OwnedMedia.SOUND + soundId) != null &&
        beat.isFinite() && beat in 0f..length &&
        volume.isFinite() && volume in 0f..MAX_VOLUME

private val TemplateMusic.isValid: Boolean
    get() = OwnedMedia.musicId(OwnedMedia.MUSIC + trackId) != null && startBar >= 0

private fun Float.isHalfBeat(): Boolean = isFinite() && abs(this * 2 - (this * 2).roundToInt()) < BEAT_TOLERANCE

private fun Long.isColour(): Boolean = this in 0..0xFFFFFFFF
