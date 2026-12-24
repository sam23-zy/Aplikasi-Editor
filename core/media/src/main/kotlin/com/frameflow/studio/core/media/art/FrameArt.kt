package com.frameflow.studio.core.media.art

/** The frames drawn over the whole picture, each with a clear centre. */
enum class FrameArt(val id: String) {
    /** A paper border, deeper at the bottom. */
    INSTANT("instant"),

    /** Black bands with sprocket holes along the long edges. */
    FILM("film"),

    /** Darkened, rounded corners. */
    VIGNETTE("vignette"),

    /** A dotted line around the picture. */
    DOTS("dots"),

    /** Guide lines at the thirds. */
    THIRDS("thirds"),

    /** L marks in the four corners. */
    CORNERS("corners"),
    ;

    companion object {
        fun byId(id: String): FrameArt? = entries.firstOrNull { it.id == id }
    }
}
