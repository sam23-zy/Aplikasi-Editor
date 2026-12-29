package com.frameflow.studio.core.ui

/**
 * Names the device tests find screen elements by. The app root turns them into resource ids, so
 * UI Automator and the macrobenchmark journeys find the same elements, whatever the language.
 */
object TestTags {
    /** A bottom bar tab, by its destination's name: tab_home, tab_projects, tab_ai_studio, tab_templates, tab_settings. */
    fun tab(destinationName: String): String = "tab_" + destinationName.lowercase()

    const val HOME_NEW_VIDEO = "home_new_video"
    const val HOME_NEW_PHOTO = "home_new_photo"

    /** A gallery tile, by the MediaStore row id of the item it shows. */
    fun galleryTile(mediaStoreId: Long): String = "gallery_tile_$mediaStoreId"

    /** The selection tray's action button, whatever it says. */
    const val GALLERY_CONFIRM = "gallery_confirm"

    const val EDITOR_PLAY = "editor_play"

    /** The text that shows the playhead's time. */
    const val EDITOR_TIME = "editor_time"

    const val EXPORT_START = "export_start"
    const val EXPORT_SAVED = "export_saved"
    const val PHOTO_CANVAS = "photo_canvas"
}
