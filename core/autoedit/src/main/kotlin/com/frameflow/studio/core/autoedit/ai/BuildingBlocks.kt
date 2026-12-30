package com.frameflow.studio.core.autoedit.ai

import com.frameflow.studio.core.autoedit.music.MusicTrack
import com.frameflow.studio.core.autoedit.plan.AutoEditStyle
import com.frameflow.studio.core.model.AspectChoice
import com.frameflow.studio.core.model.EffectKind
import com.frameflow.studio.core.model.TransitionKind
import java.util.Locale

/** The ids the AI may use, lowercase, each with the app's own value. Maps keep the listing order. */
object BuildingBlocks {
    val TRANSITIONS: Map<String, TransitionKind> = TransitionKind.entries.associateBy { it.name.lowercase(Locale.ROOT) }

    /** The built-in looks the renderer draws (BuiltInLooks in core:media; a test keeps the two equal). */
    val LOOKS: List<String> = listOf("vivid", "warm", "cool", "film", "fade", "mono", "noir", "teal_orange", "vintage", "pastel", "dusk", "matte")

    /** The effects that suit a whole segment of footage. Blur, wave and noise reduction are left to the editor. */
    val EFFECTS: Map<String, EffectKind> = listOf(
        EffectKind.FILM, EffectKind.RETRO, EffectKind.VHS, EffectKind.GLOW, EffectKind.LIGHT_LEAK, EffectKind.GLITCH, EffectKind.SHAKE,
    ).associateBy { it.name.lowercase(Locale.ROOT) }

    val STYLES: Map<String, AutoEditStyle> = AutoEditStyle.entries.associateBy { it.name.lowercase(Locale.ROOT) }

    val TRACKS: Map<String, MusicTrack> = MusicTrack.entries.associateBy { it.id }

    val ASPECTS: Map<String, AspectChoice> = linkedMapOf(
        "9:16" to AspectChoice.R9_16,
        "16:9" to AspectChoice.R16_9,
        "1:1" to AspectChoice.R1_1,
        "4:5" to AspectChoice.R4_5,
        "21:9" to AspectChoice.R21_9,
    )

    val SPEEDS: Map<String, Float> = linkedMapOf("0.5" to 0.5f, "0.75" to 0.75f, "1" to 1f, "1.5" to 1.5f, "2" to 2f)

    /** The id the AI knows [style] by. */
    fun styleId(style: AutoEditStyle): String = style.name.lowercase(Locale.ROOT)

    /** The id the AI knows [aspect] by, or null for one it isn't offered (Auto). */
    fun aspectId(aspect: AspectChoice): String? = ASPECTS.entries.firstOrNull { it.value == aspect }?.key

    /** One line of mood for [style], naming its usual track. It reads only the style's name and track. */
    fun styleLine(style: AutoEditStyle): String {
        val mood = when (style) {
            AutoEditStyle.CINEMATIC -> "slow, wide and moody, with lingering shots and soft transitions"
            AutoEditStyle.TRAVEL -> "places and movement, bright and adventurous, the journey as a story"
            AutoEditStyle.GAMING -> "fast and punchy, the game's own sound kept, bold transitions welcome"
            AutoEditStyle.LIFESTYLE -> "warm everyday moments, relaxed and friendly"
            AutoEditStyle.BIRTHDAY -> "joyful party moments: faces, cheers, candles and the cake"
            AutoEditStyle.MEMORIES -> "tender and nostalgic, soft looks and an unhurried pace"
            AutoEditStyle.SOCIAL_MEDIA -> "a strong hook in the first second, quick and lively"
            AutoEditStyle.PROFESSIONAL -> "clean and clear, steady shots, speech kept"
            AutoEditStyle.FAST_MONTAGE -> "rapid cuts on the beat, high energy"
            AutoEditStyle.MINIMAL -> "calm and simple, few transitions, room to breathe"
            AutoEditStyle.MUSIC_SYNC -> "every cut on the beat, the music leads"
        }
        return "${styleId(style)}: $mood; usual track ${style.defaultTrack.id}"
    }

    /** [track]'s tempo, length and mood. */
    fun trackLine(track: MusicTrack): String {
        val mood = when (track) {
            MusicTrack.WIDE_HORIZONS -> "pads, piano and low hits; wide and dramatic"
            MusicTrack.OPEN_ROAD -> "plucked strums and claps; bright and on the move"
            MusicTrack.NEON_RUSH -> "saw arpeggios and punchy drums; electronic and intense"
            MusicTrack.GOLDEN_HOUR -> "keys and soft claps; warm and easy-going"
            MusicTrack.PARTY_LIGHTS -> "bright plucks and claps; happy and festive"
            MusicTrack.PAPER_MEMORIES -> "electric piano and pad; gentle and nostalgic"
            MusicTrack.FEED_LOOP -> "four-on-the-floor beat and stabs; catchy and modern"
            MusicTrack.CLEAR_PATH -> "piano and light drums; clean and confident"
            MusicTrack.QUICK_CUTS -> "driving drums and bass; fast and urgent"
            MusicTrack.STILL_WATER -> "soft pulses and pad; calm and airy"
            MusicTrack.PULSE_DRIVE -> "strong downbeats; pulsing, made for cutting on the beat"
            MusicTrack.LATE_TAPE -> "swung drums and keys; laid-back and lo-fi"
        }
        return "${track.id}: ${track.bpm} bpm, ${minutes(track.durationUs)} long: $mood"
    }

    /** [us] as minutes and seconds, "3:12", in Locale.ROOT. */
    internal fun minutes(us: Long): String {
        val seconds = Math.round(us / 1_000_000.0)
        return String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60)
    }
}
