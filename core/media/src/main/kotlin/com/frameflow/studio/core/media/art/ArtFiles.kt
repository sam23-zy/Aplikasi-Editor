package com.frameflow.studio.core.media.art

import com.frameflow.studio.core.model.OwnedMedia
import java.io.File

/** The file of a picture the app draws; [VERSION] changes when the pictures are drawn differently, so old files are not reused. */
object ArtFiles {
    const val VERSION = 1

    /** `<kind>-<name>-v<VERSION>.png`: `ff-shape:star-ffffcc00-fill` is `shape-star-ffffcc00-fill-v1.png`. */
    fun file(dir: File, uri: String): File {
        require(OwnedMedia.isArt(uri)) { "Not a picture the app draws: $uri" }
        return File(dir, "${nameOf(uri)}-v$VERSION.png")
    }

    /** The URI without `ff-`, its colon a hyphen: `shape-star-ffffcc00-fill`. */
    internal fun nameOf(uri: String): String = uri.removePrefix("ff-").replace(':', '-')
}
