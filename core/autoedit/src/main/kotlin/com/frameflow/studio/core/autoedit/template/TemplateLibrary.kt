package com.frameflow.studio.core.autoedit.template

import com.frameflow.studio.core.autoedit.music.MusicTrack
import com.frameflow.studio.core.model.Adjustments
import com.frameflow.studio.core.model.EffectKind.FILM
import com.frameflow.studio.core.model.EffectKind.GLITCH
import com.frameflow.studio.core.model.EffectKind.GLOW
import com.frameflow.studio.core.model.EffectKind.LIGHT_LEAK
import com.frameflow.studio.core.model.EffectKind.SHAKE
import com.frameflow.studio.core.model.EffectKind.VHS
import com.frameflow.studio.core.model.MediaHint
import com.frameflow.studio.core.model.SlotMotion
import com.frameflow.studio.core.model.Template
import com.frameflow.studio.core.model.TemplateCategory.BIRTHDAY
import com.frameflow.studio.core.model.TemplateCategory.BUSINESS
import com.frameflow.studio.core.model.TemplateCategory.CINEMATIC
import com.frameflow.studio.core.model.TemplateCategory.GAMING
import com.frameflow.studio.core.model.TemplateCategory.INTRO_OUTRO
import com.frameflow.studio.core.model.TemplateCategory.PHOTOGRAPHY
import com.frameflow.studio.core.model.TemplateCategory.SLIDESHOW
import com.frameflow.studio.core.model.TemplateCategory.SOCIAL
import com.frameflow.studio.core.model.TemplateCategory.TRAVEL
import com.frameflow.studio.core.model.TemplateCategory.TRENDING
import com.frameflow.studio.core.model.TemplateColors
import com.frameflow.studio.core.model.TemplateSlot
import com.frameflow.studio.core.model.TextEnter
import com.frameflow.studio.core.model.TextExit
import com.frameflow.studio.core.model.TextLoop
import com.frameflow.studio.core.model.TransitionKind.BLUR
import com.frameflow.studio.core.model.TransitionKind.DIP_BLACK
import com.frameflow.studio.core.model.TransitionKind.DIP_WHITE
import com.frameflow.studio.core.model.TransitionKind.DISSOLVE
import com.frameflow.studio.core.model.TransitionKind.PUSH_LEFT
import com.frameflow.studio.core.model.TransitionKind.PUSH_RIGHT
import com.frameflow.studio.core.model.TransitionKind.SLIDE_LEFT
import com.frameflow.studio.core.model.TransitionKind.SLIDE_RIGHT
import com.frameflow.studio.core.model.TransitionKind.SLIDE_UP
import com.frameflow.studio.core.model.TransitionKind.SPIN
import com.frameflow.studio.core.model.TransitionKind.WIPE_LEFT
import com.frameflow.studio.core.model.TransitionKind.ZOOM_IN
import com.frameflow.studio.core.model.TransitionKind.ZOOM_OUT
import com.frameflow.studio.core.model.TransitionKind.GLITCH as GLITCH_CUT

/**
 * The app's thirty templates, three in each category, in the order the Templates tab lists them.
 * Each is the app's own: its music, looks, effects, transitions, fonts, stickers, frames and
 * sounds, with words of our own for the person to change.
 */
object TemplateLibrary {
    val all: List<Template> = listOf(
        // Trending
        beatDrop(), glowUp(), rapidFire(),
        // Cinematic
        widescreen(), nightDrive(), epicReveal(),
        // Gaming
        levelUp(), pixelRush(), victoryLap(),
        // Travel
        passport(), roadTrip(), islandDays(),
        // Social
        dailyDump(), storyTime(), loopIt(),
        // Business
        launchDay(), spotlight(), teamUpdate(),
        // Photography
        portfolio(), contactSheet(), goldenLight(),
        // Birthday
        partyTime(), makeAWish(), birthdayBurst(),
        // Slideshow
        memoryLane(), seasons(), familyAlbum(),
        // Intro and outro
        boldIntro(), neonTitle(), theEnd(),
    )

    private val index: Map<String, Template> = all.associateBy { it.id }

    /** The built-in template [id] names; null for any other id. */
    fun byId(id: String): Template? = index[id]
}

// --- Trending -------------------------------------------------------------------------------

/** Two-beat cuts that zoom in and out, shaking on each phrase's first beat. */
private fun beatDrop() = template(
    id = "beat-drop",
    name = "Beat Drop",
    category = TRENDING,
    track = MusicTrack.PULSE_DRIVE,
    colors = TemplateColors(0xFFE5304A, 0xFF16060A),
    slots = slots(
        beats(9, 2f) + 4f,
        grade = look("vivid", 0.6f),
        transition = { cut(if (it % 2 == 1) ZOOM_IN else ZOOM_OUT, 0.5f) },
        vary = { index, slot -> if (index % 4 == 0) slot.copy(effects = listOf(fx(SHAKE, 0.45f))) else slot },
    ),
    texts = listOf(
        words("BEAT DROP", 0f, 4f, style(Fonts.ANTON, 0.14f, spacing = 0.02f), enter = TextEnter.POP, exit = TextExit.ZOOM, enterMs = 300, exitMs = 300),
        words("Turn it up", 18f, 4f, style(Fonts.ANTON, 0.08f), enter = TextEnter.POP, y = 0.8f),
    ),
    sounds = listOf(sound("bass_drop", 0f, 0.9f), sound("boom", 18f, 0.7f)),
)

/** A soft glow, a white flash halfway and sparkles, with words that pop. */
private fun glowUp() = template(
    id = "glow-up",
    name = "Glow Up",
    category = TRENDING,
    track = MusicTrack.PARTY_LIGHTS,
    colors = TemplateColors(0xFFFF8FC7, 0xFF3A1752),
    slots = slots(
        beats(8, 4f),
        grade = look("warm", 0.4f, Adjustments(exposure = 0.05f)),
        effects = listOf(fx(GLOW, 0.45f)),
        transition = { cut(if (it == 4) DIP_WHITE else DISSOLVE, 1f) },
    ),
    texts = listOf(
        words("GLOW UP", 0f, 4f, style(Fonts.MONOTON, 0.13f, glow = 0xCCFF8FC7.toInt()), enter = TextEnter.POP, enterMs = 400),
        words("before", 4f, 4f, style(Fonts.BLACK, 0.07f), enter = TextEnter.POP, y = 0.82f),
        words("after", 16f, 4f, style(Fonts.BLACK, 0.07f), enter = TextEnter.POP, y = 0.82f),
        words("new era", 28f, 4f, style(Fonts.BLACK, 0.07f), enter = TextEnter.POP, y = 0.82f),
    ),
    overlays = listOf(
        sticker("sparkle", 0f, 8f, x = 0.8f, y = 0.2f, scale = 0.22f),
        sticker("sparkle", 16f, 8f, x = 0.2f, y = 0.72f, scale = 0.16f),
        sticker("sparkle", 24f, 8f, x = 0.78f, y = 0.68f, scale = 0.2f),
    ),
    sounds = listOf(sound("sparkle", 0f, 0.8f), sound("pop", 16f, 0.6f), sound("sparkle", 28f, 0.7f)),
)

/** One- and two-beat cuts that glitch in on the longer shots. */
private fun rapidFire(): Template {
    val lengths = listOf(2f, 2f, 1f, 1f, 2f, 2f, 1f, 1f, 2f, 2f, 2f, 4f)
    return template(
        id = "rapid-fire",
        name = "Rapid Fire",
        category = TRENDING,
        track = MusicTrack.QUICK_CUTS,
        colors = TemplateColors(0xFF3D7BFF, 0xFF070A1C),
        slots = slots(
            lengths,
            grade = look("cool", 0.5f, Adjustments(contrast = 0.15f)),
            transition = { if (lengths[it] >= 2f) cut(GLITCH_CUT, 0.5f) else null },
            vary = { index, slot -> if (index == 4 || index == 8) slot.copy(effects = listOf(fx(GLITCH, 0.35f))) else slot },
        ),
        texts = listOf(
            words("RAPID FIRE", 0f, 4f, style(Fonts.BEBAS, 0.16f, spacing = 0.04f), enter = TextEnter.ZOOM, enterMs = 200, exitMs = 200),
            words("No skips", 18f, 4f, style(Fonts.BEBAS, 0.08f), enter = TextEnter.POP, y = 0.82f),
        ),
        sounds = listOf(sound("glitch", 0f, 0.7f), sound("swish", 6f, 0.5f), sound("swish", 14f, 0.5f)),
    )
}

// --- Cinematic ------------------------------------------------------------------------------

/** Teal and orange, long dissolves and a serif title over the opening. */
private fun widescreen() = template(
    id = "widescreen",
    name = "Widescreen",
    category = CINEMATIC,
    track = MusicTrack.WIDE_HORIZONS,
    colors = TemplateColors(0xFF1F6F78, 0xFF2B1608),
    slots = slots(
        beats(6, 4f),
        grade = look("teal_orange", 0.85f, Adjustments(contrast = 0.1f, vignette = 0.2f)),
        transition = { cut(DISSOLVE, 2f) },
    ),
    texts = listOf(
        words("The journey", 1f, 6f, style(Fonts.ABRIL, 0.1f, spacing = 0.02f), enterMs = 1_000, exitMs = 800, y = 0.48f),
        words("A FILM BY YOU", 2f, 5f, style(Fonts.LIGHT, 0.035f, bold = false, spacing = 0.35f), enterMs = 1_000, exitMs = 800, y = 0.6f, lane = 1),
    ),
    sounds = listOf(sound("whoosh", 0f, 0.5f)),
)

/** Dusk and noir in turn, slow zoom-ins, film grain and a neon-lit title. */
private fun nightDrive() = template(
    id = "night-drive",
    name = "Night Drive",
    category = CINEMATIC,
    track = MusicTrack.NEON_RUSH,
    colors = TemplateColors(0xFF3B1E6E, 0xFF05040D),
    slots = slots(
        beats(8, 4f),
        effects = listOf(fx(FILM, 0.35f)),
        transition = { cut(BLUR, 1f) },
        motion = { SlotMotion.ZOOM_IN },
        vary = { index, slot -> slot.copy(grade = if (index % 2 == 0) look("dusk", 0.8f) else look("noir", 0.7f)) },
    ),
    texts = listOf(
        words("NIGHT DRIVE", 0f, 8f, style(Fonts.AUDIOWIDE, 0.09f, spacing = 0.1f, glow = 0xCCFF4D9E.toInt()), enterMs = 800, exitMs = 600),
        words("After dark", 24f, 8f, style(Fonts.AUDIOWIDE, 0.05f, spacing = 0.1f, glow = 0xCCFF4D9E.toInt()), enterMs = 800, y = 0.85f),
    ),
    sounds = listOf(sound("whoosh", 0f, 0.5f)),
)

/** Dips through black, light leaks, a rise into a boom and a closing title. */
private fun epicReveal() = template(
    id = "epic-reveal",
    name = "Epic Reveal",
    category = CINEMATIC,
    track = MusicTrack.STILL_WATER,
    colors = TemplateColors(0xFFFFB347, 0xFF0B0704),
    slots = slots(
        beats(5, 4f) + 8f,
        grade = look("film", 0.5f, Adjustments(contrast = 0.15f)),
        effects = listOf(fx(LIGHT_LEAK, 0.35f)),
        transition = { cut(DIP_BLACK, 2f) },
    ),
    texts = listOf(
        words("GET READY", 1f, 3f, style(Fonts.SERIF, 0.05f, spacing = 0.3f), enterMs = 1_000, exitMs = 600),
        words("COMING SOON", 21f, 7f, style(Fonts.SERIF, 0.1f, spacing = 0.15f), enterMs = 1_500, exitMs = 800),
    ),
    sounds = listOf(sound("rise", 16f, 0.6f), sound("boom", 20f, 0.8f)),
)

// --- Gaming ---------------------------------------------------------------------------------

/** Glitch cuts, a pixel-font title, stars and a closing "GG". */
private fun levelUp() = template(
    id = "level-up",
    name = "Level Up",
    category = GAMING,
    track = MusicTrack.QUICK_CUTS,
    colors = TemplateColors(0xFF9B5CF6, 0xFF120A26),
    slots = slots(
        listOf(4f) + beats(8, 2f) + 4f,
        grade = look("vivid", 0.7f),
        transition = { cut(GLITCH_CUT, 0.5f) },
    ),
    texts = listOf(
        words("LEVEL UP", 0f, 4f, style(Fonts.PRESS_START, 0.08f, color = YELLOW, outline = INK), enter = TextEnter.POP, loop = TextLoop.PULSE, enterMs = 300),
        words("GG", 20f, 4f, style(Fonts.PRESS_START, 0.14f, color = YELLOW, outline = INK), enter = TextEnter.POP, enterMs = 300),
    ),
    overlays = listOf(
        sticker("star", 0f, 4f, x = 0.2f, y = 0.3f, scale = 0.18f, rotation = -12f),
        sticker("star", 0f, 4f, x = 0.8f, y = 0.7f, scale = 0.14f, rotation = 10f),
        sticker("star", 20f, 4f, x = 0.5f, y = 0.3f, scale = 0.22f),
    ),
    sounds = listOf(sound("glitch", 0f, 0.6f), sound("ding", 20f, 0.8f)),
)

/** A worn tape look, pushes left and right, pixel-font captions and a lightning bolt. */
private fun pixelRush() = template(
    id = "pixel-rush",
    name = "Pixel Rush",
    category = GAMING,
    track = MusicTrack.NEON_RUSH,
    colors = TemplateColors(0xFF2EC27E, 0xFF03140C),
    slots = slots(
        beats(8, 4f),
        grade = look("vivid", 0.4f),
        effects = listOf(fx(VHS, 0.5f)),
        transition = { cut(if (it % 2 == 1) PUSH_LEFT else PUSH_RIGHT, 1f) },
    ),
    texts = listOf(
        words("PIXEL RUSH", 0f, 4f, style(Fonts.PRESS_START, 0.07f, outline = INK), enter = TextEnter.POP, enterMs = 300),
        words("PLAYER 1", 0f, 4f, style(Fonts.PRESS_START, 0.035f, outline = INK), y = 0.12f, lane = 1),
        words("COMBO x3", 16f, 4f, style(Fonts.PRESS_START, 0.05f, color = YELLOW, outline = INK), enter = TextEnter.POP, enterMs = 300, y = 0.8f),
        words("HIGH SCORE", 28f, 4f, style(Fonts.PRESS_START, 0.06f, color = YELLOW, outline = INK), enter = TextEnter.POP, enterMs = 300),
    ),
    overlays = listOf(sticker("lightning", 16f, 8f, x = 0.8f, y = 0.22f, scale = 0.22f)),
    sounds = listOf(sound("glitch", 0f, 0.6f), sound("pop", 16f, 0.6f), sound("ding", 28f, 0.7f)),
)

/** Shakes on the big moments, a spin halfway, a trophy, confetti and applause. */
private fun victoryLap() = template(
    id = "victory-lap",
    name = "Victory Lap",
    category = GAMING,
    track = MusicTrack.PULSE_DRIVE,
    colors = TemplateColors(0xFFFFD23F, 0xFF2A1A00),
    slots = slots(
        beats(8, 4f),
        grade = look("vivid", 0.5f),
        transition = { cut(if (it == 4) SPIN else ZOOM_IN, 1f) },
        vary = { index, slot -> if (index == 0 || index == 4 || index == 7) slot.copy(effects = listOf(fx(SHAKE, 0.45f))) else slot },
    ),
    texts = listOf(
        words("VICTORY", 0f, 4f, style(Fonts.BANGERS, 0.15f, color = YELLOW, outline = INK), enter = TextEnter.POP, enterMs = 300),
        words("CHAMPION", 28f, 4f, style(Fonts.BANGERS, 0.12f, color = YELLOW, outline = INK), enter = TextEnter.POP, enterMs = 300, y = 0.62f),
    ),
    overlays = listOf(
        sticker("confetti", 28f, 4f, x = 0.5f, y = 0.4f, scale = 0.9f),
        sticker("trophy", 28f, 4f, x = 0.5f, y = 0.36f, scale = 0.32f),
    ),
    sounds = listOf(sound("boom", 0f, 0.7f), sound("applause", 28f, 0.9f)),
)

// --- Travel ---------------------------------------------------------------------------------

/** A warm look, slides from one place to the next and a map pin over the title. */
private fun passport() = template(
    id = "passport",
    name = "Passport",
    category = TRAVEL,
    track = MusicTrack.OPEN_ROAD,
    colors = TemplateColors(0xFFFF9636, 0xFF2B1305),
    slots = slots(
        beats(8, 4f),
        grade = look("warm", 0.7f),
        transition = { cut(SLIDE_LEFT, 1f) },
    ),
    texts = listOf(
        words("OUR TRIP", 0f, 6f, style(Fonts.BEBAS, 0.15f, spacing = 0.04f), enter = TextEnter.SLIDE_UP, enterMs = 600, y = 0.46f),
        words("SUMMER", 1f, 5f, style(Fonts.LIGHT, 0.045f, bold = false, spacing = 0.4f), y = 0.58f, lane = 1),
        words("Next stop", 16f, 4f, style(Fonts.BEBAS, 0.07f), enter = TextEnter.SLIDE_LEFT, y = 0.84f),
    ),
    overlays = listOf(sticker("map-pin", 0f, 6f, x = 0.5f, y = 0.3f, scale = 0.2f)),
    sounds = listOf(sound("whoosh", 0f, 0.5f)),
)

/** Pushes along the road, photos that pan, and a paper plane there and back. */
private fun roadTrip() = template(
    id = "road-trip",
    name = "Road Trip",
    category = TRAVEL,
    track = MusicTrack.OPEN_ROAD,
    colors = TemplateColors(0xFF8ED6FF, 0xFF0D2A3A),
    slots = slots(
        beats(10, 4f),
        grade = look("film", 0.6f),
        transition = { cut(PUSH_LEFT, 1f) },
        motion = { if (it % 2 == 0) SlotMotion.PAN_RIGHT else SlotMotion.PAN_LEFT },
    ),
    texts = listOf(
        words("ROAD TRIP", 0f, 6f, style(Fonts.ANTON, 0.14f, spacing = 0.02f), enter = TextEnter.SLIDE_RIGHT, enterMs = 600),
        words("Until next time", 34f, 6f, style(Fonts.MEDIUM, 0.055f), enterMs = 800, y = 0.82f),
    ),
    overlays = listOf(
        sticker("plane", 0f, 8f, x = 0.24f, y = 0.2f, scale = 0.22f, rotation = -15f),
        sticker("plane", 32f, 8f, x = 0.76f, y = 0.2f, scale = 0.2f, rotation = 15f),
    ),
    sounds = listOf(sound("whoosh", 0f, 0.5f), sound("swish", 32f, 0.4f)),
)

/** Bright colour, warm light, dissolves, a sun and a script title. */
private fun islandDays() = template(
    id = "island-days",
    name = "Island Days",
    category = TRAVEL,
    track = MusicTrack.GOLDEN_HOUR,
    colors = TemplateColors(0xFF19B5C9, 0xFFF2D49B),
    slots = slots(
        beats(8, 4f),
        grade = look("vivid", 0.6f, Adjustments(temperature = 0.1f)),
        transition = { cut(DISSOLVE, 1f) },
    ),
    texts = listOf(
        words("Island days", 0f, 6f, style(Fonts.PACIFICO, 0.12f), enterMs = 800, y = 0.42f),
        words("Sun, sand, us", 24f, 6f, style(Fonts.PACIFICO, 0.07f), enterMs = 800, y = 0.82f),
    ),
    overlays = listOf(sticker("sun", 0f, 8f, x = 0.8f, y = 0.15f, scale = 0.26f)),
    sounds = listOf(sound("chime", 0f, 0.5f)),
)

// --- Social ---------------------------------------------------------------------------------

/** Quick hard cuts with words that pop: a day in two-beat shots. */
private fun dailyDump() = template(
    id = "daily-dump",
    name = "Daily Dump",
    category = SOCIAL,
    track = MusicTrack.FEED_LOOP,
    colors = TemplateColors(0xFFFF6B6B, 0xFF4A1020),
    slots = slots(
        listOf(4f) + beats(10, 2f) + 4f,
        grade = look("vivid", 0.3f),
        transition = { if (it == 6) cut(ZOOM_IN, 0.5f) else null },
    ),
    texts = listOf(
        words("DAILY DUMP", 0f, 4f, style(Fonts.BEBAS, 0.14f, spacing = 0.04f), enter = TextEnter.POP, enterMs = 300),
        words("mood", 12f, 2f, style(Fonts.BLACK, 0.08f), enter = TextEnter.POP, enterMs = 200, y = 0.2f),
        words("same time tomorrow?", 24f, 4f, style(Fonts.MEDIUM, 0.05f), y = 0.85f),
    ),
    overlays = listOf(sticker("smile", 12f, 4f, x = 0.82f, y = 0.2f, scale = 0.2f)),
    sounds = listOf(sound("pop", 0f, 0.7f), sound("pop", 12f, 0.6f), sound("tap", 24f, 0.6f)),
)

/** A speech bubble, words typed out on three lanes, and slides up from one part to the next. */
private fun storyTime() = template(
    id = "story-time",
    name = "Story Time",
    category = SOCIAL,
    track = MusicTrack.CLEAR_PATH,
    colors = TemplateColors(0xFFFFE08A, 0xFF2E2414),
    slots = slots(
        listOf(6f) + beats(4, 4f) + 6f,
        transition = { cut(SLIDE_UP, 1f) },
    ),
    texts = listOf(
        words("Story time", 0.5f, 5.5f, style(Fonts.MONO, 0.075f, color = INK, shadow = false), enter = TextEnter.TYPEWRITER, enterMs = 1_200, y = 0.46f),
        words("Part 1", 0f, 28f, style(Fonts.MEDIUM, 0.04f, color = INK, shadow = false, background = WHITE), y = 0.1f, lane = 1),
        words("So this happened", 6f, 8f, style(Fonts.MONO, 0.055f), enter = TextEnter.TYPEWRITER, enterMs = 1_200, y = 0.8f, lane = 2),
        words("And then", 14f, 8f, style(Fonts.MONO, 0.055f), enter = TextEnter.TYPEWRITER, enterMs = 800, y = 0.8f, lane = 2),
        words("The end", 22f, 6f, style(Fonts.MONO, 0.055f), enter = TextEnter.TYPEWRITER, enterMs = 800, y = 0.8f, lane = 2),
    ),
    overlays = listOf(sticker("speech", 0f, 6f, x = 0.5f, y = 0.48f, scale = 0.62f)),
    sounds = listOf(sound("typewriter", 0.5f, 0.7f), sound("typewriter", 6f, 0.5f), sound("pop", 22f, 0.5f)),
)

/** Zooms from one shot into the next, and an ending that asks to go round again. */
private fun loopIt() = template(
    id = "loop-it",
    name = "Loop It",
    category = SOCIAL,
    track = MusicTrack.FEED_LOOP,
    colors = TemplateColors(0xFF00C2A8, 0xFF06201C),
    slots = slots(
        beats(6, 4f),
        grade = look("vivid", 0.5f),
        transition = { cut(ZOOM_IN, 1f) },
    ),
    texts = listOf(
        words("LOOP IT", 0f, 4f, style(Fonts.BANGERS, 0.14f, outline = INK), enter = TextEnter.ZOOM, enterMs = 400),
        words("AGAIN?", 20f, 4f, style(Fonts.BANGERS, 0.12f, outline = INK), enter = TextEnter.POP, enterMs = 300),
    ),
    overlays = listOf(sticker("arrow", 20f, 4f, x = 0.5f, y = 0.72f, scale = 0.24f)),
    sounds = listOf(sound("swish", 0f, 0.6f), sound("rise", 18f, 0.5f)),
)

// --- Business -------------------------------------------------------------------------------

/** Clean wipes, a strong title, and a check mark with a notification when it goes live. */
private fun launchDay() = template(
    id = "launch-day",
    name = "Launch Day",
    category = BUSINESS,
    track = MusicTrack.CLEAR_PATH,
    colors = TemplateColors(0xFF2B59C3, 0xFF0E1A3A),
    slots = slots(
        listOf(6f) + beats(4, 4f) + 6f,
        transition = { cut(WIPE_LEFT, 1f) },
    ),
    texts = listOf(
        words("LAUNCH DAY", 0f, 6f, style(Fonts.ARCHIVO_BLACK, 0.11f, spacing = 0.02f), enter = TextEnter.SLIDE_UP, enterMs = 600, y = 0.45f),
        words("Now available", 1f, 5f, style(Fonts.MEDIUM, 0.045f, bold = false), y = 0.6f, lane = 1),
        words("It's live", 22f, 6f, style(Fonts.ARCHIVO_BLACK, 0.08f), enter = TextEnter.POP, enterMs = 300, y = 0.68f),
    ),
    overlays = listOf(sticker("check", 22f, 6f, x = 0.5f, y = 0.4f, scale = 0.24f)),
    sounds = listOf(sound("swish", 0f, 0.4f), sound("notification", 22f, 0.8f)),
)

/** Slides back and forth inside corner marks, with a name on a lower third. */
private fun spotlight() = template(
    id = "spotlight",
    name = "Spotlight",
    category = BUSINESS,
    track = MusicTrack.PULSE_DRIVE,
    colors = TemplateColors(0xFF3A3326, 0xFF0A0A0C),
    slots = slots(
        beats(8, 4f),
        grade = look("film", 0.3f),
        transition = { cut(if (it % 2 == 1) SLIDE_LEFT else SLIDE_RIGHT, 1f) },
    ),
    texts = listOf(
        words("In the spotlight", 0f, 6f, style(Fonts.AUDIOWIDE, 0.08f, spacing = 0.04f), enterMs = 800, exitMs = 600),
        words("Your name", 8f, 6f, style(Fonts.MEDIUM, 0.05f, background = 0xB3000000.toInt()), enterMs = 400, y = 0.84f),
    ),
    overlays = listOf(frame("corners", WIDE, 0f, 32f)),
    sounds = listOf(sound("whoosh", 0f, 0.5f)),
)

/** Calm dissolves and lower thirds for each part of the news. */
private fun teamUpdate() = template(
    id = "team-update",
    name = "Team Update",
    category = BUSINESS,
    track = MusicTrack.STILL_WATER,
    colors = TemplateColors(0xFF5B7C99, 0xFF14202B),
    slots = slots(
        beats(6, 6f),
        grade = look("matte", 0.4f),
        transition = { cut(DISSOLVE, 2f) },
    ),
    texts = listOf(
        words("Team update", 0f, 6f, style(Fonts.ARCHIVO_BLACK, 0.09f), enterMs = 800, exitMs = 600),
        words("This week", 6f, 6f, style(Fonts.MEDIUM, 0.045f, background = 0xB3000000.toInt()), y = 0.86f),
        words("What we shipped", 12f, 6f, style(Fonts.MEDIUM, 0.045f, background = 0xB3000000.toInt()), y = 0.86f),
        words("What's next", 24f, 6f, style(Fonts.MEDIUM, 0.045f, background = 0xB3000000.toInt()), y = 0.86f),
        words("Thank you", 30f, 6f, style(Fonts.ARCHIVO_BLACK, 0.08f), enterMs = 800),
    ),
    sounds = listOf(sound("chime", 0f, 0.4f)),
)

// --- Photography ----------------------------------------------------------------------------

/** Photos first, a matte look and slow zooms in and out. */
private fun portfolio() = template(
    id = "portfolio",
    name = "Portfolio",
    category = PHOTOGRAPHY,
    track = MusicTrack.STILL_WATER,
    colors = TemplateColors(0xFF8C8578, 0xFF1A1917),
    slots = slots(
        beats(8, 4f),
        grade = look("matte", 0.7f),
        hint = MediaHint.PREFER_PHOTO,
        transition = { cut(DISSOLVE, 1f) },
        motion = { if (it % 2 == 0) SlotMotion.ZOOM_IN else SlotMotion.ZOOM_OUT },
    ),
    texts = listOf(
        words("Portfolio", 0f, 6f, style(Fonts.ABRIL, 0.1f), enterMs = 1_000, exitMs = 800, y = 0.46f),
        words("YOUR NAME", 1f, 5f, style(Fonts.LIGHT, 0.035f, bold = false, spacing = 0.35f), enterMs = 1_000, y = 0.58f, lane = 1),
    ),
    sounds = listOf(sound("shutter", 0f, 0.6f)),
)

/** Black and white in a film strip, a shutter on every frame. */
private fun contactSheet() = template(
    id = "contact-sheet",
    name = "Contact Sheet",
    category = PHOTOGRAPHY,
    track = MusicTrack.LATE_TAPE,
    colors = TemplateColors(0xFF6E6E6E, 0xFF0E0E0E),
    slots = slots(
        beats(8, 3f),
        grade = look("mono", 1f, Adjustments(contrast = 0.1f)),
        hint = MediaHint.PREFER_PHOTO,
    ),
    texts = listOf(
        words("Contact sheet", 0f, 3f, style(Fonts.MONO, 0.07f), enterMs = 600, exitMs = 400),
        words("ROLL 01", 0f, 24f, style(Fonts.MONO, 0.035f, spacing = 0.2f), y = 0.06f, lane = 1),
    ),
    overlays = listOf(frame("film", FOUR_FIVE, 0f, 24f)),
    sounds = List(8) { sound("shutter", it * 3f, 0.6f) },
)

/** Warm light in an instant photo's frame, with words written on its edge. */
private fun goldenLight() = template(
    id = "golden-light",
    name = "Golden Light",
    category = PHOTOGRAPHY,
    track = MusicTrack.GOLDEN_HOUR,
    colors = TemplateColors(0xFFFFC26B, 0xFF5A2E0C),
    slots = slots(
        beats(6, 4f),
        grade = look("warm", 0.8f, Adjustments(saturation = 0.05f)),
        transition = { cut(DISSOLVE, 1f) },
    ),
    texts = listOf(
        words("Golden hour", 0f, 24f, style(Fonts.PACIFICO, 0.055f, color = INK, shadow = false), enterMs = 800, y = 0.92f),
    ),
    overlays = listOf(frame("instant", FOUR_FIVE, 0f, 24f)),
    sounds = listOf(sound("shutter", 0f, 0.5f)),
)

// --- Birthday -------------------------------------------------------------------------------

/** Balloons, a party hat, confetti at the end and a title that pops. */
private fun partyTime() = template(
    id = "party-time",
    name = "Party Time",
    category = BIRTHDAY,
    track = MusicTrack.PARTY_LIGHTS,
    colors = TemplateColors(0xFFFF7A45, 0xFFE5306B),
    slots = slots(
        beats(8, 4f),
        grade = look("vivid", 0.5f),
        transition = { cut(ZOOM_OUT, 1f) },
    ),
    texts = listOf(
        words("Party time", 0f, 6f, style(Fonts.ARCHIVO_BLACK, 0.12f), enter = TextEnter.POP, enterMs = 400, y = 0.48f),
        words("Best night ever", 26f, 6f, style(Fonts.ARCHIVO_BLACK, 0.07f), enter = TextEnter.POP, enterMs = 300, y = 0.82f),
    ),
    overlays = listOf(
        sticker("balloons", 0f, 8f, x = 0.2f, y = 0.3f, scale = 0.3f),
        sticker("party-hat", 0f, 8f, x = 0.62f, y = 0.24f, scale = 0.22f, rotation = 15f),
        sticker("confetti", 26f, 6f, x = 0.5f, y = 0.45f, scale = 1f),
    ),
    sounds = listOf(sound("pop", 0f, 0.7f), sound("sparkle", 26f, 0.6f)),
)

/** A cake, sparkles and a script greeting over a soft, faded look. */
private fun makeAWish() = template(
    id = "make-a-wish",
    name = "Make a Wish",
    category = BIRTHDAY,
    track = MusicTrack.PAPER_MEMORIES,
    colors = TemplateColors(0xFFE8A0BF, 0xFF2A1420),
    slots = slots(
        beats(6, 4f),
        grade = look("fade", 0.4f, Adjustments(temperature = 0.08f)),
        transition = { cut(DISSOLVE, 1f) },
    ),
    texts = listOf(
        words("Happy birthday", 0f, 6f, style(Fonts.GREAT_VIBES, 0.12f, color = CREAM), enterMs = 1_000, exitMs = 800, y = 0.42f),
        words("Make a wish", 18f, 6f, style(Fonts.GREAT_VIBES, 0.1f, color = CREAM), enterMs = 1_000, y = 0.8f),
    ),
    overlays = listOf(
        sticker("cake", 0f, 6f, x = 0.5f, y = 0.66f, scale = 0.3f),
        sticker("sparkle", 18f, 6f, x = 0.76f, y = 0.26f, scale = 0.18f),
    ),
    sounds = listOf(sound("sparkle", 0f, 0.7f), sound("chime", 18f, 0.5f)),
)

/** Flash cuts through white, bursts behind the words and a name to finish. */
private fun birthdayBurst() = template(
    id = "birthday-burst",
    name = "Birthday Burst",
    category = BIRTHDAY,
    track = MusicTrack.PARTY_LIGHTS,
    colors = TemplateColors(0xFFFFC93C, 0xFFFF4D5E),
    slots = slots(
        listOf(4f) + beats(8, 2f) + 4f,
        grade = look("vivid", 0.6f),
        transition = { cut(DIP_WHITE, 0.5f) },
        vary = { index, slot -> if (index == 0 || index == 9) slot.copy(effects = listOf(fx(GLOW, 0.3f))) else slot },
    ),
    texts = listOf(
        words("HAPPY BIRTHDAY", 0f, 4f, style(Fonts.BANGERS, 0.12f, color = YELLOW, outline = INK), enter = TextEnter.POP, enterMs = 300, y = 0.45f),
        words("Your name", 20f, 4f, style(Fonts.BANGERS, 0.12f, color = YELLOW, outline = INK), enter = TextEnter.POP, enterMs = 300),
    ),
    overlays = listOf(
        sticker("burst", 0f, 4f, x = 0.5f, y = 0.45f, scale = 0.8f),
        sticker("burst", 20f, 4f, x = 0.5f, y = 0.5f, scale = 0.7f),
    ),
    sounds = listOf(sound("pop", 0f, 0.7f), sound("pop", 20f, 0.7f)),
)

// --- Slideshow ------------------------------------------------------------------------------

/** Photos that drift in turn, dissolves and a vintage look. */
private fun memoryLane() = template(
    id = "memory-lane",
    name = "Memory Lane",
    category = SLIDESHOW,
    track = MusicTrack.PAPER_MEMORIES,
    colors = TemplateColors(0xFFC9A27E, 0xFF3B2A1C),
    slots = slots(
        beats(10, 3f),
        grade = look("vintage", 0.8f),
        hint = MediaHint.PREFER_PHOTO,
        transition = { cut(DISSOLVE, 1f) },
        motion = { listOf(SlotMotion.ZOOM_IN, SlotMotion.PAN_RIGHT, SlotMotion.ZOOM_OUT, SlotMotion.PAN_LEFT)[it % 4] },
    ),
    texts = listOf(
        words("Memory lane", 0f, 5f, style(Fonts.SERIF, 0.09f, italic = true), enterMs = 1_200, exitMs = 800),
        words("Always", 26f, 4f, style(Fonts.SERIF, 0.08f, italic = true), enterMs = 1_200),
    ),
    sounds = listOf(sound("chime", 0f, 0.4f)),
)

/** Pastel colour, a slide for each season and its name. */
private fun seasons() = template(
    id = "seasons",
    name = "Seasons",
    category = SLIDESHOW,
    track = MusicTrack.STILL_WATER,
    colors = TemplateColors(0xFF9ED8C9, 0xFF5E4B7A),
    slots = slots(
        beats(8, 4f),
        grade = look("pastel", 0.8f),
        transition = { cut(SLIDE_LEFT, 1f) },
        motion = { SlotMotion.ZOOM_IN },
    ),
    texts = listOf("Spring", "Summer", "Autumn", "Winter").mapIndexed { index, season ->
        words(season, index * 8f, 8f, style(Fonts.PACIFICO, 0.08f), enter = TextEnter.SLIDE_LEFT, enterMs = 600, y = 0.84f)
    },
    sounds = listOf(sound("chime", 0f, 0.4f)),
)

/** Faded colour in an instant photo's frame, with a line written beneath. */
private fun familyAlbum() = template(
    id = "family-album",
    name = "Family Album",
    category = SLIDESHOW,
    track = MusicTrack.LATE_TAPE,
    colors = TemplateColors(0xFFE6D5B8, 0xFF4A3B2A),
    slots = slots(
        beats(8, 4f),
        grade = look("fade", 0.7f),
        hint = MediaHint.PREFER_PHOTO,
        transition = { cut(DISSOLVE, 1f) },
        motion = { SlotMotion.ZOOM_IN },
    ),
    texts = listOf(
        words("Our family", 0f, 16f, style(Fonts.GREAT_VIBES, 0.07f, color = INK, shadow = false), enterMs = 800, y = 0.9f),
        words("Together", 16f, 16f, style(Fonts.GREAT_VIBES, 0.07f, color = INK, shadow = false), enterMs = 800, y = 0.9f),
    ),
    overlays = listOf(frame("instant", WIDE, 0f, 32f)),
    sounds = listOf(sound("shutter", 0f, 0.4f)),
)

// --- Intro and outro ------------------------------------------------------------------------

/** A huge title popping in on a gradient card with a boom, then the person's clip. */
private fun boldIntro() = template(
    id = "bold-intro",
    name = "Bold Intro",
    category = INTRO_OUTRO,
    track = MusicTrack.PULSE_DRIVE,
    colors = TemplateColors(0xFFFF6A3D, 0xFF1A0A05),
    slots = listOf(
        TemplateSlot(beats = 4f, art = card("ember", WIDE)),
        TemplateSlot(beats = 6f, transition = cut(ZOOM_IN, 1f)),
    ),
    texts = listOf(
        words("WELCOME", 0f, 4f, style(Fonts.ANTON, 0.22f, spacing = 0.02f), enter = TextEnter.POP, exit = TextExit.ZOOM, enterMs = 300, exitMs = 300),
        words("Let's begin", 5f, 5f, style(Fonts.ANTON, 0.07f), enterMs = 600, y = 0.82f),
    ),
    sounds = listOf(sound("boom", 0f, 0.9f), sound("whoosh", 3.5f, 0.5f)),
)

/** A neon title that zooms in and pulses over two glowing shots. */
private fun neonTitle() = template(
    id = "neon-title",
    name = "Neon Title",
    category = INTRO_OUTRO,
    track = MusicTrack.NEON_RUSH,
    colors = TemplateColors(0xFFFF4D9E, 0xFF14051F),
    slots = slots(
        beats(2, 6f),
        grade = look("dusk", 0.5f),
        effects = listOf(fx(GLOW, 0.55f)),
        transition = { cut(DISSOLVE, 1f) },
    ),
    texts = listOf(
        words("NEON", 1f, 10f, style(Fonts.MONOTON, 0.16f, color = PINK, glow = 0xFFFF4D9E.toInt()), enter = TextEnter.ZOOM, loop = TextLoop.PULSE, enterMs = 800, exitMs = 500),
    ),
    sounds = listOf(sound("rise", 0f, 0.8f)),
)

/** The person's last clip, then a dark card that thanks the viewer, with a chime. */
private fun theEnd() = template(
    id = "the-end",
    name = "The End",
    category = INTRO_OUTRO,
    track = MusicTrack.CLEAR_PATH,
    colors = TemplateColors(0xFF4B4B5C, 0xFF050507),
    slots = listOf(
        TemplateSlot(beats = 4f),
        TemplateSlot(beats = 6f, transition = cut(DIP_BLACK, 1f), art = card("ink", WIDE)),
    ),
    texts = listOf(
        words("Thanks for watching", 4.5f, 5.5f, style(Fonts.ABRIL, 0.12f), enterMs = 800, exitMs = 600, y = 0.46f),
        words("See you next time", 6f, 4f, style(Fonts.LIGHT, 0.045f, bold = false, spacing = 0.1f), enterMs = 800, y = 0.62f, lane = 1),
    ),
    sounds = listOf(sound("chime", 4f, 0.8f)),
)
