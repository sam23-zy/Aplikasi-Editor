package com.frameflow.studio.feature.editor

/**
 * The panel that replaces the tool row while it is open. Speed, Volume, Opacity, Chroma key, Mask,
 * Transform, Duration, Ratio, the sound panels (Audio, Sounds, Record), Captions, Transition and the
 * art panels (Stickers, Shapes, Frames, which add overlays, and Backgrounds, cards and the canvas
 * colour) are for video projects; Layers, Border, Cut out, Retouch, Erase, Upscale, Enhance and Info for photo projects; Crop, Adjust, Filters, Effects and
 * Text for both. In a video, Opacity, Chroma key and Mask are for the selected overlay; Transform
 * for the selected main clip; Effects for either; Text for the selected title; Captions for the
 * whole caption track; Transition for a boundary between main clips, opened from its marker on the
 * timeline. In a photo, Text is for the picked text and the rest for the photo.
 */
enum class EditorTool {
    SPEED,
    VOLUME,
    OPACITY,
    CHROMA_KEY,
    MASK,
    TRANSFORM,
    CROP,
    DURATION,
    RATIO,
    ADJUST,
    FILTERS,
    EFFECTS,
    LAYERS,
    INFO,
    AUDIO,
    SOUNDS,
    RECORD,
    VOICEOVER,
    TEXT,
    CAPTIONS,
    TRANSITION,
    BORDER,
    STICKERS,
    SHAPES,
    FRAMES,
    BACKGROUNDS,

    /** The photo's subject cut out, and what shows behind it. */
    CUT_OUT,

    /** The faces in the photo retouched: smoother skin, an even tone, brighter eyes, whiter teeth. */
    RETOUCH,

    /** What is brushed over on the photo removed by Stability AI, the result swapped in for the photo. */
    ERASE,

    /** The photo at two or four times its size, by Stability AI's fast upscaler, swapped in for the photo. */
    UPSCALE,

    /** The photo's detail restored by Stability AI's conservative upscaler, swapped in for the photo. */
    ENHANCE,
}

/** A panel for the whole project, not the selected clip: it stays open whatever is selected. */
internal val EditorTool.isForProject: Boolean
    get() = this == EditorTool.RATIO || this == EditorTool.AUDIO || this == EditorTool.SOUNDS || this == EditorTool.RECORD ||
        this == EditorTool.VOICEOVER || this == EditorTool.CAPTIONS || this in ART_TOOLS

/**
 * The panels that add the app's own pictures, over the picture or as cards on the main track; each
 * stays open for more.
 */
internal val ART_TOOLS = setOf(EditorTool.STICKERS, EditorTool.SHAPES, EditorTool.FRAMES, EditorTool.BACKGROUNDS)
