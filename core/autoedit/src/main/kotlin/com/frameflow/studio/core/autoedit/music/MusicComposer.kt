package com.frameflow.studio.core.autoedit.music

import com.frameflow.studio.core.autoedit.music.synth.Rng
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Writes a track's score from its recipe: intro, A, B, A′ and outro, one chord per bar, every
 * part from the recipe's patterns, with seeded variation in velocities and in the melody.
 */
object MusicComposer {
    private const val BEATS_PER_BAR = 4

    fun compose(track: MusicTrack): Score {
        val seed = track.id.hashCode().toLong()
        val recipe = TrackRecipes.recipeFor(track)
        val writer = Writer(track, recipe, Rng(seed))
        for (section in sections(track.bars)) writer.write(section)
        return Score(track.bpm.toDouble(), track.bars, BEATS_PER_BAR, writer.events, recipe.mix, seed)
    }

    internal class Section(val kind: SectionKind, val startBar: Int, val bars: Int)

    /** Intro and outro of 4 bars; the p phrases between them split into A, B and A′ as (p + 2)/3, (p + 1)/3 and p/3. */
    internal fun sections(bars: Int): List<Section> {
        require(bars >= 8 && bars % 4 == 0) { "A track is whole 4-bar phrases with room for an intro and an outro" }
        val phrases = (bars - 8) / 4
        val lengths = listOf(
            SectionKind.INTRO to 4,
            SectionKind.A to (phrases + 2) / 3 * 4,
            SectionKind.B to (phrases + 1) / 3 * 4,
            SectionKind.A2 to phrases / 3 * 4,
            SectionKind.OUTRO to 4,
        )
        var start = 0
        return lengths.filter { it.second > 0 }.map { (kind, length) -> Section(kind, start, length).also { start += length } }
    }
}

/** A key's scale, with chords built from every other step and notes moved into a register. */
internal class Harmony(private val tonic: Int, minor: Boolean) {
    private val scale = if (minor) MINOR else MAJOR

    /** The pitch of scale step [step], counted from the tonic across octaves. */
    fun pitch(step: Int): Int = tonic + 12 * Math.floorDiv(step, 7) + scale[Math.floorMod(step, 7)]

    /** The chord on [degree], its notes moved into the octave from [low] and sorted. */
    fun voiced(degree: Int, size: Int, low: Int): IntArray = IntArray(size) { wrap(pitch(degree + 2 * it), low) }.sorted().toIntArray()

    /** The chord's root in the octave from [low]. */
    fun root(degree: Int, low: Int): Int = wrap(pitch(degree), low)

    /** Semitones from the chord's root up to its note [index] (0 root, 1 third, 2 fifth). */
    fun interval(degree: Int, index: Int): Int = Math.floorMod(pitch(degree + 2 * index) - pitch(degree), 12)

    /** The scale step whose pitch is nearest [pitch]. */
    fun stepNear(pitch: Int): Int {
        val guess = ((pitch - tonic) * 7.0 / 12.0).roundToInt()
        return (guess - 2..guess + 2).minBy { abs(this.pitch(it) - pitch) }
    }

    /** The chord tone nearest scale step [step], preferring the lower when two are as near. */
    fun nearestChordStep(step: Int, degree: Int, size: Int): Int {
        for (distance in 0..3) {
            if (isChordStep(step - distance, degree, size)) return step - distance
            if (isChordStep(step + distance, degree, size)) return step + distance
        }
        return step
    }

    private fun isChordStep(step: Int, degree: Int, size: Int): Boolean {
        val relative = Math.floorMod(step - degree, 7)
        return relative == 0 || relative == 2 || relative == 4 || (size == 4 && relative == 6)
    }

    companion object {
        private val MAJOR = intArrayOf(0, 2, 4, 5, 7, 9, 11)
        private val MINOR = intArrayOf(0, 2, 3, 5, 7, 8, 10)

        fun wrap(pitch: Int, low: Int): Int = low + Math.floorMod(pitch - low, 12)
    }
}

private class Writer(track: MusicTrack, private val recipe: Recipe, private val rng: Rng) {
    val events = ArrayList<NoteEvent>()
    private val harmony = Harmony(track.tonic, track.minor)
    private val chordSize = if (recipe.sevenths) 4 else 3
    private val slow = track.bpm < SLOW_BPM
    private val leadRange = if (recipe.lead == Instrument.BELL) BELL_RANGE else LEAD_RANGE
    private var melodyStep = harmony.stepNear((leadRange.first + leadRange.last) / 2)

    fun write(section: MusicComposer.Section) {
        val kind = section.kind
        val progression = if (kind == SectionKind.B) recipe.progressionB else recipe.progressionA
        val motif = if (recipe.lead != null && kind in recipe.leadSections) motif() else null
        for (b in 0 until section.bars) {
            val start = (section.startBar + b) * 4.0
            if (kind == SectionKind.OUTRO && b == section.bars - 1) {
                ending(start)
                continue
            }
            val degree = progression[b % 4]
            val nextDegree = if (b == section.bars - 1 || (kind == SectionKind.OUTRO && b == section.bars - 2)) 0 else progression[(b + 1) % 4]
            drums(kind, b, start)
            bass(kind, b, start, degree, nextDegree)
            keys(kind, start, degree)
            if (kind in recipe.padSections) pad(kind, start, degree)
            if (recipe.arp != null && kind in recipe.arpSections) arp(recipe.arp, start, degree)
            if (motif != null && b % 2 == 0) lead(motif, start, degree, progression[(b + 1) % 4])
        }
    }

    private fun note(beat: Double, length: Double, instrument: Instrument, pitch: Int, velocity: Float) {
        val humanised = (velocity * (1f + HUMANISE * rng.nextSigned())).coerceIn(0.05f, 1f)
        events += NoteEvent(beat, length, instrument, pitch, humanised)
    }

    private fun drums(kind: SectionKind, bar: Int, start: Double) {
        val kit = recipe.drums
        val parts = when (kind) {
            SectionKind.INTRO -> kit.intro
            SectionKind.A -> kit.main
            SectionKind.B, SectionKind.A2 -> kit.main + kit.lift
            SectionKind.OUTRO -> if (bar < 2) kit.main else kit.intro
        }
        val fill = kit.fills && bar % 4 == 3 && kind != SectionKind.INTRO && kind != SectionKind.OUTRO
        for (part in parts) {
            val backbeat = part.instrument == Instrument.SNARE || part.instrument == Instrument.CLAP
            for (step in 0 until DrumPart.STEPS) {
                if (fill && backbeat && step >= FILL_FROM) continue
                val velocity = part.velocityAt(step) ?: continue
                note(start + step / 4.0, 0.25, part.instrument, part.pitch, velocity)
            }
        }
        if (fill) FILL.forEachIndexed { i, velocity -> note(start + (FILL_FROM + i) / 4.0, 0.25, Instrument.SNARE, SNARE_PITCH, velocity) }
    }

    private fun bass(kind: SectionKind, bar: Int, start: Double, degree: Int, nextDegree: Int) {
        if (kind == SectionKind.INTRO) return
        val instrument = recipe.bassInstrument
        val root = harmony.root(degree, BASS_LOW)
        val style = if (kind == SectionKind.OUTRO && bar >= 2) BassStyle.WHOLE else recipe.bass
        when (style) {
            BassStyle.WHOLE -> note(start, 3.95, instrument, root, 0.8f)
            BassStyle.HALVES -> {
                note(start, 1.95, instrument, root, 0.8f)
                note(start + 2, 1.95, instrument, root, 0.7f)
            }
            BassStyle.QUARTERS -> for (beat in 0 until 4) note(start + beat, 0.9, instrument, root, if (beat == 0) 0.9f else 0.7f)
            BassStyle.EIGHTHS -> for (eighth in 0 until 8) note(start + eighth / 2.0, 0.45, instrument, root, if (eighth % 2 == 0) 0.8f else 0.6f)
            BassStyle.OCTAVES -> for (beat in 0 until 4) {
                note(start + beat, 0.45, instrument, root, 0.8f)
                note(start + beat + 0.5, 0.45, instrument, root + 12, 0.6f)
            }
            BassStyle.OFFBEAT -> for (beat in 0 until 4) note(start + beat + 0.5, 0.4, instrument, root, 0.85f)
            BassStyle.SYNCOPATED -> {
                note(start, 1.45, instrument, root, 0.85f)
                note(start + 1.5, 0.45, instrument, root, 0.6f)
                note(start + 2, 1.45, instrument, root + harmony.interval(degree, 2), 0.75f)
                note(start + 3.5, 0.45, instrument, root, 0.6f)
            }
            BassStyle.WALKING -> {
                val next = harmony.root(nextDegree, BASS_LOW)
                note(start, 0.9, instrument, root, 0.85f)
                note(start + 1, 0.9, instrument, root + harmony.interval(degree, 1), 0.7f)
                note(start + 2, 0.9, instrument, root + harmony.interval(degree, 2), 0.75f)
                note(start + 3, 0.9, instrument, if (next >= root) next - 1 else next + 1, 0.7f)
            }
        }
    }

    private fun keys(kind: SectionKind, start: Double, degree: Int) {
        val instrument = recipe.keysInstrument
        val chord = harmony.voiced(degree, chordSize, KEYS_LOW)
        val level = when (kind) {
            SectionKind.INTRO -> 0.8f
            SectionKind.OUTRO -> 0.85f
            else -> 1f
        }
        fun chordAt(beat: Double, length: Double, velocity: Float, stagger: Double = 0.0) {
            chord.forEachIndexed { i, pitch -> note(start + beat + i * stagger, length - i * stagger, instrument, pitch, velocity * level) }
        }
        when (recipe.keys) {
            KeysStyle.QUARTERS -> for (beat in 0 until 4) chordAt(beat.toDouble(), 0.95, if (beat == 0) 0.8f else 0.62f)
            KeysStyle.HALVES -> {
                chordAt(0.0, 1.95, 0.75f)
                chordAt(2.0, 1.95, 0.65f)
            }
            KeysStyle.BROKEN -> {
                chordAt(0.0, 1.95, 0.7f)
                val top = chord.size - 1
                for ((beat, index) in listOf(1 to top, 2 to 1, 3 to top)) {
                    note(start + beat, 0.95, instrument, chord[index], 0.6f * level)
                }
            }
            KeysStyle.STRUM -> for ((beat, length, velocity) in STRUMS) chordAt(beat, length, velocity, stagger = 0.02)
            KeysStyle.STABS -> for (beat in 0 until 4) chordAt(beat + 0.5, 0.3, 0.75f)
            KeysStyle.SYNCOPATED -> {
                chordAt(0.0, 1.45, 0.75f)
                chordAt(1.5, 0.95, 0.6f)
                chordAt(2.5, 1.45, 0.65f)
            }
            KeysStyle.PULSES -> {
                val root = harmony.root(degree, KEYS_LOW)
                for (beat in 0 until 4) {
                    val velocity = if (beat == 0) 0.6f else 0.5f
                    note(start + beat, 0.9, instrument, root, velocity * level)
                    note(start + beat, 0.9, instrument, root + harmony.interval(degree, 2), velocity * 0.8f * level)
                }
            }
            KeysStyle.EIGHTH_STRUMS -> for (eighth in 0 until 8) chordAt(eighth / 2.0, 0.45, if (eighth % 2 == 0) 0.75f else 0.5f, stagger = 0.01)
            KeysStyle.DOWNBEATS -> {
                chordAt(0.0, 1.9, 0.95f)
                chordAt(2.0, 1.4, 0.6f)
            }
        }
    }

    private fun pad(kind: SectionKind, start: Double, degree: Int) {
        val velocity = if (kind == SectionKind.INTRO) 0.55f else 0.7f
        for (pitch in harmony.voiced(degree, chordSize, PAD_LOW)) note(start, 4.0, Instrument.PAD, pitch, velocity)
    }

    private fun arp(style: ArpStyle, start: Double, degree: Int) {
        val chord = harmony.voiced(degree, chordSize, ARP_LOW)
        val tones = chord + chord.map { it + 12 }
        when (style) {
            ArpStyle.UP_SIXTEENTHS -> for (i in 0 until 16) {
                note(start + i / 4.0, 0.24, Instrument.ARP, tones[i % tones.size], if (i % 4 == 0) 0.7f else 0.5f)
            }
            ArpStyle.UP_DOWN_EIGHTHS -> {
                val upDown = tones.indices.toList() + (tones.size - 2 downTo 1).toList()
                for (i in 0 until 8) note(start + i / 2.0, 0.45, Instrument.ARP, tones[upDown[i % upDown.size]], if (i % 2 == 0) 0.7f else 0.5f)
            }
        }
    }

    /** A two-bar melody: its rhythm and, after the first note, each note's move in scale steps. */
    private class Motif(val beats: List<Pair<Double, Double>>, val steps: IntArray)

    private fun motif(): Motif {
        val rhythms = if (slow) SLOW_RHYTHMS else FAST_RHYTHMS
        val beats = rhythms[rng.nextInt(rhythms.size)]
        val steps = IntArray(beats.size)
        for (i in 1 until beats.size) steps[i] = steps[i - 1] + MOVES[rng.nextInt(MOVES.size)]
        return Motif(beats, steps)
    }

    /** The motif over two bars: it starts on the first chord's tone nearest the last note and lands on the second chord's. */
    private fun lead(motif: Motif, start: Double, degree: Int, nextDegree: Int) {
        val instrument = recipe.lead ?: return
        val anchor = harmony.nearestChordStep(melodyStep, degree, chordSize)
        motif.beats.forEachIndexed { i, (beat, length) ->
            var step = anchor + motif.steps[i]
            val chordDegree = if (beat >= 4) nextDegree else degree
            if (i == motif.beats.size - 1 || beat == 4.0) step = harmony.nearestChordStep(step, chordDegree, chordSize)
            while (harmony.pitch(step) > leadRange.last) step -= 7
            while (harmony.pitch(step) < leadRange.first) step += 7
            note(start + beat, length, instrument, harmony.pitch(step), if (i == 0) 0.8f else 0.7f)
            melodyStep = step
        }
    }

    /** The last bar: the tonic chord, its root in the bass and one low hit, left to ring. */
    private fun ending(start: Double) {
        for (pitch in harmony.voiced(0, chordSize, KEYS_LOW)) note(start, 4.0, recipe.keysInstrument, pitch, 0.75f)
        if (SectionKind.OUTRO in recipe.padSections) for (pitch in harmony.voiced(0, chordSize, PAD_LOW)) note(start, 4.0, Instrument.PAD, pitch, 0.6f)
        note(start, 3.5, recipe.bassInstrument, harmony.root(0, BASS_LOW), 0.8f)
        val kick = recipe.drums.main.firstOrNull { it.instrument == Instrument.KICK }
        if (kick != null) note(start, 0.5, Instrument.KICK, kick.pitch, 0.85f)
    }

    private companion object {
        const val SLOW_BPM = 95
        const val HUMANISE = 0.08f
        const val BASS_LOW = 33
        const val KEYS_LOW = 57
        const val PAD_LOW = 50
        const val ARP_LOW = 64
        const val SNARE_PITCH = 38
        const val FILL_FROM = 12
        val FILL = floatArrayOf(0.45f, 0.55f, 0.7f, 0.85f)
        val LEAD_RANGE = 62..79
        val BELL_RANGE = 69..86
        val MOVES = intArrayOf(-2, -1, -1, 0, 1, 1, 2)
        val STRUMS = listOf(Triple(0.0, 0.95, 0.8f), Triple(1.0, 0.45, 0.6f), Triple(1.5, 0.95, 0.7f), Triple(2.5, 0.45, 0.6f), Triple(3.0, 0.95, 0.7f))
        val FAST_RHYTHMS = listOf(
            listOf(0.0 to 1.0, 1.0 to 0.5, 1.5 to 0.5, 2.0 to 1.0, 3.0 to 1.0, 4.0 to 1.5, 5.5 to 0.5, 6.0 to 2.0),
            listOf(0.0 to 0.5, 0.5 to 0.5, 1.0 to 1.0, 2.0 to 1.5, 3.5 to 0.5, 4.0 to 1.0, 5.0 to 1.0, 6.0 to 1.0, 7.0 to 1.0),
            listOf(0.0 to 1.5, 1.5 to 0.5, 2.0 to 0.5, 2.5 to 1.5, 4.0 to 1.0, 5.0 to 0.5, 5.5 to 0.5, 6.0 to 2.0),
        )
        val SLOW_RHYTHMS = listOf(
            listOf(0.0 to 2.0, 2.0 to 1.0, 3.0 to 1.0, 4.0 to 3.0, 7.0 to 1.0),
            listOf(0.0 to 1.0, 1.0 to 1.0, 2.0 to 2.0, 4.0 to 2.0, 6.0 to 2.0),
            listOf(0.0 to 3.0, 3.0 to 1.0, 4.0 to 2.0, 6.0 to 2.0),
        )
    }
}
