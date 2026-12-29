package com.frameflow.studio.feature.editor

import android.content.ActivityNotFoundException
import android.content.ContentResolver
import android.content.res.Resources
import android.graphics.Bitmap
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.media3.common.Player
import com.frameflow.studio.core.ai.cloud.photo.BrushPoint
import com.frameflow.studio.core.ai.engine.AiFailure
import com.frameflow.studio.core.data.fonts.FontImport
import com.frameflow.studio.core.data.fonts.FontLibrary
import com.frameflow.studio.core.data.looks.LookLibrary
import com.frameflow.studio.core.data.project.SaveState
import com.frameflow.studio.core.data.templates.TemplateStore
import com.frameflow.studio.core.designsystem.component.FfButton
import com.frameflow.studio.core.designsystem.component.FfButtonStyle
import com.frameflow.studio.core.designsystem.component.FfDivider
import com.frameflow.studio.core.designsystem.component.FfEmptyState
import com.frameflow.studio.core.designsystem.component.FfIconButton
import com.frameflow.studio.core.designsystem.component.FfSnackbarHost
import com.frameflow.studio.core.designsystem.component.FfSpinner
import com.frameflow.studio.core.designsystem.component.FfTopBar
import com.frameflow.studio.core.designsystem.icon.FfIcon
import com.frameflow.studio.core.designsystem.icon.FfIconImage
import com.frameflow.studio.core.designsystem.icon.FfIcons
import com.frameflow.studio.core.designsystem.theme.FrameflowTheme
import com.frameflow.studio.core.media.art.Backdrop
import com.frameflow.studio.core.media.art.FrameArt
import com.frameflow.studio.core.media.art.StickerArt
import com.frameflow.studio.core.media.audio.Sound
import com.frameflow.studio.core.media.color.InvalidLutException
import com.frameflow.studio.core.media.edit.FreezeException
import com.frameflow.studio.core.media.edit.ReverseException
import com.frameflow.studio.core.media.photo.PhotoPreview
import com.frameflow.studio.core.model.AspectRatio
import com.frameflow.studio.core.model.CaptionStyle
import com.frameflow.studio.core.model.ChromaKey
import com.frameflow.studio.core.model.ClipTransform
import com.frameflow.studio.core.model.ColorGrade
import com.frameflow.studio.core.model.CutoutBackground
import com.frameflow.studio.core.model.Easing
import com.frameflow.studio.core.model.EffectChoice
import com.frameflow.studio.core.model.ImageLayer
import com.frameflow.studio.core.model.LayerMask
import com.frameflow.studio.core.model.LayerPlacement
import com.frameflow.studio.core.model.MAX_EFFECTS
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.Perspective
import com.frameflow.studio.core.model.PhotoBorder
import com.frameflow.studio.core.model.PhotoText
import com.frameflow.studio.core.model.ProjectType
import com.frameflow.studio.core.model.ShapeKind
import com.frameflow.studio.core.model.Srt
import com.frameflow.studio.core.model.TextClip
import com.frameflow.studio.core.model.TrackKind
import com.frameflow.studio.core.model.Transition
import com.frameflow.studio.core.model.TrimEdge
import com.frameflow.studio.core.model.ai.HearWith
import com.frameflow.studio.core.model.maxTracks
import com.frameflow.studio.core.ui.cloud.ConsentDialog
import com.frameflow.studio.core.ui.cloud.cloudErrorText
import com.frameflow.studio.core.ui.voice.openVoiceSettings
import com.frameflow.studio.feature.editor.captions.AutoCaptionsSheet
import com.frameflow.studio.feature.editor.captions.CaptionImportDialog
import com.frameflow.studio.feature.editor.crop.CropEditor
import com.frameflow.studio.feature.editor.keyframes.KeyframeControls
import com.frameflow.studio.feature.editor.overlay.OverlayStageLayer
import com.frameflow.studio.feature.editor.photo.CompareButton
import com.frameflow.studio.feature.editor.photo.PhotoEditor
import com.frameflow.studio.feature.editor.text.TextStageOverlay
import com.frameflow.studio.feature.editor.text.TextTab
import com.frameflow.studio.feature.editor.timeline.TimelineView
import com.frameflow.studio.feature.editor.transform.TransformStage
import com.frameflow.studio.feature.editor.work.WorkDialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.frameflow.studio.core.ui.R as CoreUiR

/** The project workspace, bound to its [EditorViewModel]. */
@Composable
internal fun EditorScreen(
    viewModel: EditorViewModel,
    onBack: () -> Unit,
    onAddMedia: () -> Unit,
    onRelink: (assetId: String, kind: MediaKind) -> Unit,
    onAddLayers: () -> Unit,
    onExport: () -> Unit,
    onPickMusic: (relinkAssetId: String?) -> Unit,
    onAddOverlay: (atUs: Long) -> Unit,
    onReplaceClip: (projectId: String, clipId: String) -> Unit,
    onPickCutoutPhoto: (projectId: String) -> Unit,
    onOpenAiProviders: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val preview by viewModel.previewPlayer.collectAsStateWithLifecycle()
    // The preview makes a new player when the picture layers change; the surface follows it.
    val player by (preview?.player ?: NoPlayer).collectAsStateWithLifecycle()
    val photoPreview by viewModel.photoPreview.collectAsStateWithLifecycle()
    val erasePicture by viewModel.erasePicture.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val resources = LocalResources.current
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    LifecycleStartEffect(viewModel) {
        viewModel.onStart()
        onStopOrDispose { viewModel.onStop() }
    }

    val addOverlay by rememberUpdatedState(onAddOverlay)
    val replaceClip by rememberUpdatedState(onReplaceClip)
    val pickCutoutPhoto by rememberUpdatedState(onPickCutoutPhoto)
    LaunchedEffect(viewModel, lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            viewModel.effects.collect { effect ->
                // A newer message replaces the one showing, so Undo always means the latest removal.
                snackbar.currentSnackbarData?.dismiss()
                launch {
                    when (effect) {
                        is EditorEffect.ItemRemoved -> {
                            val result = snackbar.showSnackbar(
                                message = resources.getString(effect.kind.removedMessage),
                                actionLabel = resources.getString(R.string.editor_undo),
                                duration = SnackbarDuration.Short,
                            )
                            if (result == SnackbarResult.ActionPerformed) viewModel.undo()
                        }
                        // Android's voice settings are where an offline voice is added.
                        is EditorEffect.ShowMessage -> if (effect.message == EditorMessage.NoVoice) {
                            val result = snackbar.showSnackbar(
                                message = effect.message.text(resources),
                                actionLabel = resources.getString(R.string.editor_voice_settings),
                                duration = SnackbarDuration.Long,
                            )
                            if (result == SnackbarResult.ActionPerformed) openVoiceSettings(context)
                        } else {
                            snackbar.showSnackbar(effect.message.text(resources))
                        }
                        is EditorEffect.AddOverlay -> addOverlay(effect.atUs)
                        is EditorEffect.ReplaceClip -> replaceClip(effect.projectId, effect.clipId)
                        is EditorEffect.PickCutoutPhoto -> pickCutoutPhoto(effect.projectId)
                    }
                }
            }
        }
    }

    val scope = rememberCoroutineScope()
    val resolver = LocalContext.current.contentResolver
    val lutPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch { viewModel.importLut(uri.toString(), displayNameOf(resolver, uri)) }
    }
    val pickLut = {
        try {
            // A .cube file has no type of its own that file apps agree on, so any file can be picked.
            lutPicker.launch(arrayOf("*/*"))
        } catch (_: ActivityNotFoundException) {
            scope.launch { snackbar.showSnackbar(resources.getString(R.string.editor_no_file_app)) }
        }
    }
    val fontPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch { viewModel.importFont(uri.toString(), displayNameOf(resolver, uri)) }
    }
    val pickFont = {
        try {
            // File apps type fonts in many ways, or not at all; the font library reads the file to decide.
            fontPicker.launch(arrayOf("*/*"))
        } catch (_: ActivityNotFoundException) {
            scope.launch { snackbar.showSnackbar(resources.getString(R.string.editor_no_file_app)) }
        }
    }

    val srtPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.importSrtFrom(uri.toString())
    }
    val pickSrt = {
        try {
            // File apps type subtitle files in many ways, or not at all; the file is read to decide.
            srtPicker.launch(arrayOf("*/*"))
        } catch (_: ActivityNotFoundException) {
            scope.launch { snackbar.showSnackbar(resources.getString(R.string.editor_no_file_app)) }
        }
    }
    val srtSaver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(SRT_MIME_TYPE)) { uri ->
        if (uri != null) viewModel.exportSrtTo(uri.toString())
    }
    val saveSrt = {
        try {
            srtSaver.launch(srtFileName(viewModel.uiState.value.name))
        } catch (_: ActivityNotFoundException) {
            scope.launch { snackbar.showSnackbar(resources.getString(R.string.editor_no_file_app)) }
        }
    }

    val back by rememberUpdatedState(onBack)
    val addMedia by rememberUpdatedState(onAddMedia)
    val relink by rememberUpdatedState(onRelink)
    val addLayers by rememberUpdatedState(onAddLayers)
    val exportProject by rememberUpdatedState(onExport)
    val pickMusic by rememberUpdatedState(onPickMusic)
    val pick by rememberUpdatedState(pickLut)
    val pickFontFile by rememberUpdatedState(pickFont)
    val pickSrtFile by rememberUpdatedState(pickSrt)
    val saveSrtFile by rememberUpdatedState(saveSrt)
    val openAiProviders by rememberUpdatedState(onOpenAiProviders)
    val actions = remember(viewModel) {
        ViewModelActions(
            viewModel,
            onBack = { back() },
            onAddMedia = { addMedia() },
            onRelink = { id, kind -> relink(id, kind) },
            onAddLayers = { addLayers() },
            onPickLut = { pick() },
            onExport = { exportProject() },
            onPickMusic = { pickMusic(it) },
            onPickFont = { pickFontFile() },
            onPickSrt = { pickSrtFile() },
            onSaveSrt = { saveSrtFile() },
            onOpenAiProviders = { openAiProviders() },
        )
    }
    EditorContent(
        state = state,
        player = player,
        snackbar = snackbar,
        actions = actions,
        photoPreview = photoPreview,
        erasePicture = erasePicture,
    )
}

/** What the surface shows before there is a preview: nothing. */
private val NoPlayer: StateFlow<Player?> = MutableStateFlow(null)

/** Everything the workspace can ask for: edits go to the view model, Back and the gallery to navigation. */
internal interface EditorActions {
    fun back()
    fun rename(name: String)
    fun retrySave()
    fun dismissRecovered()
    fun togglePlay()
    fun scrubTo(positionUs: Long)
    fun endScrub()
    fun stepFrame(direction: Int)

    /** False, and nothing moves, when [text] is not a time. */
    fun goTo(text: String): Boolean
    fun selectClip(clipId: String?)
    fun openTool(tool: EditorTool?)
    fun split()
    fun trim(clipId: String, edge: TrimEdge, deltaUs: Long)
    fun duplicate(clipId: String)
    fun move(clipId: String, toIndex: Int)

    /** Moves a lane item to [startUs], onto lane [trackId] when it is of the item's kind and has room. */
    fun moveItem(itemId: String, startUs: Long, trackId: String?)

    /** Moves an edge of a lane item by [deltaUs] of timeline, as far as its neighbours and source allow. */
    fun trimItem(itemId: String, edge: TrimEdge, deltaUs: Long)
    fun setSpeed(clipId: String, speed: Float)
    fun setVolume(clipId: String, volume: Float)

    /** How long a clip with sound fades in and out. */
    fun setFades(clipId: String, fadeInUs: Long, fadeOutUs: Long)

    /** Moves a main video's sound onto a sound lane. */
    fun extractAudio(clipId: String)

    /** Asks the music picker for a sound file to add at the playhead. */
    fun addMusic()
    fun addSound(sound: Sound)

    /** Plays [sound] in the Sounds panel, or stops it when it is the one playing. */
    fun previewSound(sound: Sound)
    fun startRecording(reduceNoise: Boolean)
    fun stopRecording()
    fun cancelRecording()
    fun setPhotoDuration(clipId: String, durationUs: Long)
    fun setAspect(ratio: AspectRatio)
    fun setTransform(clipId: String, transform: ClipTransform)
    fun removeClip(clipId: String)

    /** Mutes the main or a sound lane, or hides any other, when [off]. */
    fun setTrackOff(trackId: String, off: Boolean)
    fun undo()
    fun redo()
    fun setTimelineZoom(dpPerSecond: Float)
    fun addMedia()

    /** Asks the gallery for a photo or video to put over the picture at the playhead. */
    fun addOverlay()
    fun relink(assetId: String, kind: MediaKind)

    /** Asks the gallery for a photo or video to put in place of the selected main clip's media. */
    fun replaceClip()

    /** Opens the Save as template dialog. */
    fun openSaveAsTemplate()
    fun dismissSaveAsTemplate()

    /** Saves the project to My templates as [name]. */
    fun saveAsTemplate(name: String)

    /**
     * Stickers, shapes and frames go over the picture at the playhead (see [EditorViewModel.addSticker]);
     * backgrounds are cards on the main track, and the canvas colour is behind every clip.
     */
    fun addSticker(sticker: StickerArt)

    fun addShape(kind: ShapeKind)

    fun setShapeColor(argb: Int)

    fun setShapeFilled(filled: Boolean)

    fun addFrame(frame: FrameArt)

    fun addBackground(backdrop: Backdrop)

    fun setCanvasColor(argb: Long)
    fun openHistory()
    fun restoreVersion(fileName: String)
    fun setPhotoTransform(transform: ClipTransform)
    fun setPhotoGrade(grade: ColorGrade)
    fun setClipGrade(clipId: String, grade: ColorGrade)
    fun updateLayer(layer: ImageLayer)
    fun moveLayer(layerId: String, toIndex: Int)
    fun removeLayer(layerId: String)
    fun selectLayer(layerId: String?)

    /** Asks the gallery for photos to put over a photo project's photo. */
    fun addLayers()

    /** Puts a text in the middle of the photo, picks it and opens the Text panel on it. */
    fun addPhotoText()

    /** Picks photo text [id], or none; with the Text panel open, the panel takes it up. */
    fun selectPhotoText(id: String?)

    /** The words of photo text [id] as typed; blank words are left out until they come back or the panel closes. */
    fun typePhotoText(id: String, words: String)

    /** A photo text's look or place as one undo step; its words stay as typed. */
    fun updatePhotoText(text: PhotoText)

    /** Moves photo text [id] to [toIndex] among the texts, 0 at the bottom. */
    fun movePhotoText(id: String, toIndex: Int)
    fun removePhotoText(id: String)

    /** The photo's border, or none. */
    fun setPhotoBorder(border: PhotoBorder?)
    fun setPhotoEffects(effects: List<EffectChoice>)
    fun setPhotoPerspective(perspective: Perspective)

    /** Finds the photo's subject anew, keeping what is behind it. */
    fun findSubject()

    /** What shows behind the cut-out subject; a photo comes from the gallery ([pickCutoutPhoto]). */
    fun setCutoutBackground(background: CutoutBackground)
    fun previewCutout(feather: Float, edge: Float)
    fun commitCutout(feather: Float, edge: Float)
    fun previewCutoutBlur(amount: Float)
    fun pickCutoutPhoto()
    fun removeCutout()

    /** Finds the photo's faces anew, keeping the four strengths. */
    fun findFaces()

    /** Tries the retouch at these strengths as a slider moves; [commitRetouch] keeps them. */
    fun previewRetouch(smooth: Float, even: Float, eyes: Float, teeth: Float)
    fun commitRetouch(smooth: Float, even: Float, eyes: Float, teeth: Float)
    fun removeRetouch()

    /** Adds a stroke through these points (fractions of the upright photo) to the Erase brush. */
    fun addBrushStroke(points: List<BrushPoint>)

    /** Whether the next Erase strokes take the brush off. */
    fun setEraser(on: Boolean)

    /** The Erase brush's radius, a fraction of the photo's long side. */
    fun setBrushSize(radius: Float)

    /** Takes every Erase stroke off. */
    fun clearBrush()

    /** Sends what is brushed to be erased. */
    fun removeBrushed()

    /** Upscale's factor: 2 or 4. */
    fun setUpscaleFactor(factor: Int)

    /** Sends the photo to be upscaled. */
    fun upscalePhoto()

    /** What the person says the photo shows, for Enhance. */
    fun setEnhanceDescription(text: String)

    /** Sends the photo to be enhanced. */
    fun enhancePhoto()

    /** Cuts the background away from photo layer [layerId]'s picture. */
    fun cutOutLayer(layerId: String)

    /** Cuts the background away from photo overlay [clipId]'s picture. */
    fun cutOutOverlay(clipId: String)

    /** Asks for a `.cube` file to import as a look. */
    fun importLut()

    /** Opens the Export screen for this project. */
    fun export()
    fun savePreset(name: String)
    fun renameLut(id: String, name: String)
    fun deleteLut(id: String)
    fun renamePreset(id: String, name: String)
    fun deletePreset(id: String)

    /** Adds a title at the playhead and opens its panel. */
    fun addText()

    /** The words of title [id] as typed. */
    fun typeText(id: String, text: String)

    /** A title's look, place or motion, as one undo step. */
    fun updateText(text: TextClip)

    /** Shows a title on the stage as a slider being dragged would make it; null shows it as it is. */
    fun previewText(text: TextClip?)
    fun setTextTab(tab: TextTab)

    /** Item [id] (a title, an overlay, or the main clip under Transform) starts to follow the fingers on the stage, until [setPlacement]. */
    fun moveItemStart(id: String)

    /** Where an item sits at the playhead, as one undo step; it ends a move on the stage. */
    fun setPlacement(itemId: String, placement: LayerPlacement)

    /** Adds a keyframe to the selected item at the playhead, or takes away the one there. */
    fun toggleKeyframe()

    /** How the motion eases on from the selected item's keyframe at the playhead. */
    fun setKeyframeEasing(easing: Easing)

    /** An overlay's opacity at the playhead, from 0 to 1. */
    fun setOpacity(id: String, opacity: Float)

    /** An overlay's chroma key; null takes it away. */
    fun setChromaKey(id: String, key: ChromaKey?)

    /** An overlay's mask; null takes it away. */
    fun setMask(id: String, mask: LayerMask?)

    /** Takes the Chroma key panel's eyedropper out, or puts it away. */
    fun pickKeyColour(on: Boolean)

    /** The eyedropper's tap at point (u, v) of the overlay's picture, in fractions of it. */
    fun pickKeyColourAt(u: Float, v: Float)

    /** A main clip's or overlay's effects, in the order they apply. */
    fun setEffects(id: String, effects: List<EffectChoice>)

    /** An effect was tapped on a clip that holds as many as it can. */
    fun effectsFull()

    /** Holds the selected main video's frame at the playhead. */
    fun freeze()

    /** Renders the selected video backwards, or puts a reversed one back. */
    fun reverse()

    /** Splits the selected video at its scene changes. */
    fun findScenes()

    /** Makes every main clip fill the frame, following the faces in it. */
    fun smartCrop()

    /** Opens the Auto captions sheet. */
    fun openAutoCaptions()

    /** Chooses the language Auto captions listens in; null lets Groq tell it itself. */
    fun chooseCaptionLanguage(tag: String?)

    /** Chooses where Auto captions hears the sound: on this phone, or by Groq. */
    fun chooseHearWith(choice: HearWith)

    /** Allows sending to the provider the editor asked about, and starts the job waiting for it. */
    fun allowCloud()

    /** Does not allow sending: nothing is sent. */
    fun refuseCloud()

    /** Opens Settings › AI providers, to add a key. */
    fun openAiProviders()

    /** Downloads a language's speech model for Auto captions. */
    fun downloadCaptionLanguage(tag: String)

    /** Whether Auto captions replaces the captions already there. */
    fun setReplaceCaptions(replace: Boolean)

    /** Listens and puts the words heard on the caption track. */
    fun startAutoCaptions()

    /** Closes the Auto captions sheet. */
    fun closeAutoCaptions()

    /** Speaks a voiceover's words to hear them; nothing is added. */
    fun previewVoiceover(text: String, voiceId: String, speed: Float, pitch: Float)

    /** Stops the voiceover being heard. */
    fun stopVoiceover()

    /** Makes a voiceover of the words and puts it at the playhead. */
    fun addVoiceover(text: String, voiceId: String, speed: Float, pitch: Float)

    /** Stops the work that can be stopped: a reverse, finding scenes or a subject. */
    fun cancelWork()

    /** Asks for a font file to add to the user's fonts. */
    fun importFont()
    fun deleteFont(id: String)

    /** Adds a cue at the playhead and selects it. */
    fun addCaption()

    /** Selects cue [id] and goes to it. */
    fun selectCaption(id: String)

    /** The words of cue [id], once typed. */
    fun setCaptionText(id: String, text: String)

    /** Moves the start of cue [id] to the playhead. */
    fun setCaptionStart(id: String)

    /** Moves the end of cue [id] to the playhead. */
    fun setCaptionEnd(id: String)
    fun deleteCaption(id: String)

    /** Moves every cue by [deltaUs]. */
    fun shiftCaptions(deltaUs: Long)

    /** How every cue looks, as one undo step. */
    fun setCaptionStyle(style: CaptionStyle)

    /** Asks for an SRT file to import. */
    fun importSrt()

    /** Asks where to save the captions as an SRT file. */
    fun exportSrt()

    /** Replace (true) or Add (false) for the file being imported; null imports nothing. */
    fun answerCaptionImport(replace: Boolean?)

    /** Opens the transition at the boundary before main clip [clipId], from its marker. */
    fun openTransition(clipId: String)

    /** The transition into main clip [clipId]; null makes the boundary a cut. */
    fun setTransition(clipId: String, transition: Transition?)

    /** [transition] at every boundary between main clips, as one undo step. */
    fun applyTransitionToAll(transition: Transition?)

    /** Plays the boundary before main clip [clipId] through its transition, then pauses. */
    fun previewTransition(clipId: String)
}

private class ViewModelActions(
    private val viewModel: EditorViewModel,
    private val onBack: () -> Unit,
    private val onAddMedia: () -> Unit,
    private val onRelink: (assetId: String, kind: MediaKind) -> Unit,
    private val onAddLayers: () -> Unit,
    private val onPickLut: () -> Unit,
    private val onExport: () -> Unit,
    private val onPickMusic: (relinkAssetId: String?) -> Unit,
    private val onPickFont: () -> Unit,
    private val onPickSrt: () -> Unit,
    private val onSaveSrt: () -> Unit,
    private val onOpenAiProviders: () -> Unit,
) : EditorActions {
    override fun addLayers() {
        viewModel.onAddLayers()
        onAddLayers()
    }
    override fun importLut() = onPickLut()
    override fun export() = onExport()
    override fun savePreset(name: String) = viewModel.savePreset(name)
    override fun renameLut(id: String, name: String) = viewModel.renameLut(id, name)
    override fun deleteLut(id: String) = viewModel.deleteLut(id)
    override fun renamePreset(id: String, name: String) = viewModel.renamePreset(id, name)
    override fun deletePreset(id: String) = viewModel.deletePreset(id)
    override fun back() = onBack()
    override fun rename(name: String) = viewModel.rename(name)
    override fun retrySave() = viewModel.retrySave()
    override fun dismissRecovered() = viewModel.dismissRecovered()
    override fun togglePlay() = viewModel.togglePlay()
    override fun scrubTo(positionUs: Long) = viewModel.scrubTo(positionUs)
    override fun endScrub() = viewModel.endScrub()
    override fun stepFrame(direction: Int) = viewModel.stepFrame(direction)
    override fun goTo(text: String): Boolean = viewModel.goTo(text)
    override fun selectClip(clipId: String?) = viewModel.selectClip(clipId)
    override fun openTool(tool: EditorTool?) = viewModel.openTool(tool)
    override fun split() = viewModel.split()
    override fun trim(clipId: String, edge: TrimEdge, deltaUs: Long) = viewModel.trim(clipId, edge, deltaUs)
    override fun duplicate(clipId: String) = viewModel.duplicate(clipId)
    override fun move(clipId: String, toIndex: Int) = viewModel.move(clipId, toIndex)
    override fun moveItem(itemId: String, startUs: Long, trackId: String?) = viewModel.moveItem(itemId, startUs, trackId)
    override fun trimItem(itemId: String, edge: TrimEdge, deltaUs: Long) = viewModel.trimItem(itemId, edge, deltaUs)
    override fun setSpeed(clipId: String, speed: Float) = viewModel.setSpeed(clipId, speed)
    override fun setVolume(clipId: String, volume: Float) = viewModel.setVolume(clipId, volume)
    override fun setFades(clipId: String, fadeInUs: Long, fadeOutUs: Long) = viewModel.setFades(clipId, fadeInUs, fadeOutUs)
    override fun extractAudio(clipId: String) = viewModel.extractAudio(clipId)
    override fun addMusic() = onPickMusic(null)
    override fun addSound(sound: Sound) = viewModel.addSound(sound)
    override fun previewSound(sound: Sound) = viewModel.previewSound(sound)
    override fun startRecording(reduceNoise: Boolean) = viewModel.startRecording(reduceNoise)
    override fun stopRecording() = viewModel.stopRecording()
    override fun cancelRecording() = viewModel.cancelRecording()
    override fun setPhotoDuration(clipId: String, durationUs: Long) = viewModel.setPhotoDuration(clipId, durationUs)
    override fun setAspect(ratio: AspectRatio) = viewModel.setAspect(ratio)
    override fun setTransform(clipId: String, transform: ClipTransform) = viewModel.setTransform(clipId, transform)
    override fun removeClip(clipId: String) = viewModel.removeClip(clipId)
    override fun setTrackOff(trackId: String, off: Boolean) = viewModel.setTrackOff(trackId, off)
    override fun undo() = viewModel.undo()
    override fun redo() = viewModel.redo()
    override fun setTimelineZoom(dpPerSecond: Float) = viewModel.setTimelineZoom(dpPerSecond)
    override fun addMedia() = onAddMedia()

    override fun addOverlay() = viewModel.addOverlay()
    // Missing sound is found again in the music picker; pictures in the gallery.
    override fun relink(assetId: String, kind: MediaKind) = if (kind == MediaKind.AUDIO) onPickMusic(assetId) else onRelink(assetId, kind)
    override fun openHistory() = viewModel.loadHistory()
    override fun replaceClip() = viewModel.replaceClip()
    override fun openSaveAsTemplate() = viewModel.openSaveAsTemplate()
    override fun dismissSaveAsTemplate() = viewModel.dismissSaveAsTemplate()
    override fun saveAsTemplate(name: String) = viewModel.saveAsTemplate(name)
    override fun addSticker(sticker: StickerArt) = viewModel.addSticker(sticker)
    override fun addShape(kind: ShapeKind) = viewModel.addShape(kind)
    override fun setShapeColor(argb: Int) = viewModel.setShapeColor(argb)
    override fun setShapeFilled(filled: Boolean) = viewModel.setShapeFilled(filled)
    override fun addFrame(frame: FrameArt) = viewModel.addFrame(frame)
    override fun addBackground(backdrop: Backdrop) = viewModel.addBackground(backdrop)
    override fun setCanvasColor(argb: Long) = viewModel.setCanvasColor(argb)
    override fun restoreVersion(fileName: String) = viewModel.restoreVersion(fileName)
    override fun setPhotoTransform(transform: ClipTransform) = viewModel.setPhotoTransform(transform)
    override fun setPhotoGrade(grade: ColorGrade) = viewModel.setPhotoGrade(grade)
    override fun setClipGrade(clipId: String, grade: ColorGrade) = viewModel.setClipGrade(clipId, grade)
    override fun updateLayer(layer: ImageLayer) = viewModel.updateLayer(layer)
    override fun moveLayer(layerId: String, toIndex: Int) = viewModel.moveLayer(layerId, toIndex)
    override fun removeLayer(layerId: String) = viewModel.removeLayer(layerId)
    override fun selectLayer(layerId: String?) = viewModel.selectLayer(layerId)
    override fun addPhotoText() = viewModel.addPhotoText()
    override fun selectPhotoText(id: String?) = viewModel.selectPhotoText(id)
    override fun typePhotoText(id: String, words: String) = viewModel.typePhotoText(id, words)
    override fun updatePhotoText(text: PhotoText) = viewModel.updatePhotoText(text)
    override fun movePhotoText(id: String, toIndex: Int) = viewModel.movePhotoText(id, toIndex)
    override fun removePhotoText(id: String) = viewModel.removePhotoText(id)
    override fun setPhotoBorder(border: PhotoBorder?) = viewModel.setPhotoBorder(border)
    override fun setPhotoEffects(effects: List<EffectChoice>) = viewModel.setPhotoEffects(effects)
    override fun setPhotoPerspective(perspective: Perspective) = viewModel.setPhotoPerspective(perspective)
    override fun findSubject() = viewModel.findSubject()
    override fun setCutoutBackground(background: CutoutBackground) = viewModel.setCutoutBackground(background)
    override fun previewCutout(feather: Float, edge: Float) = viewModel.previewCutout(feather, edge)
    override fun commitCutout(feather: Float, edge: Float) = viewModel.commitCutout(feather, edge)
    override fun previewCutoutBlur(amount: Float) = viewModel.previewCutoutBlur(amount)
    override fun pickCutoutPhoto() = viewModel.pickCutoutPhoto()
    override fun removeCutout() = viewModel.removeCutout()
    override fun findFaces() = viewModel.findFaces()
    override fun previewRetouch(smooth: Float, even: Float, eyes: Float, teeth: Float) = viewModel.previewRetouch(smooth, even, eyes, teeth)
    override fun commitRetouch(smooth: Float, even: Float, eyes: Float, teeth: Float) = viewModel.commitRetouch(smooth, even, eyes, teeth)
    override fun removeRetouch() = viewModel.removeRetouch()
    override fun addBrushStroke(points: List<BrushPoint>) = viewModel.addBrushStroke(points)
    override fun setEraser(on: Boolean) = viewModel.setEraser(on)
    override fun setBrushSize(radius: Float) = viewModel.setBrushSize(radius)
    override fun clearBrush() = viewModel.clearBrush()
    override fun removeBrushed() = viewModel.removeBrushed()
    override fun setUpscaleFactor(factor: Int) = viewModel.setUpscaleFactor(factor)
    override fun upscalePhoto() = viewModel.upscalePhoto()
    override fun setEnhanceDescription(text: String) = viewModel.setEnhanceDescription(text)
    override fun enhancePhoto() = viewModel.enhancePhoto()
    override fun cutOutLayer(layerId: String) = viewModel.cutOutLayer(layerId)
    override fun cutOutOverlay(clipId: String) = viewModel.cutOutOverlay(clipId)
    override fun addText() = viewModel.addText()
    override fun typeText(id: String, text: String) = viewModel.typeText(id, text)
    override fun updateText(text: TextClip) = viewModel.updateText(text)
    override fun previewText(text: TextClip?) = viewModel.previewText(text)
    override fun setTextTab(tab: TextTab) = viewModel.setTextTab(tab)
    override fun moveItemStart(id: String) = viewModel.moveItemStart(id)
    override fun toggleKeyframe() = viewModel.toggleKeyframe()
    override fun setKeyframeEasing(easing: Easing) = viewModel.setKeyframeEasing(easing)
    override fun setPlacement(itemId: String, placement: LayerPlacement) = viewModel.setPlacement(itemId, placement)
    override fun setOpacity(id: String, opacity: Float) = viewModel.setOpacity(id, opacity)
    override fun setChromaKey(id: String, key: ChromaKey?) = viewModel.setChromaKey(id, key)
    override fun setMask(id: String, mask: LayerMask?) = viewModel.setMask(id, mask)
    override fun pickKeyColour(on: Boolean) = viewModel.pickKeyColour(on)
    override fun pickKeyColourAt(u: Float, v: Float) = viewModel.pickKeyColourAt(u, v)
    override fun setEffects(id: String, effects: List<EffectChoice>) = viewModel.setEffects(id, effects)
    override fun effectsFull() = viewModel.effectsFull()
    override fun freeze() = viewModel.freeze()
    override fun reverse() = viewModel.reverse()
    override fun findScenes() = viewModel.findScenes()
    override fun smartCrop() = viewModel.smartCrop()
    override fun openAutoCaptions() = viewModel.openAutoCaptions()
    override fun chooseCaptionLanguage(tag: String?) = viewModel.chooseCaptionLanguage(tag)
    override fun chooseHearWith(choice: HearWith) = viewModel.chooseHearWith(choice)
    override fun allowCloud() = viewModel.allowCloud()
    override fun refuseCloud() = viewModel.refuseCloud()
    override fun openAiProviders() = onOpenAiProviders()
    override fun downloadCaptionLanguage(tag: String) = viewModel.downloadCaptionLanguage(tag)
    override fun setReplaceCaptions(replace: Boolean) = viewModel.setReplaceCaptions(replace)
    override fun startAutoCaptions() = viewModel.startAutoCaptions()
    override fun closeAutoCaptions() = viewModel.closeAutoCaptions()
    override fun previewVoiceover(text: String, voiceId: String, speed: Float, pitch: Float) = viewModel.previewVoiceover(text, voiceId, speed, pitch)
    override fun stopVoiceover() = viewModel.stopVoiceover()
    override fun addVoiceover(text: String, voiceId: String, speed: Float, pitch: Float) = viewModel.addVoiceover(text, voiceId, speed, pitch)

    override fun cancelWork() = viewModel.cancelWork()
    override fun importFont() = onPickFont()
    override fun deleteFont(id: String) = viewModel.deleteFont(id)
    override fun addCaption() = viewModel.addCaption()
    override fun selectCaption(id: String) = viewModel.selectCaption(id)
    override fun setCaptionText(id: String, text: String) = viewModel.setCaptionText(id, text)
    override fun setCaptionStart(id: String) = viewModel.setCaptionStart(id)
    override fun setCaptionEnd(id: String) = viewModel.setCaptionEnd(id)
    override fun deleteCaption(id: String) = viewModel.deleteCaption(id)
    override fun shiftCaptions(deltaUs: Long) = viewModel.shiftCaptions(deltaUs)
    override fun setCaptionStyle(style: CaptionStyle) = viewModel.setCaptionStyle(style)
    override fun importSrt() = onPickSrt()
    override fun exportSrt() = onSaveSrt()
    override fun answerCaptionImport(replace: Boolean?) = viewModel.answerCaptionImport(replace)
    override fun openTransition(clipId: String) = viewModel.openTransition(clipId)
    override fun setTransition(clipId: String, transition: Transition?) = viewModel.setTransition(clipId, transition)
    override fun applyTransitionToAll(transition: Transition?) = viewModel.applyTransitionToAll(transition)
    override fun previewTransition(clipId: String) = viewModel.previewTransition(clipId)
}

/** The type SRT files are saved as. */
private const val SRT_MIME_TYPE = "application/x-subrip"

/** The name offered for the captions file: the project's, without what file names cannot hold. */
internal fun srtFileName(projectName: String): String {
    val base = projectName
        .map { if (it.isISOControl() || it in FILE_NAME_FORBIDDEN) '_' else it }
        .joinToString("")
        .trim()
        .trimStart('.')
        .take(MAX_FILE_BASE_NAME)
        .trim()
    return "${base.ifEmpty { "captions" }}.srt"
}

private const val FILE_NAME_FORBIDDEN = "/\\:*?\"<>|"
private const val MAX_FILE_BASE_NAME = 100

/**
 * The workspace for [state]; [player] is a video project's preview player, [photoPreview] a
 * photo project's picture and [erasePicture] its whole photo upright for Erase, null where there is none.
 */
@Composable
internal fun EditorContent(
    state: EditorUiState,
    player: Player?,
    snackbar: SnackbarHostState,
    actions: EditorActions,
    modifier: Modifier = Modifier,
    photoPreview: PhotoPreview? = null,
    erasePicture: Bitmap? = null,
) {
    var renaming by rememberSaveable { mutableStateOf(false) }
    var historyOpen by rememberSaveable { mutableStateOf(false) }
    var goingToTime by rememberSaveable { mutableStateOf(false) }
    var fullScreenAsked by rememberSaveable { mutableStateOf(false) }
    val ready = state.status == EditorStatus.READY
    val hasPicture = ready && state.type == ProjectType.VIDEO && !state.isEmpty
    // Leaving the picture behind (the project emptied, a version restored) leaves full screen too.
    LaunchedEffect(hasPicture) { if (!hasPicture) fullScreenAsked = false }
    val fullScreen = fullScreenAsked && hasPicture
    // The original shows only while Compare is held, over a photo that can be drawn; Erase shows the original already.
    var comparingAsked by remember { mutableStateOf(false) }
    val canCompare = ready && state.type == ProjectType.PHOTO && state.photo?.offline == false &&
        state.photoEditor?.spec != null && state.tool != EditorTool.CROP && state.tool != EditorTool.ERASE
    val comparing = comparingAsked && canCompare
    BackHandler(enabled = ready && !fullScreen && state.tool != null) { actions.openTool(null) }
    // Back during a voice-over stops it, and keeps it; the editor stays open.
    val recording = state.recording != null
    BackHandler(enabled = recording) { actions.stopRecording() }

    Box(
        modifier
            .fillMaxSize()
            .background(FrameflowTheme.colors.canvas),
    ) {
        Column(Modifier.fillMaxSize()) {
            if (!fullScreen) {
                EditorTopBar(
                    state = state,
                    onBack = if (recording) actions::stopRecording else actions::back,
                    onRename = { renaming = true },
                    onRetrySave = actions::retrySave,
                    onOpenHistory = { historyOpen = true },
                    onSaveAsTemplate = if (state.canSaveAsTemplate) actions::openSaveAsTemplate else null,
                    onUndo = actions::undo,
                    onRedo = actions::redo,
                    compare = if (canCompare) {
                        { CompareButton(comparing = comparing, onCompare = { comparingAsked = it }) }
                    } else {
                        null
                    },
                    onExport = if (state.canExport) actions::export else null,
                )
            }
            when (state.status) {
                EditorStatus.LOADING -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { FfSpinner() }
                EditorStatus.UNAVAILABLE -> FfEmptyState(
                    icon = FfIcons.Warning,
                    title = stringResource(R.string.editor_unavailable_title),
                    message = stringResource(R.string.editor_unavailable_message),
                    actionLabel = stringResource(R.string.editor_go_back),
                    onAction = actions::back,
                    modifier = Modifier.fillMaxSize(),
                )
                EditorStatus.READY -> {
                    if (state.recovered && !fullScreen) RecoveredNotice(actions::dismissRecovered)
                    if (state.type == ProjectType.PHOTO) {
                        PhotoEditor(
                            state = state,
                            preview = photoPreview,
                            erasePicture = erasePicture,
                            comparing = comparing,
                            actions = actions,
                            modifier = Modifier
                                .weight(1f)
                                .navigationBarsPadding(),
                        )
                    } else {
                        VideoWorkspace(
                            state = state,
                            player = player,
                            actions = actions,
                            fullScreen = fullScreen,
                            onFullScreen = { fullScreenAsked = it },
                            onGoToTime = { goingToTime = true },
                            modifier = Modifier
                                .weight(1f)
                                .then(if (fullScreen) Modifier else Modifier.navigationBarsPadding())
                                // The Text panel's words are typed with the keyboard up.
                                .imePadding(),
                        )
                    }
                }
            }
        }
        FfSnackbarHost(
            snackbar,
            Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding(),
        )
    }

    // Freezing or reversing: the editor waits behind it; only Reverse can be cancelled.
    // Back while a cloud job runs leaves the editor; the job goes on, and is used when it opens again.
    state.work?.let { work -> WorkDialog(work, onCancel = actions::cancelWork, onLeave = actions::back) }
    state.consent?.let { provider -> ConsentDialog(provider, onAllow = actions::allowCloud, onCancel = actions::refuseCloud) }
    if (renaming && ready) {
        RenameDialog(
            name = state.name,
            onRename = {
                renaming = false
                actions.rename(it)
            },
            onDismiss = { renaming = false },
        )
    }
    if (historyOpen && ready) {
        // Read the versions whenever the sheet appears, including after the app was recreated.
        LaunchedEffect(Unit) { actions.openHistory() }
        VersionHistorySheet(
            versions = state.history,
            onRestore = {
                historyOpen = false
                actions.restoreVersion(it)
            },
            onDismiss = { historyOpen = false },
        )
    }
    if (goingToTime && hasPicture) {
        GoToTimeDialog(
            playheadUs = state.playheadUs,
            frameRate = state.frameRate,
            onGo = actions::goTo,
            onDismiss = { goingToTime = false },
        )
    }
    state.captionImport?.takeIf { ready }?.let { ask ->
        CaptionImportDialog(ask = ask, onAnswer = actions::answerCaptionImport)
    }
    state.autoCaptions?.takeIf { ready }?.let { sheet -> AutoCaptionsSheet(sheet, actions) }
    state.saveTemplate?.takeIf { ready }?.let { dialog ->
        SaveAsTemplateDialog(dialog, onSave = actions::saveAsTemplate, onDismiss = actions::dismissSaveAsTemplate)
    }
}

@Composable
private fun EditorTopBar(
    state: EditorUiState,
    onBack: () -> Unit,
    onRename: () -> Unit,
    onRetrySave: () -> Unit,
    onOpenHistory: () -> Unit,
    onSaveAsTemplate: (() -> Unit)?,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    compare: (@Composable () -> Unit)?,
    onExport: (() -> Unit)?,
) {
    val ready = state.status == EditorStatus.READY
    // During a voice-over only its Stop and Cancel work.
    val free = state.recording == null
    FfTopBar(
        title = null,
        onBack = onBack,
        titleContent = {
            if (ready) {
                Column {
                    Text(
                        text = state.name,
                        modifier = Modifier.clickable(
                            enabled = free,
                            onClickLabel = stringResource(R.string.editor_menu_rename),
                            role = Role.Button,
                            onClick = onRename,
                        ),
                        style = FrameflowTheme.typography.bodyStrong,
                        color = FrameflowTheme.colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    SaveHint(state.saveState, onRetrySave)
                }
            }
        },
        actions = {
            if (ready) {
                compare?.invoke()
                FfIconButton(FfIcons.Undo, stringResource(R.string.editor_undo), onClick = onUndo, enabled = free && state.canUndo)
                FfIconButton(FfIcons.Redo, stringResource(R.string.editor_redo), onClick = onRedo, enabled = free && state.canRedo)
                if (onExport != null) {
                    FfIconButton(
                        FfIcons.Export,
                        stringResource(R.string.editor_export),
                        onClick = onExport,
                        enabled = free,
                        tint = FrameflowTheme.colors.accent,
                    )
                }
            }
            if (ready) {
                var menuOpen by remember { mutableStateOf(false) }
                Box {
                    FfIconButton(FfIcons.More, stringResource(R.string.editor_more), onClick = { menuOpen = true }, enabled = free)
                    DropdownMenu(
                        expanded = menuOpen,
                        onDismissRequest = { menuOpen = false },
                        containerColor = FrameflowTheme.colors.surface2,
                        shape = FrameflowTheme.shapes.medium,
                    ) {
                        MenuItem(FfIcons.Edit, stringResource(R.string.editor_menu_rename)) {
                            menuOpen = false
                            onRename()
                        }
                        MenuItem(FfIcons.History, stringResource(R.string.editor_menu_history)) {
                            menuOpen = false
                            onOpenHistory()
                        }
                        if (onSaveAsTemplate != null) {
                            MenuItem(FfIcons.Templates, stringResource(R.string.editor_menu_save_template)) {
                                menuOpen = false
                                onSaveAsTemplate()
                            }
                        }
                    }
                }
            }
        },
    )
}

@Composable
internal fun MenuItem(icon: FfIcon, text: String, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(text, style = FrameflowTheme.typography.body, color = FrameflowTheme.colors.textPrimary) },
        leadingIcon = {
            FfIconImage(icon, contentDescription = null, modifier = Modifier.size(20.dp), tint = FrameflowTheme.colors.textSecondary)
        },
        onClick = onClick,
    )
}

/** "Saved" / "Saving…", or "Not saved" with a retry when the last save failed. */
@Composable
private fun SaveHint(saveState: SaveState, onRetry: () -> Unit) {
    val colors = FrameflowTheme.colors
    val style = FrameflowTheme.typography.caption
    when (saveState) {
        SaveState.Saved -> Text(stringResource(R.string.editor_saved), style = style, color = colors.textTertiary)
        SaveState.Pending, SaveState.Saving ->
            Text(stringResource(R.string.editor_saving), style = style, color = colors.textTertiary)
        SaveState.Failed -> Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.editor_not_saved), style = style, color = colors.danger)
            Spacer(Modifier.width(FrameflowTheme.spacing.sm))
            Text(
                text = stringResource(R.string.editor_retry),
                modifier = Modifier.clickable(role = Role.Button, onClick = onRetry),
                style = style,
                color = colors.textPrimary,
            )
        }
    }
}

/** Says the project was rebuilt from a backup because its latest save could not be read. */
@Composable
private fun RecoveredNotice(onDismiss: () -> Unit) {
    val colors = FrameflowTheme.colors
    val spacing = FrameflowTheme.spacing
    Column(Modifier.background(colors.surface1)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = spacing.screen, end = spacing.sm, top = spacing.xs, bottom = spacing.xs),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.md),
        ) {
            FfIconImage(FfIcons.Info, contentDescription = null, modifier = Modifier.size(18.dp), tint = colors.textSecondary)
            Text(
                text = stringResource(R.string.editor_recovered),
                modifier = Modifier.weight(1f),
                style = FrameflowTheme.typography.bodySmall,
                color = colors.textSecondary,
            )
            FfButton(
                text = stringResource(R.string.editor_dismiss),
                onClick = onDismiss,
                style = FfButtonStyle.Ghost,
                compact = true,
            )
        }
        FfDivider()
    }
}

/** The picture, the timeline and the tools; in [fullScreen], the picture alone. */
@Composable
private fun VideoWorkspace(
    state: EditorUiState,
    player: Player?,
    actions: EditorActions,
    fullScreen: Boolean,
    onFullScreen: (Boolean) -> Unit,
    onGoToTime: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier) {
        if (state.isEmpty) {
            FfEmptyState(
                icon = FfIcons.Movie,
                title = stringResource(R.string.editor_empty_title),
                message = stringResource(R.string.editor_empty_message),
                actionLabel = stringResource(R.string.editor_add_media),
                onAction = actions::addMedia,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            )
        } else {
            VideoStage(
                state = state,
                player = player,
                actions = actions,
                fullScreen = fullScreen,
                onFullScreen = onFullScreen,
                onGoToTime = onGoToTime,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            )
        }
    }
}

/**
 * The preview with the timeline and tools under it. Crop covers all of it with its own editor; the
 * preview stays in place under it (hidden from TalkBack), so its picture is not handed to a new
 * surface.
 */
@Composable
private fun VideoStage(
    state: EditorUiState,
    player: Player?,
    actions: EditorActions,
    fullScreen: Boolean,
    onFullScreen: (Boolean) -> Unit,
    onGoToTime: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // A main clip or an overlay: Crop opens for nothing else.
    val cropped = state.toolClip.takeIf { state.tool == EditorTool.CROP }
    val recording = state.recording != null
    BoxWithConstraints(modifier) {
        val stageHeight = maxHeight
        Column(
            Modifier
                .fillMaxSize()
                .then(if (cropped != null) Modifier.clearAndSetSemantics {} else Modifier),
        ) {
            // During a voice-over the picture and timeline only show where it is.
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) {
                Column(
                    Modifier
                        .fillMaxSize()
                        .then(if (recording) Modifier.clearAndSetSemantics {} else Modifier),
                ) {
                    PreviewSurface(
                        player = player,
                        aspect = state.aspect,
                        frameRate = state.frameRate,
                        playheadUs = state.playheadUs,
                        durationUs = state.durationUs,
                        preview = state.preview,
                        canPlay = state.canPlay,
                        fullScreen = fullScreen,
                        onTogglePlay = actions::togglePlay,
                        onStepFrame = actions::stepFrame,
                        onGoToTime = onGoToTime,
                        onFullScreen = onFullScreen,
                        onScrub = actions::scrubTo,
                        onScrubEnd = actions::endScrub,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        stageOverlay = { interactive ->
                            // Beneath the titles, as the composition puts it.
                            OverlayStageLayer(
                                still = state.stageStill.takeIf { state.tool != EditorTool.TRANSFORM },
                                playing = state.preview.isPlaying,
                                onMoveStart = actions::moveItemStart,
                                onMoved = actions::setPlacement,
                                label = (state.selection as? Selection.LaneClip)?.item?.label.orEmpty(),
                                interactive = interactive && !recording && cropped == null,
                                picking = state.pickingKeyColour,
                                onPick = actions::pickKeyColourAt,
                                mask = state.toolClip?.clip?.mask,
                                masking = state.tool == EditorTool.MASK,
                                onMaskMoved = actions::setMask,
                            )
                            TextStageOverlay(
                                stills = state.stillTexts,
                                selectedId = state.selectedClipId,
                                playheadUs = state.playheadUs,
                                playing = state.preview.isPlaying,
                                onMoveStart = actions::moveItemStart,
                                onMoved = actions::setPlacement,
                                interactive = interactive && !recording && cropped == null,
                            )
                            // Over everything: the main clip's still, over black, while the fingers frame it.
                            TransformStage(
                                still = state.stageStill.takeIf { state.tool == EditorTool.TRANSFORM },
                                playing = state.preview.isPlaying,
                                onMoveStart = actions::moveItemStart,
                                onMoved = actions::setPlacement,
                                interactive = interactive && !recording && cropped == null,
                            )
                        },
                        transportExtra = {
                            val keyframes = state.keyframes
                            if (keyframes != null && !recording) {
                                KeyframeControls(state = keyframes, onToggle = actions::toggleKeyframe, onEasing = actions::setKeyframeEasing)
                            }
                        },
                    )
                    if (!fullScreen && cropped == null) {
                        FfDivider()
                        TimelineView(
                            clips = state.clips,
                            lanes = state.lanes,
                            waveforms = state.waveforms,
                            selectedClipId = state.selectedClipId,
                            playheadUs = state.playheadUs,
                            durationUs = state.durationUs,
                            dpPerSecond = state.timelineDpPerSecond,
                            keyframeTimesUs = state.keyframeTimesUs,
                            onScrub = actions::scrubTo,
                            onScrubEnd = actions::endScrub,
                            onZoom = actions::setTimelineZoom,
                            onSelect = actions::selectClip,
                            onTrim = actions::trim,
                            onMove = actions::move,
                            onMoveItem = actions::moveItem,
                            onTrimItem = actions::trimItem,
                            onSetTrackOff = actions::setTrackOff,
                            onAddMedia = actions::addMedia,
                            onOpenTransition = actions::openTransition,
                            // The lanes scroll rather than take more than 40% of the workspace.
                            maxHeight = stageHeight * 0.4f,
                            openTransitionId = state.transitionPanel?.clipId,
                        )
                    }
                }
                if (recording) InputBlocker(Modifier.matchParentSize())
            }
            if (!fullScreen && cropped == null) {
                FfDivider()
                EditorTools(state = state, actions = actions)
            }
        }
        if (cropped != null) {
            CropEditor(
                clip = cropped,
                playheadUs = state.playheadUs,
                onApply = { actions.setTransform(cropped.id, it) },
                onClose = { actions.openTool(null) },
                modifier = Modifier.matchParentSize(),
            )
        }
    }
}

/** Why an on-device AI job did not finish, in one sentence that says what to do about it. */
@get:StringRes
internal val AiFailure.sentence: Int
    get() = when (this) {
        AiFailure.ENGINE_UNAVAILABLE -> R.string.editor_ai_engine_unavailable
        AiFailure.DOWNLOAD_FAILED -> R.string.editor_ai_download_failed
        AiFailure.UNREADABLE -> R.string.editor_ai_unreadable
        AiFailure.NO_SPACE -> R.string.editor_message_no_space
        AiFailure.ENGINE_FAILED -> R.string.editor_ai_engine_failed
    }

internal fun EditorMessage.text(resources: Resources): String = when (this) {
    is EditorMessage.ItemsSkipped -> resources.getQuantityString(R.plurals.editor_items_skipped, count, count)
    EditorMessage.VersionRestored -> resources.getString(R.string.editor_version_restored)
    EditorMessage.RestoreFailed -> resources.getString(R.string.editor_restore_failed)
    is EditorMessage.LutRefused -> resources.getString(R.string.editor_lut_refused, resources.getString(reason.text))
    EditorMessage.LutsFull -> resources.getQuantityString(R.plurals.editor_luts_full, LookLibrary.MAX_LUTS, LookLibrary.MAX_LUTS)
    EditorMessage.LutUnreadable -> resources.getString(R.string.editor_lut_unreadable)
    EditorMessage.NotALut -> resources.getString(R.string.editor_not_a_lut)
    EditorMessage.PresetsFull -> resources.getQuantityString(R.plurals.editor_presets_full, LookLibrary.MAX_PRESETS, LookLibrary.MAX_PRESETS)
    EditorMessage.AudioUnreadable -> resources.getString(R.string.editor_message_audio_unreadable)
    is EditorMessage.SoundFormatUnsupported -> resources.getString(R.string.editor_message_sound_format, formatName)
    is EditorMessage.NoRoom -> if (kind == TrackKind.AUDIO) {
        resources.getQuantityString(R.plurals.editor_message_no_room_audio, TrackKind.AUDIO.maxTracks, TrackKind.AUDIO.maxTracks)
    } else {
        resources.getString(R.string.editor_message_no_room)
    }
    EditorMessage.MicrophoneUnavailable -> resources.getString(R.string.editor_message_microphone_unavailable)
    EditorMessage.RecordingFailed -> resources.getString(R.string.editor_message_recording_failed)
    EditorMessage.RecordingLimitReached -> resources.getString(R.string.editor_message_recording_limit)
    EditorMessage.RecordingShortened -> resources.getString(R.string.editor_message_recording_shortened)
    EditorMessage.NoVoice -> resources.getString(R.string.editor_message_no_voice)
    EditorMessage.VoiceoverShortened -> resources.getString(R.string.editor_message_voiceover_shortened)
    is EditorMessage.CaptionsImported -> listOfNotNull(
        resources.getQuantityString(R.plurals.editor_captions_imported, imported, imported),
        skipped.takeIf { it > 0 }?.let { resources.getQuantityString(R.plurals.editor_captions_skipped, it, it) },
    ).joinToString(" ")
    EditorMessage.SrtTooLarge -> resources.getString(R.string.editor_srt_too_large, Srt.MAX_BYTES / (1024 * 1024))
    EditorMessage.SrtUnreadable -> resources.getString(R.string.editor_srt_unreadable)
    EditorMessage.CaptionsExported -> resources.getString(R.string.editor_captions_exported)
    EditorMessage.CaptionsExportFailed -> resources.getString(R.string.editor_captions_export_failed)
    EditorMessage.EffectsFull -> resources.getQuantityString(R.plurals.editor_message_effects_full, MAX_EFFECTS, MAX_EFFECTS)
    EditorMessage.PhotoEffectsFull -> resources.getQuantityString(R.plurals.photo_message_effects_full, MAX_EFFECTS, MAX_EFFECTS)
    EditorMessage.PhotoTextsFull -> resources.getQuantityString(R.plurals.photo_message_texts_full, PhotoText.MAX_TEXTS, PhotoText.MAX_TEXTS)
    is EditorMessage.FreezeFailed -> resources.getString(
        if (reason == FreezeException.Reason.NO_SPACE) R.string.editor_message_no_space else R.string.editor_message_freeze_failed,
    )
    is EditorMessage.ReverseFailed -> resources.getString(
        if (reason == ReverseException.Reason.NO_SPACE) R.string.editor_message_no_space else R.string.editor_message_reverse_failed,
    )
    EditorMessage.ReverseHdr -> resources.getString(R.string.editor_message_reverse_hdr)
    is EditorMessage.ScenesSplit -> resources.getQuantityString(R.plurals.editor_message_scenes_split, count, count)
    EditorMessage.NoScenes -> resources.getString(R.string.editor_message_no_scenes)
    EditorMessage.ScenesFailed -> resources.getString(R.string.editor_message_scenes_failed)
    EditorMessage.TemplateSaved -> resources.getString(R.string.editor_message_template_saved)
    EditorMessage.TemplatesFull ->
        resources.getQuantityString(R.plurals.editor_message_templates_full, TemplateStore.MAX_TEMPLATES, TemplateStore.MAX_TEMPLATES)
    EditorMessage.TemplateSaveFailed -> resources.getString(R.string.editor_message_template_failed)
    EditorMessage.ArtFailed -> resources.getString(R.string.editor_message_art_failed)
    EditorMessage.NoSubject -> resources.getString(R.string.editor_message_no_subject)
    EditorMessage.NoFace -> resources.getString(R.string.editor_message_no_face)
    is EditorMessage.SmartCropDone -> when {
        followed == 0 -> resources.getQuantityString(R.plurals.editor_smart_crop_no_faces, centred, centred)
        centred == 0 -> resources.getQuantityString(R.plurals.editor_smart_crop_followed, followed, followed)
        else -> resources.getQuantityString(R.plurals.editor_smart_crop_followed, followed, followed) + " " +
            resources.getQuantityString(R.plurals.editor_smart_crop_centred, centred, centred)
    }
    EditorMessage.NothingToFrame -> resources.getString(R.string.editor_message_nothing_to_frame)
    is EditorMessage.CaptionsAdded -> resources.getQuantityString(R.plurals.editor_message_captions_added, count, count)
    EditorMessage.NoSpeech -> resources.getString(R.string.editor_message_no_speech)
    EditorMessage.SpeechTooLong -> resources.getString(R.string.editor_message_speech_too_long)
    is EditorMessage.AiFailed -> resources.getString(failure.sentence)
    is EditorMessage.CloudFailed -> cloudErrorText(resources, error, provider)
    is EditorMessage.CloudStopped -> resources.getString(CoreUiR.string.cloud_stopped, provider.displayName)
    EditorMessage.PhotoErased -> resources.getString(R.string.editor_message_photo_erased)
    EditorMessage.PhotoChangedMeanwhile -> resources.getString(R.string.editor_message_photo_changed)
    EditorMessage.EraseAreaTooWide -> resources.getString(R.string.editor_message_erase_too_wide)
    is EditorMessage.PhotoUpscaled -> resources.getString(R.string.editor_message_photo_upscaled, width, height)
    EditorMessage.PhotoEnhanced -> resources.getString(R.string.editor_message_photo_enhanced)
    is EditorMessage.FontRefused -> when (reason) {
        FontImport.TooLarge -> resources.getString(R.string.editor_font_too_large, FontLibrary.MAX_BYTES / (1024 * 1024))
        FontImport.NotAFont -> resources.getString(R.string.editor_font_not_a_font)
        FontImport.Full -> resources.getQuantityString(R.plurals.editor_fonts_full, FontLibrary.MAX_FONTS, FontLibrary.MAX_FONTS)
        FontImport.Unreadable, is FontImport.Imported -> resources.getString(R.string.editor_font_unreadable)
    }
}

/** Takes every touch over it, so what is under it cannot be used. */
@Composable
private fun InputBlocker(modifier: Modifier) {
    Box(
        modifier.pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) awaitPointerEvent().changes.forEach { it.consume() }
            }
        },
    )
}

/** Why a `.cube` file was refused, in a sentence. */
private val InvalidLutException.Reason.text: Int
    get() = when (this) {
        InvalidLutException.Reason.NOT_3D -> R.string.editor_lut_reason_not_3d
        InvalidLutException.Reason.BAD_SIZE -> R.string.editor_lut_reason_bad_size
        InvalidLutException.Reason.BAD_NUMBER -> R.string.editor_lut_reason_bad_number
        InvalidLutException.Reason.WRONG_COUNT -> R.string.editor_lut_reason_wrong_count
        InvalidLutException.Reason.BAD_DOMAIN -> R.string.editor_lut_reason_bad_domain
        InvalidLutException.Reason.TOO_LARGE -> R.string.editor_lut_reason_too_large
        InvalidLutException.Reason.EMPTY -> R.string.editor_lut_reason_empty
    }

/** The name [uri]'s provider gives it, or null when it gives none. */
private suspend fun displayNameOf(resolver: ContentResolver, uri: Uri): String? = withContext(Dispatchers.IO) {
    try {
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0)?.takeIf { it.isNotBlank() } else null
        }
    } catch (_: Exception) {
        null
    }
}

/** What the message after a removal calls the item, by the lane it was on. */
private val TrackKind.removedMessage: Int
    get() = when (this) {
        TrackKind.MAIN -> R.string.editor_clip_removed
        TrackKind.OVERLAY -> R.string.editor_overlay_removed
        TrackKind.AUDIO -> R.string.editor_sound_removed
        TrackKind.TEXT -> R.string.editor_text_removed
        TrackKind.CAPTIONS -> R.string.editor_caption_removed
    }
