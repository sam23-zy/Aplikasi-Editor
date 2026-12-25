package com.frameflow.studio.core.ai.framing

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.ai.faceContours
import com.google.mlkit.vision.face.FaceContour
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FaceShapesTest {
    @Test
    fun contoursMapBackFromTheCrop() {
        val contours = faceContours(0f, 0f, 100f)
        val first = contours.points.getValue(FaceContour.FACE).first()

        val shape = assertNotNull(FaceShapes.toPhoto(contours, cropLeft = 100, cropTop = 50, photoWidth = 400, photoHeight = 200))

        assertEquals((first.x + 100) / 400, shape.oval.first().x, 1e-5f)
        assertEquals((first.y + 50) / 200, shape.oval.first().y, 1e-5f)
        assertTrue(shape.isValid)
    }

    @Test
    fun anEnlargedCropIsScaledBack() {
        val contours = faceContours(0f, 0f, 200f)
        val first = contours.points.getValue(FaceContour.FACE).first()

        val shape = assertNotNull(FaceShapes.toPhoto(contours, cropLeft = 10, cropTop = 20, photoWidth = 400, photoHeight = 200, cropScale = 2f))

        assertEquals((first.x / 2 + 10) / 400, shape.oval.first().x, 1e-5f)
        assertEquals((first.y / 2 + 20) / 200, shape.oval.first().y, 1e-5f)
    }

    @Test
    fun browsAndLipsAreClosedPolygons() {
        val contours = faceContours(0f, 0f, 100f)

        val shape = assertNotNull(FaceShapes.toPhoto(contours, 0, 0, 100, 100))

        assertEquals(listOf(36, 16, 16, 10, 10, 20, 18), shape.polygons.map { it.size })
        // A brow runs along its top edge, then back along its bottom edge.
        val top = contours.points.getValue(FaceContour.LEFT_EYEBROW_TOP)
        val bottom = contours.points.getValue(FaceContour.LEFT_EYEBROW_BOTTOM)
        assertEquals(top.first().x / 100, shape.leftBrow.first().x, 1e-5f)
        assertEquals(bottom.last().x / 100, shape.leftBrow[5].x, 1e-5f)
        assertEquals(bottom.first().x / 100, shape.leftBrow.last().x, 1e-5f)
        val lowerLip = contours.points.getValue(FaceContour.LOWER_LIP_BOTTOM)
        assertEquals(lowerLip.last().x / 100, shape.outerLips[11].x, 1e-5f)
        val innerLower = contours.points.getValue(FaceContour.LOWER_LIP_TOP)
        assertEquals(innerLower.first().y / 100, shape.innerMouth.last().y, 1e-5f)
    }

    @Test
    fun aMissingContourDropsTheFace() {
        val contours = faceContours(0f, 0f, 100f)

        assertNull(FaceShapes.toPhoto(FaceContours(contours.points - FaceContour.LOWER_LIP_TOP), 0, 0, 100, 100))
        assertNull(FaceShapes.toPhoto(FaceContours(contours.points + (FaceContour.FACE to emptyList())), 0, 0, 100, 100))
    }
}
