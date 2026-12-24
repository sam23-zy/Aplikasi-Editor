package com.frameflow.studio.core.media.photo

import com.frameflow.studio.core.model.Perspective
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Test

class PerspectiveWarpTest {
    private val steps = listOf(-1f, -0.5f, 0f, 0.5f, 1f)

    @Test
    fun noPerspectiveShowsTheWholePicture() {
        assertQuad(floatArrayOf(0f, 0f, 1f, 0f, 0f, 1f, 1f, 1f), PerspectiveWarp.sourceQuad(Perspective()))
    }

    @Test
    fun cornersMapToTheQuad() {
        for (v in steps) for (h in steps) {
            val quad = PerspectiveWarp.sourceQuad(Perspective(vertical = v, horizontal = h))
            val homography = PerspectiveWarp.squareToQuad(quad)
            val square = floatArrayOf(0f, 0f, 1f, 0f, 0f, 1f, 1f, 1f)
            for (corner in 0 until 4) {
                val mapped = PerspectiveWarp.map(homography, square[2 * corner], square[2 * corner + 1])
                assertEquals(quad[2 * corner], mapped[0], 1e-5f, "v $v h $h corner $corner x")
                assertEquals(quad[2 * corner + 1], mapped[1], 1e-5f, "v $v h $h corner $corner y")
            }
        }
    }

    @Test
    fun theMiddleOfAnEdgeStaysOnIt() {
        val quad = PerspectiveWarp.sourceQuad(Perspective(vertical = 1f))
        val top = PerspectiveWarp.map(PerspectiveWarp.squareToQuad(quad), 0.5f, 0f)
        assertEquals(0.5f, top[0], 1e-5f)
        assertEquals(0f, top[1], 1e-5f, "the top edge maps onto the quad's top edge")
    }

    @Test
    fun quadStaysInsideThePicture() {
        for (v in steps) for (h in steps) {
            val quad = PerspectiveWarp.sourceQuad(Perspective(vertical = v, horizontal = h))
            assertTrue(quad.all { it in 0f..1f }, "v $v h $h: ${quad.toList()}")
        }
    }

    @Test
    fun verticalNarrowsTheTop() {
        val quad = PerspectiveWarp.sourceQuad(Perspective(vertical = 1f))
        assertQuad(floatArrayOf(0.15f, 0f, 0.85f, 0f, 0f, 1f, 1f, 1f), quad)
        val bottom = PerspectiveWarp.sourceQuad(Perspective(vertical = -1f))
        assertQuad(floatArrayOf(0f, 0f, 1f, 0f, 0.15f, 1f, 0.85f, 1f), bottom, "below 0 narrows the bottom")
    }

    @Test
    fun horizontalNarrowsTheRight() {
        val quad = PerspectiveWarp.sourceQuad(Perspective(horizontal = 1f))
        assertQuad(floatArrayOf(0f, 0f, 1f, 0.15f, 0f, 1f, 1f, 0.85f), quad)
        val left = PerspectiveWarp.sourceQuad(Perspective(horizontal = -0.5f))
        assertQuad(floatArrayOf(0f, 0.075f, 1f, 0f, 0f, 0.925f, 1f, 1f), left, "below 0 narrows the left")
    }

    private fun assertQuad(expected: FloatArray, actual: FloatArray, message: String = "") {
        assertEquals(8, actual.size)
        for (i in 0 until 8) assertEquals(expected[i], actual[i], 1e-6f, "$message [${actual.toList()}] at $i")
    }
}
