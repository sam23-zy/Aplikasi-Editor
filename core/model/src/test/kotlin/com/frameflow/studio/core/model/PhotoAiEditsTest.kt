package com.frameflow.studio.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class PhotoAiEditsTest {
    private val now = 9_000L
    private val mask = OwnedMedia.projectUri("cutout-m1.png")

    /** A photo project: base photo "p", layer "l" showing "a", and a sound "s" that is not a picture. */
    private fun project(): ProjectDocument =
        emptyDocument(ProjectType.PHOTO)
            .copy(assets = listOf(image("p"), audio("s", 1_000_000)))
            .addImageLayers(listOf(image("a")), { "l" }, 1_000)

    private fun cutoutPicture(id: String) = image(id).copy(uri = OwnedMedia.projectUri("cutout-$id.png"), mimeType = "image/png")

    private fun ProjectDocument.ids() = assets.map { it.id }

    private fun face(points: Int = 8): FaceShape {
        val ring = List(points) { i ->
            val angle = 2 * Math.PI * i / points
            FacePoint((0.5 + 0.2 * Math.cos(angle)).toFloat(), (0.5 + 0.25 * Math.sin(angle)).toFloat())
        }
        val small = List(4) { i -> FacePoint(0.4f + 0.02f * (i % 2), 0.4f + 0.02f * (i / 2)) }
        return FaceShape(ring, small, small, small, small, small, small)
    }

    @Test
    fun aValidCutoutIsSet() {
        val doc = project()

        val cut = doc.setPhotoCutout(PhotoCutout(mask), now)

        assertEquals(PhotoCutout(mask, CutoutBackground.None, feather = 0.3f, edge = 0f), cut.photo.cutout)
        assertEquals(now, cut.updatedAtMillis)
        assertSame(cut, cut.setPhotoCutout(PhotoCutout(mask), now + 1), "unchanged")
        assertNull(cut.setPhotoCutout(null, now).photo.cutout)
    }

    @Test
    fun aMaskThatIsNotACutoutPngIsRefused() {
        val doc = project()
        val bad = listOf(
            OwnedMedia.projectUri("rec-1.m4a"),
            "content://x/1.png",
            OwnedMedia.projectUri("cutout-1.jpg"),
            OwnedMedia.projectUri("cutout-.png"),
            OwnedMedia.projectUri("cutout-" + "a".repeat(65) + ".png"),
            OwnedMedia.projectUri("cutout-a.b.png"),
        )
        for (uri in bad) assertSame(doc, doc.setPhotoCutout(PhotoCutout(uri), now), uri)
        assertTrue(OwnedMedia.isCutoutFile(OwnedMedia.projectUri("cutout-" + "a".repeat(64) + ".png")))
        assertTrue(OwnedMedia.isCutoutFile(OwnedMedia.projectUri("cutout-3f2a_B-9.png")))
        assertFalse(OwnedMedia.isCutoutFile("cutout-1.png"), "not a project file")
    }

    @Test
    fun outOfRangeFeatherOrEdgeIsRefused() {
        val doc = project()
        for (cutout in listOf(
            PhotoCutout(mask, feather = 1.5f),
            PhotoCutout(mask, feather = -0.1f),
            PhotoCutout(mask, feather = Float.NaN),
            PhotoCutout(mask, edge = 1.5f),
            PhotoCutout(mask, edge = -1.5f),
        )) {
            assertSame(doc, doc.setPhotoCutout(cutout, now), "$cutout")
        }
        assertEquals(-1f, doc.setPhotoCutout(PhotoCutout(mask, feather = 1f, edge = -1f), now).photo.cutout?.edge)
        assertEquals(1f, doc.setPhotoCutout(PhotoCutout(mask, feather = 0f, edge = 1f), now).photo.cutout?.edge)
    }

    @Test
    fun aPhotoBackgroundMustBeAProjectImage() {
        val doc = project()

        assertEquals(CutoutBackground.Photo("a"), doc.setPhotoCutout(PhotoCutout(mask, CutoutBackground.Photo("a")), now).photo.cutout?.background)
        assertSame(doc, doc.setPhotoCutout(PhotoCutout(mask, CutoutBackground.Photo("missing")), now), "no such asset")
        assertSame(doc, doc.setPhotoCutout(PhotoCutout(mask, CutoutBackground.Photo("s")), now), "a sound")
        assertSame(doc, doc.setPhotoCutout(PhotoCutout(mask, CutoutBackground.Colour(0x80FFFFFF)), now), "see-through colour")
        assertSame(doc, doc.setPhotoCutout(PhotoCutout(mask, CutoutBackground.Blur(1.5f)), now), "too much blur")
        assertEquals(
            CutoutBackground.Colour(0xFFF3EBDD),
            doc.setPhotoCutout(PhotoCutout(mask, CutoutBackground.Colour(0xFFF3EBDD)), now).photo.cutout?.background,
        )
    }

    @Test
    fun settingTheBackgroundPhotoAddsOrReusesTheAsset() {
        val doc = project()
        assertSame(doc, doc.setCutoutBackgroundPhoto(image("b"), now), "no cut-out yet")
        val cut = doc.setPhotoCutout(PhotoCutout(mask, feather = 0.6f), now)

        val withB = cut.setCutoutBackgroundPhoto(image("b"), now)
        assertEquals(listOf("p", "s", "a", "b"), withB.ids())
        assertEquals(PhotoCutout(mask, CutoutBackground.Photo("b"), feather = 0.6f), withB.photo.cutout)

        val sameFile = image("b2").copy(uri = image("b").uri)
        val again = withB.setCutoutBackgroundPhoto(sameFile, now)
        assertSame(withB, again, "the same file is the same background")

        assertSame(cut, cut.setCutoutBackgroundPhoto(video("v", 1_000_000), now), "not a photo")
        val byLayer = cut.setCutoutBackgroundPhoto(image("a"), now)
        assertEquals(CutoutBackground.Photo("a"), byLayer.photo.cutout?.background)
        assertEquals(listOf("p", "s", "a"), byLayer.ids(), "the layer's photo is reused")
    }

    @Test
    fun aCutoutBackgroundPhotoIsNotDroppedWithALayer() {
        val doc = project().setPhotoCutout(PhotoCutout(mask, CutoutBackground.Photo("a")), now)

        val removed = doc.removeImageLayer("l", now)

        assertEquals(emptyList(), removed.photo.layers)
        assertTrue("a" in removed.ids())
        assertTrue(removed.usesAsset("a"))
    }

    @Test
    fun removingTheCutoutDropsItsUnusedBackgroundPhoto() {
        val withB = project().setPhotoCutout(PhotoCutout(mask), now).setCutoutBackgroundPhoto(image("b"), now)

        assertEquals(listOf("p", "s", "a"), withB.setPhotoCutout(null, now).ids())
        assertEquals(
            listOf("p", "s", "a"),
            withB.setPhotoCutout(PhotoCutout(mask, CutoutBackground.Blur()), now).ids(),
            "another background drops it too",
        )
        val byLayer = project().setPhotoCutout(PhotoCutout(mask, CutoutBackground.Photo("a")), now)
        assertEquals(listOf("p", "s", "a"), byLayer.setPhotoCutout(null, now).ids(), "a photo a layer shows stays")
    }

    @Test
    fun retouchKeepsAtMostTenValidFaces() {
        val doc = project()

        val ten = PhotoRetouch(List(10) { face() })
        assertEquals(ten, doc.setPhotoRetouch(ten, now).photo.retouch)
        assertEquals(PhotoRetouch(listOf(face()), smooth = 0.5f, even = 0.3f, eyes = 0.3f, teeth = 0f), PhotoRetouch(listOf(face())))
        assertSame(doc, doc.setPhotoRetouch(PhotoRetouch(List(11) { face() }), now), "eleven faces")
        assertSame(doc, doc.setPhotoRetouch(PhotoRetouch(emptyList()), now), "no face")
        assertSame(doc, doc.setPhotoRetouch(PhotoRetouch(listOf(face().copy(oval = face(2).oval))), now), "a two-point oval")
        assertSame(doc, doc.setPhotoRetouch(PhotoRetouch(listOf(face(65))), now), "65 points")
        assertSame(doc, doc.setPhotoRetouch(PhotoRetouch(listOf(face()), smooth = 1.5f), now), "too smooth")
        assertSame(doc, doc.setPhotoRetouch(PhotoRetouch(listOf(face()), teeth = -0.1f), now), "negative")
        val far = face().copy(leftEye = listOf(FacePoint(2f, 0f), FacePoint(0f, 0f), FacePoint(0f, 1f)))
        assertSame(doc, doc.setPhotoRetouch(PhotoRetouch(listOf(far)), now), "a point far outside")
        assertNull(doc.setPhotoRetouch(ten, now).setPhotoRetouch(null, now).photo.retouch)
    }

    @Test
    fun aRetouchIsActiveWhenAnyStrengthIsAboveZero() {
        assertFalse(PhotoRetouch(listOf(face()), smooth = 0f, even = 0f, eyes = 0f, teeth = 0f).isActive)
        assertTrue(PhotoRetouch(listOf(face()), smooth = 0f, even = 0f, eyes = 0f, teeth = 0.01f).isActive)
        assertTrue(PhotoRetouch(listOf(face()), smooth = 0.2f, even = 0f, eyes = 0f, teeth = 0f).isActive)
        assertTrue(PhotoRetouch(listOf(face())).isActive)
    }

    @Test
    fun swapLayerPictureKeepsThePlacement() {
        val placed = project().let { doc ->
            doc.updateImageLayer(doc.photo.layers.single().copy(centerX = 0.3f, width = 0.6f, rotationDegrees = 30f, opacity = 0.5f), now)
        }

        val swapped = placed.swapLayerPicture("l", cutoutPicture("c"), now)

        val layer = swapped.photo.layers.single()
        assertEquals(ImageLayer(id = "l", assetId = "c", centerX = 0.3f, width = 0.6f, rotationDegrees = 30f, opacity = 0.5f), layer)
        assertEquals(listOf("p", "s", "c"), swapped.ids(), "the old picture left with nothing showing it")
        assertEquals(now, swapped.updatedAtMillis)
        assertSame(placed, placed.swapLayerPicture("l", video("v", 1_000_000), now), "not a picture")
        assertSame(placed, placed.swapLayerPicture("nope", cutoutPicture("c"), now), "no such layer")
        assertSame(placed, placed.swapLayerPicture("l", cutoutPicture("p").copy(uri = "content://other"), now), "an id in use")
    }

    @Test
    fun swapOverlayPictureOnlyForPhotoOverlays() {
        val trackIds = SequentialIds("track")
        val doc = emptyDocument()
            .appendAssets(listOf(video("v1", 10_000_000)), 3_000_000, SequentialIds("c")::newId, 1_000)
            .addOverlay(image("i1"), 1_000_000, "o1", trackIds::newId, 1_000)
            .addOverlay(video("v2", 2_000_000), 1_000_000, "o2", trackIds::newId, 1_000)
        val photoOverlay = doc.timeline.clips.single { it.id == "o1" }

        val swapped = doc.swapOverlayPicture("o1", cutoutPicture("c"), now)

        assertEquals(photoOverlay.copy(assetId = "c"), swapped.timeline.clips.single { it.id == "o1" })
        assertFalse("i1" in swapped.ids(), "the old picture left with nothing showing it")
        assertTrue("c" in swapped.ids())
        assertSame(doc, doc.swapOverlayPicture("c1", cutoutPicture("c"), now), "a main clip")
        assertSame(doc, doc.swapOverlayPicture("o2", cutoutPicture("c"), now), "a video overlay")
        assertSame(doc, doc.swapOverlayPicture("o1", video("v3", 1_000_000), now), "not a picture")
    }

    @Test
    fun videoProjectsRefuseCutouts() {
        val video = emptyDocument(ProjectType.VIDEO).copy(assets = listOf(image("p")))

        assertSame(video, video.setPhotoCutout(PhotoCutout(mask), now))
        assertSame(video, video.setPhotoRetouch(PhotoRetouch(listOf(face())), now))
        assertSame(video, video.setCutoutBackgroundPhoto(image("b"), now))
    }

    @Test
    fun theBasePhotoIsUsedOnlyInPhotoProjects() {
        assertTrue(project().usesAsset("p"))
        assertFalse(project().usesAsset("s"))
        assertFalse(emptyDocument(ProjectType.VIDEO).copy(assets = listOf(image("p"))).usesAsset("p"))
    }
}
