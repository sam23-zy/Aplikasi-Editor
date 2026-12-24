package com.frameflow.studio.core.autoedit.music

import com.frameflow.studio.core.autoedit.beat.BeatGrid

private const val BEATS_PER_BAR = 4

/**
 * The built-in library: twelve original tracks, each composed and synthesized on the phone.
 * [tonic] is the key's MIDI note; [version] changes whenever a track's sound changes, so a
 * rendered file of an older version is made again.
 */
enum class MusicTrack(
    val id: String,
    val title: String,
    val bpm: Int,
    val tonic: Int,
    val minor: Boolean,
    val version: Int = 1,
) {
    WIDE_HORIZONS("wide-horizons", "Wide Horizons", bpm = 84, tonic = 50, minor = true),
    OPEN_ROAD("open-road", "Open Road", bpm = 104, tonic = 55, minor = false),
    NEON_RUSH("neon-rush", "Neon Rush", bpm = 128, tonic = 57, minor = true),
    GOLDEN_HOUR("golden-hour", "Golden Hour", bpm = 112, tonic = 53, minor = false),
    PARTY_LIGHTS("party-lights", "Party Lights", bpm = 120, tonic = 48, minor = false),
    PAPER_MEMORIES("paper-memories", "Paper Memories", bpm = 72, tonic = 51, minor = false),
    FEED_LOOP("feed-loop", "Feed Loop", bpm = 124, tonic = 58, minor = true),
    CLEAR_PATH("clear-path", "Clear Path", bpm = 100, tonic = 48, minor = false),
    QUICK_CUTS("quick-cuts", "Quick Cuts", bpm = 150, tonic = 52, minor = true),
    STILL_WATER("still-water", "Still Water", bpm = 90, tonic = 57, minor = false),
    PULSE_DRIVE("pulse-drive", "Pulse Drive", bpm = 126, tonic = 54, minor = true),
    LATE_TAPE("late-tape", "Late Tape", bpm = 82, tonic = 50, minor = false),
    ;

    /** A whole number of 4-bar phrases, about 100 s. */
    val bars: Int = 4 * Math.round(100.0 * bpm / 960.0).toInt()

    val durationUs: Long = Math.round(bars * BEATS_PER_BAR * 60_000_000.0 / bpm)

    /** The score's beats, so exact: a beat every 60/bpm s from 0, a downbeat every four. */
    fun beatGrid(): BeatGrid = BeatGrid.exact(bpm.toDouble(), bars * BEATS_PER_BAR)

    fun score(): Score = MusicComposer.compose(this)

    companion object {
        fun byId(id: String): MusicTrack? = entries.firstOrNull { it.id == id }
    }
}
