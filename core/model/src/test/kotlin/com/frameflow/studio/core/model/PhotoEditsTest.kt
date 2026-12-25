package com.frameflow.studio.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame

class PhotoEditsTest {
    private val now = 9_000L

    private fun photoProject(): ProjectDocument =
        emptyDocument(ProjectType.PHOTO).copy(assets = listOf(image("base")))

    private fun withLayers(vararg ids: String): ProjectDocument {
        val ids2 = SequentialIds("L")
        return photoProject().addImageLayers(ids.map { image(it) }, ids2::newId, now)
    }

    @Test
    fun basePhotoIsTheFirstImage() {
        assertEquals("base", withLayers("a", "b").basePhoto?.id)
        assertNull(emptyDocument(ProjectType.PHOTO).basePhoto)
    }

    @Test
    fun setPhotoGrade_onAVideoProjectChangesNothing() {
        val video = emptyDocument(ProjectType.VIDEO)
        val grade = ColorGrade(adjustments = Adjustments(exposure = 0.5f))

        assertSame(video, video.setPhotoGrade(grade, now))
        assertSame(video, video.setPhotoTransform(ClipTransform(rotationDegrees = 90), now))
        assertSame(video, video.addImageLayers(listOf(image("a")), SequentialIds()::newId, now))
    }

    @Test
    fun setPhotoGradeAndTransform_applyToPhotoProjects() {
        val doc = photoProject()
        val grade = ColorGrade(adjustments = Adjustments(contrast = 0.2f))
        val turned = ClipTransform(rotationDegrees = 90)

        val graded = doc.setPhotoGrade(grade, now)
        assertEquals(grade, graded.photo.grade)
        assertEquals(now, graded.updatedAtMillis)
        assertEquals(turned, doc.setPhotoTransform(turned, now).photo.transform)
        assertSame(graded, graded.setPhotoGrade(grade, now), "unchanged value")
        assertSame(doc, doc.setPhotoGrade(ColorGrade(adjustments = Adjustments(exposure = 4f)), now), "invalid grade")
        assertSame(doc, doc.setPhotoTransform(ClipTransform(rotationDegrees = 45), now), "invalid transform")
    }

    @Test
    fun addImageLayers_addsOneCentredLayerPerPhotoOnTop() {
        val ids = SequentialIds("L")
        val doc = photoProject().addImageLayers(listOf(image("a"), video("v", 1_000_000), image("b")), ids::newId, now)

        assertEquals(listOf("base", "a", "b"), doc.assets.map { it.id })
        assertEquals(listOf("L1", "L2"), doc.photo.layers.map { it.id })
        assertEquals(listOf("a", "b"), doc.photo.layers.map { it.assetId })
        val layer = doc.photo.layers[0]
        assertEquals(ImageLayer(id = "L1", assetId = "a"), layer)
        assertEquals(0.5f to 0.5f, layer.centerX to layer.centerY)
        assertEquals(ImageLayer.DEFAULT_WIDTH, layer.width)
        assertEquals(1f, layer.opacity)
        assertEquals(now, doc.updatedAtMillis)
    }

    @Test
    fun addImageLayers_stopsAtTwentyLayers() {
        val ids = SequentialIds("L")
        val photos = (1..25).map { image("p$it") }

        val doc = photoProject().addImageLayers(photos, ids::newId, now)

        assertEquals(ImageLayer.MAX_LAYERS, doc.photo.layers.size)
        assertEquals(1 + ImageLayer.MAX_LAYERS, doc.assets.size)
        assertSame(doc, doc.addImageLayers(listOf(image("more")), ids::newId, now))
    }

    @Test
    fun updateImageLayer_wrapsRotationAndRefusesAnotherAsset() {
        val doc = withLayers("a")
        val layer = doc.photo.layers.single()

        val turned = doc.updateImageLayer(layer.copy(rotationDegrees = 370f, centerX = 0.25f), now)
        assertEquals(10f, turned.photo.layers.single().rotationDegrees, 1e-4f)
        assertEquals(0.25f, turned.photo.layers.single().centerX)
        assertEquals(-170f, doc.updateImageLayer(layer.copy(rotationDegrees = 190f), now).photo.layers.single().rotationDegrees, 1e-4f)
        assertEquals(4f, doc.updateImageLayer(layer.copy(width = 9f), now).photo.layers.single().width, "clamped")
        assertSame(doc, doc.updateImageLayer(layer.copy(assetId = "base"), now))
        assertSame(doc, doc.updateImageLayer(layer.copy(id = "missing"), now))
        assertSame(doc, doc.updateImageLayer(layer.copy(opacity = Float.NaN), now))
        assertSame(doc, doc.updateImageLayer(layer, now))
    }

    @Test
    fun moveImageLayer_reorders() {
        val doc = withLayers("a", "b", "c")
        fun order(d: ProjectDocument) = d.photo.layers.map { it.assetId }

        assertEquals(listOf("b", "c", "a"), order(doc.moveImageLayer("L1", 2, now)))
        assertEquals(listOf("c", "a", "b"), order(doc.moveImageLayer("L3", -5, now)))
        assertSame(doc, doc.moveImageLayer("L2", 1, now))
        assertSame(doc, doc.moveImageLayer("missing", 0, now))
    }

    @Test
    fun removeImageLayer_removesItsAssetButNeverTheBasePhoto() {
        val doc = withLayers("a", "b")

        val removed = doc.removeImageLayer("L1", now)
        assertEquals(listOf("L2"), removed.photo.layers.map { it.id })
        assertEquals(listOf("base", "b"), removed.assets.map { it.id })
        assertEquals(now, removed.updatedAtMillis)

        val sharing = doc.copy(photo = doc.photo.copy(layers = doc.photo.layers + ImageLayer(id = "L9", assetId = "a")))
        assertEquals(listOf("base", "a", "b"), sharing.removeImageLayer("L1", now).assets.map { it.id }, "still used")

        val onBase = doc.copy(photo = doc.photo.copy(layers = listOf(ImageLayer(id = "B", assetId = "base"))))
        assertEquals(listOf("base", "a", "b"), onBase.removeImageLayer("B", now).assets.map { it.id })
        assertSame(doc, doc.removeImageLayer("missing", now))
    }

    @Test
    fun editsSetUpdatedAt() {
        val doc = withLayers("a", "b")
        val later = 12_345L
        val layer = doc.photo.layers[0]
        val edits = mapOf<String, (ProjectDocument) -> ProjectDocument>(
            "transform" to { it.setPhotoTransform(ClipTransform(rotationDegrees = 180), later) },
            "grade" to { it.setPhotoGrade(ColorGrade(adjustments = Adjustments(vignette = 0.5f)), later) },
            "add" to { it.addImageLayers(listOf(image("c")), SequentialIds("N")::newId, later) },
            "update" to { it.updateImageLayer(layer.copy(opacity = 0.5f), later) },
            "move" to { it.moveImageLayer(layer.id, 1, later) },
            "remove" to { it.removeImageLayer(layer.id, later) },
        )
        edits.forEach { (name, edit) -> assertEquals(later, edit(doc).updatedAtMillis, name) }
    }

    @Test
    fun layerValidity() {
        val layer = ImageLayer(id = "L", assetId = "a")

        assertEquals(true, layer.isValid)
        assertEquals(false, layer.copy(centerX = 1.6f).isValid)
        assertEquals(false, layer.copy(width = 0.01f).isValid)
        assertEquals(false, layer.copy(opacity = -0.1f).isValid)
        assertEquals(false, layer.copy(rotationDegrees = 200f).isValid)
        assertEquals(true, layer.copy(rotationDegrees = 200f).normalized().isValid)
        assertEquals(1.5f, layer.copy(centerY = 3f).normalized().centerY)
    }

    @Test
    fun addImageLayers_reusesAnImageAlreadyInTheProject() {
        val doc = photoProject().addImageLayers(listOf(image("base"), image("logo"), image("logo")), SequentialIds("L")::newId, now)

        assertEquals(listOf("base", "logo"), doc.assets.map { it.id })
        assertEquals(listOf("base", "logo", "logo"), doc.photo.layers.map { it.assetId })
    }

    /** The picture an erase made of [id], kept in the project's folder. */
    private fun erased(id: String) = image(id).copy(uri = OwnedMedia.projectUri("$id.png"), mimeType = "image/png")

    @Test
    fun swapBasePhotoPutsTheNewPictureFirstAndKeepsTheEdit() {
        val edit = PhotoEdit(
            transform = ClipTransform(rotationDegrees = 90, crop = CropRect(0.1f, 0.1f, 0.9f, 0.9f)),
            grade = ColorGrade(adjustments = Adjustments(exposure = 0.2f)),
        )
        val doc = photoProject().copy(assets = listOf(audio("s", 1_000_000), image("base")), photo = edit)

        val swapped = doc.swapBasePhoto(erased("erase-1"), now)

        assertEquals("erase-1", swapped.basePhoto?.id)
        assertEquals(listOf("s", "erase-1"), swapped.assets.map { it.id }, "in the old photo's place; it leaves, unused")
        assertEquals(edit, swapped.photo, "crops and places are fractions: they hold for the new picture")
        assertEquals(now, swapped.updatedAtMillis)
        assertSame(swapped, swapped.swapBasePhoto(erased("erase-1"), now + 1), "the same picture again")
    }

    @Test
    fun theOldPhotoStaysWhenALayerUsesIt() {
        val layered = photoProject().addImageLayers(listOf(image("base"), image("a")), SequentialIds("L")::newId, now)
        assertEquals(listOf("base", "a"), layered.photo.layers.map { it.assetId })

        assertEquals(listOf("erase-1", "base", "a"), layered.swapBasePhoto(erased("erase-1"), now).assets.map { it.id })

        val behind = photoProject().copy(
            photo = PhotoEdit(cutout = PhotoCutout(OwnedMedia.projectUri("cutout-m.png"), CutoutBackground.Photo("base"))),
        )
        assertEquals(listOf("erase-1", "base"), behind.swapBasePhoto(erased("erase-1"), now).assets.map { it.id }, "behind the cut-out")
    }

    @Test
    fun aPictureAlreadyInTheProjectIsUsedInsteadOfACopy() {
        val layered = photoProject().addImageLayers(listOf(image("a")), SequentialIds("L")::newId, now)

        val swapped = layered.swapBasePhoto(image("copy").copy(uri = image("a").uri), now)

        assertEquals("a", swapped.basePhoto?.id)
        assertEquals(listOf("a"), swapped.assets.map { it.id })
        assertEquals(listOf("a"), swapped.photo.layers.map { it.assetId })
    }

    @Test
    fun aVideoProjectOrAVideoIsRefused() {
        val video = emptyDocument(ProjectType.VIDEO).copy(assets = listOf(image("base")))
        assertSame(video, video.swapBasePhoto(erased("x"), now))
        val doc = photoProject()
        assertSame(doc, doc.swapBasePhoto(video("v", 1_000_000), now), "not a picture")
        assertSame(doc, doc.swapBasePhoto(image("base").copy(uri = "content://media/external/images/media/other"), now), "its id is taken")
        val empty = emptyDocument(ProjectType.PHOTO)
        assertSame(empty, empty.swapBasePhoto(erased("x"), now), "no photo to swap")
    }
}
