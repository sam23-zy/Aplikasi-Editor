package com.frameflow.studio.core.model

/**
 * Media the app makes, rather than media a person picks: a project's own files, such as voice
 * recordings, as `ff-project:<file name>` (kept in the project's media folder, copied and deleted
 * with it), built-in sounds as `ff-sound:<id>`, and the built-in music as `ff-music:<id>`.
 */
object OwnedMedia {
    const val PROJECT = "ff-project:"
    const val SOUND = "ff-sound:"
    const val MUSIC = "ff-music:"

    private val FILE_NAME = Regex("^[A-Za-z0-9._-]{1,100}$")
    private val SOUND_ID = Regex("^[a-z_]{1,32}$")

    /** Lowercase words joined by single hyphens, as `open-road`. */
    private val MUSIC_ID = Regex("^[a-z0-9]+(-[a-z0-9]+)*$")
    private const val MUSIC_ID_LENGTH = 40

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

    private fun isMusicId(id: String) = id.length <= MUSIC_ID_LENGTH && MUSIC_ID.matches(id)

    private fun isFileName(name: String) = FILE_NAME.matches(name) && ".." !in name && name != "."
}
