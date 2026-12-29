package com.frameflow.studio.feature.editor

import android.graphics.Bitmap
import android.graphics.Typeface
import androidx.annotation.OptIn
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.util.UnstableApi
import com.frameflow.studio.core.autoedit.music.MusicTrack
import com.frameflow.studio.core.autoedit.template.TemplateMaker
import com.frameflow.studio.core.common.AppLocales
import com.frameflow.studio.core.common.ApplicationScope
import com.frameflow.studio.core.common.Clock
import com.frameflow.studio.core.common.DefaultDispatcher
import com.frameflow.studio.core.common.IdGenerator
import com.frameflow.studio.core.ai.cloud.CloudGate
import com.frameflow.studio.core.ai.cloud.CloudJob
import com.frameflow.studio.core.ai.cloud.CloudJobKind
import com.frameflow.studio.core.ai.cloud.CloudJobState
import com.frameflow.studio.core.ai.cloud.CloudJobs
import com.frameflow.studio.core.ai.cloud.CloudListener
import com.frameflow.studio.core.ai.cloud.CloudOutcome
import com.frameflow.studio.core.ai.cloud.CloudOutput
import com.frameflow.studio.core.ai.cloud.CloudStart
import com.frameflow.studio.core.ai.cloud.CloudWork
import com.frameflow.studio.core.ai.cloud.KeyVault
import com.frameflow.studio.core.ai.cloud.photo.BrushMask
import com.frameflow.studio.core.ai.cloud.photo.BrushPoint
import com.frameflow.studio.core.ai.cloud.photo.BrushStroke
import com.frameflow.studio.core.ai.cloud.photo.EraseMemory
import com.frameflow.studio.core.ai.cloud.photo.EraseTile
import com.frameflow.studio.core.ai.cloud.photo.PhotoCloud
import com.frameflow.studio.core.ai.cloud.photo.ResultPictures
import com.frameflow.studio.core.ai.cloud.photo.UpscaleRules
import com.frameflow.studio.core.ai.engine.AiFailure
import com.frameflow.studio.core.ai.engine.AiProgress
import com.frameflow.studio.core.ai.engine.CutoutResult
import com.frameflow.studio.core.ai.engine.FaceFinder
import com.frameflow.studio.core.ai.engine.FacesResult
import com.frameflow.studio.core.ai.engine.FramingResult
import com.frameflow.studio.core.ai.engine.HeardResult
import com.frameflow.studio.core.ai.engine.SpeechLanguage
import com.frameflow.studio.core.ai.engine.SpeechListener
import com.frameflow.studio.core.ai.engine.SubjectCutter
import com.frameflow.studio.core.ai.engine.VoiceList
import com.frameflow.studio.core.ai.engine.VoiceMaker
import com.frameflow.studio.core.ai.engine.VoiceRequest
import com.frameflow.studio.core.ai.engine.VoiceResult
import com.frameflow.studio.core.ai.engine.overall
import com.frameflow.studio.core.ai.speech.CaptionCues
import com.frameflow.studio.core.ai.speech.SpeechLanguages
import com.frameflow.studio.core.ai.voice.VoiceChoice
import com.frameflow.studio.core.data.fonts.FontImport
import com.frameflow.studio.core.data.fonts.FontLibrary
import com.frameflow.studio.core.data.fonts.UserFont
import com.frameflow.studio.core.data.looks.LookLibrary
import com.frameflow.studio.core.data.looks.LutImport
import com.frameflow.studio.core.data.project.ProjectRepository
import com.frameflow.studio.core.data.project.ProjectSession
import com.frameflow.studio.core.data.project.ProjectUnavailableException
import com.frameflow.studio.core.data.project.SaveState
import com.frameflow.studio.core.data.project.SnapshotInfo
import com.frameflow.studio.core.data.session.SessionTracker
import com.frameflow.studio.core.data.settings.SettingsRepository
import com.frameflow.studio.core.data.templates.TemplateSave
import com.frameflow.studio.core.data.templates.TemplateStore
import com.frameflow.studio.core.media.analysis.SceneFinder
import com.frameflow.studio.core.media.art.ArtLibrary
import com.frameflow.studio.core.media.art.ArtPainter
import com.frameflow.studio.core.media.art.Backdrop
import com.frameflow.studio.core.media.art.FrameArt
import com.frameflow.studio.core.media.art.StickerArt
import com.frameflow.studio.core.media.audio.AudioPreview
import com.frameflow.studio.core.media.audio.AudioPreviewFactory
import com.frameflow.studio.core.media.audio.MusicLibrary
import com.frameflow.studio.core.media.audio.RecordedAudio
import com.frameflow.studio.core.media.audio.RecordingEnd
import com.frameflow.studio.core.media.audio.RecordingException
import com.frameflow.studio.core.media.audio.RecordingSession
import com.frameflow.studio.core.media.audio.Sound
import com.frameflow.studio.core.media.audio.SoundLibrary
import com.frameflow.studio.core.media.audio.VoiceRecorder
import com.frameflow.studio.core.media.audio.Waveform
import com.frameflow.studio.core.media.audio.WaveformSource
import com.frameflow.studio.core.media.color.InvalidLutException
import com.frameflow.studio.core.media.color.LookPictureSource
import com.frameflow.studio.core.media.edit.FrameStills
import com.frameflow.studio.core.media.edit.FreezeException
import com.frameflow.studio.core.media.edit.ReverseException
import com.frameflow.studio.core.media.edit.VideoReverser
import com.frameflow.studio.core.media.files.MediaLocator
import com.frameflow.studio.core.media.gl.PixelSize
import com.frameflow.studio.core.media.photo.PhotoGeometry
import com.frameflow.studio.core.media.photo.PhotoImage
import com.frameflow.studio.core.media.photo.PhotoPreview
import com.frameflow.studio.core.media.photo.PhotoPreviewFactory
import com.frameflow.studio.core.media.photo.PhotoSpec
import com.frameflow.studio.core.media.preview.CompositionFactory
import com.frameflow.studio.core.media.preview.PreviewPlayer
import com.frameflow.studio.core.media.preview.PreviewPlayerFactory
import com.frameflow.studio.core.media.preview.PreviewState
import com.frameflow.studio.core.media.preview.previewFrameSize
import com.frameflow.studio.core.media.probe.MediaAccess
import com.frameflow.studio.core.media.probe.MediaProbe
import com.frameflow.studio.core.media.probe.UnsupportedSoundFormatException
import com.frameflow.studio.core.media.render.RenderPlan
import com.frameflow.studio.core.media.render.RenderPlanner
import com.frameflow.studio.core.media.text.BuiltinFont
import com.frameflow.studio.core.media.text.TextRenderer
import com.frameflow.studio.core.media.thumbnail.ClipStillSource
import com.frameflow.studio.core.model.AppSettings
import com.frameflow.studio.core.model.ArtSizes
import com.frameflow.studio.core.model.AspectRatio
import com.frameflow.studio.core.model.Canvas
import com.frameflow.studio.core.model.CaptionStyle
import com.frameflow.studio.core.model.ChromaKey
import com.frameflow.studio.core.model.Clip
import com.frameflow.studio.core.model.ClipTransform
import com.frameflow.studio.core.model.ColorGrade
import com.frameflow.studio.core.model.CutoutBackground
import com.frameflow.studio.core.model.Cue
import com.frameflow.studio.core.model.Easing
import com.frameflow.studio.core.model.EffectChoice
import com.frameflow.studio.core.model.FREEZE_US
import com.frameflow.studio.core.model.FilterChoice
import com.frameflow.studio.core.model.ImageLayer
import com.frameflow.studio.core.model.LayerMask
import com.frameflow.studio.core.model.LayerPlacement
import com.frameflow.studio.core.model.MAX_EFFECTS
import com.frameflow.studio.core.model.MAX_KEYFRAMES
import com.frameflow.studio.core.model.MIN_CLIP_US
import com.frameflow.studio.core.model.MIN_SCENES_CLIP_US
import com.frameflow.studio.core.model.MIN_SCENE_US
import com.frameflow.studio.core.model.MediaAsset
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.OwnedMedia
import com.frameflow.studio.core.model.Perspective
import com.frameflow.studio.core.model.PhotoBorder
import com.frameflow.studio.core.model.PhotoCutout
import com.frameflow.studio.core.model.PhotoEdit
import com.frameflow.studio.core.model.PhotoRetouch
import com.frameflow.studio.core.model.PhotoText
import com.frameflow.studio.core.model.ProjectDocument
import com.frameflow.studio.core.model.ProjectType
import com.frameflow.studio.core.model.ShapeKind
import com.frameflow.studio.core.model.ShapeSpec
import com.frameflow.studio.core.model.Srt
import com.frameflow.studio.core.model.SrtFile
import com.frameflow.studio.core.model.SrtTooLargeException
import com.frameflow.studio.core.model.Template
import com.frameflow.studio.core.model.TextClip
import com.frameflow.studio.core.model.TextStyle
import com.frameflow.studio.core.model.TimeFormat
import com.frameflow.studio.core.model.Timeline
import com.frameflow.studio.core.model.Track
import com.frameflow.studio.core.model.TrackKind
import com.frameflow.studio.core.model.Transition
import com.frameflow.studio.core.model.TrimEdge
import com.frameflow.studio.core.model.addAudio
import com.frameflow.studio.core.model.addBackgroundCard
import com.frameflow.studio.core.model.addCaption
import com.frameflow.studio.core.model.addFrameOverlay
import com.frameflow.studio.core.model.addOverlay
import com.frameflow.studio.core.model.addPhotoText
import com.frameflow.studio.core.model.addText
import com.frameflow.studio.core.model.ai.AiProviderId
import com.frameflow.studio.core.model.ai.CloudError
import com.frameflow.studio.core.model.ai.EngineState
import com.frameflow.studio.core.model.ai.HearWith
import com.frameflow.studio.core.model.ai.KeyState
import com.frameflow.studio.core.model.applyFramings
import com.frameflow.studio.core.model.basePhoto
import com.frameflow.studio.core.model.canAddCaption
import com.frameflow.studio.core.model.canFreeze
import com.frameflow.studio.core.model.canReverse
import com.frameflow.studio.core.model.canSplitItem
import com.frameflow.studio.core.model.captions
import com.frameflow.studio.core.model.contentUsAt
import com.frameflow.studio.core.model.defaultOffset
import com.frameflow.studio.core.model.duplicateItem
import com.frameflow.studio.core.model.extractAudio
import com.frameflow.studio.core.model.freezeFrame
import com.frameflow.studio.core.model.freezeSourceUs
import com.frameflow.studio.core.model.hasSound
import com.frameflow.studio.core.model.importCaptions
import com.frameflow.studio.core.model.keyframeAt
import com.frameflow.studio.core.model.keyframeTimes
import com.frameflow.studio.core.model.mainClipAt
import com.frameflow.studio.core.model.moveClip
import com.frameflow.studio.core.model.moveImageLayer
import com.frameflow.studio.core.model.moveItem
import com.frameflow.studio.core.model.movePhotoText
import com.frameflow.studio.core.model.placeClip
import com.frameflow.studio.core.model.placementAt
import com.frameflow.studio.core.model.relinkAsset
import com.frameflow.studio.core.model.removeImageLayer
import com.frameflow.studio.core.model.removeItem
import com.frameflow.studio.core.model.removePhotoText
import com.frameflow.studio.core.model.renamed
import com.frameflow.studio.core.model.restoreReversed
import com.frameflow.studio.core.model.reverseClip
import com.frameflow.studio.core.model.sceneSplitTimes
import com.frameflow.studio.core.model.setCanvasAspect
import com.frameflow.studio.core.model.setCanvasColor
import com.frameflow.studio.core.model.setCaptionEnd
import com.frameflow.studio.core.model.setCaptionStart
import com.frameflow.studio.core.model.setCaptionStyle
import com.frameflow.studio.core.model.setCaptionText
import com.frameflow.studio.core.model.setClipChromaKey
import com.frameflow.studio.core.model.setClipEffects
import com.frameflow.studio.core.model.setClipFades
import com.frameflow.studio.core.model.setClipGrade
import com.frameflow.studio.core.model.setClipMask
import com.frameflow.studio.core.model.setClipSpeed
import com.frameflow.studio.core.model.setClipTransform
import com.frameflow.studio.core.model.setClipVolume
import com.frameflow.studio.core.model.setItemPlacement
import com.frameflow.studio.core.model.setKeyframeEasing
import com.frameflow.studio.core.model.setPhotoBorder
import com.frameflow.studio.core.model.setPhotoCutout
import com.frameflow.studio.core.model.setPhotoEffects
import com.frameflow.studio.core.model.setPhotoGrade
import com.frameflow.studio.core.model.setPhotoPerspective
import com.frameflow.studio.core.model.setPhotoRetouch
import com.frameflow.studio.core.model.setPhotoTransform
import com.frameflow.studio.core.model.setTrackOff
import com.frameflow.studio.core.model.setTransition
import com.frameflow.studio.core.model.setTransitionForAll
import com.frameflow.studio.core.model.shiftCaptions
import com.frameflow.studio.core.model.shownAspect
import com.frameflow.studio.core.model.splitClipAtAll
import com.frameflow.studio.core.model.splitItem
import com.frameflow.studio.core.model.swapBasePhoto
import com.frameflow.studio.core.model.swapLayerPicture
import com.frameflow.studio.core.model.swapOverlayPicture
import com.frameflow.studio.core.model.takesKeyframes
import com.frameflow.studio.core.model.toggleKeyframe
import com.frameflow.studio.core.model.transitionLimitUs
import com.frameflow.studio.core.model.trimClip
import com.frameflow.studio.core.model.trimItem
import com.frameflow.studio.core.model.updateImageLayer
import com.frameflow.studio.core.model.updatePhotoText
import com.frameflow.studio.core.model.updateText
import com.frameflow.studio.core.model.withEditorState
import com.frameflow.studio.feature.editor.audio.RecordingUi
import com.frameflow.studio.feature.editor.audio.roomAt
import com.frameflow.studio.feature.editor.captions.CaptionFiles
import com.frameflow.studio.feature.editor.captions.CaptionImportUi
import com.frameflow.studio.feature.editor.captions.CaptionsUi
import com.frameflow.studio.feature.editor.color.LookPicture
import com.frameflow.studio.feature.editor.color.LookShelf
import com.frameflow.studio.feature.editor.color.LookThumbnails
import com.frameflow.studio.feature.editor.color.LooksUi
import com.frameflow.studio.feature.editor.crop.stillFrameTimeUs
import com.frameflow.studio.feature.editor.keyframes.KeyframesUi
import com.frameflow.studio.feature.editor.navigation.EditorRoute
import com.frameflow.studio.feature.editor.navigation.EditorStartTool
import com.frameflow.studio.feature.editor.photo.PhotoCoverRenderer
import com.frameflow.studio.feature.editor.photo.UprightPhotoSource
import com.frameflow.studio.feature.editor.stage.LiveItems
import com.frameflow.studio.feature.editor.stage.StageStill
import com.frameflow.studio.feature.editor.stage.keyedAndMasked
import com.frameflow.studio.feature.editor.text.StillText
import com.frameflow.studio.feature.editor.text.TextPanelUi
import com.frameflow.studio.feature.editor.text.TextTab
import com.frameflow.studio.feature.editor.text.editingTimeUs
import com.frameflow.studio.feature.editor.text.largestScale
import com.frameflow.studio.feature.editor.text.newTitleSpan
import com.frameflow.studio.feature.editor.text.titleOf
import com.frameflow.studio.feature.editor.transitions.TransitionPanelUi
import com.frameflow.studio.feature.editor.work.EditorWork
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.File
import java.io.IOException
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class EditorStatus { LOADING, READY, UNAVAILABLE }

/** A clip of the main track with its media, as the timeline shows it. */
data class ClipUi(
    val clip: Clip,
    val asset: MediaAsset,
    /** Its media can no longer be opened; the preview leaves it out until it is relinked. */
    val offline: Boolean,
    /** Where its pictures are read: media the project made (a frozen frame, a reversed copy) is a file in its folder. */
    val uri: String = asset.uri,
) {
    val id: String get() = clip.id
    val assetId: String get() = asset.id
    val kind: MediaKind get() = asset.kind
    val startUs: Long get() = clip.startUs
    val durationUs: Long get() = clip.durationUs
    val rotationDegrees: Int get() = asset.rotationDegrees

    /** Media with sound: a video with a sound track (on the main track), or sound on a sound lane. */
    val hasSound: Boolean get() = asset.hasSound
}

/** The photo of a photo project and the details the workspace lists. */
data class PhotoUi(
    val assetId: String,
    val uri: String,
    val displayName: String,
    /** Upright size, rotation applied. */
    val width: Int,
    val height: Int,
    val rotationDegrees: Int,
    val sizeBytes: Long,
    val dateTakenMillis: Long?,
    val offline: Boolean,
)

/** A layer of a photo project with its image, as the Layers panel lists it. */
data class LayerUi(val layer: ImageLayer, val asset: MediaAsset, val offline: Boolean) {
    val id: String get() = layer.id
}

/**
 * How large a photo text is drawn: [width] and [height] as fractions of the photo's width and
 * height, at [scale]. At another scale it is that many times larger.
 */
data class TextBox(val width: Float, val height: Float, val scale: Float)

/** What the photo editor shows and edits. */
data class PhotoEditorUi(
    /** What the canvas draws; null while the photo cannot be opened. */
    val spec: PhotoSpec?,
    val edit: PhotoEdit,
    val selectedLayerId: String?,
    /** Bottom to top, each with its image. */
    val layers: List<LayerUi>,
    /** The picked text; at most one of it and [selectedLayerId] is set. */
    val selectedTextId: String? = null,
    /** Each text's drawn size by id, once measured. */
    val textBoxes: Map<String, TextBox> = emptyMap(),
)

data class EditorUiState(
    val status: EditorStatus = EditorStatus.LOADING,
    val projectId: String = "",
    val name: String = "",
    val type: ProjectType = ProjectType.VIDEO,
    val aspect: AspectRatio = AspectRatio.Portrait9x16,
    /** The colour behind clips that do not fill the frame; opaque black to start. */
    val canvasArgb: Long = 0xFF000000,
    val frameRate: Int = 30,
    val saveState: SaveState = SaveState.Saved,
    val clips: List<ClipUi> = emptyList(),
    /** Every lane in screen order, top to bottom, the main track's included; its items are [clips]. */
    val lanes: List<LaneUi> = emptyList(),
    /** The selected item on any lane: a main clip, a lane clip, a title or a caption cue. */
    val selectedClipId: String? = null,
    /** The selected item with what it is; null when nothing is selected. */
    val selection: Selection? = null,
    /** The waveforms of the sound on sound lanes, by asset id, as each is read. */
    val waveforms: Map<String, Waveform> = emptyMap(),
    val offlineAssetIds: Set<String> = emptySet(),
    val preview: PreviewState = PreviewState(),
    /** The project had to be recovered from a backup or an earlier version when it was opened. */
    val recovered: Boolean = false,
    val photo: PhotoUi? = null,
    /** The photo editor of a photo project; null for video projects. */
    val photoEditor: PhotoEditorUi? = null,
    /** Saved versions, newest first; null while they are being read. */
    val history: List<SnapshotInfo>? = null,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    /** Split can cut the selected item, or else the main clip playing alone at the playhead, at the playhead. */
    val canSplit: Boolean = false,
    /** Freeze can hold the selected main video's frame at the playhead: it plays alone there, outside a transition. */
    val canFreeze: Boolean = false,
    /**
     * Reverse can render the selected video backwards, or put a reversed one back; not while the
     * playhead is inside one of its transitions.
     */
    val canReverse: Boolean = false,
    /** A frame being frozen or a clip being reversed; null when nothing is. While it runs, only Cancel works. */
    val work: EditorWork? = null,
    /** The open panel; null shows the tools. */
    val tool: EditorTool? = null,
    /** Where the playhead is on the timeline, offline clips included. */
    val playheadUs: Long = 0,
    /** Length of the timeline. */
    val durationUs: Long = 0,
    /** Saved timeline zoom; 0 until the person zooms, and the timeline then fits the project. */
    val timelineDpPerSecond: Float = 0f,
    /** The photo length set in Settings, for the Duration panel's Reset. */
    val defaultPhotoDurationUs: Long = AppSettings().photoDurationUs,
    /** The user's looks and presets for the Filters panel, with its thumbnails while it is open. */
    val looks: LooksUi = LooksUi(),
    /** The voice-over being recorded; null when none is. While it records, only Stop and Cancel work. */
    val recording: RecordingUi? = null,
    /** Whether this phone can reduce background noise in a recording. */
    val canReduceNoise: Boolean = false,
    /** The built-in sound being heard in the Sounds panel. */
    val playingSound: Sound? = null,
    /** The Text panel's title and tab while it is open. */
    val textPanel: TextPanelUi? = null,
    /** Titles drawn for the stage: the selected one, to frame it, and those it draws for the preview ([StillText.shown]). */
    val stillTexts: List<StillText> = emptyList(),
    /**
     * The selected overlay's picture, or the selected main clip's under Transform, while the preview
     * is paused with the playhead in it, for the stage to move.
     */
    val stageStill: StageStill? = null,
    /** The Chroma key panel's eyedropper is out: a tap on the overlay on the stage picks its key's colour. */
    val pickingKeyColour: Boolean = false,
    /** The selected item's keyframes while the playhead is in it, for the ◆ by the preview's time; null otherwise. */
    val keyframes: KeyframesUi? = null,
    /** Timeline times of the selected item's keyframes, for its diamonds on the timeline, wherever the playhead is. */
    val keyframeTimesUs: List<Long> = emptyList(),
    /** The Captions panel's cues, selection and look while it is open. */
    val captions: CaptionsUi? = null,
    /** An SRT file read while the project has captions, waiting for Replace or Add. */
    val captionImport: CaptionImportUi? = null,
    /** The Transition panel's boundary while it is open. */
    val transitionPanel: TransitionPanelUi? = null,
    /** The Save as template dialog while it is open. */
    val saveTemplate: SaveTemplateDialog? = null,
    /** The colour and style the Shapes panel draws its next shape in. */
    val shape: ShapeChoice = ShapeChoice(),
    /** The photo's cut-out as saved, for the Cut out panel; null when the photo has none. */
    val cutout: CutoutUi? = null,
    /** The photo's retouch as saved, for the Retouch panel; null when the photo has none. */
    val retouch: RetouchUi? = null,
    /** The Erase tool's brush while it is open; null otherwise. */
    val erase: EraseUi? = null,
    /** The Upscale tool while it is open; null otherwise. */
    val upscale: UpscaleUi? = null,
    /** The Enhance tool while it is open; null otherwise. */
    val enhance: EnhanceUi? = null,
    /** The Auto captions sheet; null while it is closed. */
    val autoCaptions: AutoCaptionsUi? = null,
    /** The Voiceover panel; null while it is closed. */
    val voiceover: VoiceoverUi? = null,
    /** The provider the editor asks to send to before a cloud job starts; null when it is not asking. */
    val consent: AiProviderId? = null,
) {
    /**
     * A video project with a photo or video of the person's on its main track, for a template's
     * slot: the app's own cards stay cards, and a template needs one slot to fill.
     */
    val canSaveAsTemplate: Boolean
        get() = status == EditorStatus.READY && type == ProjectType.VIDEO && clips.any { OwnedMedia.background(it.asset.uri) == null }

    /** A video project with nothing on its timeline. */
    val isEmpty: Boolean get() = status == EditorStatus.READY && type == ProjectType.VIDEO && clips.isEmpty()

    /** Something can be played: at least one clip whose media is available. */
    val canPlay: Boolean get() = clips.any { !it.offline }

    /** A video with clips or a photo project with its photo: something the Export screen can work with. */
    val canExport: Boolean
        get() = status == EditorStatus.READY && when (type) {
            ProjectType.VIDEO -> clips.isNotEmpty()
            ProjectType.PHOTO -> photo != null
        }

    /** The selected main clip; null when another item or nothing is selected. */
    val selectedClip: ClipUi? get() = clips.firstOrNull { it.id == selectedClipId }

    /** The selected clip the tools work on: a main clip, an overlay, or sound on a sound lane; null for anything else. */
    val toolClip: ClipUi?
        get() = when (val selected = selection) {
            is Selection.MainClip -> selected.clip
            is Selection.LaneClip -> selected.item.toClipUi()
            else -> null
        }
}

/** A photo's cut-out as saved, with the name of the photo behind its subject when [cutout] shows one. */
data class CutoutUi(val cutout: PhotoCutout, val backgroundName: String?)

/** A photo's retouch as saved: the faces found and the four strengths. */
data class RetouchUi(val retouch: PhotoRetouch)

/**
 * The Erase tool as it is open: the photo's upright size ([photoWidth] × [photoHeight]), which the
 * brush's places are fractions of; the [strokes] brushed so far, in order; whether the next takes
 * the brush off ([eraser]); the brush's [radius], a fraction of the long side; the Stability AI
 * [key]'s state; whether the strokes leave anything [brushed]; and whether the photo [isResult] of an
 * earlier Erase, which can then be reported.
 */
data class EraseUi(
    val photoWidth: Int,
    val photoHeight: Int,
    val strokes: List<BrushStroke> = emptyList(),
    val eraser: Boolean = false,
    val radius: Float = DEFAULT_RADIUS,
    val key: KeyState,
    val brushed: Boolean = false,
    val isResult: Boolean = false,
) {
    /** Remove can be offered: something is brushed, and there is a key to send it with. */
    val canRemove: Boolean get() = brushed && key == KeyState.SAVED

    companion object {
        const val MIN_RADIUS = 0.01f
        const val MAX_RADIUS = 0.10f
        const val DEFAULT_RADIUS = 0.04f
    }
}

/**
 * The Upscale tool: the photo's upright size ([width] × [height]), the [factor] (2 or 4) it is
 * made bigger by, whether [UpscaleRules] [allowed] it, the Stability AI [key]'s state, and whether
 * the photo [isResult] of an earlier Upscale, which can then be reported.
 */
data class UpscaleUi(val width: Int, val height: Int, val factor: Int = 2, val allowed: Boolean, val key: KeyState, val isResult: Boolean = false) {
    /** The size the result comes out at. */
    val resultWidth: Int get() = width * factor
    val resultHeight: Int get() = height * factor
}

/**
 * The Enhance tool: the photo's upright size ([width] × [height]), what the person says the photo
 * shows ([description], up to 1000 characters; blank sends a neutral one), whether [UpscaleRules]
 * [allowed] it, the Stability AI [key]'s state, and whether the photo [isResult] of an earlier
 * Enhance, which can then be reported.
 */
data class EnhanceUi(
    val width: Int,
    val height: Int,
    val description: String = "",
    val allowed: Boolean,
    val key: KeyState,
    val isResult: Boolean = false,
)

/**
 * The Auto captions sheet: the [languages] it can listen in, each with its state on this phone,
 * the [selected] one (null when none can run here), whether the cues [replace] the captions
 * already there, which the project [hasCaptions], the share of each language's model being
 * [downloading], by tag, and the language whose download last failed, said in its row because
 * the sheet covers the editor's messages.
 */
data class AutoCaptionsUi(
    val languages: List<SpeechLanguage>,
    val selected: String?,
    val replace: Boolean,
    val hasCaptions: Boolean,
    val downloading: Map<String, Float>,
    val downloadFailed: String? = null,
    /** Where the sound is heard; with Groq, a null [selected] lets it tell the language itself. */
    val hearWith: HearWith = HearWith.PHONE,
    /** Whether a Groq key is saved, and can be read. */
    val groqKey: KeyState = KeyState.NOT_SET,
) {
    /**
     * Start can run: on the phone, a language is chosen and it is one this phone can listen in;
     * with Groq, its key is saved, whatever the language.
     */
    val canStart: Boolean
        get() = when (hearWith) {
            HearWith.PHONE -> selected != null && languages.any { it.tag == selected && it.state != EngineState.UNAVAILABLE }
            HearWith.GROQ -> groqKey == KeyState.SAVED && (selected == null || languages.any { it.tag == selected })
        }
}

/**
 * The Voiceover panel: the phone's offline [voices] (null while they are being found), the voice
 * to start on, [voiceId], and whether a preview is [speaking].
 */
data class VoiceoverUi(val voices: VoiceList?, val voiceId: String?, val speaking: Boolean)

/**
 * The Save as template dialog: [name] to start from, the project's; [tooMany] when the main track
 * has more clips than a template has slots, so only the first [Template.MAX_SLOTS] become slots.
 */
data class SaveTemplateDialog(val name: String, val tooMany: Boolean)

/**
 * How the Shapes panel draws its next shape: in [argb], one of the twelve solid backdrop colours
 * and always opaque, [filled] or as an outline. White and filled to start.
 */
data class ShapeChoice(val argb: Int = Backdrop.SNOW.topArgb, val filled: Boolean = true)

sealed interface EditorEffect {
    /** Item [itemId] was removed from a lane of [kind]; say what it was and offer to undo it. */
    data class ItemRemoved(val itemId: String, val kind: TrackKind) : EditorEffect

    /** Open the gallery for one photo or video to put in place of main clip [clipId]'s media in project [projectId]. */
    data class ReplaceClip(val projectId: String, val clipId: String) : EditorEffect

    data class ShowMessage(val message: EditorMessage) : EditorEffect

    /** Open the gallery for one photo or video to put over the picture at [atUs]. */
    data class AddOverlay(val atUs: Long) : EditorEffect

    /** Open the gallery for one photo to show behind the cut-out subject of photo project [projectId]. */
    data class PickCutoutPhoto(val projectId: String) : EditorEffect
}

sealed interface EditorMessage {
    /** Picked items that could not be added to the project. */
    data class ItemsSkipped(val count: Int) : EditorMessage

    data object VersionRestored : EditorMessage

    data object RestoreFailed : EditorMessage

    /** The picked `.cube` file is not a look this app can use. */
    data class LutRefused(val reason: InvalidLutException.Reason) : EditorMessage

    data object LutsFull : EditorMessage

    data object LutUnreadable : EditorMessage

    /** The picked file is not named `.cube`. */
    data object NotALut : EditorMessage

    data object PresetsFull : EditorMessage

    /** The picked file is not sound this app can use, or too short to be a clip. */
    data object AudioUnreadable : EditorMessage

    /** The picked sound is in a format ([formatName], e.g. AC-3) no decoder on this phone plays. */
    data class SoundFormatUnsupported(val formatName: String) : EditorMessage

    /** Every lane of [kind] has something at the playhead, and there can be no more of them. */
    data class NoRoom(val kind: TrackKind) : EditorMessage

    /**
     * The microphone did not start, or failed before anything was recorded: another app has it, or
     * it is not allowed.
     */
    data object MicrophoneUnavailable : EditorMessage

    /** The microphone stopped while recording; what was recorded was kept. */
    data object RecordingFailed : EditorMessage

    /** A recording reached the longest a recording can be, and was kept. */
    data object RecordingLimitReached : EditorMessage

    /** A recording was longer than the room on the sound lanes, and was put there shortened. */
    data object RecordingShortened : EditorMessage

    /** The phone has no offline voice to speak a voiceover with; Android's voice settings can add one. */
    data object NoVoice : EditorMessage

    /** A voiceover was longer than the room on the sound lanes, and was put there shortened. */
    data object VoiceoverShortened : EditorMessage

    /** The picked file was not added as a font, for [reason]. */
    data class FontRefused(val reason: FontImport) : EditorMessage

    /** [imported] cues of an SRT file are on the caption track; [skipped] could not be used. */
    data class CaptionsImported(val imported: Int, val skipped: Int) : EditorMessage

    /** The picked subtitle file is over [Srt.MAX_BYTES]; it was not read. */
    data object SrtTooLarge : EditorMessage

    /** The picked file could not be opened, or held no cue that could be read. */
    data object SrtUnreadable : EditorMessage

    data object CaptionsExported : EditorMessage

    /** The captions could not be written to the file picked for them. */
    data object CaptionsExportFailed : EditorMessage

    /** A clip already has [MAX_EFFECTS] effects: one must come off before another goes on. */
    data object EffectsFull : EditorMessage

    /** A photo has [MAX_EFFECTS] effects already. */
    data object PhotoEffectsFull : EditorMessage

    /** A photo already has [PhotoText.MAX_TEXTS] texts. */
    data object PhotoTextsFull : EditorMessage

    /** The frame was not frozen, for [reason]; nothing changed. */
    data class FreezeFailed(val reason: FreezeException.Reason) : EditorMessage

    /** The clip was not reversed, for [reason] (never HDR: [ReverseHdr] says that); nothing changed. */
    data class ReverseFailed(val reason: ReverseException.Reason) : EditorMessage

    /** The clip is HDR, whose colour Reverse cannot keep yet; it stays as it is. */
    data object ReverseHdr : EditorMessage

    /** Scenes split the clip into [count] parts, as one undo step. */
    data class ScenesSplit(val count: Int) : EditorMessage

    /** Scenes found no change far enough from the clip's ends to split at; nothing changed. */
    data object NoScenes : EditorMessage

    /** The clip's frames could not be read to find its scenes; nothing changed. */
    data object ScenesFailed : EditorMessage

    /** The project was saved to My templates. */
    data object TemplateSaved : EditorMessage

    /** My templates holds [TemplateStore.MAX_TEMPLATES] already: one must go before another is saved. */
    data object TemplatesFull : EditorMessage

    data object TemplateSaveFailed : EditorMessage

    /** A sticker, shape or frame could not be drawn and kept, as when storage is full; nothing changed. */
    data object ArtFailed : EditorMessage

    /** The cut-out engine found no subject in the picture; nothing changed. */
    data object NoSubject : EditorMessage

    /** The face engine found no face in the photo; nothing changed. */
    data object NoFace : EditorMessage

    /**
     * Smart crop framed the main clips: [followed] of them follow the faces in them, and [centred]
     * had none, so they fill the frame from the middle.
     */
    data class SmartCropDone(val followed: Int, val centred: Int) : EditorMessage

    /** Smart crop found no video or photo on the main track to frame; nothing changed. */
    data object NothingToFrame : EditorMessage

    /** Auto captions put [count] cues on the caption track. */
    data class CaptionsAdded(val count: Int) : EditorMessage

    /** Auto captions heard no words; nothing changed. */
    data object NoSpeech : EditorMessage

    /** There was more sound to listen to than one run takes; nothing changed. */
    data object SpeechTooLong : EditorMessage

    /** An on-device AI job did not finish, for [failure]'s reason; nothing changed. */
    data class AiFailed(val failure: AiFailure) : EditorMessage

    /** A cloud job with [provider] was refused or did not finish, for [error]'s reason; nothing changed. */
    data class CloudFailed(val error: CloudError, val provider: AiProviderId) : EditorMessage

    /** The editor stopped waiting for [provider], which may still count the request; nothing changed. */
    data class CloudStopped(val provider: AiProviderId) : EditorMessage

    /** What was brushed was erased, the result swapped in for the photo as one undo step. */
    data object PhotoErased : EditorMessage

    /** A cloud result was made from a photo the project no longer shows, so it was not used. */
    data object PhotoChangedMeanwhile : EditorMessage

    /** What was brushed spans too wide a strip of the photo to send in one piece; nothing was sent. */
    data object EraseAreaTooWide : EditorMessage

    /** The photo was made bigger, to [width] × [height], as one undo step. */
    data class PhotoUpscaled(val width: Int, val height: Int) : EditorMessage

    /** The photo's detail was restored, as one undo step. */
    data object PhotoEnhanced : EditorMessage
}

/**
 * The project workspace. Every content change goes through [applyEdit], which keeps it as an
 * undo step, and then through the project's [ProjectSession], which saves it; the playhead, the
 * selected clip and the timeline zoom are saved with the project so it reopens where it was left.
 *
 * The preview plays the timeline as it is, media that is offline leaving gaps of its length, so
 * the player's position is the playhead's. It is rebuilt only when what it renders changes.
 */
@HiltViewModel(assistedFactory = EditorViewModel.Factory::class)
class EditorViewModel @AssistedInject constructor(
    @Assisted private val route: EditorRoute,
    private val savedState: SavedStateHandle,
    private val repository: ProjectRepository,
    private val tracker: SessionTracker,
    private val access: MediaAccess,
    private val locator: MediaLocator,
    private val compositions: CompositionFactory,
    private val playerFactory: PreviewPlayerFactory,
    @param:DefaultDispatcher private val compute: CoroutineDispatcher,
    private val photoPreviews: PhotoPreviewFactory,
    private val covers: PhotoCoverRenderer,
    private val looks: LookLibrary,
    pictures: LookPictureSource,
    private val stills: ClipStillSource,
    private val frameStills: FrameStills,
    private val reverser: VideoReverser,
    private val scenes: SceneFinder,
    private val waveforms: WaveformSource,
    private val probe: MediaProbe,
    private val recorder: VoiceRecorder,
    private val sounds: SoundLibrary,
    private val music: MusicLibrary,
    private val art: ArtLibrary,
    private val audioPreviews: AudioPreviewFactory,
    private val names: ItemNames,
    private val fonts: FontLibrary,
    private val texts: TextRenderer,
    private val captionFiles: CaptionFiles,
    private val templates: TemplateStore,
    private val cutter: SubjectCutter,
    private val faceFinder: FaceFinder,
    private val speech: SpeechListener,
    private val cloudListener: CloudListener,
    private val cloudJobs: CloudJobs,
    private val keys: KeyVault,
    private val cloudGate: CloudGate,
    private val voices: VoiceMaker,
    private val photoCloud: PhotoCloud,
    private val resultPictures: ResultPictures,
    private val uprightPhotos: UprightPhotoSource,
    private val locales: AppLocales,
    private val settings: SettingsRepository,
    private val ids: IdGenerator,
    private val clock: Clock,
    @param:ApplicationScope private val appScope: CoroutineScope,
) : ViewModel() {

    @AssistedFactory
    interface Factory {
        fun create(route: EditorRoute): EditorViewModel
    }

    private val _uiState = MutableStateFlow(EditorUiState(projectId = route.projectId, canReduceNoise = recorder.canReduceNoise))
    val uiState: StateFlow<EditorUiState> = _uiState.asStateFlow()

    private val _effects = Channel<EditorEffect>(Channel.BUFFERED)
    val effects: Flow<EditorEffect> = _effects.receiveAsFlow()

    private val _previewPlayer = MutableStateFlow<PreviewPlayer?>(null)

    /** The preview of a video project; null for photo projects and once the editor has closed. */
    val previewPlayer: StateFlow<PreviewPlayer?> = _previewPlayer.asStateFlow()

    private val _photoPreview = MutableStateFlow<PhotoPreview?>(null)

    /** The picture of a photo project; null for video projects and once the editor has closed. */
    val photoPreview: StateFlow<PhotoPreview?> = _photoPreview.asStateFlow()

    private val _erasePicture = MutableStateFlow<Bitmap?>(null)

    /**
     * The whole photo upright, as it is sent to be erased, for the Erase tool to be brushed on; null
     * while it is read, when it cannot be, and while the tool is closed.
     */
    val erasePicture: StateFlow<Bitmap?> = _erasePicture.asStateFlow()

    /** The Erase tool's brush: its strokes while the tool is open, whether it takes off, and its size, kept for next time. */
    private var brush = Brush()

    /** The photo [erasePicture] is being read for or shows, as its id and uri. */
    private var erasePictureOf: String? = null
    private var erasePictureJob: Job? = null

    /** Whether the strokes last checked left anything brushed, with the strokes and size it was worked out for. */
    private var brushedCheck: Triple<List<BrushStroke>, Long, Boolean>? = null

    /** The Stability AI key's state, which Erase, Upscale and Enhance send with. */
    private var stabilityKey = KeyState.NOT_SET

    /** Upscale's factor and Enhance's description, kept while the editor is open. */
    private var upscaleFactor = 2
    private var enhanceDescription = ""

    /** The photo layer with a frame on the canvas; not part of the project. */
    private val selectedLayer = MutableStateFlow<String?>(null)

    /** The layers there were as the gallery opened to add more; kept only until it returns. */
    private var layersBeforeAdding: Set<String>? = null

    /** The overlays there were as the gallery opened to add one; kept only until it returns. */
    private var overlaysBeforeAdding: Set<String>? = null

    /** What the project's cover shows: the photo as it was opened, then as last rendered. */
    private var coverSpec: PhotoSpec? = null

    private val shelf = LookShelf(viewModelScope, looks, pictures, compute)

    private var session: ProjectSession? = null

    /** Whether each media URI checked so far can be opened. */
    private val readable = MutableStateFlow<Map<String, Boolean>>(emptyMap())
    private val history = EditHistory()

    /**
     * The document whose content [history] accounts for. A document arriving with other content
     * was changed elsewhere (media added or relinked from the gallery), which becomes an undo step.
     */
    private var seen: ProjectDocument? = null
    private var panel: OpenPanel? = null

    /** Finding the phone's voices for the Voiceover panel, and the preview being spoken. */
    private var voiceLoad: Job? = null
    private var voicePreview: Job? = null

    /** The voice last heard or added, offered first the next time the panel opens. */
    private var lastVoiceId: String? = null

    /** The overlay the eyedropper is out for, while its Chroma key panel is open; null when it is put away. */
    private var pickingFor: String? = null

    /** The lanes last drawn, kept while the timeline, the media and what is known of it stay the same. */
    private var lanes: Lanes? = null

    /** The file each waveform was read from, by asset id: a relinked file is read again. */
    private val waveformUris = HashMap<String, String>()
    private var scrubbing = false
    private var recordOpened: Job? = null
    private var stopped = false
    private var closed = false

    /** The voice-over being recorded; null when none is. */
    private var take: Take? = null

    /** The frame being frozen or the clip being reversed; null when neither is. */
    private var workJob: Job? = null

    /**
     * Recording, freezing, reversing, or a cloud job for this project: the timeline, tools and
     * transport wait until it ends.
     */
    private val busy: Boolean get() = take != null || workJob != null || _uiState.value.work is EditorWork.Cloud

    /** The cloud job waiting for the person to allow sending to [EditorUiState.consent]'s provider. */
    private var pendingCloud: (() -> Unit)? = null

    /** The finished cloud jobs already used, by id: each is used once, then let go. */
    private val usedJobs = HashSet<String>()

    /** A take being stopped and put on a sound lane; the project closes only after it. */
    private var placing: Job? = null

    /** Plays the built-in sounds in the Sounds panel; made when first needed. */
    private var soundPreview: AudioPreview? = null

    /** Which titles and overlays the stage draws instead of the preview. */
    private val live = LiveItems()

    /** The selected overlay's picture as last loaded for the stage, with what it was loaded for. */
    private val stagePicture = MutableStateFlow<StagePicture?>(null)

    /** A title as a slider still being dragged would make it: the stage shows it; the project does not have it yet. */
    private val trying = MutableStateFlow<TextClip?>(null)

    /** The Text panel's tab, kept as the panel closes and opens again. */
    private var textTab = TextTab.EDIT

    /** The title or photo text added, while its panel is still open, with the project from before it. */
    private var addedText: AddedText? = null

    /** The photo text whose words were typed blank, and so not kept, while its panel is open. */
    private var blankPhotoText: BlankText? = null

    /** A photo's texts as last measured, and the fonts loaded for them. */
    private val photoTextLooks = MutableStateFlow(PhotoTextLooks())

    /** The cut-out or retouch as a slider still being dragged would make it: the canvas shows it; the project does not have it yet. */
    private val photoDraft = MutableStateFlow<PhotoDraft?>(null)

    /** The language chosen in the Auto captions sheet, kept for the next time it opens. */
    private var captionLanguage: String? = null

    /** The share of each speech model being downloaded, by language tag; downloads go on with the sheet closed. */
    private val speechDownloads = MutableStateFlow<Map<String, Float>>(emptyMap())

    /** The typefaces the Font tab names fonts in, by font id, read as it first shows them. */
    private var faces: Map<String, Typeface> = emptyMap()

    /** What the composition the preview has was built from. */
    private var handed: Playable? = null

    /** What the preview shows, once its composition is ready to play. */
    private val loaded = MutableStateFlow<Loading?>(null)

    /** A transition being played through its boundary, to pause at the end of it. */
    private var transitionPreview: Job? = null

    /** The Transition panel last worked out, with the timeline it was worked out from. */
    private var shownTransition: Pair<Timeline, TransitionPanelUi>? = null

    /** An SRT file waiting for Replace or Add while [EditorUiState.captionImport] asks. */
    private var pendingCaptions: SrtFile? = null

    /** The caption track the cues were last put in time order for, and that order. */
    private var sortedCues: Pair<Track?, List<TextClip>>? = null

    init {
        viewModelScope.launch { open() }
        viewModelScope.launch { shelf.state.collect { shelved -> _uiState.update { it.copy(looks = shelved) } } }
        viewModelScope.launch {
            // A key saved in Settings while the sheet is open lets it start.
            keys.states.map { it[AiProviderId.GROQ] ?: KeyState.NOT_SET }.distinctUntilChanged().collect { key ->
                updateCaptionsSheet { it.copy(groqKey = key) }
            }
        }
        viewModelScope.launch {
            // Likewise for Erase's Remove.
            keys.states.map { it[AiProviderId.STABILITY] ?: KeyState.NOT_SET }.distinctUntilChanged().collect { key ->
                stabilityKey = key
                showPhotoCloudTools()
            }
        }
        viewModelScope.launch {
            settings.settings.map { it.photoDurationUs }.distinctUntilChanged().collect { durationUs ->
                _uiState.update { it.copy(defaultPhotoDurationUs = durationUs) }
            }
        }
    }

    fun togglePlay() {
        if (busy) return
        stopTransitionPreview()
        val player = _previewPlayer.value ?: return
        if (player.state.value.isPlaying) {
            player.pause()
        } else {
            stopSoundPreview()
            player.play()
        }
    }

    /** Moves the playhead to [positionUs] on the timeline and shows that point in the preview. */
    fun seekTo(positionUs: Long) {
        stopTransitionPreview()
        moveTo(positionUs)
    }

    /** [seekTo], leaving a transition being played to go on. */
    private fun moveTo(positionUs: Long) {
        if (busy) return
        val session = session ?: return
        val document = session.document.value
        val target = positionUs.coerceIn(0, document.durationUs)
        session.updateEditorState { it.copy(playheadUs = target) }
        _previewPlayer.value?.seekTo(target)
    }

    /** The timeline is being dragged: playback pauses and the preview follows the finger. */
    fun scrubTo(positionUs: Long) {
        if (busy) return
        scrubbing = true
        _previewPlayer.value?.let { player -> if (player.state.value.isPlaying) player.pause() }
        seekTo(positionUs)
    }

    /** The drag ended; the playhead follows the player again. */
    fun endScrub() {
        scrubbing = false
    }

    /** Pauses and moves exactly one frame at the project's frame rate; [direction] is +1 or -1. */
    fun stepFrame(direction: Int) {
        if (busy) return
        val document = session?.document?.value ?: return
        val fps = document.canvas.frameRate
        _previewPlayer.value?.pause()
        val frame = TimeFormat.frameIndex(document.editorState.playheadUs, fps) + direction.sign
        seekTo(TimeFormat.frameStartUs(frame, fps))
    }

    /** Goes to a typed time ([TimeFormat.parse]); false, and nothing moves, when it is not a time. */
    fun goTo(text: String): Boolean {
        if (busy) return false
        val document = session?.document?.value ?: return false
        val target = TimeFormat.parse(text, document.canvas.frameRate) ?: return false
        seekTo(target)
        return true
    }

    /** Selects an item on any lane, or clears the selection with null. The playhead stays where it is. */
    fun selectClip(clipId: String?) {
        if (busy) return
        val session = session ?: return
        if (clipId != null && session.document.value.timeline.trackOf(clipId) == null) return
        session.updateEditorState { it.copy(selectedClipId = clipId) }
    }

    /**
     * Opens a panel for the selected clip ([EditorTool.isForProject]: for the project; in a photo
     * project: for the photo); null closes it. A recording keeps its panel open until it ends.
     */
    fun openTool(tool: EditorTool?) {
        // A transition is opened at its boundary (openTransition), not for the selection.
        if (busy || tool == EditorTool.TRANSITION) return
        val document = session?.document?.value ?: return
        // Cut out first finds the photo's subject, and Retouch its faces; the panel opens on what was found.
        if (tool == EditorTool.CUT_OUT && document.type == ProjectType.PHOTO && document.photo.cutout == null) {
            openTool(null)
            findSubject()
            return
        }
        if (tool == EditorTool.RETOUCH && document.type == ProjectType.PHOTO && document.photo.retouch == null) {
            openTool(null)
            findFaces()
            return
        }
        photoDraft.value = null
        val clipId = when {
            // A photo's Text panel is for its picked text; its other panels are for the whole photo.
            document.type == ProjectType.PHOTO -> selectedLayer.value?.takeIf { tool == EditorTool.TEXT }
            tool?.isForProject == true -> null
            else -> document.editorState.selectedClipId
        }
        // Filters shows its looks on the clip's frame at the playhead as the panel opens.
        val frameUs = document.timeline.clips.firstOrNull { it.id == clipId }
            ?.takeIf { tool == EditorTool.FILTERS }
            ?.let { stillFrameTimeUs(it, document.editorState.playheadUs) } ?: 0L
        val opened = tool?.let { OpenPanel(it, clipId = clipId, frameUs = frameUs) }
        if (opened != null && !opened.isValidIn(document, offlineIds(document, readable.value))) return
        val previous = panel
        panel = opened
        if (previous?.tool == EditorTool.TEXT && previous.clipId != opened?.takeIf { it.tool == EditorTool.TEXT }?.clipId) {
            previous.clipId?.let(::endText)
        }
        shelf.show(filtersTargetOf(document, opened))
        // Crop is edited on a still frame that covers the preview, a title on the stage, Transform moves the clip's still and
        // a mask's centre is dragged on the overlay's: playback stops.
        if (opened?.tool in STILL_TOOLS) _previewPlayer.value?.pause()
        if (opened?.tool != EditorTool.SOUNDS) stopSoundPreview()
        if (opened?.tool == EditorTool.TEXT && previous?.clipId != opened.clipId) startText(document, opened.clipId)
        if (opened?.tool == EditorTool.CAPTIONS && previous?.tool != EditorTool.CAPTIONS) startCaptions(document)
        // Erase opens on a clean brush over the whole upright photo; both go as it closes.
        if (previous?.tool == EditorTool.ERASE && opened?.tool != EditorTool.ERASE) endErase()
        if (opened?.tool == EditorTool.ERASE && previous?.tool != EditorTool.ERASE) startErase(document)
        val now = session?.document?.value ?: document
        val picking = keepPicking(now, opened)
        _uiState.update {
            it.copy(
                tool = opened?.tool,
                textPanel = textPanelOf(now, opened),
                captions = captionsOf(now, opened),
                transitionPanel = null,
                pickingKeyColour = picking,
                erase = eraseUiOf(now, opened),
                upscale = upscaleUiOf(now, opened),
                enhance = enhanceUiOf(now, opened),
            )
        }
        // The voices are held while the Voiceover panel is open, and let go as it closes.
        if (previous?.tool == EditorTool.VOICEOVER && opened?.tool != EditorTool.VOICEOVER) endVoiceover()
        if (opened?.tool == EditorTool.VOICEOVER && previous?.tool != EditorTool.VOICEOVER) startVoiceover()
    }

    /** Speaks [text] with [voiceId] at [speed] and [pitch], to hear it before it is added; nothing is saved. */
    fun previewVoiceover(text: String, voiceId: String, speed: Float, pitch: Float) {
        // The engine makes one thing at a time: a voiceover being made is not cut short.
        if (busy) return
        val request = voiceRequestOf(text, voiceId, speed, pitch) ?: return
        stopVoiceover()
        stopSoundPreview()
        _previewPlayer.value?.pause()
        lastVoiceId = voiceId
        _uiState.update { it.copy(voiceover = it.voiceover?.copy(voiceId = voiceId, speaking = true)) }
        val job = viewModelScope.launch(start = CoroutineStart.LAZY) {
            try {
                voices.speak(request)
            } finally {
                if (voicePreview === coroutineContext.job) {
                    voicePreview = null
                    _uiState.update { it.copy(voiceover = it.voiceover?.copy(speaking = false)) }
                }
            }
        }
        voicePreview = job
        job.start()
    }

    /** Stops the preview being spoken. */
    fun stopVoiceover() {
        val job = voicePreview ?: return
        voicePreview = null
        job.cancel()
        voices.stop()
        _uiState.update { it.copy(voiceover = it.voiceover?.copy(speaking = false)) }
    }

    /**
     * Speaks [text] with [voiceId] at [speed] and [pitch] into a file of the project's, and puts it at
     * the playhead on a sound lane with room, the way a recording goes; the panel closes on it. One
     * undo step.
     */
    fun addVoiceover(text: String, voiceId: String, speed: Float, pitch: Float) {
        if (busy) return
        val request = voiceRequestOf(text, voiceId, speed, pitch) ?: return
        val startUs = session?.document?.value?.editorState?.playheadUs ?: return
        stopVoiceover()
        lastVoiceId = voiceId
        _uiState.update { it.copy(voiceover = it.voiceover?.copy(voiceId = voiceId)) }
        startWork(EditorWork.MakingVoiceover) {
            when (val made = voices.voiceover(route.projectId, request)) {
                is VoiceResult.Made -> { { placeVoiceover(made.asset, startUs) } }
                is VoiceResult.Failed -> { { show(EditorMessage.AiFailed(made.failure)) } }
            }
        }
    }

    /** What the open Voiceover panel can speak: some words, within the limit, in a voice it offers. */
    private fun voiceRequestOf(text: String, voiceId: String, speed: Float, pitch: Float): VoiceRequest? {
        val offered = _uiState.value.voiceover?.voices?.voices ?: return null
        if (panel?.tool != EditorTool.VOICEOVER || offered.none { it.id == voiceId }) return null
        return VoiceRequest(text, voiceId, speed, pitch).takeIf { it.isValid }
    }

    /** Finds the phone's voices for the panel; with none, says so and closes it. */
    private fun startVoiceover() {
        _uiState.update { it.copy(voiceover = VoiceoverUi(voices = null, voiceId = null, speaking = false)) }
        val job = viewModelScope.launch(start = CoroutineStart.LAZY) {
            val found = voices.voices()
            if (voiceLoad !== coroutineContext.job) return@launch
            voiceLoad = null
            if (found.voices.isEmpty()) {
                openTool(null)
                show(EditorMessage.NoVoice)
                return@launch
            }
            val voiceId = lastVoiceId?.takeIf { id -> found.voices.any { it.id == id } }
                ?: VoiceChoice.default(found.voices, locales.appLanguage, locales.phone)?.id
            _uiState.update { it.copy(voiceover = VoiceoverUi(found, voiceId, speaking = false)) }
        }
        voiceLoad = job
        job.start()
    }

    /** Lets the voices go: the preview stops, and the engine is shut down until the panel opens again. */
    private fun endVoiceover() {
        voiceLoad?.cancel()
        voiceLoad = null
        stopVoiceover()
        voices.release()
        _uiState.update { it.copy(voiceover = null) }
    }

    /**
     * Puts voiceover [asset] at [startUs] on a sound lane with room: whole, or else cut to the room
     * there; with none, its file goes. Then the panel closes on it.
     */
    private fun placeVoiceover(asset: MediaAsset, startUs: Long) {
        val session = session ?: return
        val added = asset.copy(importedAtMillis = clock.nowMillis())
        val clipId = ids.newId()
        var shortened = false
        val placed = applyEdit { document ->
            val now = clock.nowMillis()
            val whole = document.addAudio(added, startUs, clipId, ids::newId, now, fitToProject = false)
            if (whole !== document) return@applyEdit whole.selecting(clipId)
            val roomUs = document.roomAt(TrackKind.AUDIO, startUs).coerceAtMost(added.durationUs)
            if (roomUs < MIN_CLIP_US) return@applyEdit document
            val withAsset = document.copy(assets = document.assets + added)
            val cut = withAsset.placeClip(TrackKind.AUDIO, Clip(clipId, added.id, startUs, 0, roomUs), ids::newId, now)
            if (cut === withAsset) return@applyEdit document
            shortened = true
            cut.selecting(clipId)
        }
        if (!placed) {
            OwnedMedia.projectFileName(added.uri)?.let { File(locator.projectMediaDir(route.projectId), it).delete() }
            show(EditorMessage.NoRoom(TrackKind.AUDIO))
            return
        }
        if (shortened) show(EditorMessage.VoiceoverShortened)
        if (panel?.tool == EditorTool.VOICEOVER) openTool(null)
        if (stopped && !closed) viewModelScope.launch { session.flush() }
    }

    /**
     * Opens the Transition panel for the boundary before main clip [clipId], when a transition fits
     * there. The boundary is not saved as the selection: whatever was selected is let go, and
     * selecting anything closes the panel.
     */
    fun openTransition(clipId: String) {
        if (busy) return
        val session = session ?: return
        val document = session.document.value
        if (document.type != ProjectType.VIDEO || document.transitionLimitUs(clipId) < Transition.MIN_US) return
        openTool(null)
        val opened = OpenPanel(EditorTool.TRANSITION, clipId)
        panel = opened
        session.updateEditorState { it.copy(selectedClipId = null) }
        val now = session.document.value
        _uiState.update { it.copy(tool = EditorTool.TRANSITION, transitionPanel = transitionPanelOf(now, opened)) }
    }

    /** The transition into main clip [clipId], cut to what its boundary holds; null makes it a cut. One undo step. */
    fun setTransition(clipId: String, transition: Transition?) {
        applyEdit { it.setTransition(clipId, transition, clock.nowMillis()) }
    }

    /** [transition] at every boundary between main clips, each cut to what it holds, as one undo step; null makes them all cuts. */
    fun applyTransitionToAll(transition: Transition?) {
        applyEdit { it.setTransitionForAll(transition, clock.nowMillis()) }
    }

    /**
     * Plays the boundary before main clip [clipId], from [TRANSITION_LEAD_US] before its overlap
     * to as long after it, then pauses. It starts once the preview has the project as it is now, so a
     * transition just chosen is the one seen; playing, pausing or moving the playhead meanwhile ends it.
     */
    fun previewTransition(clipId: String) {
        if (busy) return
        val session = session ?: return
        val player = _previewPlayer.value ?: return
        val document = session.document.value
        val clip = document.timeline.mainTrack?.clips?.firstOrNull { it.id == clipId } ?: return
        val wanted = renderInputs(document, readable.value, live.state.value)?.loading() ?: return
        val fromUs = (clip.startUs - TRANSITION_LEAD_US).coerceAtLeast(0)
        val toUs = (clip.startUs + (clip.transitionIn?.durationUs ?: 0L) + TRANSITION_LEAD_US).coerceAtMost(document.durationUs)
        stopTransitionPreview()
        transitionPreview = viewModelScope.launch {
            loaded.first { it == wanted }
            if (busy) return@launch
            stopSoundPreview()
            moveTo(fromUs)
            player.play()
            player.state.first { it.isPlaying }
            player.state.first { !it.isPlaying || it.positionUs >= toUs }
            if (take == null && player.state.value.isPlaying) player.pause()
        }
    }

    private fun stopTransitionPreview() {
        transitionPreview?.cancel()
        transitionPreview = null
    }

    /**
     * Adds a title at the playhead for [TextClip.DEFAULT_US], or to the project's end, selects it
     * and opens its panel at Edit to type over its word; says so when every text lane is taken there.
     */
    fun addText() {
        if (busy) return
        val session = session ?: return
        val before = session.document.value
        if (before.type != ProjectType.VIDEO) return
        val id = ids.newId()
        val (startUs, durationUs) = newTitleSpan(before.editorState.playheadUs, before.durationUs)
        val added = applyEdit { document ->
            document.addText(TextClip(id, startUs, durationUs, names.newText()), ids::newId, clock.nowMillis()).selecting(id)
        }
        if (!added) {
            show(EditorMessage.NoRoom(TrackKind.TEXT))
            return
        }
        textTab = TextTab.EDIT
        openTool(EditorTool.TEXT)
        if (panel?.clipId == id) addedText = AddedText(id, before)
    }

    /** The words of title [id] as typed: typing without a pause, on one tab, is one undo step. */
    fun typeText(id: String, text: String) {
        applyEdit(typingKey(id)) { document ->
            val title = document.titleOf(id) ?: return@applyEdit document
            document.updateText(title.copy(text = text), clock.nowMillis())
        }
    }

    /** The look, place or motion of a title as one undo step; its words stay as they are now. */
    fun updateText(text: TextClip) {
        applyEdit { document ->
            val title = document.titleOf(text.id) ?: return@applyEdit document
            document.updateText(text.copy(text = title.text), clock.nowMillis())
        }
        // After the edit, so the stage never shows the title as it was in between.
        trying.value = null
    }

    /** Shows a title on the stage as a slider being dragged would make it, without changing it; null shows it as it is. */
    fun previewText(text: TextClip?) {
        val title = text?.let { session?.document?.value?.titleOf(it.id) }
        trying.value = title?.let { text.copy(text = it.text, startUs = it.startUs, durationUs = it.durationUs) }
    }

    /**
     * Shows a tab of the Text panel. Typing on another tab is another undo step. On Animation the
     * preview draws the title, so its way in and out can be played.
     */
    fun setTextTab(tab: TextTab) {
        history.breakCoalescing()
        textTab = tab
        if (tab == TextTab.FONT) loadFaces()
        editLive()
        refreshFontPanels()
    }

    /**
     * Item [id] starts to follow the fingers on the stage: a title, an overlay, or the main clip
     * open in Transform. Playback stops, and the stage draws the item instead of the preview until
     * the preview has it where they leave it ([setPlacement]).
     */
    fun moveItemStart(id: String) {
        if (busy) return
        val document = session?.document?.value ?: return
        val movable = document.titleOf(id) != null || when (document.timeline.trackOf(id)?.kind) {
            TrackKind.OVERLAY -> true
            // The preview cannot move its own picture: the stage moves the clip's still, which only Transform loads.
            TrackKind.MAIN -> panel?.let { it.tool == EditorTool.TRANSFORM && it.clipId == id } == true
            else -> false
        }
        if (!movable) return
        _previewPlayer.value?.pause()
        live.move(id)
    }

    /**
     * Where an overlay, a title or a main clip sits at the playhead, held to the item
     * ([setItemPlacement]: with keyframes, the one there), as one undo step. A move on the stage
     * ends with it.
     */
    fun setPlacement(itemId: String, placement: LayerPlacement) {
        applyEdit { document ->
            val timeUs = document.placementTimeOf(itemId) ?: return@applyEdit document
            document.setItemPlacement(itemId, placement, timeUs, clock.nowMillis())
        }
        live.move(null)
    }

    /**
     * Adds a keyframe to the selected item at the playhead, where the item is now, or takes away the
     * one there, as one undo step. Playback stops first, so it is keyed where the picture is.
     */
    fun toggleKeyframe() {
        if (busy) return
        val session = session ?: return
        _previewPlayer.value?.pause()
        keepPlayhead(session)
        val document = session.document.value
        val keyframes = keyframesUiOf(document, offlineIds(document, readable.value))?.takeIf { it.canToggle } ?: return
        applyEdit { it.toggleKeyframe(keyframes.itemId, it.editorState.playheadUs, clock.nowMillis()) }
    }

    /** How the selected item's motion eases on from its keyframe at the playhead, as one undo step. */
    fun setKeyframeEasing(easing: Easing) {
        if (busy) return
        val document = session?.document?.value ?: return
        val keyframes = keyframesUiOf(document, offlineIds(document, readable.value))?.takeIf { it.atPlayhead != null } ?: return
        applyEdit { it.setKeyframeEasing(keyframes.itemId, it.editorState.playheadUs, easing, clock.nowMillis()) }
    }

    /** An overlay's opacity where the playhead is, from 0 to 1, through [setPlacement]. */
    fun setOpacity(id: String, opacity: Float) {
        val document = session?.document?.value ?: return
        if (document.timeline.trackOf(id)?.kind != TrackKind.OVERLAY) return
        val placement = document.placementTimeOf(id)?.let { document.placementAt(id, it) } ?: return
        setPlacement(id, placement.copy(opacity = opacity))
    }

    /** An overlay's chroma key, or none, as one undo step. Taking the key away puts the eyedropper away. */
    fun setChromaKey(id: String, key: ChromaKey?) {
        applyEdit { it.setClipChromaKey(id, key, clock.nowMillis()) }
    }

    /** An overlay's mask, or none, as one undo step. */
    fun setMask(id: String, mask: LayerMask?) {
        applyEdit { it.setClipMask(id, mask, clock.nowMillis()) }
    }

    /** A main clip's or overlay's effects, in the order they apply, as one undo step; more than [MAX_EFFECTS] are refused. */
    fun setEffects(id: String, effects: List<EffectChoice>) {
        applyEdit { it.setClipEffects(id, effects, clock.nowMillis()) }
    }

    /** An effect was tapped on a clip, or a photo, that has [MAX_EFFECTS] already: says so. */
    fun effectsFull() {
        val photo = session?.document?.value?.type == ProjectType.PHOTO
        _effects.trySend(EditorEffect.ShowMessage(if (photo) EditorMessage.PhotoEffectsFull else EditorMessage.EffectsFull))
    }

    /**
     * Holds the selected main video's frame at the playhead for [FREEZE_US]: the frame is saved as a
     * picture of the project while the editor waits, then goes in as one undo step and is selected.
     * A frame that cannot be saved changes nothing, and the person is told why.
     */
    fun freeze() {
        if (busy) return
        val document = session?.document?.value ?: return
        val clipId = freezeTarget(document, offlineIds(document, readable.value)) ?: return
        val asset = document.asset(document.timeline.clips.first { it.id == clipId }.assetId) ?: return
        val atUs = document.editorState.playheadUs
        val sourceUs = document.freezeSourceUs(clipId, atUs) ?: return
        val assetId = ids.newId()
        val stillClipId = ids.newId()
        val splitId = ids.newId()
        startWork(EditorWork.Freezing) {
            val still = try {
                frameStills.still(route.projectId, asset, sourceUs, assetId)
            } catch (e: FreezeException) {
                show(EditorMessage.FreezeFailed(e.reason))
                return@startWork null
            }
            return@startWork {
                if (applyEdit { it.freezeFrame(clipId, atUs, still, stillClipId, splitId, clock.nowMillis()) }) {
                    session?.updateEditorState { it.copy(selectedClipId = stillClipId) }
                } else {
                    show(EditorMessage.FreezeFailed(FreezeException.Reason.WRITE_FAILED))
                }
            }
        }
    }

    /**
     * Plays the selected video backwards: its trimmed source is rendered as a copy in the project,
     * with the progress shown and Cancel offered, then the clip plays the copy as one undo step. A
     * clip that is reversed already goes back to its original at once, also as one undo step.
     * Rendering that fails or is cancelled changes nothing.
     */
    fun reverse() {
        if (busy) return
        val document = session?.document?.value ?: return
        val clipId = reverseTarget(document, offlineIds(document, readable.value)) ?: return
        val clip = document.timeline.clips.first { it.id == clipId }
        if (clip.reversedFrom != null) {
            applyEdit { it.restoreReversed(clipId, clock.nowMillis()) }
            return
        }
        val asset = document.asset(clip.assetId) ?: return
        val copyId = ids.newId()
        startWork(EditorWork.Reversing(0f)) {
            val copy = try {
                reverser.reverse(route.projectId, asset, clip.sourceStartUs, clip.sourceEndUs, copyId, ::showWorkProgress)
            } catch (e: ReverseException) {
                show(if (e.reason == ReverseException.Reason.HDR) EditorMessage.ReverseHdr else EditorMessage.ReverseFailed(e.reason))
                return@startWork null
            }
            return@startWork {
                if (!applyEdit { it.reverseClip(clipId, copy, clock.nowMillis()) }) {
                    show(EditorMessage.ReverseFailed(ReverseException.Reason.ENCODER))
                }
            }
        }
    }

    /**
     * Splits the selected main video where its scenes change: its trimmed source is looked through
     * while the editor waits, with the progress shown and Cancel offered, then it is cut at each
     * change as one undo step. Changes closer than [MIN_SCENE_US] to the clip's ends or to each
     * other are left out. A clip that cannot be read, or has no change to cut at, stays as it is.
     */
    fun findScenes() {
        lookForScenes()
    }

    /**
     * Smart crop: every video and photo on the main track fills the frame, in whichever ratio it
     * is, following the faces in it, as one undo step, while the editor waits with the clip it is
     * on and how far it has come shown, and Cancel offered. A summary then says how many clips
     * follow faces and how many had none and are centred. With no video or photo of half a second
     * or more that can be read, it says there is nothing to frame; a failure says why; either way
     * nothing changes.
     */
    fun smartCrop() {
        if (busy) return
        val document = session?.document?.value ?: return
        if (document.type != ProjectType.VIDEO) return
        val offline = offlineIds(document, readable.value)
        val framed = framedAssets(document)
        if (framed.all { it.id in offline }) {
            show(EditorMessage.NothingToFrame)
            return
        }
        startWork(EditorWork.SmartCropping(0f, part = 1, of = framed.size)) {
            when (val result = faceFinder.followFaces(route.projectId, document, ::showAiProgress)) {
                is FramingResult.Framed -> {
                    val framings = result.framings
                    // Every clip was there to be read, so none read means none could be.
                    if (framings.isEmpty()) {
                        show(EditorMessage.AiFailed(AiFailure.UNREADABLE))
                        return@startWork null
                    }
                    val followed = framings.count { it.followedFaces }
                    return@startWork {
                        // Framed as they already were changes nothing, and is still the summary's.
                        applyEdit { it.applyFramings(framings, clock.nowMillis()) }
                        show(EditorMessage.SmartCropDone(followed = followed, centred = framings.size - followed))
                    }
                }
                is FramingResult.Failed -> show(EditorMessage.AiFailed(result.failure))
            }
            null
        }
    }

    /**
     * Opens the Auto captions sheet, Replace on. On the phone it listens in the language chosen
     * last time, else the app's, else the phone's, else the first that can run here. Groq is
     * chosen instead when the phone cannot listen in the language chosen last time, or in any, and
     * a Groq key is saved; it listens in that language, or tells it itself.
     */
    fun openAutoCaptions() {
        if (busy) return
        val document = session?.document?.value ?: return
        if (document.type != ProjectType.VIDEO) return
        viewModelScope.launch {
            val languages = speech.languages()
            val groqKey = keys.states.first()[AiProviderId.GROQ] ?: KeyState.NOT_SET
            val remembered = captionLanguage
            val onPhone = phoneLanguage(languages, remembered)
            val rememberedOffPhone = remembered != null && remembered != onPhone && languages.any { it.tag == remembered }
            val hearWith = if (groqKey == KeyState.SAVED && (onPhone == null || rememberedOffPhone)) HearWith.GROQ else HearWith.PHONE
            val selected = if (hearWith == HearWith.GROQ) remembered?.takeIf { tag -> languages.any { it.tag == tag } } else onPhone
            val hasCaptions = session?.document?.value?.captions.orEmpty().isNotEmpty()
            if (busy) return@launch
            _uiState.update {
                it.copy(
                    autoCaptions = AutoCaptionsUi(
                        languages,
                        selected,
                        replace = true,
                        hasCaptions = hasCaptions,
                        downloading = speechDownloads.value,
                        hearWith = hearWith,
                        groqKey = groqKey,
                    ),
                )
            }
        }
    }

    /** The language the phone listens in: [wanted] if it can, else the app's, else the phone's, else the first it can; null when it can listen in none. */
    private fun phoneLanguage(languages: List<SpeechLanguage>, wanted: String?): String? =
        wanted?.takeIf { tag -> languages.any { it.tag == tag && it.state != EngineState.UNAVAILABLE } }
            ?: SpeechLanguages.preferred(languages, locales.appLanguage, locales.phone)

    /**
     * Chooses the language Auto captions listens in. On the phone, one it cannot listen in is
     * refused, as is none; Groq hears every language offered, and with none ([tag] null) tells it
     * itself.
     */
    fun chooseCaptionLanguage(tag: String?) {
        val sheet = _uiState.value.autoCaptions ?: return
        when (sheet.hearWith) {
            HearWith.PHONE -> if (tag == null || sheet.languages.none { it.tag == tag && it.state != EngineState.UNAVAILABLE }) return
            HearWith.GROQ -> if (tag != null && sheet.languages.none { it.tag == tag }) return
        }
        if (tag != null) captionLanguage = tag
        updateCaptionsSheet { it.copy(selected = tag) }
    }

    /**
     * Chooses where Auto captions hears the sound. Groq keeps the language chosen; back on the
     * phone, a language it cannot listen in, or none, gives way to one it can.
     */
    fun chooseHearWith(choice: HearWith) {
        val sheet = _uiState.value.autoCaptions ?: return
        if (sheet.hearWith == choice) return
        val selected = when (choice) {
            HearWith.GROQ -> sheet.selected
            HearWith.PHONE -> phoneLanguage(sheet.languages, sheet.selected)
        }
        updateCaptionsSheet { it.copy(hearWith = choice, selected = selected) }
    }

    /**
     * Downloads [tag]'s speech model while the editor goes on, its share shown in the sheet, then
     * shows the language ready; a download that fails says so, and can be tried again.
     */
    fun downloadCaptionLanguage(tag: String) {
        val sheet = _uiState.value.autoCaptions ?: return
        val language = sheet.languages.firstOrNull { it.tag == tag } ?: return
        if (language.state != EngineState.DOWNLOADABLE && language.state != EngineState.DOWNLOADING) return
        if (tag in speechDownloads.value) return
        updateCaptionsSheet { it.copy(downloadFailed = null) }
        showSpeechDownload(tag, 0f)
        viewModelScope.launch {
            val after = try {
                speech.download(tag) { share -> showSpeechDownload(tag, share) }
            } finally {
                showSpeechDownload(tag, null)
            }
            val languages = speech.languages()
            val failed = after != EngineState.READY
            updateCaptionsSheet { it.copy(languages = languages, downloadFailed = if (failed) tag else it.downloadFailed) }
            if (failed) show(EditorMessage.AiFailed(AiFailure.DOWNLOAD_FAILED))
        }
    }

    /** Whether Auto captions replaces the captions already there, or adds among them. */
    fun setReplaceCaptions(replace: Boolean) {
        updateCaptionsSheet { it.copy(replace = replace) }
    }

    /**
     * Listens to the project's clips and recordings in the sheet's language, and puts what was
     * heard on the caption track as one undo step, grouped into cues. The sheet closes while the
     * editor waits with how far it has come shown and Cancel offered. On the phone the sound stays
     * here; with Groq it is sent with the person's key, once they allow it, as an app-wide job that
     * goes on if the editor is left, and is placed when it is next open. No words heard, more than
     * one run takes, or a failure says so and changes nothing.
     */
    fun startAutoCaptions() {
        if (busy) return
        val sheet = _uiState.value.autoCaptions ?: return
        if (!sheet.canStart) return
        val document = session?.document?.value ?: return
        val replace = sheet.replace
        val tag = sheet.selected
        if (tag != null) captionLanguage = tag
        _uiState.update { it.copy(autoCaptions = null) }
        if (sheet.hearWith == HearWith.GROQ) {
            // The job outlives the editor: it holds the listener and the document, not the editor.
            val listener = cloudListener
            val projectId = route.projectId
            startCloud(
                key = captionsJobKey(projectId),
                kind = CloudJobKind.CAPTIONS,
                provider = AiProviderId.GROQ,
                title = document.name,
                note = if (replace) NOTE_REPLACE else NOTE_ADD,
            ) {
                when (val heard = listener.captions(projectId, document, tag) { progress(it.overall()) }) {
                    is CloudOutcome.Ok -> CloudOutcome.Ok(CloudOutput.Heard(heard.value))
                    is CloudOutcome.Failed -> heard
                }
            }
            return
        }
        val phoneTag = tag ?: return
        startWork(EditorWork.Listening(0f, part = 1, of = 1, downloading = false)) {
            val heard = speech.captions(route.projectId, document, phoneTag, ::showAiProgress)
            if (heard is HeardResult.Heard) {
                val cues = CaptionCues.group(heard.words)
                if (cues.isNotEmpty()) return@startWork { placeHeardCaptions(cues, replace) }
            }
            sayWhyNoCaptions(heard)
            null
        }
    }

    /** Says why [heard] gave no captions: no words, too much to listen to, or a failure. */
    private fun sayWhyNoCaptions(heard: HeardResult) {
        when (heard) {
            is HeardResult.Heard, HeardResult.NoSpeech -> show(EditorMessage.NoSpeech)
            HeardResult.TooLong -> show(EditorMessage.SpeechTooLong)
            is HeardResult.Failed -> show(EditorMessage.AiFailed(heard.failure))
        }
    }

    /**
     * Starts app-wide cloud job [key] for this project, the editor waiting while it runs. A
     * provider not yet allowed is asked first, and the job starts once allowed; any other refusal
     * (no key, the monthly limit) says why and sends nothing. A job already running for [key] goes on.
     */
    private fun startCloud(
        key: String,
        kind: CloudJobKind,
        provider: AiProviderId,
        title: String,
        note: String? = null,
        baseAssetId: String? = null,
        work: suspend CloudWork.() -> CloudOutcome<CloudOutput>,
    ) {
        stopTransitionPreview()
        stopSoundPreview()
        _previewPlayer.value?.pause()
        viewModelScope.launch {
            val started = cloudJobs.start(key, kind, provider, route.projectId, baseAssetId, title, note, work)
            if (started is CloudStart.Blocked) {
                if (started.error == CloudError.NeedsConsent) {
                    pendingCloud = { startCloud(key, kind, provider, title, note, baseAssetId, work) }
                    _uiState.update { it.copy(consent = provider) }
                } else {
                    show(EditorMessage.CloudFailed(started.error, provider))
                }
            }
        }
    }

    /** The person allowed sending to the provider asked about: the job waiting for it starts. */
    fun allowCloud() {
        val provider = _uiState.value.consent ?: return
        val pending = pendingCloud
        pendingCloud = null
        _uiState.update { it.copy(consent = null) }
        viewModelScope.launch {
            try {
                cloudGate.allow(provider)
            } catch (_: IOException) {
                // Not kept: the job asks again rather than sending without it.
            }
            pending?.invoke()
        }
    }

    /** The person did not allow sending: nothing is sent, and nothing changes. */
    fun refuseCloud() {
        pendingCloud = null
        _uiState.update { it.copy(consent = null) }
    }

    /**
     * Shows this project's cloud job while it runs, the editor waiting with it, and uses each one
     * that has ended, once: captions are placed, and a refusal or a stop is said. A job that ended
     * while the editor was closed is used as it opens.
     */
    private fun watchCloudJobs() {
        viewModelScope.launch {
            cloudJobs.jobs
                .map { jobs -> jobs.filter { it.projectId == route.projectId && it.kind in EDITOR_CLOUD_JOBS } }
                .distinctUntilChanged()
                .collect(::onCloudJobs)
        }
    }

    private fun onCloudJobs(jobs: List<CloudJob>) {
        val running = jobs.firstOrNull { it.state is CloudJobState.Running }
        _uiState.update { state ->
            when {
                running != null -> {
                    val progress = (running.state as CloudJobState.Running).progress
                        ?.let { (it.coerceIn(0f, 1f) * PERCENT).toInt() / PERCENT.toFloat() }
                    val shown = EditorWork.Cloud(running.id, running.kind, running.provider, progress, running.startedAtMillis)
                    if (state.work == shown) state else state.copy(work = shown, autoCaptions = null)
                }
                state.work is EditorWork.Cloud -> state.copy(work = null)
                else -> state
            }
        }
        jobs.filter { it.state !is CloudJobState.Running && usedJobs.add(it.id) }.forEach(::useCloudJob)
    }

    /** Uses cloud job [job], which has ended, then lets it go. */
    private fun useCloudJob(job: CloudJob) {
        when (val state = job.state) {
            is CloudJobState.Done -> when (job.kind) {
                CloudJobKind.CAPTIONS -> when (val output = state.output) {
                    is CloudOutput.Heard -> useHeardCaptions(output.result, replace = job.note != NOTE_ADD)
                    is CloudOutput.FileResult -> show(EditorMessage.CloudFailed(CloudError.UnexpectedAnswer, job.provider))
                }
                in PHOTO_RESULTS -> {
                    usePhotoResult(job, state.output)
                    return
                }
                else -> Unit
            }
            is CloudJobState.Failed -> show(EditorMessage.CloudFailed(state.error, job.provider))
            CloudJobState.Cancelled -> show(EditorMessage.CloudStopped(job.provider))
            is CloudJobState.Running -> return
        }
        appScope.launch { cloudJobs.dismiss(job.id) }
    }

    /**
     * Swaps the picture photo job [job] made in for the photo, as one undo step, closes its tool and
     * says so. A result made from a photo the project no longer shows is not used, and its file goes.
     * Either way the job is let go.
     */
    private fun usePhotoResult(job: CloudJob, output: CloudOutput) {
        val file = (output as? CloudOutput.FileResult)?.file
        if (file == null) {
            show(EditorMessage.CloudFailed(CloudError.UnexpectedAnswer, job.provider))
            letGo(job)
            return
        }
        if (!showsPhoto(job.baseAssetId)) {
            show(EditorMessage.PhotoChangedMeanwhile)
            letGo(job)
            return
        }
        viewModelScope.launch {
            val picture = resultPictures.adopt(route.projectId, file, PHOTO_RESULTS.getValue(job.kind))
            if (picture == null) {
                show(EditorMessage.CloudFailed(CloudError.UnexpectedAnswer, job.provider))
                letGo(job)
                return@launch
            }
            // The photo can change while the file is moved in; then the picture is not used.
            if (!showsPhoto(job.baseAssetId) || !applyEdit { it.swapBasePhoto(picture, clock.nowMillis()) }) {
                val kept = File(locator.projectMediaDir(route.projectId), picture.displayName)
                appScope.launch(compute) { kept.delete() }
                show(EditorMessage.PhotoChangedMeanwhile)
                letGo(job, keepFile = true)
                return@launch
            }
            letGo(job, keepFile = true)
            if (panel?.tool == PHOTO_TOOLS[job.kind]) openTool(null)
            show(
                when (job.kind) {
                    CloudJobKind.UPSCALE -> EditorMessage.PhotoUpscaled(picture.width, picture.height)
                    CloudJobKind.ENHANCE -> EditorMessage.PhotoEnhanced
                    else -> EditorMessage.PhotoErased
                },
            )
        }
    }

    /** Whether the project shows [assetId] as its photo. */
    private fun showsPhoto(assetId: String?): Boolean {
        val document = session?.document?.value ?: return false
        return assetId != null && document.type == ProjectType.PHOTO && document.basePhoto?.id == assetId
    }

    /** Forgets cloud job [job], which has been used; its file goes too unless [keepFile]. */
    private fun letGo(job: CloudJob, keepFile: Boolean = false) {
        appScope.launch { cloudJobs.dismiss(job.id, keepFile) }
    }

    /** Puts what a cloud job heard on the caption track as one step, or says why there is nothing to put. */
    private fun useHeardCaptions(heard: HeardResult, replace: Boolean) {
        if (heard is HeardResult.Heard) {
            val cues = CaptionCues.group(heard.words)
            if (cues.isNotEmpty()) {
                placeHeardCaptions(cues, replace)
                return
            }
        }
        sayWhyNoCaptions(heard)
    }

    /** Closes the Auto captions sheet; a download it started goes on. */
    fun closeAutoCaptions() {
        _uiState.update { it.copy(autoCaptions = null) }
    }

    /** Puts heard [cues] on the caption track as one step, and says how many went in. */
    private fun placeHeardCaptions(cues: List<Cue>, replace: Boolean) {
        val kept = if (replace) 0 else session?.document?.value?.captions.orEmpty().size
        // The same cues heard again change nothing, and are still the ones there.
        applyEdit { it.importCaptions(cues, replace, ids::newId, ids::newId, clock.nowMillis()) }
        val added = session?.document?.value?.captions.orEmpty().size - kept
        show(EditorMessage.CaptionsAdded(added.coerceAtLeast(0)))
    }

    private fun updateCaptionsSheet(change: (AutoCaptionsUi) -> AutoCaptionsUi) {
        _uiState.update { state -> state.autoCaptions?.let { state.copy(autoCaptions = change(it)) } ?: state }
    }

    /** How much of [tag]'s speech model is downloaded; null once it is done or stopped. */
    private fun showSpeechDownload(tag: String, share: Float?) {
        speechDownloads.update { if (share == null) it - tag else it + (tag to share) }
        updateCaptionsSheet { it.copy(downloading = speechDownloads.value) }
    }

    /** Starts [findScenes]; false when the selection is no clip Scenes can look through, or the editor is busy. */
    private fun lookForScenes(): Boolean {
        if (busy) return false
        val document = session?.document?.value ?: return false
        val clipId = scenesTarget(document, offlineIds(document, readable.value)) ?: return false
        val clip = document.timeline.clips.first { it.id == clipId }
        val asset = document.asset(clip.assetId) ?: return false
        startWork(EditorWork.FindingScenes(0f)) {
            val cutsUs = try {
                scenes.find(asset, route.projectId, clip.sourceStartUs, clip.sourceEndUs, ::showWorkProgress)
            } catch (_: IOException) {
                show(EditorMessage.ScenesFailed)
                return@startWork null
            }
            return@startWork { splitAtScenes(clipId, cutsUs) }
        }
        return true
    }

    /** Cuts clip [clipId] at the scene changes [sourceCutsUs] of its media, as one undo step, and says how it went. */
    private fun splitAtScenes(clipId: String, sourceCutsUs: List<Long>) {
        val clip = session?.document?.value?.timeline?.clips?.firstOrNull { it.id == clipId } ?: return
        val timesUs = clip.sceneSplitTimes(sourceCutsUs)
        val newIds = timesUs.map { ids.newId() }
        if (timesUs.isEmpty() || !applyEdit { it.splitClipAtAll(clipId, timesUs, newIds, clock.nowMillis()) }) {
            show(EditorMessage.NoScenes)
            return
        }
        val clips = session?.document?.value?.timeline?.clips.orEmpty()
        show(EditorMessage.ScenesSplit(1 + clips.count { it.id in newIds }))
    }

    /**
     * Finds the photo's subject and cuts it out, as one undo step, while the editor waits with how
     * far it has come shown and Cancel offered; the cut-out model is downloaded first when the phone
     * does not have it yet. A cut-out there already keeps its background, feather and edge with the
     * new mask, which is a new file, so undo still has the old one. The Cut out panel then opens. No
     * subject, or a failure, says so and changes nothing.
     */
    fun findSubject() {
        if (busy) return
        val document = session?.document?.value ?: return
        if (document.type != ProjectType.PHOTO) return
        val photo = document.basePhoto?.takeIf { it.id !in offlineIds(document, readable.value) } ?: return
        startWork(EditorWork.FindingSubject(0f, downloading = false)) {
            when (val found = cutter.findSubject(route.projectId, photo, ::showAiProgress)) {
                is CutoutResult.Mask -> return@startWork { useSubjectMask(found.maskUri) }
                CutoutResult.NoSubject -> show(EditorMessage.NoSubject)
                is CutoutResult.Failed -> show(EditorMessage.AiFailed(found.failure))
                // Finding gives a mask; a whole picture is not what was asked for.
                is CutoutResult.Picture -> show(EditorMessage.AiFailed(AiFailure.ENGINE_FAILED))
            }
            null
        }
    }

    /** Cuts the photo's subject out along the mask at [maskUri], as one undo step, and opens the Cut out panel. */
    private fun useSubjectMask(maskUri: String) {
        val saved = session?.document?.value?.photo?.cutout
        val cutout = saved?.copy(maskUri = maskUri) ?: PhotoCutout(maskUri)
        if (!applyEdit { it.setPhotoCutout(cutout, clock.nowMillis()) } && session?.document?.value?.photo?.cutout != cutout) {
            show(EditorMessage.AiFailed(AiFailure.ENGINE_FAILED))
            return
        }
        if (panel?.tool != EditorTool.CUT_OUT) openTool(EditorTool.CUT_OUT)
    }

    /**
     * Shows [background] behind the cut-out subject, as one undo step; a photo is picked in the
     * gallery ([pickCutoutPhoto]) and set through the project's session.
     */
    fun setCutoutBackground(background: CutoutBackground) {
        val cutout = session?.document?.value?.photo?.cutout ?: return
        applyEdit { it.setPhotoCutout(cutout.copy(background = background), clock.nowMillis()) }
        photoDraft.value = null
    }

    /** Shows the cut-out's edge with [feather] and [edge] while a slider moves; saved only by [commitCutout]. */
    fun previewCutout(feather: Float, edge: Float) {
        if (busy || !feather.isFinite() || !edge.isFinite()) return
        val cutout = session?.document?.value?.photo?.cutout ?: return
        photoDraft.value = PhotoDraft.Cutout(cutout, cutout.copy(feather = feather.coerceIn(0f, 1f), edge = edge.coerceIn(-1f, 1f)))
    }

    /** Sets the cut-out's [feather] (0..1) and [edge] (-1..1) as one undo step. */
    fun commitCutout(feather: Float, edge: Float) {
        if (!feather.isFinite() || !edge.isFinite()) return
        val cutout = session?.document?.value?.photo?.cutout ?: return
        applyEdit { it.setPhotoCutout(cutout.copy(feather = feather.coerceIn(0f, 1f), edge = edge.coerceIn(-1f, 1f)), clock.nowMillis()) }
        photoDraft.value = null
    }

    /** Shows a blur of [amount] behind the subject while its slider moves; saved by [setCutoutBackground]. */
    fun previewCutoutBlur(amount: Float) {
        if (busy || !amount.isFinite()) return
        val cutout = session?.document?.value?.photo?.cutout?.takeIf { it.background is CutoutBackground.Blur } ?: return
        photoDraft.value = PhotoDraft.Cutout(cutout, cutout.copy(background = CutoutBackground.Blur(amount.coerceIn(0f, 1f))))
    }

    /** Opens the gallery for one photo to show behind the cut-out subject. */
    fun pickCutoutPhoto() {
        if (busy || session?.document?.value?.photo?.cutout == null) return
        _effects.trySend(EditorEffect.PickCutoutPhoto(route.projectId))
    }

    /** Takes the cut-out away, with the photo behind it, as one undo step; its panel closes with nothing left to change. */
    fun removeCutout() {
        applyEdit { it.setPhotoCutout(null, clock.nowMillis()) }
        photoDraft.value = null
    }

    /**
     * Cuts the background away from photo layer [layerId]'s picture, as one undo step, while the
     * editor waits with how far it has come shown and Cancel offered: the layer shows the cut-out
     * picture instead, in the same place, size, turn and opacity. No subject, or a failure, says so
     * and changes nothing.
     */
    fun cutOutLayer(layerId: String) {
        if (busy) return
        val document = session?.document?.value ?: return
        if (document.type != ProjectType.PHOTO) return
        val layer = document.photo.layers.firstOrNull { it.id == layerId } ?: return
        val picture = document.asset(layer.assetId)?.takeIf { it.canBeCutOut && it.id !in offlineIds(document, readable.value) } ?: return
        cutOutPicture(picture) { edited, cut -> edited.swapLayerPicture(layerId, cut, clock.nowMillis()) }
    }

    /**
     * Cuts the background away from photo overlay [clipId]'s picture, as one undo step, while the
     * editor waits with how far it has come shown and Cancel offered: the overlay shows the cut-out
     * picture instead, at the same time and in the same place, size and turn. No subject, or a
     * failure, says so and changes nothing.
     */
    fun cutOutOverlay(clipId: String) {
        if (busy) return
        val document = session?.document?.value ?: return
        val track = document.timeline.trackOf(clipId)?.takeIf { it.kind == TrackKind.OVERLAY } ?: return
        val clip = track.clips.firstOrNull { it.id == clipId } ?: return
        val picture = document.asset(clip.assetId)?.takeIf { it.canBeCutOut && it.id !in offlineIds(document, readable.value) } ?: return
        cutOutPicture(picture) { edited, cut -> edited.swapOverlayPicture(clipId, cut, clock.nowMillis()) }
    }

    /** Cuts [picture]'s subject out and, once it is cut, shows it through [swap] as one undo step. */
    private fun cutOutPicture(picture: MediaAsset, swap: (ProjectDocument, MediaAsset) -> ProjectDocument) {
        startWork(EditorWork.FindingSubject(0f, downloading = false)) {
            when (val cut = cutter.cutOut(route.projectId, picture, ::showAiProgress)) {
                is CutoutResult.Picture -> return@startWork {
                    if (!applyEdit { swap(it, cut.asset) }) show(EditorMessage.AiFailed(AiFailure.ENGINE_FAILED))
                }
                CutoutResult.NoSubject -> show(EditorMessage.NoSubject)
                is CutoutResult.Failed -> show(EditorMessage.AiFailed(cut.failure))
                // Cutting out gives a picture; a mask alone is not what was asked for.
                is CutoutResult.Mask -> show(EditorMessage.AiFailed(AiFailure.ENGINE_FAILED))
            }
            null
        }
    }

    /**
     * Finds the faces in the photo and retouches them, as one undo step, while the editor waits with
     * how far it has come shown and Cancel offered; the face model is downloaded first when the
     * phone does not have it yet. A retouch there already keeps its four strengths with the new
     * faces. The Retouch panel then opens. No face, or a failure, says so and changes nothing.
     */
    fun findFaces() {
        if (busy) return
        val document = session?.document?.value ?: return
        if (document.type != ProjectType.PHOTO) return
        val photo = document.basePhoto?.takeIf { it.id !in offlineIds(document, readable.value) } ?: return
        startWork(EditorWork.FindingFaces(0f, downloading = false)) {
            when (val found = faceFinder.findFaces(route.projectId, photo, ::showAiProgress)) {
                is FacesResult.Found -> return@startWork { useFaces(found) }
                FacesResult.NoFace -> show(EditorMessage.NoFace)
                is FacesResult.Failed -> show(EditorMessage.AiFailed(found.failure))
            }
            null
        }
    }

    /** Retouches the faces [found], as one undo step, and opens the Retouch panel. */
    private fun useFaces(found: FacesResult.Found) {
        // Largest first; a photo holds at most so many retouched faces.
        val faces = found.faces.take(PhotoRetouch.MAX_FACES)
        if (faces.isEmpty()) {
            show(EditorMessage.NoFace)
            return
        }
        val saved = session?.document?.value?.photo?.retouch
        val retouch = saved?.copy(faces = faces) ?: PhotoRetouch(faces)
        if (!applyEdit { it.setPhotoRetouch(retouch, clock.nowMillis()) } && session?.document?.value?.photo?.retouch != retouch) {
            show(EditorMessage.AiFailed(AiFailure.ENGINE_FAILED))
            return
        }
        if (panel?.tool != EditorTool.RETOUCH) openTool(EditorTool.RETOUCH)
    }

    /** Shows the retouch at these strengths (each 0..1) while a slider moves; saved only by [commitRetouch]. */
    fun previewRetouch(smooth: Float, even: Float, eyes: Float, teeth: Float) {
        if (busy || !allFinite(smooth, even, eyes, teeth)) return
        val retouch = session?.document?.value?.photo?.retouch ?: return
        photoDraft.value = PhotoDraft.Retouch(retouch, retouch.strengths(smooth, even, eyes, teeth))
    }

    /** Sets the retouch's four strengths (each 0..1) as one undo step. */
    fun commitRetouch(smooth: Float, even: Float, eyes: Float, teeth: Float) {
        if (!allFinite(smooth, even, eyes, teeth)) return
        val retouch = session?.document?.value?.photo?.retouch ?: return
        applyEdit { it.setPhotoRetouch(retouch.strengths(smooth, even, eyes, teeth), clock.nowMillis()) }
        photoDraft.value = null
    }

    /** Takes the retouch away as one undo step; its panel closes with nothing left to change. */
    fun removeRetouch() {
        applyEdit { it.setPhotoRetouch(null, clock.nowMillis()) }
        photoDraft.value = null
    }

    /**
     * Adds a stroke through [points] (fractions of the upright photo) to the Erase tool's brush, at
     * its size, brushing or taking off as [EraseUi.eraser] says. Not part of the project, so no
     * undo step; a stroke with no points paints nothing.
     */
    fun addBrushStroke(points: List<BrushPoint>) {
        if (busy || panel?.tool != EditorTool.ERASE) return
        val kept = points.filter { it.x.isFinite() && it.y.isFinite() }
        if (kept.isEmpty()) return
        brush = brush.copy(strokes = brush.strokes + BrushStroke(kept, brush.radius, brush.eraser))
        showPhotoCloudTools()
    }

    /** Whether the next strokes take the brush off rather than add to it. */
    fun setEraser(on: Boolean) {
        if (panel?.tool != EditorTool.ERASE) return
        brush = brush.copy(eraser = on)
        showPhotoCloudTools()
    }

    /** The brush's radius for the next strokes, a fraction of the photo's long side kept within 0.01–0.10. */
    fun setBrushSize(radius: Float) {
        if (panel?.tool != EditorTool.ERASE) return
        val kept = if (radius.isNaN()) EraseUi.DEFAULT_RADIUS else radius.coerceIn(EraseUi.MIN_RADIUS, EraseUi.MAX_RADIUS)
        brush = brush.copy(radius = kept)
        showPhotoCloudTools()
    }

    /** Takes every stroke off the photo. */
    fun clearBrush() {
        if (busy || panel?.tool != EditorTool.ERASE) return
        brush = brush.copy(strokes = emptyList())
        showPhotoCloudTools()
    }

    /**
     * Sends the photo and what is brushed on it to Stability AI to be erased, as an app-wide job
     * the editor waits for; the result comes back as a new picture swapped in for the photo. A
     * brush that spans too wide a strip to send in one piece, or a photo too large for the memory
     * free now, is refused before anything is sent.
     */
    fun removeBrushed() {
        if (busy || panel?.tool != EditorTool.ERASE) return
        val document = session?.document?.value ?: return
        val photo = document.basePhoto ?: return
        val width = photo.displayWidth
        val height = photo.displayHeight
        val strokes = brush.strokes
        if (!brushed(strokes, width, height)) return
        val area = BrushMask.boundsOf(strokes, width, height) ?: return
        val tile = EraseTile.plan(width, height, area)
        if (tile == null) {
            show(EditorMessage.EraseAreaTooWide)
            return
        }
        val runtime = Runtime.getRuntime()
        val available = runtime.maxMemory() - (runtime.totalMemory() - runtime.freeMemory())
        if (!EraseMemory.fits(width, height, tile.sentWidth, tile.sentHeight, available)) {
            show(EditorMessage.CloudFailed(CloudError.NotEnoughMemory, AiProviderId.STABILITY))
            return
        }
        // The job outlives the editor: it holds the service and the photo, not the editor.
        val cloud = photoCloud
        val projectId = route.projectId
        startCloud(
            key = photoJobKey(projectId),
            kind = CloudJobKind.ERASE,
            provider = AiProviderId.STABILITY,
            title = document.name,
            baseAssetId = photo.id,
        ) { cloud.erase(projectId, photo, strokes, this) }
    }

    /** Erase opens on a clean brush, and the whole upright photo is read for it. */
    private fun startErase(document: ProjectDocument) {
        brush = brush.copy(strokes = emptyList(), eraser = false)
        loadErasePicture(document)
    }

    /** Erase has closed: its strokes and its picture go. */
    private fun endErase() {
        brush = brush.copy(strokes = emptyList(), eraser = false)
        erasePictureJob?.cancel()
        erasePictureJob = null
        erasePictureOf = null
        _erasePicture.value = null
    }

    /** Reads [document]'s photo upright for the Erase stage, unless it is the one there already. */
    private fun loadErasePicture(document: ProjectDocument) {
        val photo = document.basePhoto ?: return
        val shown = "${photo.id}:${photo.uri}"
        if (erasePictureOf == shown) return
        erasePictureOf = shown
        erasePictureJob?.cancel()
        _erasePicture.value = null
        erasePictureJob = viewModelScope.launch {
            val picture = uprightPhotos.upright(route.projectId, photo, ERASE_STAGE_SIDE)
            if (erasePictureOf == shown) _erasePicture.value = picture
        }
    }

    /** The Erase tool's brush for [document] while [open] is Erase; null otherwise. */
    private fun eraseUiOf(document: ProjectDocument, open: OpenPanel?): EraseUi? {
        if (open?.tool != EditorTool.ERASE || document.type != ProjectType.PHOTO) return null
        val photo = document.basePhoto ?: return null
        val width = photo.displayWidth
        val height = photo.displayHeight
        return EraseUi(
            width,
            height,
            brush.strokes,
            brush.eraser,
            brush.radius,
            stabilityKey,
            brushed(brush.strokes, width, height),
            isResult = madeBy(photo, CloudJobKind.ERASE),
        )
    }

    /** Whether [photo] is the picture a [kind] job made, adopted as "<prefix>-<id>.png", so that tool can report it. */
    private fun madeBy(photo: MediaAsset, kind: CloudJobKind): Boolean =
        OwnedMedia.projectFileName(photo.uri)?.startsWith(PHOTO_RESULTS.getValue(kind) + "-") == true

    private fun showPhotoCloudTools() {
        val document = session?.document?.value ?: return
        val open = panel
        _uiState.update { it.copy(erase = eraseUiOf(document, open), upscale = upscaleUiOf(document, open), enhance = enhanceUiOf(document, open)) }
    }

    /** The factor Upscale makes the photo bigger by: 2 or 4. */
    fun setUpscaleFactor(factor: Int) {
        if (factor != 2 && factor != 4) return
        upscaleFactor = factor
        showPhotoCloudTools()
    }

    /**
     * Sends the photo to Stability AI's fast upscaler, as an app-wide job the editor waits for; the
     * result is swapped in for the photo. A photo [UpscaleRules] refuses is not sent.
     */
    fun upscalePhoto() {
        if (busy || panel?.tool != EditorTool.UPSCALE) return
        val document = session?.document?.value ?: return
        val photo = document.basePhoto ?: return
        if (!UpscaleRules.canUpscale(photo.displayWidth, photo.displayHeight)) return
        val cloud = photoCloud
        val projectId = route.projectId
        val factor = upscaleFactor
        startCloud(photoJobKey(projectId), CloudJobKind.UPSCALE, AiProviderId.STABILITY, title = document.name, baseAssetId = photo.id) {
            cloud.upscale(projectId, photo, factor, this)
        }
    }

    /** What the person says the photo shows, for Enhance; past 1000 characters it is cut. */
    fun setEnhanceDescription(text: String) {
        enhanceDescription = text.take(UpscaleRules.MAX_DESCRIPTION)
        showPhotoCloudTools()
    }

    /**
     * Sends the photo to Stability AI's conservative upscaler with the description (none when it is
     * blank), as an app-wide job the editor waits for; the result is swapped in for the photo. A
     * photo [UpscaleRules] refuses is not sent.
     */
    fun enhancePhoto() {
        if (busy || panel?.tool != EditorTool.ENHANCE) return
        val document = session?.document?.value ?: return
        val photo = document.basePhoto ?: return
        if (!UpscaleRules.canEnhance(photo.displayWidth, photo.displayHeight)) return
        val cloud = photoCloud
        val projectId = route.projectId
        val description = enhanceDescription.trim().ifEmpty { null }
        startCloud(photoJobKey(projectId), CloudJobKind.ENHANCE, AiProviderId.STABILITY, title = document.name, baseAssetId = photo.id) {
            cloud.enhance(projectId, photo, description, this)
        }
    }

    /** The Upscale tool for [document] while [open] is Upscale; null otherwise. */
    private fun upscaleUiOf(document: ProjectDocument, open: OpenPanel?): UpscaleUi? {
        if (open?.tool != EditorTool.UPSCALE || document.type != ProjectType.PHOTO) return null
        val photo = document.basePhoto ?: return null
        val width = photo.displayWidth
        val height = photo.displayHeight
        return UpscaleUi(width, height, upscaleFactor, UpscaleRules.canUpscale(width, height), stabilityKey, madeBy(photo, CloudJobKind.UPSCALE))
    }

    /** The Enhance tool for [document] while [open] is Enhance; null otherwise. */
    private fun enhanceUiOf(document: ProjectDocument, open: OpenPanel?): EnhanceUi? {
        if (open?.tool != EditorTool.ENHANCE || document.type != ProjectType.PHOTO) return null
        val photo = document.basePhoto ?: return null
        val width = photo.displayWidth
        val height = photo.displayHeight
        return EnhanceUi(width, height, enhanceDescription, UpscaleRules.canEnhance(width, height), stabilityKey, madeBy(photo, CloudJobKind.ENHANCE))
    }

    /**
     * Whether [strokes] leave any of a [width] × [height] photo brushed: their mask, drawn at most
     * [BRUSH_CHECK_SIDE] across, is not empty. Worked out again only when the strokes or size change.
     */
    private fun brushed(strokes: List<BrushStroke>, width: Int, height: Int): Boolean {
        val size = (width.toLong() shl Int.SIZE_BITS) or (height.toLong() and 0xFFFFFFFFL)
        brushedCheck?.let { (checked, checkedSize, answer) -> if (checked === strokes && checkedSize == size) return answer }
        val answer = isBrushed(strokes, width, height)
        brushedCheck = Triple(strokes, size, answer)
        return answer
    }

    /** How far finding a subject or faces has come, in whole percent, and whether its model is still being downloaded. */
    private fun showAiProgress(progress: AiProgress) {
        val fraction = when (progress) {
            is AiProgress.Downloading -> progress.fraction
            is AiProgress.Working -> progress.overall()
        }
        val shownFraction = (fraction.coerceIn(0f, 1f) * PERCENT).toInt() / PERCENT.toFloat()
        val downloading = progress is AiProgress.Downloading
        _uiState.update { state ->
            val next = when (val work = state.work) {
                is EditorWork.FindingSubject -> EditorWork.FindingSubject(shownFraction, downloading)
                is EditorWork.FindingFaces -> EditorWork.FindingFaces(shownFraction, downloading)
                // The clip it is on comes with the work; a download keeps the clip it was on.
                is EditorWork.SmartCropping -> if (progress is AiProgress.Working) {
                    EditorWork.SmartCropping(shownFraction, progress.part, progress.of)
                } else {
                    work.copy(progress = shownFraction, downloading = true)
                }
                is EditorWork.Listening -> if (progress is AiProgress.Working) {
                    EditorWork.Listening(shownFraction, progress.part, progress.of, downloading = false)
                } else {
                    work.copy(progress = shownFraction, downloading = true)
                }
                else -> return@update state
            }
            if (next == state.work) state else state.copy(work = next)
        }
    }

    /**
     * Stops a reverse, finding scenes, a subject or faces; the project stays as it was. For a
     * cloud job it stops waiting: the provider may still count the request, as the editor says.
     */
    fun cancelWork() {
        when (val work = _uiState.value.work) {
            is EditorWork.Measured -> workJob?.cancel()
            is EditorWork.Cloud -> cloudJobs.cancel(work.jobId)
            else -> Unit
        }
    }

    /**
     * Runs [render] while the editor waits, paused, with [initial] on show; once it ends, what it
     * gives back is done with the editor working again: the edit that uses what it made.
     */
    private fun startWork(initial: EditorWork, render: suspend () -> (() -> Unit)?) {
        stopTransitionPreview()
        stopSoundPreview()
        _previewPlayer.value?.pause()
        _uiState.update { it.copy(work = initial) }
        val job = viewModelScope.launch(start = CoroutineStart.LAZY) {
            val commit = try {
                render()
            } finally {
                val self = coroutineContext.job
                if (workJob === self) {
                    workJob = null
                    _uiState.update { it.copy(work = null) }
                }
            }
            commit?.invoke()
        }
        workJob = job
        job.start()
    }

    /** How far the work on show has come, in whole percent; called on the thread that does it. */
    private fun showWorkProgress(progress: Float) {
        val percent = (progress.coerceIn(0f, 1f) * PERCENT).toInt()
        _uiState.update { state ->
            val shown = state.work as? EditorWork.Measured ?: return@update state
            if ((shown.progress * PERCENT).roundToInt() == percent) state else state.copy(work = shown.at(percent / PERCENT.toFloat()))
        }
    }

    /**
     * Takes the eyedropper out ([on]) for the keyed overlay whose Chroma key panel is open, or puts it
     * away. Out, playback stops, so the stage has the overlay's still to pick from.
     */
    fun pickKeyColour(on: Boolean) {
        if (busy) return
        val document = session?.document?.value ?: return
        val open = panel?.takeIf { it.tool == EditorTool.CHROMA_KEY }
        pickingFor = open?.clipId?.takeIf { on && document.keyOf(it) != null }
        if (pickingFor != null) _previewPlayer.value?.pause()
        _uiState.update { it.copy(pickingKeyColour = pickingFor != null) }
    }

    /**
     * The eyedropper's tap at point (u, v) of the overlay's picture (fractions, v down): the colour of
     * its still about there becomes its key's, the key's other values kept, as one undo step, and the
     * eyedropper is put away. Off the picture, or on a clear part of it, nothing is picked.
     */
    fun pickKeyColourAt(u: Float, v: Float) {
        val id = pickingFor ?: return
        if (u !in 0f..1f || v !in 0f..1f) return
        val colour = _uiState.value.stageStill?.takeIf { it.clipId == id }?.colourAt(u, v) ?: return
        pickingFor = null
        applyEdit { document ->
            val key = document.keyOf(id) ?: return@applyEdit document
            document.setClipChromaKey(id, key.copy(colorArgb = colour), clock.nowMillis())
        }
        _uiState.update { it.copy(pickingKeyColour = false) }
    }

    /** Copies the font file at [uri] into the app's fonts, and puts it on the title or photo text whose panel is open, or on the captions. */
    fun importFont(uri: String, displayName: String?) {
        viewModelScope.launch {
            // The copy finishes even if the editor closes meanwhile.
            val result = appScope.async { fonts.import(uri, displayName) }.await()
            if (result !is FontImport.Imported) {
                show(EditorMessage.FontRefused(result))
                return@launch
            }
            val fontId = TextStyle.font(result.font.id)
            val open = panel ?: return@launch
            applyEdit { document ->
                when (open.tool) {
                    EditorTool.TEXT -> {
                        val id = open.clipId ?: return@applyEdit document
                        val words = document.photoTextOf(id)
                        if (words != null) return@applyEdit document.updatePhotoText(words.copy(style = words.style.copy(fontId = fontId)), clock.nowMillis())
                        val title = document.titleOf(id) ?: return@applyEdit document
                        document.updateText(title.copy(style = title.style.copy(fontId = fontId)), clock.nowMillis())
                    }
                    EditorTool.CAPTIONS -> {
                        val look = document.timeline.captionTrack?.captionStyle ?: return@applyEdit document
                        document.setCaptionStyle(look.copy(style = look.style.copy(fontId = fontId)), clock.nowMillis())
                    }
                    else -> document
                }
            }
        }
    }

    /** Deletes an imported font: titles and captions in it show in Sans, and their panels say so. */
    fun deleteFont(id: String) {
        appScope.launch { fonts.delete(id) }
    }

    /**
     * Adds a cue at the playhead for [TextClip.CAPTION_DEFAULT_US], or until the next cue when that
     * is sooner, with a word to type over, and selects it. Not inside a cue, nor just before one.
     */
    fun addCaption() {
        val document = session?.document?.value ?: return
        if (document.type != ProjectType.VIDEO) return
        val id = ids.newId()
        applyEdit { it.addCaption(it.editorState.playheadUs, id, names.newCaption(), ids::newId, clock.nowMillis()).selecting(id) }
    }

    /** Selects cue [id] and goes to its start, so it is on screen as it is edited. */
    fun selectCaption(id: String) {
        if (busy) return
        val session = session ?: return
        val cue = session.document.value.timeline.captionTrack?.texts?.firstOrNull { it.id == id } ?: return
        session.updateEditorState { it.copy(selectedClipId = id) }
        seekTo(cue.startUs)
    }

    /** The words of cue [id], as one step. */
    fun setCaptionText(id: String, text: String) {
        applyEdit { it.setCaptionText(id, text, clock.nowMillis()) }
    }

    /** Moves the start of cue [id] to the playhead, as far as the cue before it allows. */
    fun setCaptionStart(id: String) {
        applyEdit { it.setCaptionStart(id, it.editorState.playheadUs, clock.nowMillis()) }
    }

    /** Moves the end of cue [id] to the playhead, as far as the cue after it allows. */
    fun setCaptionEnd(id: String) {
        applyEdit { it.setCaptionEnd(id, it.editorState.playheadUs, clock.nowMillis()) }
    }

    /** Removes cue [id], with Undo; the caption track and its style go with the last one. */
    fun deleteCaption(id: String) {
        if (session?.document?.value?.timeline?.captionTrack?.texts?.any { it.id == id } != true) return
        removeClip(id)
    }

    /** Moves every cue by [deltaUs], the first never before zero, as one step. */
    fun shiftCaptions(deltaUs: Long) {
        applyEdit { it.shiftCaptions(deltaUs, clock.nowMillis()) }
    }

    /**
     * How every cue looks. A new position starts at its own offset, so the captions do not land
     * where the old position's offset would put them.
     */
    fun setCaptionStyle(style: CaptionStyle) {
        applyEdit { document ->
            val current = document.timeline.captionTrack?.captionStyle ?: CaptionStyle()
            val next = if (style.position != current.position) style.copy(offset = style.position.defaultOffset) else style
            document.setCaptionStyle(next, clock.nowMillis())
        }
    }

    /** Reads the subtitle file at [uri] and imports it as [importSrt] does; says so when it is too large or cannot be read. */
    fun importSrtFrom(uri: String) {
        viewModelScope.launch {
            val bytes = try {
                captionFiles.read(uri)
            } catch (_: SrtTooLargeException) {
                show(EditorMessage.SrtTooLarge)
                return@launch
            } catch (_: IOException) {
                show(EditorMessage.SrtUnreadable)
                return@launch
            }
            importSrt(bytes, replace = null)
        }
    }

    /**
     * Imports the cues of SRT file [bytes]: in place of the project's captions with [replace], else
     * among them. With null, a project that has captions asks first ([EditorUiState.captionImport]).
     */
    fun importSrt(bytes: ByteArray, replace: Boolean?) {
        viewModelScope.launch {
            val file = try {
                withContext(compute) { Srt.parse(bytes) }
            } catch (_: SrtTooLargeException) {
                show(EditorMessage.SrtTooLarge)
                return@launch
            }
            if (file.cues.isEmpty()) {
                show(EditorMessage.SrtUnreadable)
                return@launch
            }
            val document = awaitOpen()?.document?.value ?: return@launch
            if (document.type != ProjectType.VIDEO) return@launch
            val existing = document.timeline.captionTrack?.texts?.size ?: 0
            if (replace == null && existing > 0) {
                pendingCaptions = file
                _uiState.update { it.copy(captionImport = CaptionImportUi(incoming = file.cues.size, existing = existing)) }
                return@launch
            }
            placeCaptions(file, replace = replace == true)
        }
    }

    /** Answers the question [importSrt] asked: Replace (true), Add (false), or null to import nothing. */
    fun answerCaptionImport(replace: Boolean?) {
        val file = pendingCaptions
        pendingCaptions = null
        _uiState.update { it.copy(captionImport = null) }
        if (file != null && replace != null) placeCaptions(file, replace)
    }

    /** The captions as an SRT file in project time: a cue from the end on is left out, one across it cut there. */
    fun exportSrt(): String {
        val document = session?.document?.value ?: return ""
        val endUs = document.durationUs
        return Srt.write(document.captions.filter { it.startUs < endUs }.map { Cue(it.startUs, minOf(it.endUs, endUs), it.text) })
    }

    /** Writes [exportSrt] to the file picked at [uri], and says whether it could; the write finishes even if the editor closes. */
    fun exportSrtTo(uri: String) {
        viewModelScope.launch {
            // The file picker may have outlived the app: the project opens again before it is written.
            if (awaitOpen() == null) {
                show(EditorMessage.CaptionsExportFailed)
                return@launch
            }
            val srt = exportSrt()
            val written = appScope.async {
                try {
                    captionFiles.write(uri, srt)
                    true
                } catch (_: IOException) {
                    false
                }
            }.await()
            show(if (written) EditorMessage.CaptionsExported else EditorMessage.CaptionsExportFailed)
        }
    }

    /**
     * Cuts the selected item, or else the main clip playing alone at the playhead, at the playhead;
     * the right part is selected.
     */
    fun split() {
        val document = session?.document?.value ?: return
        val itemId = splitTarget(document, offlineIds(document, readable.value)) ?: return
        val newId = ids.newId()
        applyEdit { current ->
            current.splitItem(itemId, current.editorState.playheadUs, newId, clock.nowMillis()).selecting(newId)
        }
    }

    fun trim(clipId: String, edge: TrimEdge, deltaUs: Long) {
        if (isOffline(clipId)) return
        applyEdit { it.trimClip(clipId, edge, deltaUs, clock.nowMillis()) }
    }

    /** Puts a copy right after the item (on a lane: on another lane when it does not fit there) and selects it. */
    fun duplicate(clipId: String) {
        if (isOffline(clipId)) return
        val newId = ids.newId()
        applyEdit { it.duplicateItem(clipId, newId, ids::newId, clock.nowMillis()).selecting(newId) }
    }

    fun move(clipId: String, toIndex: Int) {
        applyEdit { it.moveClip(clipId, toIndex, clock.nowMillis()) }
    }

    /**
     * Moves a lane item to [startUs]: onto lane [trackId] when it is of the item's kind and has room,
     * else where the model finds room (its own lane, another of its kind, or a new one).
     */
    fun moveItem(itemId: String, startUs: Long, trackId: String?) {
        applyEdit { it.moveItem(itemId, startUs, trackId, ids::newId, clock.nowMillis()) }
    }

    /** Moves an edge of a lane item by [deltaUs] of timeline, within its neighbours and its source. */
    fun trimItem(itemId: String, edge: TrimEdge, deltaUs: Long) {
        if (isOffline(itemId)) return
        applyEdit { it.trimItem(itemId, edge, deltaUs, clock.nowMillis()) }
    }

    fun setSpeed(clipId: String, speed: Float) {
        if (isOffline(clipId)) return
        applyEdit { it.setClipSpeed(clipId, speed, clock.nowMillis()) }
    }

    fun setVolume(clipId: String, volume: Float) {
        if (isOffline(clipId)) return
        applyEdit { it.setClipVolume(clipId, volume, clock.nowMillis()) }
    }

    /** How long a clip with sound fades in and out; the two are fitted to the clip. */
    fun setFades(clipId: String, fadeInUs: Long, fadeOutUs: Long) {
        if (isOffline(clipId)) return
        applyEdit { it.setClipFades(clipId, fadeInUs, fadeOutUs, clock.nowMillis()) }
    }

    /** Moves a video's sound (main or overlay) to a sound lane, silencing the video, as one undo step; the sound is selected. */
    fun extractAudio(clipId: String) {
        if (isOffline(clipId)) return
        val soundId = ids.newId()
        applyEdit { it.extractAudio(clipId, soundId, ids::newId, clock.nowMillis()).selecting(soundId) }
    }

    /**
     * A sound file was picked in Music. It goes at the playhead, for as long as it or the rest of the
     * project lasts, and the Audio menu closes; with [relinkAssetId] it replaces that missing sound.
     */
    fun onAudioPicked(uri: String, relinkAssetId: String?) {
        if (busy) return
        viewModelScope.launch {
            val picked = pickedAudio(uri)
            val asset = picked.getOrNull()
            if (asset == null) {
                val unsupported = picked.exceptionOrNull() as? UnsupportedSoundFormatException
                show(unsupported?.let { EditorMessage.SoundFormatUnsupported(it.formatName) } ?: EditorMessage.AudioUnreadable)
                return@launch
            }
            if (relinkAssetId != null) {
                // Still a sound of the project: it may have been removed while the file was read.
                applyEdit { document ->
                    if (document.asset(relinkAssetId)?.kind == MediaKind.AUDIO) document.relinkAsset(relinkAssetId, asset, clock.nowMillis()) else document
                }
            } else if (addAtPlayhead(asset)) {
                openTool(null)
            }
        }
    }

    /**
     * The sound picked as [uri]: a track of the built-in library, its file made first, or a file of
     * the person's that is a sound long enough for a clip; null when it is neither, and the probe's
     * failure when the file could not be read (such as [UnsupportedSoundFormatException]).
     */
    private suspend fun pickedAudio(uri: String): Result<MediaAsset?> {
        OwnedMedia.musicId(uri)?.let { id ->
            val track = MusicTrack.byId(id) ?: return Result.success(null)
            return Result.success(if (made { music.ensure(track) }) music.asset(track, ids.newId(), clock.nowMillis()) else null)
        }
        return probe.probe(uri).map { asset -> asset.takeIf { it.kind == MediaKind.AUDIO && it.durationUs >= MIN_CLIP_US } }
    }

    /** Adds a built-in sound at the playhead and selects it; the Sounds panel stays open for more. */
    fun addSound(sound: Sound) {
        if (busy) return
        addAtPlayhead(sounds.asset(sound, names.sound(sound), clock.nowMillis()))
    }

    /** Plays a built-in sound in the Sounds panel, pausing the preview; the sound already playing stops instead. */
    fun previewSound(sound: Sound) {
        if (busy || closed) return
        val preview = soundPreview ?: audioPreviews.create().also { created ->
            soundPreview = created
            viewModelScope.launch {
                created.playing.collect { uri -> _uiState.update { it.copy(playingSound = uri?.let(::soundPlayingAt)) } }
            }
        }
        if (_uiState.value.playingSound == sound) {
            preview.stop()
            return
        }
        _previewPlayer.value?.pause()
        viewModelScope.launch {
            try {
                sounds.ensure(sound)
            } catch (_: IOException) {
                return@launch
            }
            if (soundPreview === preview) preview.play(soundFileUri(sound))
        }
    }

    /**
     * Starts a voice-over at the playhead: the preview plays from there without sound while the
     * microphone records, and nothing else can change until it is stopped or cancelled.
     */
    fun startRecording(reduceNoise: Boolean) {
        val session = session ?: return
        if (busy || closed) return
        val saving = placing
        if (saving != null && saving.isActive) {
            // The last take is still going onto its lane: this one starts once it is there.
            viewModelScope.launch {
                saving.join()
                startRecording(reduceNoise)
            }
            return
        }
        val document = session.document.value
        if (document.type != ProjectType.VIDEO) return
        val startUs = document.editorState.playheadUs
        if (document.roomAt(TrackKind.AUDIO, startUs) < MIN_CLIP_US) {
            show(EditorMessage.NoRoom(TrackKind.AUDIO))
            return
        }
        stopSoundPreview()
        stopTransitionPreview()
        val file = locator.newProjectFile(route.projectId, RECORDING_PREFIX, RECORDING_EXTENSION, ids.newId())
        val recording = try {
            recorder.start(file, reduceNoise)
        } catch (_: RecordingException) {
            show(EditorMessage.MicrophoneUnavailable)
            return
        }
        val started = Take(recording, startUs)
        take = started
        _uiState.update { it.copy(recording = RecordingUi(elapsedUs = 0, level = 0f)) }
        _previewPlayer.value?.let { player ->
            player.setMuted(true)
            player.play()
        }
        started.watch = viewModelScope.launch {
            launch {
                combine(recording.elapsedUs, recording.level, ::RecordingUi).collect { shown ->
                    if (take === started) _uiState.update { it.copy(recording = shown) }
                }
            }
            // At the time limit, or when the microphone fails, it ends by itself and is kept.
            val end = recording.ended.filterNotNull().first()
            if (take === started) finish(started, end)
        }
    }

    /** Ends the voice-over and puts it on a sound lane where it started. */
    fun stopRecording() {
        take?.let { finish(it, end = null) }
    }

    /** Ends the voice-over and throws it away. */
    fun cancelRecording() {
        val cancelled = take ?: return
        take = null
        cancelled.watch?.cancel()
        cancelled.session.cancel()
        _uiState.update { it.copy(recording = null) }
        _previewPlayer.value?.let { player ->
            player.pause()
            player.setMuted(false)
        }
    }

    fun setTransform(clipId: String, transform: ClipTransform) {
        if (isOffline(clipId)) return
        applyEdit { it.setClipTransform(clipId, transform, clock.nowMillis()) }
    }

    /** A video or photo clip's colour, as one undo step; the preview is rebuilt with it. */
    fun setClipGrade(clipId: String, grade: ColorGrade) {
        if (isOffline(clipId)) return
        applyEdit { it.setClipGrade(clipId, grade, clock.nowMillis()) }
    }

    /** How long a photo clip is shown; other clips are left alone. */
    fun setPhotoDuration(clipId: String, durationUs: Long) {
        if (isOffline(clipId)) return
        applyEdit { document ->
            val clip = document.timeline.clips.firstOrNull { it.id == clipId }
            if (clip == null || document.asset(clip.assetId)?.kind != MediaKind.IMAGE) {
                document
            } else {
                document.trimClip(clipId, TrimEdge.END, durationUs - clip.durationUs, clock.nowMillis())
            }
        }
    }

    fun setAspect(ratio: AspectRatio) {
        applyEdit { it.setCanvasAspect(ratio, clock.nowMillis()) }
    }

    /** Removes an item from any lane; a lane left empty goes with it. */
    /** Removes a clip, sound, overlay, text or caption, as one undo step; the message names what it was. */
    fun removeClip(clipId: String) {
        val kind = session?.document?.value?.timeline?.trackOf(clipId)?.kind ?: return
        if (applyEdit { it.removeItem(clipId, clock.nowMillis()) }) _effects.trySend(EditorEffect.ItemRemoved(clipId, kind))
    }

    /** Mutes the main or a sound lane, or hides any other, as one undo step. */
    fun setTrackOff(trackId: String, off: Boolean) {
        applyEdit { it.setTrackOff(trackId, off, clock.nowMillis()) }
    }

    /** Turns, flips or crops a photo project's photo. */
    fun setPhotoTransform(transform: ClipTransform) {
        applyEdit { it.setPhotoTransform(transform, clock.nowMillis()) }
    }

    /** A photo project's colour. */
    fun setPhotoGrade(grade: ColorGrade) {
        applyEdit { it.setPhotoGrade(grade, clock.nowMillis()) }
    }

    /** Moves, sizes, turns or fades an image layer. */
    fun updateLayer(layer: ImageLayer) {
        applyEdit { it.updateImageLayer(layer, clock.nowMillis()) }
    }

    /** Puts a layer at [toIndex], 0 being the bottom. */
    fun moveLayer(layerId: String, toIndex: Int) {
        applyEdit { it.moveImageLayer(layerId, toIndex, clock.nowMillis()) }
    }

    fun removeLayer(layerId: String) {
        if (applyEdit { it.removeImageLayer(layerId, clock.nowMillis()) } && selectedLayer.value == layerId) selectedLayer.value = null
    }

    /** Puts a frame around a layer on the canvas, or none with null. Not an edit. */
    fun selectLayer(layerId: String?) {
        val layers = session?.document?.value?.photo?.layers ?: return
        selectedLayer.value = layerId?.takeIf { id -> layers.any { it.id == id } }
    }

    /** Puts a text in the middle of the photo, picks it and opens the Text panel on its words. */
    fun addPhotoText() {
        if (busy) return
        val session = session ?: return
        val before = session.document.value
        if (before.type != ProjectType.PHOTO) return
        if (before.photo.texts.size >= PhotoText.MAX_TEXTS) {
            show(EditorMessage.PhotoTextsFull)
            return
        }
        val id = ids.newId()
        if (!applyEdit { it.addPhotoText(PhotoText(id, names.newText()), clock.nowMillis()) }) return
        selectedLayer.value = id
        textTab = TextTab.EDIT
        openTool(EditorTool.TEXT)
        if (panel?.clipId == id) addedText = AddedText(id, before)
    }

    /** Picks photo text [id], or none. With the Text panel open, the panel takes the text up, or closes with none. */
    fun selectPhotoText(id: String?) {
        val document = session?.document?.value ?: return
        if (document.type != ProjectType.PHOTO) return
        if (id != null && document.photoTextOf(id) == null) return
        selectedLayer.value = id
        val open = panel?.takeIf { it.tool == EditorTool.TEXT } ?: return
        if (id == null) openTool(null) else if (open.clipId != id) openTool(EditorTool.TEXT)
    }

    /**
     * The words of photo text [id] as typed: typing without a pause, on one tab, is one undo step.
     * Blank words are not kept: the text keeps its last words until more are typed, and goes if
     * the panel closes on them.
     */
    fun typePhotoText(id: String, words: String) {
        val current = session?.document?.value?.photoTextOf(id) ?: return
        if (words.isBlank()) {
            blankPhotoText = BlankText(id, current.text)
            return
        }
        if (blankPhotoText?.id == id) blankPhotoText = null
        applyEdit(typingKey(id)) { document ->
            val text = document.photoTextOf(id) ?: return@applyEdit document
            document.updatePhotoText(text.copy(text = words), clock.nowMillis())
        }
    }

    /** A photo text's look or place as one undo step; its words stay as they are now. */
    fun updatePhotoText(text: PhotoText) {
        applyEdit { document ->
            val current = document.photoTextOf(text.id) ?: return@applyEdit document
            document.updatePhotoText(text.copy(text = current.text), clock.nowMillis())
        }
    }

    fun movePhotoText(id: String, toIndex: Int) {
        applyEdit { it.movePhotoText(id, toIndex, clock.nowMillis()) }
    }

    fun removePhotoText(id: String) {
        applyEdit { it.removePhotoText(id, clock.nowMillis()) }
    }

    fun setPhotoBorder(border: PhotoBorder?) {
        applyEdit { it.setPhotoBorder(border, clock.nowMillis()) }
    }

    /** The photo's effects, as one undo step; a list with an effect that moves, or too many, is refused. */
    fun setPhotoEffects(effects: List<EffectChoice>) {
        applyEdit { it.setPhotoEffects(effects, clock.nowMillis()) }
    }

    fun setPhotoPerspective(perspective: Perspective) {
        applyEdit { it.setPhotoPerspective(perspective, clock.nowMillis()) }
    }

    fun undo() = step { current -> history.undo(current) }

    fun redo() = step { current -> history.redo(current) }

    /** Keeps the timeline zoom with the project; not an edit. */
    fun setTimelineZoom(dpPerSecond: Float) {
        if (!dpPerSecond.isFinite() || dpPerSecond <= 0f) return
        session?.updateEditorState { it.copy(timelineDpPerSecond = dpPerSecond) }
    }

    fun rename(name: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        session?.edit { it.renamed(trimmed, clock.nowMillis()) }
    }

    /** Reads the saved versions into [EditorUiState.history]. */
    fun loadHistory() {
        _uiState.update { it.copy(history = null) }
        viewModelScope.launch {
            val versions = try {
                repository.history(route.projectId)
            } catch (_: IOException) {
                emptyList()
            }
            _uiState.update { it.copy(history = versions) }
        }
    }

    /** Makes a saved version current. The state it replaces is kept as a version first. */
    fun restoreVersion(fileName: String) {
        if (busy) return
        val session = session ?: return
        viewModelScope.launch {
            val message = try {
                session.restoreSnapshot(fileName)
                history.clear()
                seen = session.document.value
                _uiState.update { it.copy(canUndo = false, canRedo = false) }
                EditorMessage.VersionRestored
            } catch (_: IOException) {
                EditorMessage.RestoreFailed
            } catch (_: IllegalArgumentException) {
                EditorMessage.RestoreFailed
            }
            _effects.send(EditorEffect.ShowMessage(message))
        }
    }

    /** Media was added from the gallery; [skipped] items could not be. */
    fun onMediaAdded(skipped: Int) {
        if (skipped > 0) _effects.trySend(EditorEffect.ShowMessage(EditorMessage.ItemsSkipped(skipped)))
        // An overlay just added comes back picked, ready for its tools.
        overlaysBeforeAdding?.let { before ->
            overlaysBeforeAdding = null
            val added = session?.document?.value?.overlayIds()?.lastOrNull { it !in before }
            if (added != null) selectClip(added)
        }
        // Layers just added come back picked, ready to be moved: the top new one, the last added.
        val before = layersBeforeAdding ?: return
        layersBeforeAdding = null
        val added = session?.document?.value?.photo?.layers?.lastOrNull { it.id !in before } ?: return
        selectedLayer.value = added.id
    }

    /**
     * Opens the gallery for one photo or video to go over the picture at the playhead; the overlay
     * it adds comes back selected.
     */
    fun addOverlay() {
        if (busy) return
        val document = session?.document?.value ?: return
        if (document.type != ProjectType.VIDEO) return
        overlaysBeforeAdding = document.overlayIds().toHashSet()
        _effects.trySend(EditorEffect.AddOverlay(document.editorState.playheadUs))
    }

    /**
     * Asks the gallery for a photo or video to put in place of the selected main clip's media. The
     * gallery replaces it through the session, which keeps it as one undo step.
     */
    fun replaceClip() {
        if (busy) return
        val document = session?.document?.value ?: return
        if (document.type != ProjectType.VIDEO) return
        val clip = (uiState.value.selection as? Selection.MainClip)?.clip?.takeUnless { it.offline } ?: return
        _effects.trySend(EditorEffect.ReplaceClip(route.projectId, clip.id))
    }

    /** Opens the Save as template dialog, named as the project is, for a project that can become one. */
    fun openSaveAsTemplate() {
        if (busy) return
        val document = session?.document?.value ?: return
        if (!uiState.value.canSaveAsTemplate) return
        val clips = document.timeline.mainTrack?.clips?.size ?: 0
        _uiState.update { it.copy(saveTemplate = SaveTemplateDialog(nameFor(document.name), tooMany = clips > Template.MAX_SLOTS)) }
    }

    fun dismissSaveAsTemplate() {
        _uiState.update { it.copy(saveTemplate = null) }
    }

    /**
     * Saves the project as it is now to My templates as [name], with the project's thumbnail as its
     * poster, and says how that went. The save finishes even if the editor closes meanwhile.
     */
    fun saveAsTemplate(name: String) {
        if (uiState.value.saveTemplate == null) return
        val document = session?.document?.value ?: return
        _uiState.update { it.copy(saveTemplate = null) }
        val id = TEMPLATE_ID_PREFIX + ids.newId()
        // Cut here, whole characters at a time, so the template's own cut has nothing to split.
        val cut = nameFor(name).ifEmpty { nameFor(document.name) }
        appScope.launch {
            val template = TemplateMaker.fromProject(document, cut, id).template
            val result = if (template == null) {
                TemplateSave.Failed
            } else {
                val poster = repository.observeSummary(route.projectId).first()?.thumbnailPath?.let(::File)
                templates.save(template, poster)
            }
            show(
                when (result) {
                    is TemplateSave.Saved -> EditorMessage.TemplateSaved
                    TemplateSave.Full -> EditorMessage.TemplatesFull
                    TemplateSave.Failed -> EditorMessage.TemplateSaveFailed
                },
            )
        }
    }

    /** Adds [sticker] over the picture at the playhead for 3 s, at half size, and selects it. */
    fun addSticker(sticker: StickerArt) {
        addArt(sticker.uri, names.sticker(sticker)) { document, asset, id ->
            document.addOverlay(asset, document.editorState.playheadUs, id, ids::newId, clock.nowMillis())
        }
    }

    /** Adds a [kind] shape in the Shapes panel's colour and style, as a sticker is added. */
    fun addShape(kind: ShapeKind) {
        val choice = _uiState.value.shape
        val uri = OwnedMedia.shapeUri(ShapeSpec(kind, choice.argb, choice.filled))
        addArt(uri, names.shape(kind)) { document, asset, id ->
            document.addOverlay(asset, document.editorState.playheadUs, id, ids::newId, clock.nowMillis())
        }
    }

    /** The colour of the next shape; [argb] must be opaque, as the panel's twelve colours are. */
    fun setShapeColor(argb: Int) {
        if (argb ushr 24 != 0xFF) return
        _uiState.update { it.copy(shape = it.shape.copy(argb = argb)) }
    }

    /** Whether the next shape is filled or an outline. */
    fun setShapeFilled(filled: Boolean) {
        _uiState.update { it.copy(shape = it.shape.copy(filled = filled)) }
    }

    /**
     * Adds [frame] over the whole picture from the playhead to the project's end, drawn at the
     * canvas's shape, and selects it.
     */
    fun addFrame(frame: FrameArt) {
        val document = session?.document?.value ?: return
        val size = ArtSizes.forAspect(document.canvas.aspectRatio)
        addArt(OwnedMedia.frameUri(frame.id, size.width, size.height), names.frame(frame)) { current, asset, id ->
            current.addFrameOverlay(asset, current.editorState.playheadUs, id, ids::newId, clock.nowMillis())
        }
    }

    /**
     * Adds [backdrop] as a card on the main track after the clip under the playhead, drawn at the
     * canvas's shape, for as long as a photo lasts (Settings), and selects it.
     */
    fun addBackground(backdrop: Backdrop) {
        val document = session?.document?.value ?: return
        val size = ArtSizes.forAspect(document.canvas.aspectRatio)
        val lengthUs = _uiState.value.defaultPhotoDurationUs
        val uri = OwnedMedia.backgroundUri(backdrop.id, size.width, size.height)
        addArt(uri, names.backdrop(backdrop), full = null) { current, asset, id ->
            current.addBackgroundCard(asset, current.editorState.playheadUs, lengthUs, id, clock.nowMillis())
        }
    }

    /** The colour behind clips that do not fill the frame, as one step; [argb] must be opaque. */
    fun setCanvasColor(argb: Long) {
        if (session?.document?.value?.type != ProjectType.VIDEO) return
        applyEdit { it.setCanvasColor(argb, clock.nowMillis()) }
    }

    /**
     * Draws the picture [uri] names into its file, then adds it as [place] says, as one step that
     * selects it; the art panel stays open for more. Says so when the picture cannot be kept, and
     * [full] when nothing was added, as when every overlay lane is taken at the playhead.
     */
    private fun addArt(
        uri: String,
        name: String,
        full: EditorMessage? = EditorMessage.NoRoom(TrackKind.OVERLAY),
        place: (ProjectDocument, MediaAsset, String) -> ProjectDocument,
    ) {
        if (busy || session?.document?.value?.type != ProjectType.VIDEO) return
        viewModelScope.launch {
            try {
                art.ensure(uri)
            } catch (_: IOException) {
                show(EditorMessage.ArtFailed)
                return@launch
            }
            val asset = art.asset(uri, name, clock.nowMillis()) ?: return@launch
            val id = ids.newId()
            if (busy) return@launch
            if (!applyEdit { place(it, asset, id).selecting(id) }) full?.let(::show)
        }
    }

    /** The gallery is opening for layers: the ones it adds will be those not here now. */
    fun onAddLayers() {
        layersBeforeAdding = session?.document?.value?.photo?.layers?.mapTo(HashSet()) { it.id }
    }

    fun retrySave() {
        val session = session ?: return
        viewModelScope.launch { session.flush() }
    }

    fun dismissRecovered() {
        _uiState.update { it.copy(recovered = false) }
    }

    /** The workspace is visible again: media may have been deleted or its access revoked meanwhile. */
    fun onStart() {
        if (!stopped) return
        stopped = false
        val session = session ?: return
        viewModelScope.launch { check(session.document.value.assets.mapTo(mutableSetOf()) { it.uri }, recheck = true) }
    }

    /** The workspace left the screen: pause and save now; a photo whose edits changed gets a new cover. */
    fun onStop() {
        stopped = true
        val session = session ?: return
        // Leaving the app ends a recording, and keeps it.
        take?.let { finish(it, end = null) }
        stopSoundPreview()
        stopVoiceover()
        _previewPlayer.value?.pause()
        keepPlayhead(session)
        viewModelScope.launch { session.flush() }
        renderCover(session.document.value)
    }

    /** Leaves the project: everything is saved and the editor is no longer recorded as open. */
    fun close() {
        if (closed) return
        closed = true
        // A recording is kept: the project closes once it is on its lane.
        take?.let { finish(it, end = null) }
        // A title left blank goes, as closing its panel would take it.
        panel?.takeIf { it.tool == EditorTool.TEXT }?.clipId?.let(::endText)
        if (panel?.tool == EditorTool.VOICEOVER) endVoiceover()
        val session = session
        if (session != null) keepPlayhead(session)
        _previewPlayer.value?.release()
        _previewPlayer.value = null
        _photoPreview.value?.release()
        _photoPreview.value = null
        endErase()
        soundPreview?.release()
        soundPreview = null
        if (session == null) return
        val finishing = placing?.takeIf { it.isActive }
        if (finishing == null) session.close()
        val opened = recordOpened
        appScope.launch {
            if (finishing != null) {
                finishing.join()
                session.close()
            }
            opened?.join()
            session.awaitClosed()
            tracker.onEditorClosed()
        }
    }

    override fun onCleared() {
        close()
    }

    private suspend fun open() {
        val opened = try {
            repository.openSession(route.projectId, viewModelScope)
        } catch (_: ProjectUnavailableException) {
            null
        } catch (_: IOException) {
            null
        }
        if (opened == null) {
            _uiState.update { it.copy(status = EditorStatus.UNAVAILABLE) }
            return
        }
        if (closed) {
            opened.close()
            return
        }
        session = opened
        recordOpened = appScope.launch { tracker.onEditorOpened(route.projectId) }
        val type = opened.document.value.type
        val player = if (type == ProjectType.VIDEO) playerFactory.create() else null
        _previewPlayer.value = player
        if (type == ProjectType.PHOTO) {
            _photoPreview.value = photoPreviews.create()
            coverSpec = PhotoSpec.of(opened.document.value, ::projectUri)
        }
        _uiState.update { it.copy(recovered = opened.recovered != null) }
        reportImportSkipped()
        // A job still running for this project keeps the editor waiting, even for its start tool.
        watchCloudJobs()
        applyStartTool()

        viewModelScope.launch {
            opened.saveState.collect { saveState -> _uiState.update { it.copy(saveState = saveState) } }
        }
        viewModelScope.launch {
            opened.document
                .map { document -> document.assets.mapTo(mutableSetOf()) { it.uri } }
                .distinctUntilChanged()
                .collect { uris -> check(uris, recheck = false) }
        }
        viewModelScope.launch {
            combine(opened.document, readable, selectedLayer, photoTextLooks, photoDraft) { document, readable, layer, _, _ -> Triple(document, readable, layer) }
                .collect { (document, readable, layer) -> publish(document, readable, layer) }
        }
        if (type == ProjectType.PHOTO) {
            viewModelScope.launch {
                // Measured again when a text's words, look or size change, or the fonts on offer do; not as it moves.
                combine(opened.document, fonts.fonts, ::textMeasuresOf)
                    .distinctUntilChanged()
                    .collectLatest { wanted -> photoTextLooks.value = withContext(compute) { measure(wanted) } }
            }
            viewModelScope.launch {
                fonts.fonts.collect {
                    if (panel?.tool == EditorTool.TEXT && textTab == TextTab.FONT) loadFaces()
                    refreshFontPanels()
                }
            }
        }
        if (player != null) {
            viewModelScope.launch { player.state.collect { onPreviewState(opened, it) } }
            viewModelScope.launch {
                combine(opened.document, readable, live.state, ::renderInputs)
                    .filterNotNull()
                    .distinctUntilChanged()
                    .map { it.loading() }
                    .distinctUntilChanged()
                    // A newer project state replaces a composition still being built.
                    .collectLatest { load(player, opened, it) }
            }
            viewModelScope.launch {
                combine(opened.document, live.state, trying, fonts.fonts) { document, live, trying, _ -> stillsOf(document, live, trying) }
                    .distinctUntilChanged()
                    .collectLatest { wanted ->
                        val stills = withContext(compute) { draw(wanted) }
                        _uiState.update { it.copy(stillTexts = stills) }
                    }
            }
            viewModelScope.launch {
                val playing = player.state.map { it.isPlaying }.distinctUntilChanged()
                val transforming = _uiState.map { it.tool == EditorTool.TRANSFORM }.distinctUntilChanged()
                combine(opened.document, readable, playing, transforming) { document, readable, isPlaying, isTransforming ->
                    if (isPlaying) null else stillRequestOf(document, offlineIds(document, readable), isTransforming)
                }
                    .distinctUntilChanged()
                    .collectLatest(::loadStageStill)
            }
            viewModelScope.launch {
                val playing = player.state.map { it.isPlaying }.distinctUntilChanged()
                combine(stagePicture, opened.document, live.state, playing, ::stageStillOf)
                    .distinctUntilChanged()
                    .collect { still -> _uiState.update { it.copy(stageStill = still) } }
            }
            viewModelScope.launch {
                fonts.fonts.collect {
                    val tool = panel?.tool
                    if (tool == EditorTool.TEXT && textTab == TextTab.FONT || tool == EditorTool.CAPTIONS) loadFaces()
                    refreshFontPanels()
                }
            }
        }
    }

    private fun reportImportSkipped() {
        if (route.importSkipped <= 0 || savedState.get<Boolean>(KEY_SKIPPED_REPORTED) == true) return
        savedState[KEY_SKIPPED_REPORTED] = true
        _effects.trySend(EditorEffect.ShowMessage(EditorMessage.ItemsSkipped(route.importSkipped)))
    }

    /**
     * Opened by a quick tool: the first clip is selected, so its trim handles show; Speed opens its
     * panel and Scenes starts looking, or says there are none in a video too short to hold two.
     * Once only, like the import message, so a recreated editor keeps what the person did since.
     */
    private fun applyStartTool() {
        val tool = route.startTool ?: return
        if (savedState.get<Boolean>(KEY_START_TOOL_APPLIED) == true) return
        savedState[KEY_START_TOOL_APPLIED] = true
        // A photo has no clip to select: Cut out finds its subject, Retouch its faces, and the cloud tools open.
        val photoTool = when (tool) {
            EditorStartTool.CUT_OUT -> EditorTool.CUT_OUT
            EditorStartTool.RETOUCH -> EditorTool.RETOUCH
            EditorStartTool.ERASE -> EditorTool.ERASE
            EditorStartTool.UPSCALE -> EditorTool.UPSCALE
            EditorStartTool.ENHANCE -> EditorTool.ENHANCE
            else -> null
        }
        if (photoTool != null) {
            openTool(photoTool)
            return
        }
        // Smart crop frames the whole project: the frame turns, and the Ratio panel, where the
        // ratio can be changed and Smart crop run again, stays open while it follows the faces.
        if (tool == EditorStartTool.SMART_CROP) {
            session?.document?.value?.let(::otherOrientation)?.let(::setAspect)
            openTool(EditorTool.RATIO)
            smartCrop()
            return
        }
        // Captions opens its panel with the Auto captions sheet over it, waiting for Start.
        if (tool == EditorStartTool.CAPTIONS) {
            openTool(EditorTool.CAPTIONS)
            openAutoCaptions()
            return
        }
        val first = session?.document?.value?.timeline?.clips?.firstOrNull() ?: return
        selectClip(first.id)
        when (tool) {
            EditorStartTool.TRIM -> Unit
            EditorStartTool.SPEED -> openTool(EditorTool.SPEED)
            EditorStartTool.SCENES -> if (!lookForScenes()) show(EditorMessage.NoScenes)
            // Opened above.
            EditorStartTool.CUT_OUT, EditorStartTool.RETOUCH, EditorStartTool.ERASE, EditorStartTool.UPSCALE, EditorStartTool.ENHANCE,
            EditorStartTool.SMART_CROP, EditorStartTool.CAPTIONS,
            -> Unit
        }
    }

    /** Checks the URIs not checked yet, or all of them when [recheck] is set. */
    private suspend fun check(uris: Set<String>, recheck: Boolean) {
        val pending = if (recheck) uris else uris - readable.value.keys
        if (pending.isEmpty()) return
        val results = coroutineScope {
            pending.map { uri -> async { uri to isReadable(uri) } }.awaitAll()
        }
        readable.update { it + results }
    }

    /**
     * Whether media stored as [uri] can be opened; a built-in sound or track, or a picture the app
     * draws, is made into its file when the file is missing, as on first use or after the app's
     * files were cleared.
     */
    private suspend fun isReadable(uri: String): Boolean {
        if (OwnedMedia.isArt(uri)) return ArtPainter.size(uri) != null && made { art.ensure(uri) }
        OwnedMedia.musicId(uri)?.let { id ->
            val track = MusicTrack.byId(id) ?: return false
            return made { music.ensure(track) }
        }
        val soundId = OwnedMedia.soundId(uri) ?: return access.isReadable(locator.uriOf(uri, route.projectId))
        val sound = Sound.entries.firstOrNull { it.id == soundId } ?: return false
        return made { sounds.ensure(sound) }
    }

    private suspend fun made(make: suspend () -> Unit): Boolean = try {
        make()
        true
    } catch (_: IOException) {
        false
    }

    private fun publish(document: ProjectDocument, readable: Map<String, Boolean>, layerId: String?) {
        noticeOutsideEdit()
        val offline = offlineIds(document, readable)
        // A layer or text taken away (by undo, say) takes its frame with it.
        val selected = layerId?.takeIf { id -> document.photo.layers.any { it.id == id } || document.photoTextOf(id) != null }
        if (selected != layerId) selectedLayer.value = selected
        // Words that came back from elsewhere, as by an undo, fill the field again.
        blankPhotoText?.let { blank -> if (document.photoTextOf(blank.id)?.text != blank.words) blankPhotoText = null }
        val previousPanel = panel
        val openPanel = panel?.takeIf { it.isValidIn(document, offline) }
        panel = openPanel
        // A title whose panel closes this way (undone, or another item selected) is let go too.
        if (previousPanel?.tool == EditorTool.TEXT && openPanel == null) previousPanel.clipId?.let(::endText)
        if (previousPanel?.tool == EditorTool.VOICEOVER && openPanel == null) endVoiceover()
        if (previousPanel?.tool == EditorTool.ERASE && openPanel == null) endErase()
        // A photo swapped back by an undo while Erase is open is read for its stage in turn.
        if (openPanel?.tool == EditorTool.ERASE) loadErasePicture(document)
        shelf.show(filtersTargetOf(document, openPanel))
        val clips = document.timeline.mainTrack?.clips.orEmpty().mapNotNull { clip ->
            val asset = document.asset(clip.assetId) ?: return@mapNotNull null
            ClipUi(clip = clip, asset = asset, offline = asset.id in offline, uri = locator.uriOf(asset, route.projectId))
        }
        // Lanes are worked out again only when what they show changes, not on each playhead tick.
        val drawn = lanes?.takeIf { it.areOf(document, readable) } ?: Lanes.of(document, offline, readable) { locator.uriOf(it, route.projectId) }.also {
            lanes = it
            loadWaveforms(document, readable)
        }
        val photo = if (document.type == ProjectType.PHOTO) {
            document.basePhoto?.let { it.toPhotoUi(offline = it.id in offline) }
        } else {
            null
        }
        // A slider's draft shows over what it was dragged from; once that changes (saved, undone) it is let go.
        val drafted = photoDraft.value?.over(document.photo)
        val photoEditor = if (document.type == ProjectType.PHOTO) {
            photoEditorOf(document, offline, selected, photoTextLooks.value, drafted, ::projectUri)
        } else {
            null
        }
        val keyframes = keyframesUiOf(document, offline)
        val keyframeTimes = document.editorState.selectedClipId?.let(document::keyframeTimes).orEmpty()
        val picking = keepPicking(document, openPanel)
        _uiState.update { state ->
            state.copy(
                status = EditorStatus.READY,
                name = document.name,
                type = document.type,
                aspect = document.canvas.aspectRatio,
                canvasArgb = document.canvas.backgroundArgb,
                frameRate = document.canvas.frameRate,
                // Keep the same instances when nothing changed, so the strip is not redrawn on every playhead tick.
                clips = if (clips == state.clips) state.clips else clips,
                lanes = drawn.lanes,
                selectedClipId = document.editorState.selectedClipId,
                selection = drawn.selectionOf(document.editorState.selectedClipId, clips),
                offlineAssetIds = if (offline == state.offlineAssetIds) state.offlineAssetIds else offline,
                photo = photo,
                photoEditor = photoEditor,
                canUndo = history.canUndo,
                canRedo = history.canRedo,
                canSplit = splitTarget(document, offline) != null,
                canFreeze = freezeTarget(document, offline) != null,
                canReverse = reverseTarget(document, offline) != null,
                tool = openPanel?.tool,
                pickingKeyColour = picking,
                textPanel = textPanelOf(document, openPanel),
                captions = captionsOf(document, openPanel),
                transitionPanel = transitionPanelOf(document, openPanel),
                cutout = cutoutUiOf(document),
                retouch = document.photo.retouch?.takeIf { document.type == ProjectType.PHOTO }?.let(::RetouchUi),
                erase = eraseUiOf(document, openPanel),
                upscale = upscaleUiOf(document, openPanel),
                enhance = enhanceUiOf(document, openPanel),
                keyframes = keyframes,
                // The same instance while it is the same, so the timeline is not redrawn on every playhead tick.
                keyframeTimesUs = if (keyframeTimes == state.keyframeTimesUs) state.keyframeTimesUs else keyframeTimes,
                playheadUs = document.editorState.playheadUs,
                durationUs = document.durationUs,
                timelineDpPerSecond = document.editorState.timelineDpPerSecond,
            )
        }
    }

    /**
     * Reads the waveform of each sound on a sound lane that can be opened, once per file; those no
     * longer on a lane, or no longer readable, are let go.
     */
    private fun loadWaveforms(document: ProjectDocument, readable: Map<String, Boolean>) {
        val wanted = HashMap<String, MediaAsset>()
        for (track in document.timeline.tracks) {
            if (track.kind != TrackKind.AUDIO) continue
            for (clip in track.clips) {
                val asset = document.asset(clip.assetId) ?: continue
                if (readable[asset.uri] == true) wanted[asset.id] = asset
            }
        }
        val gone = waveformUris.keys.filter { id -> wanted[id]?.uri != waveformUris[id] }
        if (gone.isNotEmpty()) {
            waveformUris.keys.removeAll(gone.toSet())
            _uiState.update { it.copy(waveforms = it.waveforms - gone.toSet()) }
        }
        for ((id, asset) in wanted) {
            if (waveformUris[id] == asset.uri) continue
            waveformUris[id] = asset.uri
            viewModelScope.launch {
                val waveform = waveforms.waveform(asset, route.projectId) ?: return@launch
                // The file was relinked or left the lanes meanwhile.
                if (waveformUris[id] != asset.uri) return@launch
                _uiState.update { it.copy(waveforms = it.waveforms + (id to waveform)) }
            }
        }
    }

    /** Copies the `.cube` file at [uri] into the looks library and puts it on what Filters is open for, at 100%. */
    fun importLut(uri: String, displayName: String?) {
        // A name that is known must say it is a look; some providers name nothing, and then the file itself decides.
        if (displayName != null && !displayName.endsWith(CUBE_SUFFIX, ignoreCase = true)) {
            _effects.trySend(EditorEffect.ShowMessage(EditorMessage.NotALut))
            return
        }
        viewModelScope.launch {
            // The copy finishes even if the editor closes meanwhile.
            val result = appScope.async { looks.importLut(uri, displayName ?: DEFAULT_LUT_NAME) }.await()
            val message = when (result) {
                is LutImport.Imported -> return@launch editFiltersGrade { it.copy(filter = FilterChoice.lut(result.lut.id, 1f)) }
                is LutImport.Refused -> EditorMessage.LutRefused(result.reason)
                LutImport.Full -> EditorMessage.LutsFull
                LutImport.Unreadable -> EditorMessage.LutUnreadable
            }
            _effects.trySend(EditorEffect.ShowMessage(message))
        }
    }

    /** Keeps the whole colour of what Filters is open for as a preset named [name]. */
    fun savePreset(name: String) {
        val grade = filtersGrade() ?: return
        appScope.launch {
            if (looks.savePreset(name, grade) == null) _effects.trySend(EditorEffect.ShowMessage(EditorMessage.PresetsFull))
        }
    }

    fun renameLut(id: String, name: String) {
        appScope.launch { looks.renameLut(id, name) }
    }

    /** Projects that use the look render without it from now on, and their Filters panel says so. */
    fun deleteLut(id: String) {
        appScope.launch { looks.deleteLut(id) }
    }

    fun renamePreset(id: String, name: String) {
        appScope.launch { looks.renamePreset(id, name) }
    }

    fun deletePreset(id: String) {
        appScope.launch { looks.deletePreset(id) }
    }

    /** The grade the open Filters panel changes: the photo's, or its clip's; null when Filters is not open. */
    private fun filtersGrade(): ColorGrade? {
        val document = session?.document?.value ?: return null
        val open = panel?.takeIf { it.tool == EditorTool.FILTERS && it.isValidIn(document, offlineIds(document, readable.value)) }
            ?: return null
        if (document.type == ProjectType.PHOTO) return document.photo.grade
        return document.timeline.clips.firstOrNull { it.id == open.clipId }?.grade
    }

    /** Changes [filtersGrade] as one undo step. */
    private fun editFiltersGrade(edit: (ColorGrade) -> ColorGrade) {
        val document = session?.document?.value ?: return
        val grade = filtersGrade() ?: return
        if (document.type == ProjectType.PHOTO) setPhotoGrade(edit(grade)) else panel?.clipId?.let { setClipGrade(it, edit(grade)) }
    }

    /** The URI to open for [uri] in this project: its own files are in its folder. */
    private fun projectUri(uri: String): String = locator.uriOf(uri, route.projectId)

    /** What the open Filters panel shows its looks on; null when Filters is not open. */
    private fun filtersTargetOf(document: ProjectDocument, open: OpenPanel?): LookShelf.Target? {
        if (open?.tool != EditorTool.FILTERS) return null
        if (document.type == ProjectType.PHOTO) {
            val spec = PhotoSpec.of(document, ::projectUri) ?: return null
            return LookShelf.Target(LookPicture.Photo(spec.base, spec.transform), spec.grade)
        }
        val clip = document.timeline.clips.firstOrNull { it.id == open.clipId } ?: return null
        val asset = document.asset(clip.assetId) ?: return null
        // Media the project made (a frozen frame, a reversed copy) is a file in its folder.
        val uri = locator.uriOf(asset, route.projectId)
        val picture = when (asset.kind) {
            MediaKind.IMAGE -> LookPicture.Photo(PhotoImage(uri, asset.rotationDegrees, PixelSize(asset.width, asset.height)), clip.transform)
            MediaKind.VIDEO -> LookPicture.Frame(uri, open.frameUs, clip.transform)
            else -> return null
        }
        return LookShelf.Target(picture, clip.grade)
    }

    /** Renders a photo project's cover once its photo looks different from the cover it has. */
    private fun renderCover(document: ProjectDocument) {
        if (document.type != ProjectType.PHOTO) return
        val base = document.basePhoto ?: return
        if (base.id in offlineIds(document, readable.value)) return
        val spec = PhotoSpec.of(document, ::projectUri) ?: return
        if (spec == coverSpec) return
        coverSpec = spec
        appScope.launch {
            val jpeg = covers.jpeg(spec) ?: return@launch
            try {
                repository.setThumbnail(route.projectId, jpeg)
            } catch (_: IOException) {
                // The cover stays as it was; the next stop after an edit tries again.
            } catch (_: ProjectUnavailableException) {
            }
        }
    }

    /**
     * Applies a content edit as one undo step. False when it changed nothing: an unknown clip, an
     * edit that does not apply, or a value already set.
     */
    private fun applyEdit(key: String? = null, edit: (ProjectDocument) -> ProjectDocument): Boolean {
        if (busy) return false
        val session = session ?: return false
        noticeOutsideEdit()
        val before = session.document.value
        val after = edit(before)
        if (after.content == before.content) return false
        // Edits under [key] in a run, such as typing, share a step.
        history.record(before, key, clock.nowMillis())
        seen = after
        session.edit { after }
        return true
    }

    /** Undo or redo: [take] gives the document to go to, whose content replaces the current one. */
    private fun step(destination: (ProjectDocument) -> ProjectDocument?) {
        if (busy) return
        val session = session ?: return
        noticeOutsideEdit()
        val current = session.document.value
        val target = destination(current) ?: return
        val restored = current.withContentOf(target)
        seen = restored
        session.edit { restored }
    }

    /**
     * Keeps a change made elsewhere as an undo step, so undo goes back past it rather than losing
     * it. Reads the session's document as it is now: an emission the collector gets late is not a change.
     */
    private fun noticeOutsideEdit() {
        val current = session?.document?.value ?: return
        val previous = seen
        if (previous != null && previous.content != current.content) history.record(previous)
        seen = current
    }

    /** The project once it has opened, as after the app was closed in a file picker; null when it cannot be. */
    private suspend fun awaitOpen(): ProjectSession? {
        uiState.first { it.status != EditorStatus.LOADING }
        return session
    }

    private fun show(message: EditorMessage) {
        _effects.trySend(EditorEffect.ShowMessage(message))
    }

    /**
     * The Text panel opened for title [id]: the stage draws it from now on, and the playhead goes
     * into it when it is elsewhere, so it can be seen as it is edited.
     */
    private fun startText(document: ProjectDocument, id: String?) {
        if (document.type == ProjectType.PHOTO) {
            history.breakCoalescing()
            blankPhotoText = null
            return
        }
        val title = id?.let(document::titleOf) ?: return
        history.breakCoalescing()
        trying.value = null
        editLive()
        val playheadUs = document.editorState.playheadUs
        if (playheadUs < title.startUs || playheadUs >= title.endUs) seekTo(title.editingTimeUs())
    }

    /**
     * The Text panel for title or photo text [id] closed. One left blank goes: one added with this
     * panel goes without a trace, and one whose words were cleared goes with the typing that
     * cleared them, when that is the last step. The preview draws a title again.
     */
    private fun endText(id: String) {
        val added = addedText?.takeIf { it.id == id }
        addedText = null
        trying.value = null
        // A photo never keeps blank words, so the panel remembers them being cleared.
        val clearedPhotoText = blankPhotoText?.id == id
        blankPhotoText = null
        val session = session
        if (session != null && !busy) {
            noticeOutsideEdit()
            val document = session.document.value
            val remove: (ProjectDocument) -> ProjectDocument = if (document.type == ProjectType.PHOTO) {
                { it.removePhotoText(id, clock.nowMillis()) }
            } else {
                { it.removeItem(id, clock.nowMillis()) }
            }
            val blank = if (document.type == ProjectType.PHOTO) clearedPhotoText else document.titleOf(id)?.text?.isBlank() == true
            if (blank) {
                val after = remove(document)
                val forgotten = added != null && after.content == added.before.content && history.dropBackTo(added.before)
                if (forgotten || history.continues(typingKey(id))) {
                    seen = after
                    session.edit { after }
                } else {
                    applyEdit(edit = remove)
                }
            }
        }
        history.breakCoalescing()
        live.edit(null)
    }

    /** The title whose Text panel is open is drawn by the stage, except on Animation, where the preview moves it. */
    private fun editLive() {
        val id = panel?.takeIf { it.tool == EditorTool.TEXT }?.clipId
        live.edit(id?.takeIf { textTab != TextTab.ANIMATION })
    }

    /** The Text panel for [open], when it is the Text panel of a title of [document]. */
    private fun textPanelOf(document: ProjectDocument, open: OpenPanel?): TextPanelUi? {
        if (open?.tool != EditorTool.TEXT) return null
        val id = open.clipId ?: return null
        val title = (if (document.type == ProjectType.PHOTO) document.photoTextOf(id)?.asTitle() else document.titleOf(id)) ?: return null
        val userFonts = fonts.fonts.value
        return TextPanelUi(tab = textTab, text = title, fonts = userFonts, missingFont = !isKnownFont(title.style.fontId, userFonts), faces = faces)
    }

    /** The Transition panel's boundary, while it is open. */
    private fun transitionPanelOf(document: ProjectDocument, open: OpenPanel?): TransitionPanelUi? {
        if (open?.tool != EditorTool.TRANSITION) return null
        val clipId = open.clipId ?: return null
        // Worked out again when the clips change, not on each playhead tick.
        shownTransition?.let { (timeline, shown) -> if (timeline === document.timeline && shown.clipId == clipId) return shown }
        val clip = document.timeline.mainTrack?.clips?.firstOrNull { it.id == clipId } ?: return null
        val all = document.setTransitionForAll(clip.transitionIn, document.updatedAtMillis)
        val shown = TransitionPanelUi(
            clipId = clipId,
            current = clip.transitionIn,
            limitUs = document.transitionLimitUs(clipId),
            canApplyToAll = all.timeline != document.timeline,
        )
        shownTransition = document.timeline to shown
        return shown
    }

    /** The Captions panel's cues, selection and look, while it is open. */
    private fun captionsOf(document: ProjectDocument, open: OpenPanel?): CaptionsUi? {
        if (open?.tool != EditorTool.CAPTIONS) return null
        val track = document.timeline.captionTrack
        val cues = cuesOf(track)
        val look = track?.captionStyle ?: CaptionStyle()
        val userFonts = fonts.fonts.value
        return CaptionsUi(
            cues = cues,
            selectedId = document.editorState.selectedClipId?.takeIf { id -> cues.any { it.id == id } },
            canAdd = document.canAddCaption(document.editorState.playheadUs),
            style = look,
            projectUs = document.durationUs,
            fonts = userFonts,
            missingFont = !isKnownFont(look.style.fontId, userFonts),
            faces = faces,
        )
    }

    /** The cues of the caption [track] in time order, sorted again only when the track changes. */
    private fun cuesOf(track: Track?): List<TextClip> {
        sortedCues?.takeIf { it.first === track }?.let { return it.second }
        return track?.texts?.sortedBy { it.startUs }.orEmpty().also { sortedCues = track to it }
    }

    /** A font of the phone's, or one imported here and still there. */
    private fun isKnownFont(fontId: String, userFonts: List<UserFont>): Boolean = when {
        fontId.startsWith(USER_FONT_PREFIX) -> userFonts.any { TextStyle.font(it.id) == fontId }
        else -> fontId in systemFontIds || BuiltinFont.byFontId(fontId) != null
    }

    /**
     * The Captions panel opened: the fonts' faces are read for its style, and at a selected cue the
     * playhead goes into it, so it is on screen and in view in the list.
     */
    private fun startCaptions(document: ProjectDocument) {
        loadFaces()
        val selected = document.editorState.selectedClipId ?: return
        val cue = document.timeline.captionTrack?.texts?.firstOrNull { it.id == selected } ?: return
        val playheadUs = document.editorState.playheadUs
        if (playheadUs < cue.startUs || playheadUs >= cue.endUs) seekTo(cue.startUs)
    }

    /**
     * Puts SRT [file]'s cues on the caption track, in place of those there with [replace], as one
     * step, and says how many went in. Those past [Srt.MAX_CUES] are not added, and are counted
     * with the ones the file had that could not be read.
     */
    private fun placeCaptions(file: SrtFile, replace: Boolean) {
        val before = session?.document?.value ?: return
        val kept = if (replace) 0 else before.timeline.captionTrack?.texts?.size ?: 0
        if (!applyEdit { it.importCaptions(file.cues, replace, ids::newId, ids::newId, clock.nowMillis()) }) return
        val overflow = (kept + file.cues.size - Srt.MAX_CUES).coerceIn(0, file.cues.size)
        show(EditorMessage.CaptionsImported(imported = file.cues.size - overflow, skipped = file.skipped + overflow))
    }

    /** The panels that name fonts, Text and Captions, as the fonts or their faces change. */
    private fun refreshFontPanels() {
        val document = session?.document?.value ?: return
        _uiState.update { it.copy(textPanel = textPanelOf(document, panel), captions = captionsOf(document, panel)) }
    }

    /** Reads, off the main thread, the typefaces of the fonts the Font tab and the caption style name and has not read yet. */
    private fun loadFaces() {
        val wanted = builtinFontIds + systemFontIds + fonts.fonts.value.map { TextStyle.font(it.id) }
        val missing = wanted.filter { it !in faces }
        if (missing.isEmpty()) return
        viewModelScope.launch {
            val read = withContext(compute) {
                fonts.warm(missing)
                missing.mapNotNull { id -> fonts.typeface(id)?.let { id to it } }.toMap()
            }
            faces = faces + read
            refreshFontPanels()
        }
    }

    /**
     * The titles the stage needs: those it draws while the preview leaves them out, and the
     * selected one, to frame it. A title on a hidden lane is not drawn; one being tried has its
     * look from [trying].
     */
    private fun stillsOf(document: ProjectDocument, live: LiveItems.State, trying: TextClip?): Stills {
        val selected = document.editorState.selectedClipId?.takeIf { document.titleOf(it) != null }
        val ids = (live.shown + listOfNotNull(selected)).distinct()
        val texts = ids.mapNotNull { id ->
            val title = document.titleOf(id) ?: return@mapNotNull null
            if (document.timeline.trackOf(id)?.hidden == true) return@mapNotNull null
            (trying?.takeIf { it.id == id } ?: title) to (id in live.shown)
        }
        return Stills(texts, document.canvas)
    }

    /** Loads the fonts of [wanted]'s texts, then measures each as the photo draws it. */
    private suspend fun measure(wanted: TextMeasures?): PhotoTextLooks {
        if (wanted == null) return PhotoTextLooks()
        val fontIds = wanted.texts.mapTo(mutableSetOf()) { it.style.fontId }
        texts.warm(fontIds)
        val frame = wanted.frame
        val boxes = HashMap<String, TextBox>()
        for (text in wanted.texts) {
            val drawn = texts.render(text.words, text.style, frame.width, frame.height, text.scale, visibleGraphemes = null, straight = false) ?: continue
            boxes[text.id] = TextBox(drawn.bitmap.width.toFloat() / frame.width, drawn.bitmap.height.toFloat() / frame.height, drawn.scale)
        }
        return PhotoTextLooks(fontIds, boxes)
    }

    /** Draws [stills] for the stage at the preview's frame size, in Android's usual colours. */
    private suspend fun draw(stills: Stills): List<StillText> {
        if (stills.texts.isEmpty()) return emptyList()
        val frame = previewFrameSize(stills.canvas)
        texts.warm(stills.texts.map { it.first.style.fontId })
        return stills.texts.mapNotNull { (text, shown) ->
            // As large as its keyframes take it, so it stays sharp wherever the playhead is.
            val drawn = texts.render(text.text, text.style, frame.width, frame.height, text.largestScale(), visibleGraphemes = null, straight = false)
                ?: return@mapNotNull null
            StillText(text = text, bitmap = drawn.bitmap, renderScale = drawn.scale, frameWidth = frame.width, shown = shown)
        }
    }

    /**
     * What the stage's still of the selected item is drawn from, while the playhead is in it: an
     * overlay, or with [transforming] the main clip, on a lane that shows, whose media can be
     * opened. Null otherwise.
     */
    private fun stillRequestOf(document: ProjectDocument, offline: Set<String>, transforming: Boolean): StillRequest? {
        val id = document.editorState.selectedClipId ?: return null
        val kind = if (transforming) TrackKind.MAIN else TrackKind.OVERLAY
        val track = document.timeline.trackOf(id)?.takeIf { it.kind == kind && !it.hidden } ?: return null
        val clip = track.clips.firstOrNull { it.id == id } ?: return null
        val asset = document.asset(clip.assetId)?.takeIf { it.isVisual && it.id !in offline } ?: return null
        val playheadUs = document.editorState.playheadUs
        if (playheadUs < clip.startUs || playheadUs >= clip.endUs) return null
        val sourceUs = if (asset.kind == MediaKind.VIDEO) clip.contentUsAt(playheadUs, asset.kind) else 0L
        return StillRequest(clip.id, asset, clip.transform, sourceUs, clip.grade, clip.chromaKey, clip.mask)
    }

    /**
     * Loads the still [request] asks for once the playhead has rested on it for [STILL_SETTLE_MS];
     * the one shown stays meanwhile if it is of the same overlay. Null, or media that cannot be
     * read, takes it away.
     */
    private suspend fun loadStageStill(request: StillRequest?) {
        val shown = stagePicture.value
        if (request == null) {
            stagePicture.value = null
            return
        }
        if (shown?.request == request) return
        if (shown != null && shown.request.clipId != request.clipId) stagePicture.value = null
        delay(STILL_SETTLE_MS)
        val located = request.asset.copy(uri = locator.uriOf(request.asset, route.projectId))
        val still = stills.still(located, request.transform, request.sourceUs, STILL_MAX_SIDE_PX)
        if (still == null) {
            stagePicture.value = null
            return
        }
        stagePicture.value = withContext(compute) {
            val lut = request.grade.filter?.let { filter ->
                looks.warm(listOf(filter))
                looks.lut(filter)
            }
            // The composition colours the picture before it keys it, so the key is picked from this.
            val picture = LookThumbnails.render(still, request.grade, lut, maxPx = maxOf(still.width, still.height))
            StagePicture(request, picture, keyedAndMasked(picture, request.key, request.mask))
        }
    }

    /** The stage's still of the item [loaded] is of, while it is selected, the preview paused and the playhead in it. */
    private fun stageStillOf(loaded: StagePicture?, document: ProjectDocument, live: LiveItems.State, playing: Boolean): StageStill? {
        if (loaded == null || playing) return null
        val id = loaded.request.clipId
        if (document.editorState.selectedClipId != id) return null
        val clip = document.timeline.clips.firstOrNull { it.id == id } ?: return null
        val playheadUs = document.editorState.playheadUs
        if (playheadUs < clip.startUs || playheadUs >= clip.endUs) return null
        val placement = document.placementAt(id, playheadUs) ?: return null
        return StageStill(id, loaded.picture, loaded.shownPicture, placement, shown = id in live.shown)
    }

    /**
     * Whether the eyedropper stays out: while the Chroma key panel it was taken out in is open on an
     * overlay that is still keyed. Otherwise it is put away for good.
     */
    private fun keepPicking(document: ProjectDocument, open: OpenPanel?): Boolean {
        val id = pickingFor ?: return false
        val keeps = open?.tool == EditorTool.CHROMA_KEY && open.clipId == id && document.keyOf(id) != null
        if (!keeps) pickingFor = null
        return keeps
    }

    private fun ProjectDocument.keyOf(clipId: String): ChromaKey? = timeline.clips.firstOrNull { it.id == clipId }?.chromaKey

    /**
     * The ◆ by the preview's time, for the selected item while the playhead is in it: a clip with a
     * picture whose media can be opened, or a title. Null otherwise.
     */
    private fun keyframesUiOf(document: ProjectDocument, offline: Set<String>): KeyframesUi? {
        val id = document.editorState.selectedClipId?.takeIf(document::takesKeyframes) ?: return null
        val clip = document.timeline.clips.firstOrNull { it.id == id }
        if (clip != null && clip.assetId in offline) return null
        val span = clip?.let { it.startUs until it.endUs } ?: document.titleOf(id)?.let { it.startUs until it.endUs } ?: return null
        val playheadUs = document.editorState.playheadUs
        if (playheadUs !in span) return null
        val times = document.keyframeTimes(id)
        val atPlayhead = document.keyframeAt(id, playheadUs)?.easing
        return KeyframesUi(id, times, atPlayhead, canToggle = atPlayhead != null || times.size < MAX_KEYFRAMES)
    }

    /** Adds sound [asset] at the playhead and selects it; says so when every sound lane is taken there. */
    private fun addAtPlayhead(asset: MediaAsset): Boolean {
        val clipId = ids.newId()
        val added = applyEdit { it.addAudio(asset, it.editorState.playheadUs, clipId, ids::newId, clock.nowMillis()).selecting(clipId) }
        if (!added) show(EditorMessage.NoRoom(TrackKind.AUDIO))
        return added
    }

    private fun stopSoundPreview() {
        if (_uiState.value.playingSound != null) soundPreview?.stop()
    }

    /** The file URI [sound] plays from. */
    private fun soundFileUri(sound: Sound): String = locator.uriOf(OwnedMedia.soundUri(sound.id), route.projectId)

    private fun soundPlayingAt(uri: String): Sound? = Sound.entries.firstOrNull { soundFileUri(it) == uri }

    /**
     * Ends [ended] and keeps it: the screen is free again at once, and what was recorded goes on a
     * sound lane once the recorder has finished its file. [end] is why it ended by itself, if it did.
     * The placing outlives the screen, so a recording ended by leaving the editor is still kept.
     */
    private fun finish(ended: Take, end: RecordingEnd?) {
        take = null
        ended.watch?.cancel()
        _uiState.update { it.copy(recording = null) }
        _previewPlayer.value?.let { player ->
            player.pause()
            player.setMuted(false)
        }
        placing = appScope.launch(Dispatchers.Main.immediate) { place(ended, ended.session.stop(), end) }
    }

    /**
     * Puts [recorded] on a sound lane at its take's start, whole where it fits, else shortened to the
     * most room any lane has there (the file keeps all of it, to trim back). A take too short to be
     * a clip is thrown away; if the microphone failed, the message says it could not be used.
     */
    private fun place(ended: Take, recorded: RecordedAudio?, end: RecordingEnd?) {
        val why = when (end) {
            RecordingEnd.FAILED -> EditorMessage.RecordingFailed
            RecordingEnd.LIMIT_REACHED -> EditorMessage.RecordingLimitReached
            RecordingEnd.STOPPED, null -> null
        }
        val session = session
        if (recorded == null || recorded.durationUs < MIN_CLIP_US || session == null) {
            recorded?.file?.delete()
            // Nothing is kept, so only a microphone that failed has something to say.
            if (end == RecordingEnd.FAILED) show(EditorMessage.MicrophoneUnavailable)
            return
        }
        val existing = session.document.value.assets.count { OwnedMedia.projectFileName(it.uri)?.startsWith("$RECORDING_PREFIX-") == true }
        val asset = MediaAsset(
            id = ids.newId(),
            uri = OwnedMedia.projectUri(recorded.file.name),
            kind = MediaKind.AUDIO,
            displayName = names.recording(existing + 1),
            mimeType = RECORDING_MIME_TYPE,
            durationUs = recorded.durationUs,
            hasAudio = true,
            sizeBytes = recorded.file.length(),
            importedAtMillis = clock.nowMillis(),
        )
        val clipId = ids.newId()
        var shortened = false
        val placed = applyEdit { document ->
            val now = clock.nowMillis()
            val whole = document.addAudio(asset, ended.startUs, clipId, ids::newId, now, fitToProject = false)
            if (whole !== document) return@applyEdit whole.selecting(clipId)
            val roomUs = document.roomAt(TrackKind.AUDIO, ended.startUs).coerceAtMost(asset.durationUs)
            if (roomUs < MIN_CLIP_US) return@applyEdit document
            val withAsset = document.copy(assets = document.assets + asset)
            val cut = withAsset.placeClip(TrackKind.AUDIO, Clip(clipId, asset.id, ended.startUs, 0, roomUs), ids::newId, now)
            if (cut === withAsset) return@applyEdit document
            shortened = true
            cut.selecting(clipId)
        }
        if (!placed) {
            // Every lane was taken there after all; there is nowhere to keep it.
            recorded.file.delete()
            show(EditorMessage.NoRoom(TrackKind.AUDIO))
            return
        }
        why?.let(::show)
        if (shortened) show(EditorMessage.RecordingShortened)
        // Saved now if the app has left the screen, as it may be stopped.
        if (stopped && !closed) viewModelScope.launch { session.flush() }
    }

    private fun isOffline(clipId: String): Boolean {
        val document = session?.document?.value ?: return true
        val clip = document.timeline.clips.firstOrNull { it.id == clipId } ?: return false
        return clip.assetId in offlineIds(document, readable.value)
    }

    private fun onPreviewState(session: ProjectSession, preview: PreviewState) {
        _uiState.update { it.copy(preview = preview) }
        if (!scrubbing) followPlayer(session, preview)
    }

    /** Moves the playhead to where the player is, unless the player is where the playhead put it. */
    private fun followPlayer(session: ProjectSession, preview: PreviewState) {
        // Only a ready player knows where it is; before that it reports zero.
        if (!preview.ready) return
        val document = session.document.value
        // The player counts whole milliseconds, so a playhead on an exact frame is left alone.
        if (abs(preview.positionUs - document.editorState.playheadUs) < PLAYER_STEP_US) return
        val playheadUs = preview.positionUs.coerceIn(0, document.durationUs)
        session.updateEditorState { it.copy(playheadUs = playheadUs) }
    }

    private fun keepPlayhead(session: ProjectSession) {
        val preview = _previewPlayer.value?.state?.value ?: return
        followPlayer(session, preview)
    }

    /**
     * Hands the player the project as it is now, starting from the playhead. The composition is
     * built off the main thread (its looks and fonts may be read from files) and handed over on it.
     */
    @OptIn(UnstableApi::class)
    private suspend fun load(player: PreviewPlayer, session: ProjectSession, loading: Loading) {
        val playable = loading.playable
        if (playable != handed) {
            val composition = withContext(compute) {
                compositions.warm(playable.plan)
                compositions.build(playable.plan, playable.canvas, route.projectId)
            }
            // The playhead may have moved while it was built; what it renders has not, or this load would be cancelled.
            player.setComposition(composition, if (composition == null) 0 else session.document.value.editorState.playheadUs)
            handed = playable
            if (composition == null) {
                // Nothing plays: the stage has nothing to draw titles over either.
                live.previewHas(loading.excluded)
                loaded.value = loading
                return
            }
        }
        // Titles let go are drawn by the stage until the preview can draw them itself.
        player.state.first { it.ready }
        live.previewHas(loading.excluded)
        loaded.value = loading
    }

    /** What the preview is worked out from; null until every asset's availability is known. */
    private fun renderInputs(document: ProjectDocument, readable: Map<String, Boolean>, live: LiveItems.State): RenderInputs? {
        if (document.assets.any { it.uri !in readable }) return null
        return RenderInputs(document, offlineIds(document, readable), live.excluded)
    }

    /**
     * Compared by its content only, so a new playhead, selection, zoom or name is not a new
     * preview. Titles in [excluded] are drawn by the stage, not the preview.
     */
    private class RenderInputs(val document: ProjectDocument, val offline: Set<String>, val excluded: Set<String>) {
        private val key = listOf(document.timeline, document.assets, document.canvas, offline, excluded)

        fun loading() = Loading(Playable(RenderPlanner.plan(document, offline, excluded), document.canvas), excluded)

        override fun equals(other: Any?): Boolean = other is RenderInputs && other.key == key

        override fun hashCode(): Int = key.hashCode()
    }

    /** What the preview shows and plays: equal plans need no new composition. */
    private data class Playable(val plan: RenderPlan, val canvas: Canvas)

    /** A preview to hand over, leaving out the titles in [excluded]. Typing in a title left out changes neither. */
    private data class Loading(val playable: Playable, val excluded: Set<String>)

    /** The titles the stage draws, each with whether it is [StillText.shown], for a frame of [canvas]. */
    private data class Stills(val texts: List<Pair<TextClip, Boolean>>, val canvas: Canvas)

    /** What a clip's still is drawn from: its media at [sourceUs] (0 for a photo), framed, coloured, keyed and masked as the clip is. */
    private data class StillRequest(
        val clipId: String,
        val asset: MediaAsset,
        val transform: ClipTransform,
        val sourceUs: Long,
        val grade: ColorGrade,
        val key: ChromaKey?,
        val mask: LayerMask?,
    )

    /** A clip's still as [request] asked for it: [picture] coloured, [shownPicture] keyed and masked too. */
    private class StagePicture(val request: StillRequest, val picture: Bitmap, val shownPicture: Bitmap)

    /** The title Text added and the project from before it, the undo step the add made. */
    private class AddedText(val id: String, val before: ProjectDocument)

    /** Photo text [id] was typed blank while it held [words]; words that change elsewhere (an undo) end it. */
    private class BlankText(val id: String, val words: String)

    /** A voice-over being recorded, to be put on a sound lane at [startUs]. */
    private class Take(val session: RecordingSession, val startUs: Long) {
        /** Follows its time and level, and ends it when the recorder stops by itself. */
        var watch: Job? = null
    }

    /** A panel open for [clipId] (null: for the project). */
    private data class OpenPanel(val tool: EditorTool, val clipId: String?, val frameUs: Long = 0) {
        /**
         * Still usable: in a photo project, a photo tool on a photo that can be opened (Info on any);
         * otherwise its clip is the selected one, online, and of a kind the tool applies to.
         */
        fun isValidIn(document: ProjectDocument, offline: Set<String>): Boolean {
            if (document.type == ProjectType.PHOTO) {
                val photo = document.basePhoto ?: return false
                return when (tool) {
                    EditorTool.INFO -> true
                    EditorTool.CROP, EditorTool.ADJUST, EditorTool.FILTERS, EditorTool.LAYERS, EditorTool.EFFECTS, EditorTool.BORDER ->
                        photo.id !in offline
                    // For the picked text, while it is there.
                    EditorTool.TEXT -> photo.id !in offline && clipId != null && document.photo.texts.any { it.id == clipId }
                    // For the cut-out, while there is one: without it the tool finds the subject instead.
                    EditorTool.CUT_OUT -> photo.id !in offline && document.photo.cutout != null
                    // For the retouch, while there is one: without it the tool finds faces instead.
                    EditorTool.RETOUCH -> photo.id !in offline && document.photo.retouch != null
                    EditorTool.ERASE, EditorTool.UPSCALE, EditorTool.ENHANCE -> photo.id !in offline
                    else -> false
                }
            }
            if (tool.isForProject) return true
            // A boundary, not the selection: it closes when anything is selected or no transition fits it any more.
            if (tool == EditorTool.TRANSITION) {
                return clipId != null && document.editorState.selectedClipId == null && document.transitionLimitUs(clipId) >= Transition.MIN_US
            }
            if (clipId == null || document.editorState.selectedClipId != clipId) return false
            // Text is for titles; Captions is for the whole caption track (isForProject).
            if (tool == EditorTool.TEXT) return document.titleOf(clipId) != null
            val track = document.timeline.trackOf(clipId) ?: return false
            val clip = track.clips.firstOrNull { it.id == clipId } ?: return false
            val asset = document.asset(clip.assetId) ?: return false
            if (asset.id in offline) return false
            // Sound on a sound lane, even a video's: no picture to crop or colour.
            if (track.kind == TrackKind.AUDIO) return tool == EditorTool.SPEED || tool == EditorTool.VOLUME && asset.hasSound
            return when (tool) {
                EditorTool.SPEED -> asset.kind == MediaKind.VIDEO
                EditorTool.VOLUME -> asset.kind == MediaKind.VIDEO && asset.hasAudio
                // Overlays only: a main clip fills the frame, with nothing beneath it to show through.
                EditorTool.OPACITY, EditorTool.CHROMA_KEY, EditorTool.MASK -> track.kind == TrackKind.OVERLAY && asset.isVisual
                // An overlay is moved on the stage as it is selected; a main clip, which fills the frame, under Transform.
                EditorTool.TRANSFORM -> track.kind == TrackKind.MAIN && asset.isVisual
                EditorTool.CROP, EditorTool.ADJUST, EditorTool.FILTERS, EditorTool.EFFECTS -> asset.isVisual
                EditorTool.DURATION -> asset.kind == MediaKind.IMAGE
                EditorTool.LAYERS, EditorTool.INFO, EditorTool.TEXT, EditorTool.TRANSITION, EditorTool.BORDER, EditorTool.CUT_OUT,
                EditorTool.RETOUCH, EditorTool.ERASE, EditorTool.UPSCALE, EditorTool.ENHANCE,
                -> false
                EditorTool.RATIO, EditorTool.AUDIO, EditorTool.SOUNDS, EditorTool.RECORD, EditorTool.VOICEOVER, EditorTool.CAPTIONS,
                EditorTool.STICKERS, EditorTool.SHAPES, EditorTool.FRAMES, EditorTool.BACKGROUNDS,
                -> true
            }
        }
    }

    private companion object {
        const val KEY_SKIPPED_REPORTED = "import_skipped_reported"
        const val KEY_START_TOOL_APPLIED = "start_tool_applied"

        /** The player reports its position in whole milliseconds. */
        const val PLAYER_STEP_US = 1_000L

        /** Panels worked on a still of the clip, on the stage or over it: playback stops as they open. */
        val STILL_TOOLS = setOf(EditorTool.CROP, EditorTool.TEXT, EditorTool.TRANSFORM, EditorTool.MASK)

        /** How long the playhead rests before the selected overlay's still is loaded for it. */
        const val STILL_SETTLE_MS = 150L

        /** The longest side of an overlay's still: the stage draws it at most this large on a phone. */
        const val STILL_MAX_SIDE_PX = 720

        /** How much of each clip a transition is played with, before and after it. */
        const val TRANSITION_LEAD_US = 500_000L

        const val CUBE_SUFFIX = ".cube"

        /** The name of an imported look whose file names neither itself nor its title. */
        const val DEFAULT_LUT_NAME = "LUT"

        /** The ids of templates saved from projects, apart from the app's own. */
        const val TEMPLATE_ID_PREFIX = "mine-"

        /** [name] trimmed and cut to a template name's length, never inside a character. */
        fun nameFor(name: String): String {
            val trimmed = name.trim()
            if (trimmed.length <= Template.MAX_NAME) return trimmed
            var end = Template.MAX_NAME
            if (Character.isHighSurrogate(trimmed[end - 1])) end--
            return trimmed.substring(0, end).trimEnd()
        }

        /** Voice recordings are the project's own files `rec-<id>.m4a`, AAC in MPEG-4. */
        const val RECORDING_PREFIX = "rec"
        const val RECORDING_EXTENSION = "m4a"
        const val RECORDING_MIME_TYPE = "audio/mp4"

        const val USER_FONT_PREFIX = "font:"

        /** Reverse's progress is shown in whole percent. */
        const val PERCENT = 100

        /** The phone's typefaces a title can use, by font id. */
        val systemFontIds = TextStyle.SYSTEM_FONTS.map { "system:$it" }

        /** The app's own display fonts, by font id. */
        val builtinFontIds = BuiltinFont.entries.map { it.fontId }

        /** The key typing in title [id] is kept under, so a run of it is one step. */
        fun typingKey(id: String) = "type:$id"

        /** The key of project [projectId]'s cloud captions job: one runs at a time. */
        fun captionsJobKey(projectId: String) = "captions:$projectId"

        /** Whether cloud captions replace the captions there, or add among them, kept in the job's note. */
        const val NOTE_REPLACE = "replace"
        const val NOTE_ADD = "add"

        /** The cloud jobs the editor waits for and uses; the others are AI Studio's. */
        val EDITOR_CLOUD_JOBS = setOf(CloudJobKind.CAPTIONS, CloudJobKind.ERASE, CloudJobKind.UPSCALE, CloudJobKind.ENHANCE)

        /** The key of project [projectId]'s cloud photo job (erase, upscale or enhance): one runs at a time. */
        fun photoJobKey(projectId: String) = "photo:$projectId"

        /** The photo jobs whose result is swapped in for the photo, with the name its file is kept under. */
        val PHOTO_RESULTS = mapOf(CloudJobKind.ERASE to "erase", CloudJobKind.UPSCALE to "upscale", CloudJobKind.ENHANCE to "enhance")

        /** The tool each photo job is started from. */
        val PHOTO_TOOLS = mapOf(CloudJobKind.ERASE to EditorTool.ERASE, CloudJobKind.UPSCALE to EditorTool.UPSCALE, CloudJobKind.ENHANCE to EditorTool.ENHANCE)

        /** The long side the Erase stage reads the photo at. */
        const val ERASE_STAGE_SIDE = 2048
    }
}

/** The long side whether anything is brushed is judged at. */
private const val BRUSH_CHECK_SIDE = 1024

/**
 * Whether [strokes] leave any of a [width] × [height] photo brushed, judged on their mask drawn
 * at most [BRUSH_CHECK_SIDE] on its long side.
 */
internal fun isBrushed(strokes: List<BrushStroke>, width: Int, height: Int): Boolean {
    if (width <= 0 || height <= 0 || strokes.none { !it.erase }) return false
    val scale = min(1f, BRUSH_CHECK_SIDE.toFloat() / max(width, height))
    val checkedWidth = max(1, (width * scale).roundToInt())
    val checkedHeight = max(1, (height * scale).roundToInt())
    return BrushMask.render(strokes, checkedWidth, checkedHeight).any { it.toInt() != 0 }
}

/** The Erase tool's brush: what is brushed so far, whether the next stroke takes off, and the size. */
private data class Brush(val strokes: List<BrushStroke> = emptyList(), val eraser: Boolean = false, val radius: Float = EraseUi.DEFAULT_RADIUS)

/** What undo and redo restore, and what counts as an edit: not the name, playhead or selection. */
private data class Content(val timeline: Timeline, val assets: List<MediaAsset>, val canvas: Canvas, val photo: PhotoEdit)

private val ProjectDocument.content: Content get() = Content(timeline, assets, canvas, photo)

/**
 * [target]'s timeline, media, canvas and photo edits with this document's name, playhead and
 * zoom. The selection is [target]'s, when its clip exists there.
 */
private fun ProjectDocument.withContentOf(target: ProjectDocument): ProjectDocument {
    val restored = copy(timeline = target.timeline, assets = target.assets, canvas = target.canvas, photo = target.photo)
    val selection = target.editorState.selectedClipId?.takeIf { id -> target.timeline.trackOf(id) != null }
    return restored.withEditorState(
        editorState.copy(selectedClipId = selection, playheadUs = editorState.playheadUs.coerceIn(0, restored.durationUs)),
    )
}

/** This document with item [itemId] selected, or this same document when nothing was edited. */
private fun ProjectDocument.selecting(itemId: String): ProjectDocument =
    if (timeline.trackOf(itemId) == null) this else withEditorState(editorState.copy(selectedClipId = itemId))

private fun offlineIds(document: ProjectDocument, readable: Map<String, Boolean>): Set<String> =
    document.assets.filter { readable[it.uri] == false }.mapTo(mutableSetOf()) { it.id }

/** The media of the main clips smart crop frames, one for each clip: videos and photos long enough to follow. */
private fun framedAssets(document: ProjectDocument): List<MediaAsset> =
    document.timeline.mainTrack?.clips.orEmpty().mapNotNull { clip ->
        document.asset(clip.assetId)?.takeIf { it.isVisual && clip.durationUs >= FaceFinder.MIN_FOLLOWED_CLIP_US }
    }

/**
 * The frame quick smart crop turns to: upright for a first clip that shows wide or square, wide for
 * one that shows upright; null while its size is not known.
 */
private fun otherOrientation(document: ProjectDocument): AspectRatio? {
    val (clip, asset) = document.timeline.mainTrack?.clips.orEmpty().firstNotNullOfOrNull { clip ->
        document.asset(clip.assetId)?.takeIf { it.isVisual && it.displayWidth > 0 && it.displayHeight > 0 }?.let { clip to it }
    } ?: return null
    val shown = clip.transform.shownAspect(asset.displayWidth, asset.displayHeight)
    return if (shown < 1f - SQUARE_TOLERANCE) AspectRatio.Landscape16x9 else AspectRatio.Portrait9x16
}

/** How far from 1:1 a picture can be and still count as square. */
private const val SQUARE_TOLERANCE = 0.02f

/**
 * The item Split cuts: the selected one, else the main clip playing alone at the playhead (not two
 * clips in a transition), if its media is online and it can be cut there.
 */
private fun splitTarget(document: ProjectDocument, offline: Set<String>): String? {
    val playheadUs = document.editorState.playheadUs
    val timeline = document.timeline
    val itemId = document.editorState.selectedClipId?.takeIf { timeline.trackOf(it) != null }
        ?: timeline.mainClipAt(playheadUs)?.id
        ?: return null
    val clip = timeline.clips.firstOrNull { it.id == itemId }
    if (clip != null && clip.assetId in offline) return null
    return itemId.takeIf { document.canSplitItem(it, playheadUs) }
}

/** The selected main video whose frame at the playhead Freeze can hold; null when it cannot. */
private fun freezeTarget(document: ProjectDocument, offline: Set<String>): String? {
    val clipId = document.editorState.selectedClipId ?: return null
    val clip = document.timeline.mainTrack?.clips?.firstOrNull { it.id == clipId } ?: return null
    if (clip.assetId in offline) return null
    return clipId.takeIf { document.canFreeze(it, document.editorState.playheadUs) }
}

/** The selected main video Scenes can look through: online, and at least [MIN_SCENES_CLIP_US] long. */
private fun scenesTarget(document: ProjectDocument, offline: Set<String>): String? {
    val clipId = document.editorState.selectedClipId ?: return null
    val clip = document.timeline.mainTrack?.clips?.firstOrNull { it.id == clipId } ?: return null
    val asset = document.asset(clip.assetId) ?: return null
    if (asset.kind != MediaKind.VIDEO || asset.id in offline) return null
    return clipId.takeIf { clip.durationUs >= MIN_SCENES_CLIP_US }
}

/**
 * The selected video Reverse can render backwards (its media can be opened) or put back as it was
 * (always); never while the playhead is inside a transition into or out of it.
 */
private fun reverseTarget(document: ProjectDocument, offline: Set<String>): String? {
    val clipId = document.editorState.selectedClipId ?: return null
    if (!document.canReverse(clipId)) return null
    val clip = document.timeline.clips.first { it.id == clipId }
    if (clip.reversedFrom == null && clip.assetId in offline) return null
    val main = document.timeline.mainTrack ?: return clipId
    val index = main.clips.indexOfFirst { it.id == clipId }
    val playheadUs = document.editorState.playheadUs
    val inTransition = index >= 0 && playheadUs >= clip.startUs && playheadUs < clip.endUs && playheadUs !in main.ownPart(index)
    return clipId.takeUnless { inTransition }
}

/** This project's photo text [id], or null. */
private fun ProjectDocument.photoTextOf(id: String): PhotoText? = photo.texts.firstOrNull { it.id == id }

/** A photo text as the Text panel edits it: a title whose time does not count. */
private fun PhotoText.asTitle() = TextClip(id, startUs = 0, durationUs = TextClip.DEFAULT_US, text = text, style = style, placement = placement)

/**
 * The photo editor for [document], a photo project; the photo is drawn only while it can be
 * opened. [selectedId] is the picked layer or text. A text whose font has not loaded is left off
 * the canvas until it has, so it never shows in another font meanwhile.
 */
private fun photoEditorOf(
    document: ProjectDocument,
    offline: Set<String>,
    selectedId: String?,
    looks: PhotoTextLooks,
    drafted: PhotoEdit?,
    uriOf: (String) -> String,
): PhotoEditorUi {
    val base = document.basePhoto
    // The canvas draws a slider's draft; the edit stays as saved.
    val drawn = if (drafted == null) document else document.copy(photo = drafted)
    val spec = if (base == null || base.id in offline) null else PhotoSpec.of(drawn, uriOf)
    return PhotoEditorUi(
        spec = spec?.copy(texts = spec.texts.filter { it.style.fontId in looks.warmFonts }),
        edit = document.photo,
        selectedLayerId = selectedId?.takeIf { id -> document.photo.layers.any { it.id == id } },
        layers = document.photo.layers.mapNotNull { layer ->
            document.asset(layer.assetId)?.let { LayerUi(layer, it, offline = it.id in offline) }
        },
        selectedTextId = selectedId?.takeIf { id -> document.photoTextOf(id) != null },
        textBoxes = looks.boxes,
    )
}

/** [document]'s cut-out for the Cut out panel, with the name of the photo behind its subject. */
private fun cutoutUiOf(document: ProjectDocument): CutoutUi? {
    if (document.type != ProjectType.PHOTO) return null
    val cutout = document.photo.cutout ?: return null
    return CutoutUi(cutout, backgroundName = cutout.backgroundPhotoId?.let { document.asset(it)?.displayName })
}

/** A photo of the person's, not a picture the app draws or one already cut out: one with a background to cut away. */
internal val MediaAsset.canBeCutOut: Boolean
    get() = kind == MediaKind.IMAGE && !OwnedMedia.isArt(uri) && !OwnedMedia.isCutoutFile(uri)

/** A Cut out or Retouch slider's draft: shown on the canvas while what is saved is still what it was dragged from. */
private sealed interface PhotoDraft {
    /** [photo] with the draft drawn in, or null once what it was dragged from has changed (saved, undone). */
    fun over(photo: PhotoEdit): PhotoEdit?

    data class Cutout(val from: PhotoCutout, val shown: PhotoCutout) : PhotoDraft {
        override fun over(photo: PhotoEdit) = if (photo.cutout == from) photo.copy(cutout = shown) else null
    }

    data class Retouch(val from: PhotoRetouch, val shown: PhotoRetouch) : PhotoDraft {
        override fun over(photo: PhotoEdit) = if (photo.retouch == from) photo.copy(retouch = shown) else null
    }
}

/** This retouch at these strengths, each kept within 0..1. */
private fun PhotoRetouch.strengths(smooth: Float, even: Float, eyes: Float, teeth: Float) = copy(
    smooth = smooth.coerceIn(0f, 1f),
    even = even.coerceIn(0f, 1f),
    eyes = eyes.coerceIn(0f, 1f),
    teeth = teeth.coerceIn(0f, 1f),
)

private fun allFinite(vararg values: Float) = values.all { it.isFinite() }

/** What a photo's texts are measured from: the frame they are drawn for, each text's words, look and size, and the fonts on offer. */
private data class TextMeasures(val frame: PixelSize, val texts: List<MeasuredText>, val fontIds: List<String>)

private data class MeasuredText(val id: String, val words: String, val style: TextStyle, val scale: Float)

/** A photo's texts as measured: the fonts loaded for them, and each one's drawn size by id. */
private data class PhotoTextLooks(val warmFonts: Set<String> = emptySet(), val boxes: Map<String, TextBox> = emptyMap())

/** What [document]'s texts are measured from, at a frame [TEXT_MEASURE_LONG_SIDE] pixels long; null with no text to measure. */
private fun textMeasuresOf(document: ProjectDocument, userFonts: List<UserFont>): TextMeasures? {
    // Only the frame's size and the texts are measured, so the pictures' URIs are left as they are.
    val spec = PhotoSpec.of(document)?.takeIf { it.texts.isNotEmpty() } ?: return null
    if (spec.base.storedSize.width <= 0 || spec.base.storedSize.height <= 0) return null
    val cropped = PhotoGeometry.croppedSize(spec.base, spec.transform)
    val shrink = TEXT_MEASURE_LONG_SIDE.toFloat() / max(cropped.width, cropped.height).coerceAtLeast(1)
    val frame = PixelSize(max(1, (cropped.width * shrink).roundToInt()), max(1, (cropped.height * shrink).roundToInt()))
    return TextMeasures(frame, spec.texts.map { MeasuredText(it.id, it.text, it.style, it.placement.scale) }, userFonts.map { it.id })
}

/** Texts are measured on a frame this long: sizes are shares of the frame, so any size gives them. */
private const val TEXT_MEASURE_LONG_SIDE = 1080

private fun MediaAsset.toPhotoUi(offline: Boolean) = PhotoUi(
    assetId = id,
    uri = uri,
    displayName = displayName,
    width = displayWidth,
    height = displayHeight,
    rotationDegrees = rotationDegrees,
    sizeBytes = sizeBytes,
    dateTakenMillis = dateTakenMillis,
    offline = offline,
)

/** The ids of the clips on the overlay lanes, lane by lane. */
private fun ProjectDocument.overlayIds(): List<String> =
    timeline.tracks.filter { it.kind == TrackKind.OVERLAY }.flatMap { track -> track.clips.map { it.id } }

/** The playhead held to item [itemId], a clip or a title: where its placement is read and set. Null when there is no such item. */
private fun ProjectDocument.placementTimeOf(itemId: String): Long? {
    val clip = timeline.clips.firstOrNull { it.id == itemId }
    val span = clip?.let { it.startUs..it.endUs } ?: titleOf(itemId)?.let { it.startUs..it.endUs } ?: return null
    return editorState.playheadUs.coerceIn(span)
}
