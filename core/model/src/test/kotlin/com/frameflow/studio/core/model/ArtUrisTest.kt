package com.frameflow.studio.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ArtUrisTest {
    @Test
    fun stickerUrisRoundTrip() {
        assertEquals("ff-sticker:party-hat", OwnedMedia.stickerUri("party-hat"))
        assertEquals("party-hat", OwnedMedia.stickerId("ff-sticker:party-hat"))
        listOf("ff-sticker:Heart", "ff-sticker:", "ff-sticker:a/b", "ff-sticker:" + "a".repeat(33), "ff-sticker:-a", "ff-sound:heart")
            .forEach { assertNull(OwnedMedia.stickerId(it), it) }
        assertFailsWith<IllegalArgumentException> { OwnedMedia.stickerUri("Heart") }
    }

    @Test
    fun shapeUrisRoundTrip() {
        val star = ShapeSpec(ShapeKind.STAR, 0xFFFFCC00.toInt(), filled = true)
        assertEquals("ff-shape:star-ffffcc00-fill", OwnedMedia.shapeUri(star))
        assertEquals(star, OwnedMedia.shapeSpec("ff-shape:star-ffffcc00-fill"))
        assertEquals(ShapeSpec(ShapeKind.ROUNDED, 0x80FFFFFF.toInt(), false), OwnedMedia.shapeSpec("ff-shape:rounded-80ffffff-outline"))
        assertEquals("ff-shape:line-00000000-outline", OwnedMedia.shapeUri(ShapeSpec(ShapeKind.LINE, 0, filled = false)))
        listOf(
            "ff-shape:hexagon-ffffffff-fill",
            "ff-shape:star-fff-fill",
            "ff-shape:star-ffffffff-solid",
            "ff-shape:star-FFFFFFFF-fill",
            "ff-shape:STAR-ffffffff-fill",
            "ff-sticker:star",
        ).forEach { assertNull(OwnedMedia.shapeSpec(it), it) }
    }

    @Test
    fun sizedArtRoundTrips() {
        assertEquals("ff-bg:sunset-1080x1920", OwnedMedia.backgroundUri("sunset", 1080, 1920))
        assertEquals(SizedArt("sunset", 1080, 1920), OwnedMedia.background("ff-bg:sunset-1080x1920"))
        assertEquals("ff-frame:film-1920x1080", OwnedMedia.frameUri("film", 1920, 1080))
        assertEquals(SizedArt("film", 1920, 1080), OwnedMedia.frame("ff-frame:film-1920x1080"))
        assertEquals(SizedArt("deep-sea", 16, 4096), OwnedMedia.background("ff-bg:deep-sea-16x4096"))
        assertNull(OwnedMedia.background("ff-bg:sunset-8x8"))
        assertNull(OwnedMedia.frame("ff-frame:film-5000x1080"))
        assertNull(OwnedMedia.frame("ff-bg:film-1920x1080"))
        assertNull(OwnedMedia.background("ff-bg:sunset"))
        assertNull(OwnedMedia.background("ff-bg:Sunset-1080x1920"))
        assertFailsWith<IllegalArgumentException> { OwnedMedia.backgroundUri("sunset", 8, 8) }
    }

    @Test
    fun artKindsAreTold() {
        assertTrue(OwnedMedia.isOverlayArt("ff-frame:film-1920x1080"))
        assertTrue(OwnedMedia.isOverlayArt("ff-sticker:heart"))
        assertTrue(OwnedMedia.isOverlayArt("ff-shape:star-ffffcc00-fill"))
        assertFalse(OwnedMedia.isOverlayArt("ff-bg:sunset-1080x1920"))
        assertTrue(OwnedMedia.isArt("ff-bg:sunset-1080x1920"))
        assertFalse(OwnedMedia.isArt("ff-sound:whoosh"))
        assertFalse(OwnedMedia.isArt("content://media/1"))
    }

    @Test
    fun artSizesKeepTheCanvasShape() {
        assertEquals(ArtSize(1080, 1920), ArtSizes.forAspect(AspectRatio.Portrait9x16))
        assertEquals(ArtSize(1920, 1080), ArtSizes.forAspect(AspectRatio.Landscape16x9))
        assertEquals(ArtSize(1536, 1920), ArtSizes.forAspect(AspectRatio.Portrait4x5))
        assertEquals(ArtSize(1920, 822), ArtSizes.forAspect(AspectRatio.Cinema21x9))
        assertEquals(ArtSize(1920, 1920), ArtSizes.forAspect(AspectRatio.Square))
    }

    @Test
    fun builtinFontIdsAreValid() {
        assertEquals("builtin:bebas", TextStyle.builtin("bebas"))
        assertTrue(TextStyle(fontId = TextStyle.builtin("bebas")).isValid)
        assertTrue(TextStyle(fontId = "builtin:press-start").isValid)
        assertFalse(TextStyle(fontId = "builtin:Bebas").isValid)
        assertFalse(TextStyle(fontId = "builtin:").isValid)
    }
}
