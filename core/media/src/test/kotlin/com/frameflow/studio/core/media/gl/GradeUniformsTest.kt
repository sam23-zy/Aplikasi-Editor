package com.frameflow.studio.core.media.gl

import com.frameflow.studio.core.media.color.CurveTable
import com.frameflow.studio.core.media.color.Lut3d
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Test

class GradeUniformsTest {

    private fun java.nio.ByteBuffer.texel(width: Int, x: Int, y: Int): List<Int> =
        (0..3).map { get((y * width + x) * 4 + it).toInt() and 0xFF }

    @Test
    fun atlasPutsEachEntryAtItsTexel() {
        val half = Lut3d.bake(3) { p -> for (i in 0..2) p[i] /= 2f }

        val atlas = GradeUniforms.lutAtlas(half)

        assertEquals(9 * 3 * 4, atlas.capacity())
        assertTrue(atlas.isDirect)
        // Texel (x = b·size + r, y = g): entry (r=2, g=1, b=2) is (0.5, 0.25, 0.5).
        assertEquals(listOf(128, 64, 128, 255), atlas.texel(9, 2 * 3 + 2, 1))
        assertEquals(listOf(0, 0, 0, 255), atlas.texel(9, 0, 0))
        // Entry (r=1, g=2, b=0) is (0.25, 0.5, 0).
        assertEquals(listOf(64, 128, 0, 255), atlas.texel(9, 1, 2))
        assertEquals(0, atlas.position())
    }

    @Test
    fun curveTextureRounds() {
        val table = CurveTable(
            red = FloatArray(256) { it / 255f },
            green = FloatArray(256) { 0.5f },
            blue = FloatArray(256) { 1f - it / 255f },
        )

        val texture = GradeUniforms.curveTexture(table)

        assertEquals(256 * 4, texture.capacity())
        assertEquals(listOf(0, 128, 255, 255), texture.texel(256, 0, 0))
        assertEquals(listOf(100, 128, 155, 255), texture.texel(256, 100, 0))
        assertEquals(listOf(255, 128, 0, 255), texture.texel(256, 255, 0))
    }

    @Test
    fun sourceStepScalesWithTheExport() {
        val step = GradeUniforms.sourceStep(
            cropped = PixelSize(2000, 1500),
            source = PixelSize(4000, 3000),
            output = PixelSize(1000, 750),
        )

        assertEquals(2f / 4000, step[0], 1e-9f)
        assertEquals(2f / 3000, step[1], 1e-9f)

        val turned = GradeUniforms.sourceStep(PixelSize(1500, 2000), PixelSize(4000, 3000), PixelSize(750, 1000))
        assertEquals(2f / 4000, turned[0], 1e-9f)
        assertEquals(2f / 3000, turned[1], 1e-9f)

        val sameSize = GradeUniforms.sourceStep(PixelSize(16, 16), PixelSize(16, 16), PixelSize(16, 16))
        assertEquals(1f / 16, sameSize[0], 1e-9f)
    }
}
