package com.frameflow.studio.core.autoedit.music

/** Where a bar sits in a track's form: intro, A, B, A′ and outro. */
internal enum class SectionKind { INTRO, A, B, A2, OUTRO }

/** How the keys play a bar's chord. */
internal enum class KeysStyle {
    /** The chord on every beat. */
    QUARTERS,

    /** The chord on beats 1 and 3. */
    HALVES,

    /** The chord on beat 1, then one of its notes on each later beat. */
    BROKEN,

    /** Strummed on 1, 2, 2-and, 3-and and 4. */
    STRUM,

    /** Short chords on every off-beat. */
    STABS,

    /** On 1, 2-and and 3-and. */
    SYNCOPATED,

    /** A soft root and fifth on every beat. */
    PULSES,

    /** Strummed on every eighth, the beats louder. */
    EIGHTH_STRUMS,

    /** A strong chord on 1 and a lighter one on 3. */
    DOWNBEATS,
}

/** How the bass plays a bar's root. */
internal enum class BassStyle { WHOLE, HALVES, QUARTERS, EIGHTHS, OCTAVES, OFFBEAT, SYNCOPATED, WALKING }

/** How the arpeggio runs through a bar's chord. */
internal enum class ArpStyle { UP_SIXTEENTHS, UP_DOWN_EIGHTHS }

/**
 * One drum's bar: sixteen steps, each '.' for none or a hit at 'X' 1.0, 'x' 0.8, 'o' 0.55 or
 * '-' 0.35 of full velocity.
 */
internal class DrumPart(val instrument: Instrument, val pitch: Int, val steps: String) {
    init {
        require(steps.length == STEPS && steps.all { it in VELOCITIES || it == '.' }) { "A drum bar has sixteen steps" }
    }

    fun velocityAt(step: Int): Float? = VELOCITIES[steps[step]]

    companion object {
        const val STEPS = 16
        private val VELOCITIES = mapOf('X' to 1f, 'x' to 0.8f, 'o' to 0.55f, '-' to 0.35f)
    }
}

/** The drums of a track: what plays in the intro, the main groove, what joins it in B and A′, and whether phrases end in a roll. */
internal class DrumKit(
    val intro: List<DrumPart>,
    val main: List<DrumPart>,
    val lift: List<DrumPart>,
    val fills: Boolean,
)

/** Everything the composer needs to write one track. Progressions are scale degrees from 0, one chord per bar. */
internal class Recipe(
    val progressionA: IntArray,
    val progressionB: IntArray,
    val sevenths: Boolean,
    val drums: DrumKit,
    val bass: BassStyle,
    val bassInstrument: Instrument,
    val keys: KeysStyle,
    val keysInstrument: Instrument,
    val padSections: Set<SectionKind>,
    val arp: ArpStyle?,
    val arpSections: Set<SectionKind>,
    val lead: Instrument?,
    val leadSections: Set<SectionKind>,
    val mix: MixSettings,
)

/** The twelve recipes, each matched to the feel design §5.1 gives its track. */
internal object TrackRecipes {
    private const val KICK = 36
    private const val LOW_HIT = 31
    private const val SNARE = 38
    private const val CLAP = 39
    private const val HAT = 42
    private const val OPEN_HAT = 46
    private const val SHAKER = 70

    private val ALL = setOf(SectionKind.INTRO, SectionKind.A, SectionKind.B, SectionKind.A2, SectionKind.OUTRO)
    private val LATER = setOf(SectionKind.B, SectionKind.A2)

    private fun kick(steps: String) = DrumPart(Instrument.KICK, KICK, steps)
    private fun snare(steps: String) = DrumPart(Instrument.SNARE, SNARE, steps)
    private fun clap(steps: String) = DrumPart(Instrument.CLAP, CLAP, steps)
    private fun hat(steps: String) = DrumPart(Instrument.HAT, HAT, steps)
    private fun openHat(steps: String) = DrumPart(Instrument.HAT, OPEN_HAT, steps)
    private fun shaker(steps: String) = DrumPart(Instrument.SHAKER, SHAKER, steps)

    private fun mix(
        drums: Float,
        bass: Float,
        pad: Float,
        keys: Float,
        lead: Float,
        master: Float,
        reverb: Map<Bus, Float>,
        delay: Map<Bus, Float> = emptyMap(),
        duck: Float = 0.5f,
        swing: Float = 0f,
    ) = MixSettings(
        gainDb = mapOf(Bus.DRUMS to drums, Bus.BASS to bass, Bus.PAD to pad, Bus.KEYS to keys, Bus.LEAD to lead),
        reverbSend = reverb,
        delaySend = delay,
        delayBeats = 0.75,
        duck = duck,
        masterGainDb = master,
        swing = swing,
    )

    fun recipeFor(track: MusicTrack): Recipe = when (track) {
        MusicTrack.WIDE_HORIZONS -> Recipe(
            progressionA = intArrayOf(0, 5, 2, 6),
            progressionB = intArrayOf(3, 5, 0, 6),
            sevenths = false,
            drums = DrumKit(
                intro = listOf(DrumPart(Instrument.KICK, LOW_HIT, "o...............")),
                main = listOf(DrumPart(Instrument.KICK, LOW_HIT, "X.......o.......")),
                lift = listOf(snare("....-.......o..."), shaker("o...-...o...-...")),
                fills = false,
            ),
            bass = BassStyle.WHOLE,
            bassInstrument = Instrument.SUB_BASS,
            keys = KeysStyle.BROKEN,
            keysInstrument = Instrument.EPIANO,
            padSections = ALL,
            arp = null,
            arpSections = emptySet(),
            lead = Instrument.BELL,
            leadSections = LATER,
            mix = mix(
                drums = 0f, bass = -3f, pad = -2f, keys = -1f, lead = -6f, master = -0.5f,
                reverb = mapOf(Bus.PAD to 0.45f, Bus.KEYS to 0.35f, Bus.DRUMS to 0.25f, Bus.LEAD to 0.4f),
                delay = mapOf(Bus.LEAD to 0.25f),
            ),
        )
        MusicTrack.OPEN_ROAD -> Recipe(
            progressionA = intArrayOf(0, 4, 5, 3),
            progressionB = intArrayOf(3, 0, 4, 5),
            sevenths = false,
            drums = DrumKit(
                intro = listOf(hat("o...o...o...o...")),
                main = listOf(kick("X.......X.o....."), clap("....X.......X..."), hat("x.-.x.-.x.-.x.-.")),
                lift = listOf(shaker("-o-o-o-o-o-o-o-o")),
                fills = true,
            ),
            bass = BassStyle.SYNCOPATED,
            bassInstrument = Instrument.SAW_BASS,
            keys = KeysStyle.STRUM,
            keysInstrument = Instrument.PLUCK,
            padSections = LATER,
            arp = null,
            arpSections = emptySet(),
            lead = Instrument.LEAD,
            leadSections = setOf(SectionKind.A2),
            mix = mix(
                drums = 0f, bass = -3f, pad = -8f, keys = 0f, lead = -6f, master = 3f,
                reverb = mapOf(Bus.KEYS to 0.25f, Bus.PAD to 0.35f, Bus.LEAD to 0.3f, Bus.DRUMS to 0.1f),
                delay = mapOf(Bus.LEAD to 0.2f),
            ),
        )
        MusicTrack.NEON_RUSH -> Recipe(
            progressionA = intArrayOf(0, 5, 2, 6),
            progressionB = intArrayOf(3, 5, 6, 0),
            sevenths = false,
            drums = DrumKit(
                intro = listOf(kick("X...X...X...X..."), hat("-.-.-.-.-.-.-.-.")),
                main = listOf(kick("X...X...X...X..."), snare("....X.......X..."), hat("o-o-o-o-o-o-o-o-")),
                lift = listOf(openHat("..o...o...o...o.")),
                fills = true,
            ),
            bass = BassStyle.OCTAVES,
            bassInstrument = Instrument.SAW_BASS,
            keys = KeysStyle.DOWNBEATS,
            keysInstrument = Instrument.PLUCK,
            padSections = setOf(SectionKind.INTRO, SectionKind.B, SectionKind.A2, SectionKind.OUTRO),
            arp = ArpStyle.UP_SIXTEENTHS,
            arpSections = setOf(SectionKind.A, SectionKind.B, SectionKind.A2),
            lead = Instrument.LEAD,
            leadSections = setOf(SectionKind.A2),
            mix = mix(
                drums = 0f, bass = -3f, pad = -8f, keys = -4f, lead = -7f, master = 2f,
                reverb = mapOf(Bus.PAD to 0.3f, Bus.LEAD to 0.25f, Bus.KEYS to 0.2f),
                delay = mapOf(Bus.LEAD to 0.25f),
                duck = 0.6f,
            ),
        )
        MusicTrack.GOLDEN_HOUR -> Recipe(
            progressionA = intArrayOf(0, 2, 5, 3),
            progressionB = intArrayOf(1, 4, 0, 5),
            sevenths = true,
            drums = DrumKit(
                intro = listOf(shaker("-.o.-.o.-.o.-.o.")),
                main = listOf(kick("X......x..X....."), clap("....o.......o..."), shaker("-.o.-.o.-.o.-.o."), hat("o...o...o...o...")),
                lift = listOf(hat("..-...-...-...-.")),
                fills = false,
            ),
            bass = BassStyle.SYNCOPATED,
            bassInstrument = Instrument.SUB_BASS,
            keys = KeysStyle.SYNCOPATED,
            keysInstrument = Instrument.EPIANO,
            padSections = LATER,
            arp = null,
            arpSections = emptySet(),
            lead = Instrument.BELL,
            leadSections = setOf(SectionKind.A2),
            mix = mix(
                drums = 2.5f, bass = -2f, pad = -8f, keys = 0f, lead = -7f, master = -3f,
                reverb = mapOf(Bus.KEYS to 0.25f, Bus.PAD to 0.35f, Bus.LEAD to 0.35f, Bus.DRUMS to 0.12f),
                delay = mapOf(Bus.LEAD to 0.2f),
            ),
        )
        MusicTrack.PARTY_LIGHTS -> Recipe(
            progressionA = intArrayOf(0, 4, 5, 3),
            progressionB = intArrayOf(5, 3, 0, 4),
            sevenths = false,
            drums = DrumKit(
                intro = listOf(kick("X...X...X...X..."), clap("....o.......o...")),
                main = listOf(kick("X...X...X...X..."), clap("....X.......X..."), openHat("..o...o...o...o.")),
                lift = listOf(shaker("-o-o-o-o-o-o-o-o")),
                fills = true,
            ),
            bass = BassStyle.OCTAVES,
            bassInstrument = Instrument.SAW_BASS,
            keys = KeysStyle.EIGHTH_STRUMS,
            keysInstrument = Instrument.PLUCK,
            padSections = setOf(SectionKind.B),
            arp = ArpStyle.UP_DOWN_EIGHTHS,
            arpSections = setOf(SectionKind.B),
            lead = Instrument.LEAD,
            leadSections = setOf(SectionKind.A2),
            mix = mix(
                drums = 0f, bass = -3f, pad = -8f, keys = -2f, lead = -6f, master = 2f,
                reverb = mapOf(Bus.KEYS to 0.2f, Bus.LEAD to 0.25f, Bus.PAD to 0.3f, Bus.DRUMS to 0.08f),
                delay = mapOf(Bus.LEAD to 0.2f),
            ),
        )
        MusicTrack.PAPER_MEMORIES -> Recipe(
            progressionA = intArrayOf(0, 5, 3, 4),
            progressionB = intArrayOf(3, 4, 2, 5),
            sevenths = true,
            drums = DrumKit(
                intro = emptyList(),
                main = listOf(kick("o.......-......."), snare("....-.......-..."), shaker("-...-...-...-...")),
                lift = listOf(hat("-...-...-...-...")),
                fills = false,
            ),
            bass = BassStyle.HALVES,
            bassInstrument = Instrument.SUB_BASS,
            keys = KeysStyle.QUARTERS,
            keysInstrument = Instrument.EPIANO,
            padSections = ALL,
            arp = null,
            arpSections = emptySet(),
            lead = Instrument.BELL,
            leadSections = LATER,
            mix = mix(
                drums = 1f, bass = -4f, pad = -3f, keys = 0f, lead = -7f, master = -2.5f,
                reverb = mapOf(Bus.KEYS to 0.35f, Bus.PAD to 0.45f, Bus.LEAD to 0.45f, Bus.DRUMS to 0.2f),
                delay = mapOf(Bus.LEAD to 0.2f),
            ),
        )
        MusicTrack.FEED_LOOP -> Recipe(
            progressionA = intArrayOf(0, 6, 5, 6),
            progressionB = intArrayOf(0, 3, 5, 4),
            sevenths = false,
            drums = DrumKit(
                intro = listOf(kick("X...X...X...X..."), hat("-.-.-.-.-.-.-.-.")),
                main = listOf(kick("X...X...X...X..."), clap("....X.......X..."), openHat("..x...x...x...x."), hat("-.-.-.-.-.-.-.-.")),
                lift = listOf(shaker("-o-o-o-o-o-o-o-o")),
                fills = false,
            ),
            bass = BassStyle.OFFBEAT,
            bassInstrument = Instrument.SAW_BASS,
            keys = KeysStyle.STABS,
            keysInstrument = Instrument.EPIANO,
            padSections = setOf(SectionKind.INTRO, SectionKind.B),
            arp = ArpStyle.UP_SIXTEENTHS,
            arpSections = setOf(SectionKind.B),
            lead = null,
            leadSections = emptySet(),
            mix = mix(
                drums = 0f, bass = -3f, pad = -8f, keys = -3f, lead = -7f, master = -0.5f,
                reverb = mapOf(Bus.KEYS to 0.2f, Bus.PAD to 0.3f, Bus.LEAD to 0.2f),
                delay = mapOf(Bus.KEYS to 0.15f, Bus.LEAD to 0.25f),
                duck = 0.7f,
            ),
        )
        MusicTrack.CLEAR_PATH -> Recipe(
            progressionA = intArrayOf(0, 3, 5, 4),
            progressionB = intArrayOf(5, 3, 0, 4),
            sevenths = false,
            drums = DrumKit(
                intro = listOf(hat("-...-...-...-...")),
                main = listOf(kick("x.......x......."), snare("....o.......o..."), hat("o...o...o...o...")),
                lift = listOf(shaker("..-...-...-...-.")),
                fills = false,
            ),
            bass = BassStyle.HALVES,
            bassInstrument = Instrument.SUB_BASS,
            keys = KeysStyle.BROKEN,
            keysInstrument = Instrument.EPIANO,
            padSections = LATER,
            arp = null,
            arpSections = emptySet(),
            lead = Instrument.BELL,
            leadSections = setOf(SectionKind.A2),
            mix = mix(
                drums = 0.5f, bass = -3f, pad = -8f, keys = 0f, lead = -7f, master = -1f,
                reverb = mapOf(Bus.KEYS to 0.3f, Bus.PAD to 0.35f, Bus.LEAD to 0.35f, Bus.DRUMS to 0.12f),
                delay = mapOf(Bus.LEAD to 0.2f),
            ),
        )
        MusicTrack.QUICK_CUTS -> Recipe(
            progressionA = intArrayOf(0, 6, 5, 6),
            progressionB = intArrayOf(3, 5, 6, 0),
            sevenths = false,
            drums = DrumKit(
                intro = listOf(kick("X...X...X...X..."), hat("x.x.x.x.x.x.x.x.")),
                main = listOf(kick("X...X..oX...X..."), snare("....X.......X..."), hat("x.o.x.o.x.o.x.o.")),
                lift = listOf(openHat("o...............")),
                fills = true,
            ),
            bass = BassStyle.EIGHTHS,
            bassInstrument = Instrument.SAW_BASS,
            keys = KeysStyle.DOWNBEATS,
            keysInstrument = Instrument.PLUCK,
            padSections = setOf(SectionKind.B),
            arp = ArpStyle.UP_DOWN_EIGHTHS,
            arpSections = setOf(SectionKind.A2),
            lead = null,
            leadSections = emptySet(),
            mix = mix(
                drums = 0f, bass = -2f, pad = -9f, keys = -5f, lead = -8f, master = 1f,
                reverb = mapOf(Bus.PAD to 0.25f, Bus.KEYS to 0.15f, Bus.LEAD to 0.2f),
                delay = mapOf(Bus.LEAD to 0.15f),
            ),
        )
        MusicTrack.STILL_WATER -> Recipe(
            progressionA = intArrayOf(0, 3, 5, 3),
            progressionB = intArrayOf(5, 3, 0, 4),
            sevenths = true,
            drums = DrumKit(
                intro = emptyList(),
                main = listOf(kick("o..............."), shaker("-...-...-...-...")),
                lift = emptyList(),
                fills = false,
            ),
            bass = BassStyle.WHOLE,
            bassInstrument = Instrument.SUB_BASS,
            keys = KeysStyle.PULSES,
            keysInstrument = Instrument.EPIANO,
            padSections = ALL,
            arp = null,
            arpSections = emptySet(),
            lead = Instrument.BELL,
            leadSections = LATER,
            mix = mix(
                drums = 0f, bass = -5f, pad = -2f, keys = 0f, lead = -8f, master = -1f,
                reverb = mapOf(Bus.KEYS to 0.35f, Bus.PAD to 0.45f, Bus.LEAD to 0.45f, Bus.DRUMS to 0.2f),
                delay = mapOf(Bus.LEAD to 0.25f),
            ),
        )
        MusicTrack.PULSE_DRIVE -> Recipe(
            progressionA = intArrayOf(0, 5, 2, 6),
            progressionB = intArrayOf(0, 3, 5, 6),
            sevenths = false,
            drums = DrumKit(
                intro = listOf(kick("X...x...x...x..."), openHat("o...............")),
                main = listOf(kick("X...x...x...x..."), clap("....X.......X..."), openHat("X..............."), hat("-.-.-.-.-.-.-.-.")),
                lift = listOf(shaker("-o-o-o-o-o-o-o-o")),
                fills = true,
            ),
            bass = BassStyle.QUARTERS,
            bassInstrument = Instrument.SAW_BASS,
            keys = KeysStyle.DOWNBEATS,
            keysInstrument = Instrument.PLUCK,
            padSections = setOf(SectionKind.INTRO, SectionKind.B, SectionKind.OUTRO),
            arp = ArpStyle.UP_SIXTEENTHS,
            arpSections = LATER,
            lead = null,
            leadSections = emptySet(),
            mix = mix(
                drums = 0f, bass = -3f, pad = -8f, keys = -2f, lead = -7f, master = 2f,
                reverb = mapOf(Bus.KEYS to 0.2f, Bus.PAD to 0.3f, Bus.LEAD to 0.2f),
                delay = mapOf(Bus.LEAD to 0.2f),
                duck = 0.6f,
            ),
        )
        MusicTrack.LATE_TAPE -> Recipe(
            progressionA = intArrayOf(0, 5, 1, 4),
            progressionB = intArrayOf(3, 2, 1, 4),
            sevenths = true,
            drums = DrumKit(
                intro = listOf(hat("o.-.o.-.o.-.o.-.")),
                main = listOf(kick("X.....o.X......."), snare("....X.......X..."), hat("o.-.o.-.o.-.o.-.")),
                lift = listOf(shaker("-...-...-...-...")),
                fills = false,
            ),
            bass = BassStyle.WALKING,
            bassInstrument = Instrument.SUB_BASS,
            keys = KeysStyle.QUARTERS,
            keysInstrument = Instrument.EPIANO,
            padSections = setOf(SectionKind.B),
            arp = null,
            arpSections = emptySet(),
            lead = Instrument.BELL,
            leadSections = setOf(SectionKind.A2),
            mix = mix(
                drums = 0f, bass = -2f, pad = -9f, keys = -2f, lead = -7f, master = -0.5f,
                reverb = mapOf(Bus.KEYS to 0.25f, Bus.PAD to 0.3f, Bus.LEAD to 0.3f, Bus.DRUMS to 0.15f),
                delay = mapOf(Bus.LEAD to 0.2f),
                swing = 0.6f,
            ),
        )
    }
}
