package com.frameflow.studio.feature.editor

/**
 * The panel that replaces the tool row while it is open. Speed, Volume, Duration, Ratio and the
 * sound panels (Audio, Sounds, Record) are for video projects; Adjust, Filters, Layers and Info
 * for photo projects; Crop for both.
 */
enum class EditorTool { SPEED, VOLUME, CROP, DURATION, RATIO, ADJUST, FILTERS, LAYERS, INFO, AUDIO, SOUNDS, RECORD }

/** A panel for the whole project, not the selected clip: it stays open whatever is selected. */
internal val EditorTool.isForProject: Boolean
    get() = this == EditorTool.RATIO || this == EditorTool.AUDIO || this == EditorTool.SOUNDS || this == EditorTool.RECORD
