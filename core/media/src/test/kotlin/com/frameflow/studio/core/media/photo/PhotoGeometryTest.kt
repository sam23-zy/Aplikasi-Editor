package com.frameflow.studio.core.media.photo

import android.graphics.Rect
import android.graphics.RectF
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.media.gl.PixelSize
import com.frameflow.studio.core.media.photo.PhotoSizeOption.Kind
import com.frameflow.studio.core.model.ClipTransform
import com.frameflow.studio.core.model.CropRect
import com.frameflow.studio.core.model.ImageLayer
import com.frameflow.studio.core.model.LayerPlacement
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PhotoGeometryTest {
    private fun image(width: Int, height: Int, rotation: Int = 0) = PhotoImage("file:///p.jpg", rotation, PixelSize(width, height))

    private fun assertCorners(expected: List<Float>, actual: FloatArray, message: String) {
        assertEquals(8, actual.size, message)
        expected.forEachIndexed { i, v -> assertEquals(v, actual[i], 1e-6f, "$message, value $i of ${actual.toList()}") }
    }

    @Test
    fun croppedSizeSwapsForQuarterTurns() {
        assertEquals(PixelSize(4000, 3000), PhotoGeometry.croppedSize(image(4000, 3000), ClipTransform()))
        assertEquals(PixelSize(3000, 4000), PhotoGeometry.croppedSize(image(4000, 3000), ClipTransform(rotationDegrees = 90)))
        assertEquals(PixelSize(3000, 4000), PhotoGeometry.croppedSize(image(4000, 3000, rotation = 270), ClipTransform()))
        assertEquals(PixelSize(4000, 3000), PhotoGeometry.croppedSize(image(4000, 3000, rotation = 90), ClipTransform(rotationDegrees = 90)))
        assertEquals(
            PixelSize(1500, 4000),
            PhotoGeometry.croppedSize(image(4000, 3000), ClipTransform(rotationDegrees = 90, crop = CropRect(0f, 0f, 0.5f, 1f))),
        )
    }

    @Test
    fun sourceCorners_identityTurnFlipAndCrop() {
        // Top-left, top-right, bottom-left, bottom-right; v = 0 is the stored picture's top.
        assertCorners(listOf(0f, 0f, 1f, 0f, 0f, 1f, 1f, 1f), PhotoGeometry.sourceCorners(0, ClipTransform()), "identity")
        assertCorners(listOf(0f, 1f, 0f, 0f, 1f, 1f, 1f, 0f), PhotoGeometry.sourceCorners(0, ClipTransform(rotationDegrees = 90)), "turned 90°")
        assertCorners(listOf(1f, 0f, 0f, 0f, 1f, 1f, 0f, 1f), PhotoGeometry.sourceCorners(0, ClipTransform(flipHorizontal = true)), "flipped")
        assertCorners(listOf(0f, 1f, 1f, 1f, 0f, 0f, 1f, 0f), PhotoGeometry.sourceCorners(0, ClipTransform(flipVertical = true)), "flipped upside down")
        assertCorners(
            listOf(0.5f, 0f, 1f, 0f, 0.5f, 1f, 1f, 1f),
            PhotoGeometry.sourceCorners(0, ClipTransform(crop = CropRect(0.5f, 0f, 1f, 1f))),
            "right half",
        )
        assertCorners(
            PhotoGeometry.sourceCorners(0, ClipTransform(rotationDegrees = 180)).toList(),
            PhotoGeometry.sourceCorners(90, ClipTransform(rotationDegrees = 90)),
            "EXIF 90° then a 90° turn",
        )
        assertCorners(listOf(1f, 1f, 0f, 1f, 1f, 0f, 0f, 0f), PhotoGeometry.sourceCorners(0, ClipTransform(rotationDegrees = 180)), "turned 180°")
    }

    @Test
    fun sourceCorners_inARegionAreRelativeToIt() {
        val corners = PhotoGeometry.sourceCorners(0, ClipTransform(crop = CropRect(0.5f, 0f, 1f, 1f)), RectF(0.5f, 0f, 1f, 1f))

        assertCorners(listOf(0f, 0f, 1f, 0f, 0f, 1f, 1f, 1f), corners, "the region is the crop")
    }

    @Test
    fun cropRegionMapsBackToStoredPixels() {
        assertEquals(
            Rect(1000, 1500, 3000, 3000),
            PhotoGeometry.cropRegion(image(4000, 3000), ClipTransform(crop = CropRect(0.25f, 0.5f, 0.75f, 1f))),
        )
        // Upright, the photo is 3000×4000; its top-left quarter is stored bottom-left.
        assertEquals(
            Rect(0, 1500, 2000, 3000),
            PhotoGeometry.cropRegion(image(4000, 3000, rotation = 90), ClipTransform(crop = CropRect(0f, 0f, 0.5f, 0.5f))),
        )
        assertEquals(Rect(0, 0, 4000, 3000), PhotoGeometry.cropRegion(image(4000, 3000), ClipTransform(rotationDegrees = 270)))
    }

    @Test
    fun layerCorners_centredHalfWidthSquareLayerInA2to1Frame() {
        val corners = PhotoGeometry.layerCorners(ImageLayer("L", "a", width = 0.5f), PixelSize(200, 100), layerAspect = 1f)

        assertCorners(listOf(-0.5f, 1f, 0.5f, 1f, -0.5f, -1f, 0.5f, -1f), corners, "NDC, y up")
    }

    @Test
    fun layerContains_followsRotation() {
        val frame = PixelSize(100, 100)
        val wide = ImageLayer("L", "a", width = 0.6f)

        assertTrue(PhotoGeometry.layerContains(wide, frame, layerAspect = 3f, x = 0.75f, y = 0.5f))
        assertFalse(PhotoGeometry.layerContains(wide, frame, layerAspect = 3f, x = 0.5f, y = 0.75f))

        val upright = wide.copy(rotationDegrees = 90f)
        assertTrue(PhotoGeometry.layerContains(upright, frame, layerAspect = 3f, x = 0.5f, y = 0.75f))
        assertFalse(PhotoGeometry.layerContains(upright, frame, layerAspect = 3f, x = 0.75f, y = 0.5f))
    }

    @Test
    fun fit_letterboxesTheFrameInTheBox() {
        assertEquals(RectF(0f, 25f, 100f, 75f), PhotoGeometry.fit(PixelSize(200, 100), PixelSize(100, 100)))
        assertEquals(RectF(25f, 0f, 75f, 100f), PhotoGeometry.fit(PixelSize(50, 100), PixelSize(100, 100)))
    }

    @Test
    fun previewSampleSize_staysWithinTheTextureLimit() {
        assertEquals(4, PhotoGeometry.previewSampleSize(PixelSize(12000, 12000), maxSide = 4096))
        assertEquals(1, PhotoGeometry.previewSampleSize(PixelSize(4096, 3000), maxSide = 4096))
        assertEquals(2, PhotoGeometry.previewSampleSize(PixelSize(4097, 100), maxSide = 4096))
    }

    @Test
    fun regionSampleSize_neverDecodesBelowTheTarget() {
        assertEquals(4, PhotoGeometry.regionSampleSize(Rect(0, 0, 4000, 3000), PixelSize(1000, 750)))
        assertEquals(2, PhotoGeometry.regionSampleSize(Rect(0, 0, 4000, 3000), PixelSize(1080, 810)))
        assertEquals(1, PhotoGeometry.regionSampleSize(Rect(0, 0, 4000, 3000), PixelSize(4000, 3000)))
        assertEquals(4, PhotoGeometry.regionSampleSize(Rect(0, 0, 3000, 4000), PixelSize(1000, 750)), "a turned region")
    }

    @Test
    fun tiles_coverTheRegionWithinTheTextureLimit() {
        val region = Rect(101, 7, 4101, 3007)
        val image = PixelSize(4200, 3100)
        val bounds = Rect(0, 0, image.width, image.height)
        for (sample in listOf(1, 2, 4)) {
            val tiles = PhotoGeometry.tiles(region, image, sample, maxSide = 512)

            assertTrue(tiles.size > 1, "sample $sample needs several tiles")
            assertEquals(region.width().toLong() * region.height(), tiles.sumOf { it.inner.width().toLong() * it.inner.height() }, "sample $sample")
            for (tile in tiles) {
                assertTrue(region.contains(tile.inner), "$tile inside the region")
                assertTrue(tile.texture.contains(tile.inner), "$tile texture holds its part")
                assertTrue(bounds.contains(tile.texture), "$tile inside the photo")
                assertTrue((tile.texture.width() + sample - 1) / sample <= 512, "$tile decodes within 512 wide")
                assertTrue((tile.texture.height() + sample - 1) / sample <= 512, "$tile decodes within 512 high")
                assertEquals(0, (tile.texture.left - region.left) % sample, "$tile starts on the sample grid")
                if (tile.inner.left > region.left) assertTrue(tile.inner.left - tile.texture.left >= PhotoGeometry.TILE_MARGIN * sample, "$tile margin")
                if (tile.inner.right < region.right) assertTrue(tile.texture.right - tile.inner.right >= PhotoGeometry.TILE_MARGIN * sample, "$tile margin")
            }
            for (a in tiles) for (b in tiles) if (a !== b) assertFalse(Rect.intersects(a.inner, b.inner), "$a overlaps $b")
        }
        assertEquals(listOf(PhotoGeometry.Tile(Rect(0, 0, 64, 48), Rect(0, 0, 64, 48))), PhotoGeometry.tiles(Rect(0, 0, 64, 48), PixelSize(64, 48), 1, maxSide = 2048))
    }

    @Test
    fun exportSizes_capByTextureAndMemory() {
        assertEquals(
            listOf(PhotoSizeOption(PixelSize(4096, 3072), Kind.LARGEST), PhotoSizeOption(PixelSize(2048, 1536), Kind.LONG_SIDE), PhotoSizeOption(PixelSize(1080, 810), Kind.LONG_SIDE)),
            PhotoGeometry.exportSizes(PixelSize(8000, 6000), maxTexture = 4096, maxPixels = Long.MAX_VALUE),
        )
        assertEquals(
            listOf(PhotoSizeOption(PixelSize(4000, 3000), Kind.LARGEST), PhotoSizeOption(PixelSize(2048, 1536), Kind.LONG_SIDE), PhotoSizeOption(PixelSize(1080, 810), Kind.LONG_SIDE)),
            PhotoGeometry.exportSizes(PixelSize(8000, 6000), maxTexture = 16384, maxPixels = 12_000_000),
        )
        assertEquals(
            listOf(PhotoSizeOption(PixelSize(3000, 4000), Kind.ORIGINAL), PhotoSizeOption(PixelSize(1536, 2048), Kind.LONG_SIDE), PhotoSizeOption(PixelSize(810, 1080), Kind.LONG_SIDE)),
            PhotoGeometry.exportSizes(PixelSize(3000, 4000), maxTexture = 8192, maxPixels = Long.MAX_VALUE),
        )
    }

    @Test
    fun textCorners_showTheDrawingAtThePlacementsScale() {
        // Drawn at half the scale asked for, a 200×100 drawing shows at 400×200 of a 1000×500 frame.
        val frame = PixelSize(1000, 500)
        assertCorners(
            listOf(0.3f, 0.3f, 0.7f, 0.3f, 0.3f, 0.7f, 0.7f, 0.7f),
            PhotoGeometry.textFrameCorners(LayerPlacement(scale = 1f), frame, 200, 100, drawnScale = 0.5f),
            "centred",
        )
        assertCorners(
            listOf(0.6f, 0.1f, 0.6f, 0.9f, 0.4f, 0.1f, 0.4f, 0.9f),
            PhotoGeometry.textFrameCorners(LayerPlacement(scale = 1f, rotationDegrees = 90f), frame, 200, 100, drawnScale = 0.5f),
            "a quarter turn clockwise takes the top-left corner to the top-right",
        )
        assertCorners(
            listOf(0.15f, 0.7f, 0.35f, 0.7f, 0.15f, 0.9f, 0.35f, 0.9f),
            PhotoGeometry.textFrameCorners(LayerPlacement(centerX = 0.25f, centerY = 0.8f, scale = 0.5f), frame, 200, 100, drawnScale = 0.5f),
            "moved and at half size",
        )
    }

    @Test
    fun borderBands_areTheirShareOfTheShorterSide() {
        // 10% of the 500 px side is 50 px: a tenth of the height and a twentieth of the width.
        val bands = PhotoGeometry.borderBands(0.1f, PixelSize(1000, 500))
        assertEquals(
            listOf(RectF(0f, 0f, 1f, 0.1f), RectF(0f, 0.9f, 1f, 1f), RectF(0f, 0.1f, 0.05f, 0.9f), RectF(0.95f, 0.1f, 1f, 0.9f)).map { it.toShortString() },
            bands.map { it.toShortString() },
        )
        assertTrue(PhotoGeometry.borderBands(0f, PixelSize(1000, 500)).isEmpty(), "no border at no width")
    }

    @Test
    fun exportSizes_stopAtTheMaxSide() {
        // Effects and perspective draw through frame-sized passes, which stop at 4096 a side.
        assertEquals(
            listOf(PhotoSizeOption(PixelSize(4096, 2731), Kind.LARGEST), PhotoSizeOption(PixelSize(2048, 1365), Kind.LONG_SIDE), PhotoSizeOption(PixelSize(1080, 720), Kind.LONG_SIDE)),
            PhotoGeometry.exportSizes(PixelSize(6000, 4000), maxTexture = 16384, maxPixels = Long.MAX_VALUE, maxSide = 4096),
        )
        assertEquals(
            listOf(PhotoSizeOption(PixelSize(3000, 4000), Kind.ORIGINAL), PhotoSizeOption(PixelSize(1536, 2048), Kind.LONG_SIDE), PhotoSizeOption(PixelSize(810, 1080), Kind.LONG_SIDE)),
            PhotoGeometry.exportSizes(PixelSize(3000, 4000), maxTexture = 16384, maxPixels = Long.MAX_VALUE, maxSide = 4096),
            "within it, as before",
        )
        assertEquals(
            listOf(PhotoSizeOption(PixelSize(2048, 1536), Kind.LARGEST), PhotoSizeOption(PixelSize(1080, 810), Kind.LONG_SIDE)),
            PhotoGeometry.exportSizes(PixelSize(8000, 6000), maxTexture = 2048, maxPixels = Long.MAX_VALUE, maxSide = 4096),
            "the GPU's limit still holds",
        )
    }

    @Test
    fun exportSizes_smallPhotoOffersOnlyOriginal() {
        assertEquals(
            listOf(PhotoSizeOption(PixelSize(900, 600), Kind.ORIGINAL)),
            PhotoGeometry.exportSizes(PixelSize(900, 600), maxTexture = 4096, maxPixels = Long.MAX_VALUE),
        )
    }
}
