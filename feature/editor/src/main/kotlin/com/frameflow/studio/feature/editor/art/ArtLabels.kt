package com.frameflow.studio.feature.editor.art

import androidx.annotation.StringRes
import com.frameflow.studio.core.media.art.Backdrop
import com.frameflow.studio.core.media.art.FrameArt
import com.frameflow.studio.core.media.art.StickerArt
import com.frameflow.studio.core.model.ShapeKind
import com.frameflow.studio.feature.editor.R

/** A sticker's name in the app's language; also what a screen reader says for its tile. */
@get:StringRes
internal val StickerArt.label: Int
    get() = when (this) {
        StickerArt.HEART -> R.string.editor_sticker_heart
        StickerArt.STAR -> R.string.editor_sticker_star
        StickerArt.SPARKLE -> R.string.editor_sticker_sparkle
        StickerArt.ARROW -> R.string.editor_sticker_arrow
        StickerArt.SPEECH -> R.string.editor_sticker_speech
        StickerArt.THOUGHT -> R.string.editor_sticker_thought
        StickerArt.BADGE -> R.string.editor_sticker_badge
        StickerArt.PARTY_HAT -> R.string.editor_sticker_party_hat
        StickerArt.BALLOONS -> R.string.editor_sticker_balloons
        StickerArt.CROWN -> R.string.editor_sticker_crown
        StickerArt.FLAME -> R.string.editor_sticker_flame
        StickerArt.MUSIC_NOTE -> R.string.editor_sticker_music_note
        StickerArt.CAMERA -> R.string.editor_sticker_camera
        StickerArt.PLANE -> R.string.editor_sticker_plane
        StickerArt.MAP_PIN -> R.string.editor_sticker_map_pin
        StickerArt.SUN -> R.string.editor_sticker_sun
        StickerArt.MOON -> R.string.editor_sticker_moon
        StickerArt.CLOUD -> R.string.editor_sticker_cloud
        StickerArt.RAINBOW -> R.string.editor_sticker_rainbow
        StickerArt.TROPHY -> R.string.editor_sticker_trophy
        StickerArt.GIFT -> R.string.editor_sticker_gift
        StickerArt.CAKE -> R.string.editor_sticker_cake
        StickerArt.LIGHTNING -> R.string.editor_sticker_lightning
        StickerArt.CLAPPER -> R.string.editor_sticker_clapper
        StickerArt.SMILE -> R.string.editor_sticker_smile
        StickerArt.CONFETTI -> R.string.editor_sticker_confetti
        StickerArt.BURST -> R.string.editor_sticker_burst
        StickerArt.FLOWER -> R.string.editor_sticker_flower
        StickerArt.GEM -> R.string.editor_sticker_gem
        StickerArt.CHECK -> R.string.editor_sticker_check
    }

/** A shape's name in the app's language. */
@get:StringRes
internal val ShapeKind.label: Int
    get() = when (this) {
        ShapeKind.RECT -> R.string.editor_shape_rect
        ShapeKind.ROUNDED -> R.string.editor_shape_rounded
        ShapeKind.CIRCLE -> R.string.editor_shape_circle
        ShapeKind.TRIANGLE -> R.string.editor_shape_triangle
        ShapeKind.STAR -> R.string.editor_shape_star
        ShapeKind.HEART -> R.string.editor_shape_heart
        ShapeKind.LINE -> R.string.editor_shape_line
        ShapeKind.ARROW -> R.string.editor_shape_arrow
    }

/** A frame's name in the app's language. */
@get:StringRes
internal val FrameArt.label: Int
    get() = when (this) {
        FrameArt.INSTANT -> R.string.editor_frame_instant
        FrameArt.FILM -> R.string.editor_frame_film
        FrameArt.VIGNETTE -> R.string.editor_frame_vignette
        FrameArt.DOTS -> R.string.editor_frame_dots
        FrameArt.THIRDS -> R.string.editor_frame_thirds
        FrameArt.CORNERS -> R.string.editor_frame_corners
    }

/** A colour's or gradient's name in the app's language. */
@get:StringRes
internal val Backdrop.label: Int
    get() = when (this) {
        Backdrop.INK -> R.string.editor_backdrop_ink
        Backdrop.GRAPHITE -> R.string.editor_backdrop_graphite
        Backdrop.SLATE -> R.string.editor_backdrop_slate
        Backdrop.FOG -> R.string.editor_backdrop_fog
        Backdrop.SNOW -> R.string.editor_backdrop_snow
        Backdrop.SAND -> R.string.editor_backdrop_sand
        Backdrop.BLUSH -> R.string.editor_backdrop_blush
        Backdrop.CORAL -> R.string.editor_backdrop_coral
        Backdrop.CRIMSON -> R.string.editor_backdrop_crimson
        Backdrop.AMBER -> R.string.editor_backdrop_amber
        Backdrop.MOSS -> R.string.editor_backdrop_moss
        Backdrop.COBALT -> R.string.editor_backdrop_cobalt
        Backdrop.SUNSET -> R.string.editor_backdrop_sunset
        Backdrop.OCEAN -> R.string.editor_backdrop_ocean
        Backdrop.AURORA -> R.string.editor_backdrop_aurora
        Backdrop.PEACH -> R.string.editor_backdrop_peach
        Backdrop.DUSK -> R.string.editor_backdrop_dusk
        Backdrop.MINT -> R.string.editor_backdrop_mint
        Backdrop.EMBER -> R.string.editor_backdrop_ember
        Backdrop.LILAC -> R.string.editor_backdrop_lilac
    }

/** The colours a shape can be drawn in: the twelve solid backdrops, dark to light, then warm to cool. */
internal val SHAPE_COLOURS: List<Backdrop> = Backdrop.entries.filterNot { it.isGradient }
