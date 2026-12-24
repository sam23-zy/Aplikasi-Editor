package com.frameflow.studio.core.autoedit.music

/** Where an instrument is mixed: each bus has its own level and its own reverb and delay sends. */
enum class Bus { DRUMS, BASS, PAD, KEYS, LEAD }

/** The synthesizer's instruments, each on its [bus]. */
enum class Instrument(val bus: Bus) {
    KICK(Bus.DRUMS),
    SNARE(Bus.DRUMS),
    CLAP(Bus.DRUMS),
    HAT(Bus.DRUMS),
    SHAKER(Bus.DRUMS),
    SUB_BASS(Bus.BASS),
    SAW_BASS(Bus.BASS),
    PAD(Bus.PAD),
    PLUCK(Bus.KEYS),
    EPIANO(Bus.KEYS),
    BELL(Bus.KEYS),
    LEAD(Bus.LEAD),
    ARP(Bus.LEAD),
}

/** A note: [instrument] plays MIDI [pitch] from [beat] for [lengthBeats], at [velocity] (0..1). */
data class NoteEvent(
    val beat: Double,
    val lengthBeats: Double,
    val instrument: Instrument,
    val pitch: Int,
    val velocity: Float,
)

/**
 * How a score is mixed: each bus's level in dB and its reverb and delay sends (0..1); the delay
 * time in beats; how far pads and bass dip under the kick ([duck], 0..1); the level before the
 * limiter; and the [swing] that delays off-beat eighths (1 = a triplet feel).
 */
data class MixSettings(
    val gainDb: Map<Bus, Float> = emptyMap(),
    val reverbSend: Map<Bus, Float> = emptyMap(),
    val delaySend: Map<Bus, Float> = emptyMap(),
    val delayBeats: Double = 0.75,
    val duck: Float = 0.5f,
    val masterGainDb: Float = 0f,
    val swing: Float = 0f,
)

/** A piece of music to render: [bars] bars of [beatsPerBar] beats at [bpm]; [seed] varies its noises. */
data class Score(
    val bpm: Double,
    val bars: Int,
    val beatsPerBar: Int = 4,
    val events: List<NoteEvent>,
    val mix: MixSettings,
    val seed: Long,
) {
    /** The score's length in frames at [sampleRate]: whole bars, nothing more. */
    fun frames(sampleRate: Int): Long = Math.round(bars * beatsPerBar * 60.0 / bpm * sampleRate)
}
