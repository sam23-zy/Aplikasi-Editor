package com.frameflow.studio.core.model

/** The photo a photo project edits: its first image. */
val ProjectDocument.basePhoto: MediaAsset? get() = assets.firstOrNull { it.kind == MediaKind.IMAGE }

/** Turns, flips or crops the photo; a transform that is not valid is refused. */
fun ProjectDocument.setPhotoTransform(transform: ClipTransform, nowMillis: Long): ProjectDocument {
    if (type != ProjectType.PHOTO || !transform.isValid || transform == photo.transform) return this
    return copy(photo = photo.copy(transform = transform), updatedAtMillis = nowMillis)
}

/** The photo's colour; a grade that is not valid is refused. */
fun ProjectDocument.setPhotoGrade(grade: ColorGrade, nowMillis: Long): ProjectDocument {
    if (type != ProjectType.PHOTO || !grade.isValid || grade == photo.grade) return this
    return copy(photo = photo.copy(grade = grade), updatedAtMillis = nowMillis)
}

/**
 * Adds a layer for each image in [assets], centred on top of the others, and the images to the
 * project's media unless they are there already; other kinds are left out, as are images past
 * [ImageLayer.MAX_LAYERS].
 */
fun ProjectDocument.addImageLayers(assets: List<MediaAsset>, newId: () -> String, nowMillis: Long): ProjectDocument {
    if (type != ProjectType.PHOTO) return this
    val room = (ImageLayer.MAX_LAYERS - photo.layers.size).coerceAtLeast(0)
    val images = assets.filter { it.kind == MediaKind.IMAGE }.take(room)
    if (images.isEmpty()) return this
    val added = images.map { ImageLayer(id = newId(), assetId = it.id) }
    val known = this.assets.mapTo(HashSet()) { it.id }
    return copy(
        assets = this.assets + images.filter { known.add(it.id) },
        photo = photo.copy(layers = photo.layers + added),
        updatedAtMillis = nowMillis,
    )
}

/** Moves, sizes, turns or fades a layer; it keeps its image. The values are put in range first. */
fun ProjectDocument.updateImageLayer(layer: ImageLayer, nowMillis: Long): ProjectDocument {
    if (type != ProjectType.PHOTO) return this
    val current = photo.layers.firstOrNull { it.id == layer.id } ?: return this
    if (layer.assetId != current.assetId) return this
    val normalized = layer.normalized()
    if (!normalized.isValid || normalized == current) return this
    return copy(
        photo = photo.copy(layers = photo.layers.map { if (it.id == layer.id) normalized else it }),
        updatedAtMillis = nowMillis,
    )
}

/** Puts a layer at [toIndex] (0 is the bottom), clamped to the list. */
fun ProjectDocument.moveImageLayer(layerId: String, toIndex: Int, nowMillis: Long): ProjectDocument {
    val from = photo.layers.indexOfFirst { it.id == layerId }
    if (from < 0) return this
    val target = toIndex.coerceIn(0, photo.layers.lastIndex)
    if (target == from) return this
    val reordered = photo.layers.toMutableList().apply { add(target, removeAt(from)) }
    return copy(photo = photo.copy(layers = reordered), updatedAtMillis = nowMillis)
}

/** Removes a layer, and its image when nothing else shows it; the photo itself always stays. */
fun ProjectDocument.removeImageLayer(layerId: String, nowMillis: Long): ProjectDocument {
    val layer = photo.layers.firstOrNull { it.id == layerId } ?: return this
    val edited = copy(photo = photo.copy(layers = photo.layers.filterNot { it.id == layerId }), updatedAtMillis = nowMillis)
    return edited.withoutUnused(listOf(layer.assetId))
}

/** Puts [text] on top of the other words; refused past [PhotoText.MAX_TEXTS], for an id in use, or when not valid. */
fun ProjectDocument.addPhotoText(text: PhotoText, nowMillis: Long): ProjectDocument {
    if (type != ProjectType.PHOTO || photo.texts.size >= PhotoText.MAX_TEXTS) return this
    if (photo.texts.any { it.id == text.id } || photo.layers.any { it.id == text.id }) return this
    val fitted = text.fitted() ?: return this
    return copy(photo = photo.copy(texts = photo.texts + fitted), updatedAtMillis = nowMillis)
}

/** Changes the words, style or placement of the text with [text]'s id; the placement is put in range first. */
fun ProjectDocument.updatePhotoText(text: PhotoText, nowMillis: Long): ProjectDocument {
    if (type != ProjectType.PHOTO) return this
    val current = photo.texts.firstOrNull { it.id == text.id } ?: return this
    val fitted = text.fitted() ?: return this
    if (fitted == current) return this
    return copy(photo = photo.copy(texts = photo.texts.map { if (it.id == text.id) fitted else it }), updatedAtMillis = nowMillis)
}

/** Puts a text at [toIndex] among the texts (0 is the bottom), clamped to the list. */
fun ProjectDocument.movePhotoText(textId: String, toIndex: Int, nowMillis: Long): ProjectDocument {
    val from = photo.texts.indexOfFirst { it.id == textId }
    if (from < 0) return this
    val target = toIndex.coerceIn(0, photo.texts.lastIndex)
    if (target == from) return this
    val reordered = photo.texts.toMutableList().apply { add(target, removeAt(from)) }
    return copy(photo = photo.copy(texts = reordered), updatedAtMillis = nowMillis)
}

fun ProjectDocument.removePhotoText(textId: String, nowMillis: Long): ProjectDocument {
    if (photo.texts.none { it.id == textId }) return this
    return copy(photo = photo.copy(texts = photo.texts.filterNot { it.id == textId }), updatedAtMillis = nowMillis)
}

/** A border drawn inside the frame, its width clamped to 0..[PhotoBorder.MAX_WIDTH]; null removes it. */
fun ProjectDocument.setPhotoBorder(border: PhotoBorder?, nowMillis: Long): ProjectDocument {
    if (type != ProjectType.PHOTO || border?.width?.isNaN() == true) return this
    val fitted = border?.copy(width = border.width.coerceIn(0f, PhotoBorder.MAX_WIDTH))
    if (fitted == photo.border) return this
    return copy(photo = photo.copy(border = fitted), updatedAtMillis = nowMillis)
}

/** Only lists that areValidEffects(forPhoto = true): at most three distinct still effects. */
fun ProjectDocument.setPhotoEffects(effects: List<EffectChoice>, nowMillis: Long): ProjectDocument {
    if (type != ProjectType.PHOTO || !effects.areValidEffects(forPhoto = true) || effects == photo.effects) return this
    return copy(photo = photo.copy(effects = effects), updatedAtMillis = nowMillis)
}

/** Both tilts clamped to -1..1; a value that is not a number counts as none. */
fun ProjectDocument.setPhotoPerspective(perspective: Perspective, nowMillis: Long): ProjectDocument {
    if (type != ProjectType.PHOTO) return this
    val fitted = Perspective(perspective.vertical.tilt(), perspective.horizontal.tilt())
    if (fitted == photo.perspective) return this
    return copy(photo = photo.copy(perspective = fitted), updatedAtMillis = nowMillis)
}

private fun Float.tilt(): Float = if (isNaN()) 0f else coerceIn(-1f, 1f)

/** The text cut to [TextClip.MAX_TEXT] code points with its placement in range, or null when it is still not valid. */
private fun PhotoText.fitted(): PhotoText? =
    copy(text = text.cutToCodePoints(TextClip.MAX_TEXT), placement = placement.clamped()).takeIf { it.isValid }

/**
 * Cuts the photo's subject out with [cutout], or puts the background back for null. Refused for a
 * video project, a cut-out that is not valid, or a background photo that is not an image of the
 * project. A background photo the old cut-out showed leaves the project when nothing else uses it.
 */
fun ProjectDocument.setPhotoCutout(cutout: PhotoCutout?, nowMillis: Long): ProjectDocument {
    if (type != ProjectType.PHOTO || cutout == photo.cutout) return this
    if (cutout != null) {
        if (!cutout.isValid) return this
        val backgroundPhoto = cutout.backgroundPhotoId
        if (backgroundPhoto != null && asset(backgroundPhoto)?.kind != MediaKind.IMAGE) return this
    }
    val edited = copy(photo = photo.copy(cutout = cutout), updatedAtMillis = nowMillis)
    return edited.withoutUnused(listOfNotNull(photo.cutout?.backgroundPhotoId))
}

/**
 * Shows the image [asset] behind the cut-out subject, adding it to the project unless an asset
 * with its uri is there already. Refused without a cut-out, or for anything but an image.
 */
fun ProjectDocument.setCutoutBackgroundPhoto(asset: MediaAsset, nowMillis: Long): ProjectDocument {
    if (type != ProjectType.PHOTO || asset.kind != MediaKind.IMAGE) return this
    val current = photo.cutout ?: return this
    val used = assetFor(asset) ?: return this
    if (current.backgroundPhotoId == used.id) return this
    return withAsset(used).setPhotoCutout(current.copy(background = CutoutBackground.Photo(used.id)), nowMillis)
}

/** Retouches the faces in [retouch], or stops retouching for null; a retouch that is not valid is refused. */
fun ProjectDocument.setPhotoRetouch(retouch: PhotoRetouch?, nowMillis: Long): ProjectDocument {
    if (type != ProjectType.PHOTO || retouch == photo.retouch) return this
    if (retouch != null && !retouch.isValid) return this
    return copy(photo = photo.copy(retouch = retouch), updatedAtMillis = nowMillis)
}

/**
 * Shows the image [asset] in layer [layerId] in place of its picture, as when its background is cut
 * away. The layer keeps its id, place, width, turn and opacity; an asset of the project with the
 * same uri is used instead of a copy, and the old picture leaves the project when nothing else
 * uses it. Refused for anything but an image, or other media whose id is already in use.
 */
fun ProjectDocument.swapLayerPicture(layerId: String, asset: MediaAsset, nowMillis: Long): ProjectDocument {
    if (type != ProjectType.PHOTO || asset.kind != MediaKind.IMAGE) return this
    val layer = photo.layers.firstOrNull { it.id == layerId } ?: return this
    val used = assetFor(asset) ?: return this
    if (used.id == layer.assetId) return this
    val swapped = photo.layers.map { if (it.id == layerId) it.copy(assetId = used.id) else it }
    val edited = withAsset(used).copy(photo = photo.copy(layers = swapped), updatedAtMillis = nowMillis)
    return edited.withoutUnused(listOf(layer.assetId))
}

/**
 * Puts the image [asset] in place of a photo project's photo, as when an erase gives a new picture
 * of it: it becomes the project's first image, an asset of the project with the same uri being used
 * instead of a copy. The photo edit is kept, its crops and places being fractions that hold for any
 * size. The old photo leaves the project unless a layer or the cut-out shows it; then it stays, right
 * after the new one. Refused for a video project, a photo project with no photo, anything but an
 * image, or other media whose id is already in use.
 */
fun ProjectDocument.swapBasePhoto(asset: MediaAsset, nowMillis: Long): ProjectDocument {
    if (type != ProjectType.PHOTO || asset.kind != MediaKind.IMAGE) return this
    val old = basePhoto ?: return this
    val used = assetFor(asset) ?: return this
    if (used.id == old.id) return this
    val others = assets.filterNot { it.id == used.id }
    val placed = others.toMutableList().apply { add(others.indexOfFirst { it.id == old.id }, used) }
    return copy(assets = placed, updatedAtMillis = nowMillis).withoutUnused(listOf(old.id))
}
