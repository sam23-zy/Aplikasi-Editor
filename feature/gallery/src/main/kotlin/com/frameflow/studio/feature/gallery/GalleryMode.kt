package com.frameflow.studio.feature.gallery

import androidx.annotation.Keep
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.Template

/**
 * Why the gallery was opened: what it may pick, how many, and what confirming does. Kept by
 * name because navigation looks route enums up by class name.
 */
@Keep
enum class GalleryMode(val kinds: Set<MediaKind>, val maxSelection: Int) {
    NEW_VIDEO_PROJECT(setOf(MediaKind.VIDEO, MediaKind.IMAGE), 100),
    NEW_PHOTO_PROJECT(setOf(MediaKind.IMAGE), 1),
    ADD_TO_PROJECT(setOf(MediaKind.VIDEO, MediaKind.IMAGE), 100),
    RELINK_VIDEO(setOf(MediaKind.VIDEO), 1),
    RELINK_IMAGE(setOf(MediaKind.IMAGE), 1),
    /** Home's Trim and Speed: one video becomes a new project, opened ready for that tool. */
    QUICK_TRIM(setOf(MediaKind.VIDEO), 1),
    QUICK_SPEED(setOf(MediaKind.VIDEO), 1),

    /** AI Studio's Scene detection: one video becomes a new project, opened with its scenes being found. */
    QUICK_SCENES(setOf(MediaKind.VIDEO), 1),

    /** Photos to put over a photo project's photo, one layer each. */
    ADD_LAYERS(setOf(MediaKind.IMAGE), 10),

    /** Home's Compress: one video, handed back as it is; nothing is imported and no project is made. */
    COMPRESS(setOf(MediaKind.VIDEO), 1),

    /** One photo or video to put over the picture at the route's time, on an overlay lane. */
    ADD_OVERLAY(setOf(MediaKind.VIDEO, MediaKind.IMAGE), 1),

    /**
     * Auto Edit's media, handed over in the order picked with their dates; nothing is imported, as
     * Auto Edit reads the files itself and saves a project only when asked to.
     */
    AUTO_EDIT(setOf(MediaKind.VIDEO, MediaKind.IMAGE), 50),

    /**
     * A template's media, handed over unread in the order picked with their dates, like Auto
     * Edit's: up to the route's limit, the template's number of slots.
     */
    TEMPLATE(setOf(MediaKind.VIDEO, MediaKind.IMAGE), Template.MAX_SLOTS),

    /** One photo or video for the route's slot of a template, handed back unread to the template's result. */
    TEMPLATE_SLOT(setOf(MediaKind.VIDEO, MediaKind.IMAGE), 1),

    /** One photo or video in place of the route's main clip's media, keeping the clip's place and length. */
    REPLACE_CLIP(setOf(MediaKind.VIDEO, MediaKind.IMAGE), 1),

    /** AI Studio's background tools: one photo becomes a new photo project, opened with its subject being found. */
    QUICK_CUTOUT(setOf(MediaKind.IMAGE), 1),

    /** One photo to show behind the cut-out subject of the route's photo project. */
    CUTOUT_BACKGROUND(setOf(MediaKind.IMAGE), 1),

    /** AI Studio's portrait tool: one photo becomes a new photo project, opened with its faces being found. */
    QUICK_RETOUCH(setOf(MediaKind.IMAGE), 1),

    /** AI Studio's object removal: one photo becomes a new photo project, opened with Erase ready to brush. */
    QUICK_ERASE(setOf(MediaKind.IMAGE), 1),

    /** AI Studio's upscaling: one photo becomes a new photo project, opened in Upscale. */
    QUICK_UPSCALE(setOf(MediaKind.IMAGE), 1),

    /** AI Studio's image enhancement: one photo becomes a new photo project, opened in Enhance. */
    QUICK_ENHANCE(setOf(MediaKind.IMAGE), 1),

    /** AI Studio's smart crop: one video becomes a new video project, turned to the other orientation and framed on its faces. */
    QUICK_REFRAME(setOf(MediaKind.VIDEO), 1),

    /** AI Studio's auto captions: one video becomes a new video project, opened with Auto captions ready to listen. */
    QUICK_CAPTIONS(setOf(MediaKind.VIDEO), 1),
    ;

    /** Tabs shown for this mode: a tab for each kind it can pick, then albums. */
    val tabs: List<GalleryTab>
        get() = buildList {
            if (MediaKind.VIDEO in kinds) add(GalleryTab.VIDEO)
            if (MediaKind.IMAGE in kinds) add(GalleryTab.PHOTO)
            add(GalleryTab.ALBUM)
        }

    val isRelink: Boolean
        get() = this == RELINK_VIDEO || this == RELINK_IMAGE
}

enum class GalleryTab { VIDEO, PHOTO, ALBUM }

/** What the app may read from the device's media library. */
enum class MediaAccessLevel {
    /** Every photo and video. */
    FULL,

    /** Only the items the user chose (Android 14+). */
    PARTIAL,

    /** Asked and refused. */
    DENIED,

    /** Not asked yet. */
    NOT_REQUESTED,
    ;

    val canRead: Boolean
        get() = this == FULL || this == PARTIAL
}
