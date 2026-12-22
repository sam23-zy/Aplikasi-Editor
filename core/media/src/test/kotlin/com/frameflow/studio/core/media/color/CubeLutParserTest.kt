package com.frameflow.studio.core.media.color

import com.frameflow.studio.core.media.color.InvalidLutException.Reason
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import org.junit.Test

class CubeLutParserTest {

    /** A size-[size] table, red fastest, of [look] applied to each grid input. */
    private fun rows(size: Int, look: (Float, Float, Float) -> Triple<Float, Float, Float>): String = buildString {
        for (b in 0 until size) for (g in 0 until size) for (r in 0 until size) {
            val n = (size - 1).toFloat()
            val (x, y, z) = look(r / n, g / n, b / n)
            append("$x $y $z\n")
        }
    }

    private fun reasonFor(text: String): Reason = assertFailsWith<InvalidLutException> { CubeLutParser.parse(text) }.reason

    private fun CubeLut.at(r: Float, g: Float, b: Float): FloatArray = FloatArray(3).also { lut.sample(r, g, b, it) }

    @Test
    fun parsesTitleCommentsBlankLinesAndDomain() {
        val text = """
            # Made by hand
            TITLE "Half bright"

            LUT_3D_SIZE 2
            DOMAIN_MIN 0 0 0
            DOMAIN_MAX 2 2 2
            LUT_IN_VIDEO_RANGE

        """.trimIndent() + "\n" + rows(2) { r, g, b -> Triple(r, g, b) }

        val parsed = CubeLutParser.parse(text)

        assertEquals("Half bright", parsed.title)
        val out = parsed.at(1f, 1f, 1f)
        out.forEach { assertEquals(0.5f, it, 1e-5f) }
        assertEquals(0.25f, parsed.at(0.5f, 0f, 0f)[0], 1e-5f)
    }

    @Test
    fun parsesAWindowsFileWithoutATitle() {
        val text = "LUT_3D_SIZE 2\r\n" + rows(2) { r, g, b -> Triple(1 - r, g, b) }.replace("\n", "\r\n")

        val parsed = CubeLutParser.parse(text)

        assertNull(parsed.title)
        assertEquals(1f, parsed.at(0f, 0f, 0f)[0], 1e-5f)
        assertEquals(0f, parsed.at(1f, 0f, 0f)[0], 1e-5f)
    }

    @Test
    fun refuses1D() {
        assertEquals(Reason.NOT_3D, reasonFor("LUT_1D_SIZE 2\n0 0 0\n1 1 1\n"))
        assertEquals(Reason.NOT_3D, reasonFor(rows(2) { r, g, b -> Triple(r, g, b) }), "data without a size")
    }

    @Test
    fun refusesSizes1And65() {
        assertEquals(Reason.BAD_SIZE, reasonFor("LUT_3D_SIZE 1\n0 0 0\n"))
        assertEquals(Reason.BAD_SIZE, reasonFor("LUT_3D_SIZE 65\n0 0 0\n"))
        assertEquals(Reason.BAD_SIZE, reasonFor("LUT_3D_SIZE many\n0 0 0\n"))
    }

    @Test
    fun refusesWrongCount() {
        val seven = rows(2) { r, g, b -> Triple(r, g, b) }.lines().filter { it.isNotBlank() }.take(7).joinToString("\n")
        assertEquals(Reason.WRONG_COUNT, reasonFor("LUT_3D_SIZE 2\n$seven\n"))
        assertEquals(Reason.WRONG_COUNT, reasonFor("LUT_3D_SIZE 2\n" + rows(3) { r, g, b -> Triple(r, g, b) }))
    }

    @Test
    fun refusesBadNumbersAndNaN() {
        val good = rows(2) { r, g, b -> Triple(r, g, b) }
        assertEquals(Reason.BAD_NUMBER, reasonFor("LUT_3D_SIZE 2\n" + good.replaceFirst("0.0 0.0 0.0", "0.0 x 0.0")))
        assertEquals(Reason.BAD_NUMBER, reasonFor("LUT_3D_SIZE 2\n" + good.replaceFirst("0.0 0.0 0.0", "NaN 0.0 0.0")))
        assertEquals(Reason.BAD_NUMBER, reasonFor("LUT_3D_SIZE 2\n" + good.replaceFirst("0.0 0.0 0.0", "0.0 0.0")))
        assertEquals(Reason.BAD_NUMBER, reasonFor("LUT_3D_SIZE 2\n" + good.replaceFirst("0.0 0.0 0.0", "0.0 0.0 0.0 0.0")))
        assertEquals(Reason.BAD_NUMBER, reasonFor("LUT_3D_SIZE 2\nDOMAIN_MAX 1 one 1\n$good"))
        assertEquals(Reason.BAD_NUMBER, reasonFor("LUT_3D_SIZE 2\nnot a lut at all\n$good"))
    }

    @Test
    fun refusesEmptyDomain() {
        val good = rows(2) { r, g, b -> Triple(r, g, b) }
        assertEquals(Reason.BAD_DOMAIN, reasonFor("LUT_3D_SIZE 2\nDOMAIN_MIN 0 0 0\nDOMAIN_MAX 1 0 1\n$good"))
        assertEquals(Reason.BAD_DOMAIN, reasonFor("LUT_3D_SIZE 2\nDOMAIN_MIN 0 0.5 0\nDOMAIN_MAX 1 0.2 1\n$good"))
    }

    @Test
    fun refusesEmpty() {
        assertEquals(Reason.EMPTY, reasonFor(""))
        assertEquals(Reason.EMPTY, reasonFor("# nothing here\n\n   \n"))
    }

    @Test
    fun refusesOversizeText() {
        assertEquals(Reason.TOO_LARGE, reasonFor("#".repeat(CubeLutParser.MAX_BYTES + 1)))
    }

    @Test
    fun resultIsResampledTo33() {
        val parsed = CubeLutParser.parse("LUT_3D_SIZE 2\n" + rows(2) { r, g, b -> Triple(r, g, b) })

        assertEquals(Lut3d.RENDER_SIZE, parsed.lut.size)
        assertEquals(0.3f, parsed.at(0.3f, 0.6f, 0.9f)[0], 1e-5f)
    }

    @Test
    fun outputsAreClampedToTheVisibleRange() {
        val parsed = CubeLutParser.parse("LUT_3D_SIZE 2\n" + rows(2) { r, g, b -> Triple(r * 1.5f, g - 0.2f, b) })

        assertEquals(1f, parsed.at(1f, 0f, 0f)[0], 1e-5f)
        assertEquals(0f, parsed.at(0f, 0f, 0f)[1], 1e-5f)
    }
}
