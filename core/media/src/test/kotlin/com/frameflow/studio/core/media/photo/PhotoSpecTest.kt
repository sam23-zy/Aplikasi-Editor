package com.frameflow.studio.core.media.photo

import com.frameflow.studio.core.media.gl.PixelSize
import com.frameflow.studio.core.model.Adjustments
import com.frameflow.studio.core.model.AspectRatio
import com.frameflow.studio.core.model.Canvas
import com.frameflow.studio.core.model.ClipTransform
import com.frameflow.studio.core.model.ColorGrade
import com.frameflow.studio.core.model.CutoutBackground
import com.frameflow.studio.core.model.EffectChoice
import com.frameflow.studio.core.model.EffectKind
import com.frameflow.studio.core.model.ImageLayer
import com.frameflow.studio.core.model.LayerPlacement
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
import com.frameflow.studio.core.model.ResolutionPreset
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Test

class PhotoSpecTest {
    private fun image(id: String, rotation: Int = 0) = MediaAsset(
        id = id,
        uri = "content://media/external/images/media/$id",
        kind = MediaKind.IMAGE,
        displayName = "$id.jpg",
        width = 4000,
        height = 3000,
        rotationDegrees = rotation,
    )

    private fun document(assets: List<MediaAsset>, photo: PhotoEdit = PhotoEdit()) = ProjectDocument(
        id = "p",
        name = "P",
        type = ProjectType.PHOTO,
        canvas = Canvas(AspectRatio.Square, ResolutionPreset.P1080, frameRate = 30),
        assets = assets,
        photo = photo,
        createdAtMillis = 1,
        updatedAtMillis = 1,
    )

    @Test
    fun of_takesTheBasePhotoItsEditsAndLayers() {
        val edit = PhotoEdit(
            transform = ClipTransform(rotationDegrees = 90),
            grade = ColorGrade(adjustments = Adjustments(contrast = 0.3f)),
            layers = listOf(ImageLayer("L1", "sticker"), ImageLayer("L2", "gone"), ImageLayer("L3", "base")),
        )
        val spec = PhotoSpec.of(document(listOf(image("base", rotation = 270), image("sticker")), edit))!!

        assertEquals(PhotoImage("content://media/external/images/media/base", 270, PixelSize(4000, 3000)), spec.base)
        assertEquals(edit.transform, spec.transform)
        assertEquals(edit.grade, spec.grade)
        assertEquals(listOf("L1", "L3"), spec.layers.map { it.layer.id }, "a layer whose photo is gone is left out")
        assertEquals("content://media/external/images/media/sticker", spec.layers[0].image.uri)
    }

    @Test
    fun of_takesTheTextsBorderEffectsAndPerspective() {
        val edit = PhotoEdit(
            texts = listOf(PhotoText("t1", "Hello"), PhotoText("t2", "There", placement = LayerPlacement(centerY = 0.2f))),
            border = PhotoBorder(width = 0.1f, colorArgb = 0xFF102030.toInt()),
            effects = listOf(EffectChoice(EffectKind.BLUR, 0.4f), EffectChoice(EffectKind.FILM)),
            perspective = Perspective(vertical = 0.5f, horizontal = -0.25f),
        )
        val spec = PhotoSpec.of(document(listOf(image("base")), edit))!!

        assertEquals(edit.texts, spec.texts)
        assertEquals(edit.border, spec.border)
        assertEquals(edit.effects, spec.effects)
        assertEquals(edit.perspective, spec.perspective)
        assertTrue(spec.needsPasses)
    }

    @Test
    fun passesAreNeededOnlyForPerspectiveOrAnEffectThatShows() {
        val plain = PhotoSpec.of(document(listOf(image("base")), PhotoEdit(texts = listOf(PhotoText("t1", "Hi")), border = PhotoBorder())))!!
        assertFalse(plain.needsPasses, "texts and a border draw straight onto the picture")
        assertFalse(plain.copy(effects = listOf(EffectChoice(EffectKind.GLOW, 0f))).needsPasses, "an effect at no intensity shows nothing")
        assertTrue(plain.copy(effects = listOf(EffectChoice(EffectKind.GLOW, 0.1f))).needsPasses)
        assertTrue(plain.copy(perspective = Perspective(horizontal = 0.1f)).needsPasses)
    }

    @Test
    fun of_withoutAPhotoIsNull() {
        assertNull(PhotoSpec.of(document(emptyList())))
    }

    private fun projectImage(id: String) = image(id).copy(uri = OwnedMedia.projectUri("$id.png"))

    /** Project files live in the project's folder; anything else is opened as it is. */
    private val uriOf: (String) -> String = { uri -> OwnedMedia.projectFileName(uri)?.let { "file:///projects/p/media/$it" } ?: uri }

    @Test
    fun projectFilesAreResolved() {
        val edit = PhotoEdit(
            layers = listOf(ImageLayer("L1", "layer"), ImageLayer("L2", "sticker")),
            cutout = PhotoCutout(OwnedMedia.projectUri("cutout-m1.png"), background = CutoutBackground.Photo("behind")),
        )
        val spec = PhotoSpec.of(document(listOf(projectImage("base"), projectImage("layer"), image("sticker"), projectImage("behind")), edit), uriOf)!!

        assertEquals("file:///projects/p/media/base.png", spec.base.uri)
        assertEquals("file:///projects/p/media/layer.png", spec.layers[0].image.uri)
        assertEquals("content://media/external/images/media/sticker", spec.layers[1].image.uri)
        val cutout = spec.cutout!!
        assertEquals("file:///projects/p/media/cutout-m1.png", cutout.maskUri)
        assertEquals(CutoutBackground.Photo("behind"), cutout.background)
        assertEquals(PhotoImage("file:///projects/p/media/behind.png", 0, PixelSize(4000, 3000)), cutout.backgroundImage)
        assertEquals(PhotoCutout.DEFAULT_FEATHER, cutout.feather)
        assertEquals(0f, cutout.edge)
    }

    @Test
    fun aCutoutNeedsPasses() {
        val cutout = PhotoCutout(OwnedMedia.projectUri("cutout-m1.png"), background = CutoutBackground.Colour(0xFFFFFFFF), feather = 0.6f, edge = -0.2f)
        val spec = PhotoSpec.of(document(listOf(image("base")), PhotoEdit(cutout = cutout)))!!

        assertTrue(spec.needsPasses)
        assertFalse(spec.isTransparent, "a colour fills the background")
        assertEquals(CutoutSpec(OwnedMedia.projectUri("cutout-m1.png"), CutoutBackground.Colour(0xFFFFFFFF), null, 0.6f, -0.2f), spec.cutout)
        assertNull(spec.retouch)
    }

    @Test
    fun noneBackgroundIsTransparent() {
        val none = PhotoSpec.of(document(listOf(image("base")), PhotoEdit(cutout = PhotoCutout(OwnedMedia.projectUri("cutout-m1.png")))))!!
        val plain = PhotoSpec.of(document(listOf(image("base"))))!!

        assertTrue(none.isTransparent)
        assertFalse(plain.isTransparent)
        assertFalse(none.copy(cutout = none.cutout!!.copy(background = CutoutBackground.Blur())).isTransparent)
    }

    @Test
    fun aRetouchComesThrough() {
        val face = com.frameflow.studio.core.model.FaceShape(
            oval = square(), leftEye = square(), rightEye = square(), leftBrow = square(), rightBrow = square(), outerLips = square(), innerMouth = square(),
        )
        val retouch = PhotoRetouch(faces = listOf(face), smooth = 0.7f)

        val spec = PhotoSpec.of(document(listOf(image("base")), PhotoEdit(retouch = retouch)))!!

        assertEquals(retouch, spec.retouch)
        assertTrue(spec.needsPasses)
    }

    @Test
    fun aRetouchAtZeroNeedsNoPasses() {
        val face = com.frameflow.studio.core.model.FaceShape(
            oval = square(), leftEye = square(), rightEye = square(), leftBrow = square(), rightBrow = square(), outerLips = square(), innerMouth = square(),
        )
        val retouch = PhotoRetouch(faces = listOf(face), smooth = 0f, even = 0f, eyes = 0f, teeth = 0f)

        val spec = PhotoSpec.of(document(listOf(image("base")), PhotoEdit(retouch = retouch)))!!

        assertEquals(retouch, spec.retouch)
        assertFalse(spec.needsPasses)
    }

    private fun square() = listOf(
        com.frameflow.studio.core.model.FacePoint(0.4f, 0.4f),
        com.frameflow.studio.core.model.FacePoint(0.6f, 0.4f),
        com.frameflow.studio.core.model.FacePoint(0.6f, 0.6f),
    )
}
