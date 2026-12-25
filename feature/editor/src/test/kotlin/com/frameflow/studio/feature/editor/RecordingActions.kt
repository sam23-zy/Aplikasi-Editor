package com.frameflow.studio.feature.editor

import com.frameflow.studio.core.ai.cloud.photo.BrushPoint
import com.frameflow.studio.core.media.art.Backdrop
import com.frameflow.studio.core.media.art.FrameArt
import com.frameflow.studio.core.media.art.StickerArt
import com.frameflow.studio.core.media.audio.Sound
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
import com.frameflow.studio.core.model.MediaKind
import com.frameflow.studio.core.model.Perspective
import com.frameflow.studio.core.model.PhotoBorder
import com.frameflow.studio.core.model.PhotoText
import com.frameflow.studio.core.model.ShapeKind
import com.frameflow.studio.core.model.TextClip
import com.frameflow.studio.core.model.TimeFormat
import com.frameflow.studio.core.model.Transition
import com.frameflow.studio.core.model.TrimEdge
import com.frameflow.studio.core.model.ai.HearWith
import com.frameflow.studio.feature.editor.text.TextTab

/** Writes every action the screen asks for into [calls]; Go to time accepts what the model can read. */
internal class RecordingActions(private val calls: MutableList<String>, private val frameRate: Int = 30) : EditorActions {
    override fun back() { calls += "back" }
    override fun rename(name: String) { calls += "rename:$name" }
    override fun retrySave() { calls += "retry" }
    override fun dismissRecovered() { calls += "dismissRecovered" }
    override fun togglePlay() { calls += "togglePlay" }
    override fun scrubTo(positionUs: Long) { calls += "scrub:$positionUs" }
    override fun endScrub() { calls += "scrubEnd" }
    override fun stepFrame(direction: Int) { calls += "step:$direction" }

    override fun goTo(text: String): Boolean {
        calls += "goTo:$text"
        return TimeFormat.parse(text, frameRate) != null
    }

    override fun selectClip(clipId: String?) { calls += "select:$clipId" }
    override fun openTool(tool: EditorTool?) { calls += "tool:$tool" }
    override fun split() { calls += "split" }
    override fun trim(clipId: String, edge: TrimEdge, deltaUs: Long) { calls += "trim:$clipId:$edge:$deltaUs" }
    override fun duplicate(clipId: String) { calls += "duplicate:$clipId" }
    override fun move(clipId: String, toIndex: Int) { calls += "move:$clipId:$toIndex" }
    override fun moveItem(itemId: String, startUs: Long, trackId: String?) { calls += "moveItem:$itemId:$startUs:$trackId" }
    override fun trimItem(itemId: String, edge: TrimEdge, deltaUs: Long) { calls += "trimItem:$itemId:$edge:$deltaUs" }
    override fun setSpeed(clipId: String, speed: Float) { calls += "speed:$clipId:$speed" }
    override fun setVolume(clipId: String, volume: Float) { calls += "volume:$clipId:$volume" }
    override fun setPhotoDuration(clipId: String, durationUs: Long) { calls += "duration:$clipId:$durationUs" }
    override fun setAspect(ratio: AspectRatio) { calls += "aspect:$ratio" }
    override fun setTransform(clipId: String, transform: ClipTransform) { calls += "transform:$clipId:$transform" }
    override fun removeClip(clipId: String) { calls += "remove:$clipId" }
    override fun setTrackOff(trackId: String, off: Boolean) { calls += "trackOff:$trackId:$off" }
    override fun undo() { calls += "undo" }
    override fun redo() { calls += "redo" }
    override fun setTimelineZoom(dpPerSecond: Float) { calls += "zoom" }
    override fun addMedia() { calls += "add" }
    override fun addOverlay() { calls += "addOverlay" }
    override fun relink(assetId: String, kind: MediaKind) { calls += "relink:$assetId:$kind" }
    override fun openHistory() { calls += "history" }
    override fun replaceClip() { calls += "replace" }
    override fun openSaveAsTemplate() { calls += "openSaveTemplate" }
    override fun dismissSaveAsTemplate() { calls += "dismissSaveTemplate" }
    override fun saveAsTemplate(name: String) { calls += "saveTemplate:$name" }
    override fun addSticker(sticker: StickerArt) { calls += "sticker:${sticker.id}" }
    override fun addShape(kind: ShapeKind) { calls += "shape:$kind" }
    override fun setShapeColor(argb: Int) { calls += "shapeColor:$argb" }
    override fun setShapeFilled(filled: Boolean) { calls += "shapeFilled:$filled" }
    override fun addFrame(frame: FrameArt) { calls += "frame:${frame.id}" }
    override fun addBackground(backdrop: Backdrop) { calls += "background:${backdrop.id}" }
    override fun setCanvasColor(argb: Long) { calls += "canvasColor:$argb" }
    override fun restoreVersion(fileName: String) { calls += "restore:$fileName" }
    override fun setPhotoTransform(transform: ClipTransform) { calls += "photoTransform:$transform" }
    override fun setPhotoGrade(grade: ColorGrade) { calls += "photoGrade:$grade" }
    override fun setClipGrade(clipId: String, grade: ColorGrade) { calls += "clipGrade:$clipId:$grade" }
    override fun updateLayer(layer: ImageLayer) { calls += "layer:$layer" }
    override fun moveLayer(layerId: String, toIndex: Int) { calls += "moveLayer:$layerId:$toIndex" }
    override fun removeLayer(layerId: String) { calls += "removeLayer:$layerId" }
    override fun selectLayer(layerId: String?) { calls += "selectLayer:$layerId" }
    override fun addPhotoText() { calls += "addPhotoText" }
    override fun selectPhotoText(id: String?) { calls += "selectPhotoText:$id" }
    override fun typePhotoText(id: String, words: String) { calls += "typePhotoText:$id:$words" }
    override fun updatePhotoText(text: PhotoText) { calls += "photoText:$text" }
    override fun movePhotoText(id: String, toIndex: Int) { calls += "movePhotoText:$id:$toIndex" }
    override fun removePhotoText(id: String) { calls += "removePhotoText:$id" }
    override fun setPhotoBorder(border: PhotoBorder?) { calls += "photoBorder:$border" }
    override fun setPhotoEffects(effects: List<EffectChoice>) { calls += "photoEffects:$effects" }
    override fun setPhotoPerspective(perspective: Perspective) { calls += "photoPerspective:$perspective" }
    override fun findSubject() { calls += "findSubject" }
    override fun setCutoutBackground(background: CutoutBackground) { calls += "cutoutBackground:$background" }
    override fun previewCutout(feather: Float, edge: Float) { calls += "previewCutout:$feather,$edge" }
    override fun commitCutout(feather: Float, edge: Float) { calls += "commitCutout:$feather,$edge" }
    override fun previewCutoutBlur(amount: Float) { calls += "previewCutoutBlur:$amount" }
    override fun pickCutoutPhoto() { calls += "pickCutoutPhoto" }
    override fun removeCutout() { calls += "removeCutout" }
    override fun findFaces() { calls += "findFaces" }
    override fun previewRetouch(smooth: Float, even: Float, eyes: Float, teeth: Float) { calls += "previewRetouch:$smooth,$even,$eyes,$teeth" }
    override fun commitRetouch(smooth: Float, even: Float, eyes: Float, teeth: Float) { calls += "commitRetouch:$smooth,$even,$eyes,$teeth" }
    override fun removeRetouch() { calls += "removeRetouch" }
    override fun addBrushStroke(points: List<BrushPoint>) { calls += "brush:${points.size}" }
    override fun setEraser(on: Boolean) { calls += "eraser:$on" }
    override fun setBrushSize(radius: Float) { calls += "brushSize:$radius" }
    override fun clearBrush() { calls += "clearBrush" }
    override fun removeBrushed() { calls += "removeBrushed" }
    override fun setUpscaleFactor(factor: Int) { calls += "upscaleFactor:$factor" }
    override fun upscalePhoto() { calls += "upscalePhoto" }
    override fun setEnhanceDescription(text: String) { calls += "enhanceDescription:$text" }
    override fun enhancePhoto() { calls += "enhancePhoto" }
    override fun cutOutLayer(layerId: String) { calls += "cutOutLayer:$layerId" }
    override fun cutOutOverlay(clipId: String) { calls += "cutOutOverlay:$clipId" }
    override fun addLayers() { calls += "addLayers" }
    override fun export() { calls += "export" }
    override fun importLut() { calls += "importLut" }
    override fun savePreset(name: String) { calls += "savePreset:$name" }
    override fun renameLut(id: String, name: String) { calls += "renameLut:$id:$name" }
    override fun deleteLut(id: String) { calls += "deleteLut:$id" }
    override fun renamePreset(id: String, name: String) { calls += "renamePreset:$id:$name" }
    override fun deletePreset(id: String) { calls += "deletePreset:$id" }
    override fun addMusic() { calls += "addMusic" }
    override fun addSound(sound: Sound) { calls += "addSound:$sound" }
    override fun previewSound(sound: Sound) { calls += "previewSound:$sound" }
    override fun startRecording(reduceNoise: Boolean) { calls += "startRecording:$reduceNoise" }
    override fun stopRecording() { calls += "stopRecording" }
    override fun cancelRecording() { calls += "cancelRecording" }
    override fun setFades(clipId: String, fadeInUs: Long, fadeOutUs: Long) { calls += "fades:$clipId:$fadeInUs:$fadeOutUs" }
    override fun extractAudio(clipId: String) { calls += "extractAudio:$clipId" }
    override fun addText() { calls += "addText" }
    override fun typeText(id: String, text: String) { calls += "typeText:$id:$text" }
    override fun updateText(text: TextClip) { calls += "updateText:${text.id}" }
    override fun previewText(text: TextClip?) { calls += "previewText:${text?.id}" }
    override fun setTextTab(tab: TextTab) { calls += "textTab:$tab" }
    override fun moveItemStart(id: String) { calls += "moveItemStart:$id" }
    override fun setPlacement(itemId: String, placement: LayerPlacement) { calls += "setPlacement:$itemId:$placement" }
    override fun setOpacity(id: String, opacity: Float) { calls += "setOpacity:$id:$opacity" }
    override fun setChromaKey(id: String, key: ChromaKey?) { calls += "chromaKey:$id:$key" }
    override fun setMask(id: String, mask: LayerMask?) { calls += "mask:$id:$mask" }
    override fun pickKeyColour(on: Boolean) { calls += "pickKeyColour:$on" }
    override fun pickKeyColourAt(u: Float, v: Float) { calls += "pickAt:$u,$v" }
    override fun setEffects(id: String, effects: List<EffectChoice>) { calls += "effects:$id:$effects" }
    override fun effectsFull() { calls += "effectsFull" }
    override fun freeze() { calls += "freeze" }
    override fun reverse() { calls += "reverse" }
    override fun cancelWork() { calls += "cancelWork" }

    override fun findScenes() { calls += "findScenes" }
    override fun smartCrop() { calls += "smartCrop" }
    override fun openAutoCaptions() { calls += "openAutoCaptions" }
    override fun chooseCaptionLanguage(tag: String?) { calls += "chooseCaptionLanguage:$tag" }
    override fun chooseHearWith(choice: HearWith) { calls += "chooseHearWith:$choice" }
    override fun allowCloud() { calls += "allowCloud" }
    override fun refuseCloud() { calls += "refuseCloud" }
    override fun openAiProviders() { calls += "openAiProviders" }
    override fun downloadCaptionLanguage(tag: String) { calls += "downloadCaptionLanguage:$tag" }
    override fun setReplaceCaptions(replace: Boolean) { calls += "replaceCaptions:$replace" }
    override fun startAutoCaptions() { calls += "startAutoCaptions" }
    override fun closeAutoCaptions() { calls += "closeAutoCaptions" }
    override fun previewVoiceover(text: String, voiceId: String, speed: Float, pitch: Float) { calls += "previewVoiceover:$text:$voiceId:$speed:$pitch" }
    override fun stopVoiceover() { calls += "stopVoiceover" }
    override fun addVoiceover(text: String, voiceId: String, speed: Float, pitch: Float) { calls += "addVoiceover:$text:$voiceId:$speed:$pitch" }
    override fun toggleKeyframe() { calls += "toggleKeyframe" }
    override fun setKeyframeEasing(easing: Easing) { calls += "easing:$easing" }
    override fun importFont() { calls += "importFont" }
    override fun deleteFont(id: String) { calls += "deleteFont:$id" }
    override fun addCaption() { calls += "addCaption" }
    override fun selectCaption(id: String) { calls += "selectCaption:$id" }
    override fun setCaptionText(id: String, text: String) { calls += "captionText:$id:$text" }
    override fun setCaptionStart(id: String) { calls += "captionStart:$id" }
    override fun setCaptionEnd(id: String) { calls += "captionEnd:$id" }
    override fun deleteCaption(id: String) { calls += "deleteCaption:$id" }
    override fun shiftCaptions(deltaUs: Long) { calls += "shiftCaptions:$deltaUs" }
    override fun setCaptionStyle(style: CaptionStyle) { calls += "captionStyle:$style" }
    override fun importSrt() { calls += "importSrt" }
    override fun exportSrt() { calls += "exportSrt" }
    override fun answerCaptionImport(replace: Boolean?) { calls += "answerCaptionImport:$replace" }
    override fun openTransition(clipId: String) { calls += "openTransition:$clipId" }
    override fun setTransition(clipId: String, transition: Transition?) { calls += "transition:$clipId:${transition.described()}" }
    override fun applyTransitionToAll(transition: Transition?) { calls += "transitionAll:${transition.described()}" }
    override fun previewTransition(clipId: String) { calls += "previewTransition:$clipId" }

    private fun Transition?.described(): String = this?.let { "${it.kind}:${it.durationUs}" } ?: "null"
}
