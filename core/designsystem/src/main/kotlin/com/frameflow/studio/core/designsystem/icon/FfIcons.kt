package com.frameflow.studio.core.designsystem.icon

import androidx.annotation.DrawableRes
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import com.frameflow.studio.core.designsystem.R

/** A bundled thin-line icon (Material Symbols Rounded, weight 300). */
@Immutable
@JvmInline
value class FfIcon(@param:DrawableRes val resId: Int)

@Composable
fun FfIconImage(
    icon: FfIcon,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current,
) {
    Icon(painterResource(icon.resId), contentDescription, modifier, tint)
}

object FfIcons {
    // Navigation
    val Home = FfIcon(R.drawable.ff_ic_home)
    val HomeSelected = FfIcon(R.drawable.ff_ic_home_filled)
    val Projects = FfIcon(R.drawable.ff_ic_folder)
    val ProjectsSelected = FfIcon(R.drawable.ff_ic_folder_filled)
    val AiStudio = FfIcon(R.drawable.ff_ic_wand_stars)
    val AiStudioSelected = FfIcon(R.drawable.ff_ic_wand_stars_filled)
    val Templates = FfIcon(R.drawable.ff_ic_space_dashboard)
    val TemplatesSelected = FfIcon(R.drawable.ff_ic_space_dashboard_filled)
    val Settings = FfIcon(R.drawable.ff_ic_settings)
    val SettingsSelected = FfIcon(R.drawable.ff_ic_settings_filled)

    // General actions
    val Add = FfIcon(R.drawable.ff_ic_add)
    val Back = FfIcon(R.drawable.ff_ic_arrow_back)
    val ChevronRight = FfIcon(R.drawable.ff_ic_chevron_right)
    val ExpandMore = FfIcon(R.drawable.ff_ic_keyboard_arrow_down)
    val More = FfIcon(R.drawable.ff_ic_more_vert)
    val Close = FfIcon(R.drawable.ff_ic_close)
    val Check = FfIcon(R.drawable.ff_ic_check)
    val Search = FfIcon(R.drawable.ff_ic_search)
    val Sort = FfIcon(R.drawable.ff_ic_sort)
    val Tune = FfIcon(R.drawable.ff_ic_tune)
    val Info = FfIcon(R.drawable.ff_ic_info)
    val Lock = FfIcon(R.drawable.ff_ic_lock)
    val Warning = FfIcon(R.drawable.ff_ic_warning)
    val Error = FfIcon(R.drawable.ff_ic_error)
    val History = FfIcon(R.drawable.ff_ic_history)
    val Undo = FfIcon(R.drawable.ff_ic_undo)
    val Redo = FfIcon(R.drawable.ff_ic_redo)
    val Delete = FfIcon(R.drawable.ff_ic_delete)
    val DeleteForever = FfIcon(R.drawable.ff_ic_delete_forever)
    val Restore = FfIcon(R.drawable.ff_ic_restore_from_trash)
    val Edit = FfIcon(R.drawable.ff_ic_edit)
    val Duplicate = FfIcon(R.drawable.ff_ic_content_copy)
    val Share = FfIcon(R.drawable.ff_ic_ios_share)
    val FileOpen = FfIcon(R.drawable.ff_ic_file_open)
    val Download = FfIcon(R.drawable.ff_ic_download)
    val Link = FfIcon(R.drawable.ff_ic_link)
    val OpenInNew = FfIcon(R.drawable.ff_ic_open_in_new)
    val Schedule = FfIcon(R.drawable.ff_ic_schedule)
    val Draft = FfIcon(R.drawable.ff_ic_draft)
    val Refresh = FfIcon(R.drawable.ff_ic_refresh)

    // Media
    val Movie = FfIcon(R.drawable.ff_ic_movie)
    val Image = FfIcon(R.drawable.ff_ic_image)
    val Video = FfIcon(R.drawable.ff_ic_videocam)
    val Album = FfIcon(R.drawable.ff_ic_photo_library)
    val Play = FfIcon(R.drawable.ff_ic_play_arrow)
    val Pause = FfIcon(R.drawable.ff_ic_pause)
    val VolumeOn = FfIcon(R.drawable.ff_ic_volume_up)
    val VolumeOff = FfIcon(R.drawable.ff_ic_volume_off)
    val Visible = FfIcon(R.drawable.ff_ic_visibility)
    val Hidden = FfIcon(R.drawable.ff_ic_visibility_off)
    val Stop = FfIcon(R.drawable.ff_ic_stop)
    val Mic = FfIcon(R.drawable.ff_ic_mic)
    val SoundEffects = FfIcon(R.drawable.ff_ic_graphic_eq)
    val ExtractAudio = FfIcon(R.drawable.ff_ic_music_video)
    val NewVideo = FfIcon(R.drawable.ff_ic_video_camera_back_add)
    val NewPhoto = FfIcon(R.drawable.ff_ic_add_photo_alternate)
    val FullScreen = FfIcon(R.drawable.ff_ic_fullscreen)
    val FullScreenExit = FfIcon(R.drawable.ff_ic_fullscreen_exit)
    val FramePrevious = FfIcon(R.drawable.ff_ic_skip_previous)
    val FrameNext = FfIcon(R.drawable.ff_ic_skip_next)

    // Editing
    val Split = FfIcon(R.drawable.ff_ic_content_cut)
    val Swap = FfIcon(R.drawable.ff_ic_swap_horiz)
    val RotateRight = FfIcon(R.drawable.ff_ic_rotate_right)
    val Flip = FfIcon(R.drawable.ff_ic_flip)
    val AspectRatio = FfIcon(R.drawable.ff_ic_aspect_ratio)
    val Timer = FfIcon(R.drawable.ff_ic_timer)

    // Tools
    val AutoEdit = FfIcon(R.drawable.ff_ic_wand_shine)
    val AiVideo = FfIcon(R.drawable.ff_ic_movie_edit)
    val AiPhoto = FfIcon(R.drawable.ff_ic_photo_auto_merge)
    val Trim = FfIcon(R.drawable.ff_ic_content_cut)
    val Crop = FfIcon(R.drawable.ff_ic_crop)
    val Compress = FfIcon(R.drawable.ff_ic_compress)
    val Speed = FfIcon(R.drawable.ff_ic_speed)
    val Music = FfIcon(R.drawable.ff_ic_music_note)
    val Text = FfIcon(R.drawable.ff_ic_text_fields)
    val Transition = FfIcon(R.drawable.ff_ic_transition_fade)
    val Animation = FfIcon(R.drawable.ff_ic_animation)

    // Text
    val Font = FfIcon(R.drawable.ff_ic_font_download)
    val Bold = FfIcon(R.drawable.ff_ic_format_bold)
    val Italic = FfIcon(R.drawable.ff_ic_format_italic)
    val AlignLeft = FfIcon(R.drawable.ff_ic_format_align_left)
    val AlignCenter = FfIcon(R.drawable.ff_ic_format_align_center)
    val AlignRight = FfIcon(R.drawable.ff_ic_format_align_right)
    val TextStyle = FfIcon(R.drawable.ff_ic_format_color_text)
    val TextBackground = FfIcon(R.drawable.ff_ic_format_color_fill)
    val TextOutline = FfIcon(R.drawable.ff_ic_border_color)
    val LineSpacing = FfIcon(R.drawable.ff_ic_format_line_spacing)

    // Captions
    val Subtitles = FfIcon(R.drawable.ff_ic_subtitles)
    val ImportFile = FfIcon(R.drawable.ff_ic_upload_file)
    val SetStart = FfIcon(R.drawable.ff_ic_first_page)
    val SetEnd = FfIcon(R.drawable.ff_ic_last_page)
    val ShiftEarlier = FfIcon(R.drawable.ff_ic_keyboard_double_arrow_left)
    val ShiftLater = FfIcon(R.drawable.ff_ic_keyboard_double_arrow_right)

    // AI features
    val SceneDetection = FfIcon(R.drawable.ff_ic_auto_awesome_motion)
    val SmartCrop = FfIcon(R.drawable.ff_ic_crop_free)
    val Captions = FfIcon(R.drawable.ff_ic_closed_caption)
    val BackgroundRemove = FfIcon(R.drawable.ff_ic_background_dot_large)
    val BackgroundReplace = FfIcon(R.drawable.ff_ic_background_replace)
    val Enhance = FfIcon(R.drawable.ff_ic_hdr_auto)
    val Upscale = FfIcon(R.drawable.ff_ic_high_res)
    val ObjectRemove = FfIcon(R.drawable.ff_ic_ink_eraser)
    val Portrait = FfIcon(R.drawable.ff_ic_face)
    val SpeechToText = FfIcon(R.drawable.ff_ic_speech_to_text)
    val Voiceover = FfIcon(R.drawable.ff_ic_record_voice_over)
    val MusicGeneration = FfIcon(R.drawable.ff_ic_library_music)
    val ImageGeneration = FfIcon(R.drawable.ff_ic_imagesmode)
    val PhotoToVideo = FfIcon(R.drawable.ff_ic_animated_images)
    val VideoGeneration = FfIcon(R.drawable.ff_ic_smart_display)

    // Photo editor and export
    val Compare = FfIcon(R.drawable.ff_ic_compare)
    val Adjust = FfIcon(R.drawable.ff_ic_tune)
    val Filters = FfIcon(R.drawable.ff_ic_filter_vintage)
    val Layers = FfIcon(R.drawable.ff_ic_layers)
    val Hsl = FfIcon(R.drawable.ff_ic_palette)
    val Curves = FfIcon(R.drawable.ff_ic_ssid_chart)
    val Export = FfIcon(R.drawable.ff_ic_file_export)
    val SavePreset = FfIcon(R.drawable.ff_ic_bookmark_add)
    val BringForward = FfIcon(R.drawable.ff_ic_flip_to_front)
    val SendBackward = FfIcon(R.drawable.ff_ic_flip_to_back)
    val Opacity = FfIcon(R.drawable.ff_ic_opacity)
    val Reset = FfIcon(R.drawable.ff_ic_restart_alt)
    val Exposure = FfIcon(R.drawable.ff_ic_exposure)
    val Brightness = FfIcon(R.drawable.ff_ic_light_mode)
    val Contrast = FfIcon(R.drawable.ff_ic_contrast)
    val Highlights = FfIcon(R.drawable.ff_ic_brightness_7)
    val Shadows = FfIcon(R.drawable.ff_ic_ev_shadow)
    val Whites = FfIcon(R.drawable.ff_ic_brightness_5)
    val Blacks = FfIcon(R.drawable.ff_ic_brightness_4)
    val Saturation = FfIcon(R.drawable.ff_ic_water_drop)
    val Temperature = FfIcon(R.drawable.ff_ic_thermostat)
    val Tint = FfIcon(R.drawable.ff_ic_colorize)
    val Sharpness = FfIcon(R.drawable.ff_ic_details)
    val Vignette = FfIcon(R.drawable.ff_ic_vignette)

    // Overlays, keyframes, keying, effects, freeze, reverse and photo tools
    val Overlay = FfIcon(R.drawable.ff_ic_picture_in_picture)
    val Sticker = FfIcon(R.drawable.ff_ic_add_reaction)
    val Shapes = FfIcon(R.drawable.ff_ic_shapes)
    val Frame = FfIcon(R.drawable.ff_ic_filter_frames)
    val Background = FfIcon(R.drawable.ff_ic_wallpaper)
    val Keyframe = FfIcon(R.drawable.ff_ic_diamond)
    val KeyframeSet = FfIcon(R.drawable.ff_ic_diamond_filled)
    val Transform = FfIcon(R.drawable.ff_ic_transform)
    val ChromaKey = FfIcon(R.drawable.ff_ic_background_replace)
    val PickColour = FfIcon(R.drawable.ff_ic_colorize)
    val Mask = FfIcon(R.drawable.ff_ic_vignette)
    val Effects = FfIcon(R.drawable.ff_ic_star_shine)
    val Freeze = FfIcon(R.drawable.ff_ic_ac_unit)
    val Reverse = FfIcon(R.drawable.ff_ic_fast_rewind)
    val Border = FfIcon(R.drawable.ff_ic_border_outer)
    val Perspective = FfIcon(R.drawable.ff_ic_view_in_ar)

    // Settings
    val Appearance = FfIcon(R.drawable.ff_ic_palette)
    val Language = FfIcon(R.drawable.ff_ic_language)
    val VideoSettings = FfIcon(R.drawable.ff_ic_video_settings)
    val Storage = FfIcon(R.drawable.ff_ic_hard_drive)
    val Privacy = FfIcon(R.drawable.ff_ic_shield)
    val Help = FfIcon(R.drawable.ff_ic_help)
    val Licence = FfIcon(R.drawable.ff_ic_description)
    val BugReport = FfIcon(R.drawable.ff_ic_bug_report)
}
