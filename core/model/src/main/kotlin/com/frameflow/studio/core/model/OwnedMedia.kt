package com.frameflow.studio.core.model

/**
 * Media the app makes, rather than media a person picks: a project's own files, such as voice
 * recordings, as `ff-project:<file name>` (kept in the project's media folder, copied and deleted
 * with it), built-in sounds as `ff-sound:<id>`, and the built-in music as `ff-music:<id>`.
 *
 * The pictures the app draws are named too: stickers as `ff-sticker:<id>`, shapes as
 * `ff-shape:<kind>-<argb as 8 lowercase hex digits>-<fill|outline>`, background cards as
 * `ff-bg:<id>-<width>x<height>` and frames as `ff-frame:<id>-<width>x<height>`. Each is drawn
 * from its name alone, so a missing file can always be made again.
 */
object OwnedMedia {
    const val PROJECT = "ff-project:"
    const val SOUND = "ff-sound:"
    const val MUSIC = "ff-music:"
    const val STICKER = "ff-sticker:"
    const val SHAPE = "ff-shape:"
    const val BACKGROUND = "ff-bg:"
    const val FRAME = "ff-frame:"

    /** The start of a cut-out's file name: `cutout-<id>.png` among the project's files. */
    const val CUTOUT_PREFIX = "cutout"

    private val FILE_NAME = Regex("^[A-Za-z0-9._-]{1,100}$")
    private val SOUND_ID = Regex("^[a-z_]{1,32}$")

    /** Lowercase words joined by single hyphens, as `open-road`. */
    private val MUSIC_ID = Regex("^[a-z0-9]+(-[a-z0-9]+)*$")
    private const val MUSIC_ID_LENGTH = 40

    /** A lowercase word, with digits and hyphens after its first letter: `party-hat`. */
    private val ART_ID = Regex("^[a-z][a-z0-9-]{0,31}$")
    private val SHAPE_NAME = Regex("^([a-z]+)-([0-9a-f]{8})-(fill|outline)$")
    private val SIZED_NAME = Regex("^([a-z][a-z0-9-]{0,31})-([0-9]{1,4})x([0-9]{1,4})$")
    private val CUTOUT_FILE = Regex("^$CUTOUT_PREFIX-[A-Za-z0-9_-]{1,64}\\.png$")

    fun projectUri(fileName: String): String {
        require(isFileName(fileName)) { "Not a project file name: $fileName" }
        return PROJECT + fileName
    }

    fun soundUri(id: String): String {
        require(SOUND_ID.matches(id)) { "Not a sound id: $id" }
        return SOUND + id
    }

    fun musicUri(id: String): String {
        require(isMusicId(id)) { "Not a music id: $id" }
        return MUSIC + id
    }

    /** The file name in a project URI; null for any other URI, or a name that could leave the project's folder. */
    fun projectFileName(uri: String): String? =
        if (uri.startsWith(PROJECT)) uri.substring(PROJECT.length).takeIf(::isFileName) else null

    /** The id in a built-in sound's URI; null for any other URI. */
    fun soundId(uri: String): String? =
        if (uri.startsWith(SOUND)) uri.substring(SOUND.length).takeIf { SOUND_ID.matches(it) } else null

    /** The id in a built-in music track's URI; null for any other URI. */
    fun musicId(uri: String): String? =
        if (uri.startsWith(MUSIC)) uri.substring(MUSIC.length).takeIf(::isMusicId) else null

    fun stickerUri(id: String): String {
        require(ART_ID.matches(id)) { "Not a sticker id: $id" }
        return STICKER + id
    }

    /** The id in a sticker's URI; null for any other URI. */
    fun stickerId(uri: String): String? =
        if (uri.startsWith(STICKER)) uri.substring(STICKER.length).takeIf { ART_ID.matches(it) } else null

    fun shapeUri(spec: ShapeSpec): String {
        val colour = spec.argb.toUInt().toString(16).padStart(8, '0')
        return SHAPE + spec.kind.name.lowercase() + "-" + colour + "-" + if (spec.filled) "fill" else "outline"
    }

    /** The shape a URI names; null for any other URI. */
    fun shapeSpec(uri: String): ShapeSpec? {
        if (!uri.startsWith(SHAPE)) return null
        val match = SHAPE_NAME.matchEntire(uri.substring(SHAPE.length)) ?: return null
        val (kindName, colour, style) = match.destructured
        val kind = ShapeKind.entries.firstOrNull { it.name.lowercase() == kindName } ?: return null
        return ShapeSpec(kind, colour.toLong(16).toInt(), filled = style == "fill")
    }

    fun backgroundUri(id: String, width: Int, height: Int): String = sizedUri(BACKGROUND, id, width, height)

    /** The card a background URI names; null for any other URI. */
    fun background(uri: String): SizedArt? = sized(BACKGROUND, uri)

    fun frameUri(id: String, width: Int, height: Int): String = sizedUri(FRAME, id, width, height)

    /** The frame a frame URI names; null for any other URI. */
    fun frame(uri: String): SizedArt? = sized(FRAME, uri)

    /** A project file the cut-out tool made: a subject mask, or a picture with its background cut away. */
    fun isCutoutFile(uri: String): Boolean = projectFileName(uri)?.let(CUTOUT_FILE::matches) == true

    /** A sticker, shape, background card or frame the app draws. */
    fun isArt(uri: String): Boolean = isOverlayArt(uri) || background(uri) != null

    /** App art that goes over the picture: a sticker, a shape or a frame. */
    fun isOverlayArt(uri: String): Boolean = stickerId(uri) != null || shapeSpec(uri) != null || frame(uri) != null

    private fun sizedUri(prefix: String, id: String, width: Int, height: Int): String {
        require(ART_ID.matches(id)) { "Not an art id: $id" }
        require(isSide(width) && isSide(height)) { "Not an art size: ${width}x$height" }
        return "$prefix$id-${width}x$height"
    }

    private fun sized(prefix: String, uri: String): SizedArt? {
        if (!uri.startsWith(prefix)) return null
        val match = SIZED_NAME.matchEntire(uri.substring(prefix.length)) ?: return null
        val (id, width, height) = match.destructured
        val art = SizedArt(id, width.toInt(), height.toInt())
        return art.takeIf { isSide(it.width) && isSide(it.height) }
    }

    private fun isSide(px: Int) = px in ArtSizes.MIN_SIDE..ArtSizes.MAX_SIDE

    private fun isMusicId(id: String) = id.length <= MUSIC_ID_LENGTH && MUSIC_ID.matches(id)

    private fun isFileName(name: String) = FILE_NAME.matches(name) && ".." !in name && name != "."
}
