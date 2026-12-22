package com.frameflow.studio.core.media.device

import android.graphics.Bitmap
import android.graphics.Color
import android.opengl.GLES20
import androidx.annotation.OptIn
import androidx.media3.common.util.GlUtil
import androidx.media3.common.util.UnstableApi
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.frameflow.studio.core.media.color.BuiltInLooks
import com.frameflow.studio.core.media.color.ColorMath
import com.frameflow.studio.core.media.color.PreparedGrade
import com.frameflow.studio.core.media.gl.GlThread
import com.frameflow.studio.core.media.gl.GradeGlProgram
import com.frameflow.studio.core.model.Adjustment
import com.frameflow.studio.core.model.Adjustments
import com.frameflow.studio.core.model.ColorGrade
import com.frameflow.studio.core.model.CurvePoint
import com.frameflow.studio.core.model.FilterChoice
import com.frameflow.studio.core.model.HslBand
import com.frameflow.studio.core.model.HslShift
import com.frameflow.studio.core.model.ToneCurves
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.random.Random
import kotlinx.coroutines.runBlocking
import org.junit.AfterClass
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Holds the GPU shader to the Kotlin reference: a 16×16 pattern is graded on the GPU, one pixel
 * per texel, and every pixel must be within 3 levels of [ColorMath] at that pixel's centre.
 */
@OptIn(UnstableApi::class)
@RunWith(AndroidJUnit4::class)
class ColorShaderDeviceTest {
    private val pattern: Bitmap by lazy {
        val random = Random(42)
        Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888).apply {
            for (y in 0 until SIZE) for (x in 0 until SIZE) {
                setPixel(x, y, Color.rgb(random.nextInt(256), random.nextInt(256), random.nextInt(256)))
            }
            val fixed = listOf(
                Color.BLACK, Color.WHITE, Color.RED, Color.GREEN, Color.BLUE, Color.rgb(128, 128, 128),
                Color.rgb(255, 128, 0), Color.rgb(0, 255, 255), Color.rgb(250, 250, 252), Color.rgb(3, 2, 1),
                Color.rgb(255, 0, 255), Color.rgb(255, 255, 0),
            )
            fixed.forEachIndexed { i, colour -> setPixel(i, 0, colour) }
        }
    }

    /** Left half dark, right half light, with a bright dot: something for sharpening to bite on. */
    private val edge: Bitmap by lazy {
        Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888).apply {
            for (y in 0 until SIZE) for (x in 0 until SIZE) {
                val v = if (x < SIZE / 2) 50 else 200
                setPixel(x, y, Color.rgb(v, v + 10, v - 20))
            }
            setPixel(4, 4, Color.rgb(240, 230, 220))
        }
    }

    @Test
    fun eachStepMatchesColorMath() {
        val grades = buildList {
            for (adjustment in Adjustment.entries) {
                if (adjustment == Adjustment.SHARPNESS) continue
                for (value in listOf(-0.7f, 0.7f)) add("$adjustment $value" to ColorGrade(adjustments = Adjustments().with(adjustment, value)))
            }
            add("vignette -1" to ColorGrade(adjustments = Adjustments(vignette = -1f)))
            add("vignette +1" to ColorGrade(adjustments = Adjustments(vignette = 1f)))
            add(
                "hsl" to ColorGrade()
                    .withHsl(HslBand.RED, HslShift(hue = 0.5f))
                    .withHsl(HslBand.GREEN, HslShift(saturation = -0.8f))
                    .withHsl(HslBand.BLUE, HslShift(luminance = 0.6f))
                    .withHsl(HslBand.MAGENTA, HslShift(hue = -1f, saturation = 0.5f)),
            )
            add(
                "curves" to ColorGrade(
                    curves = ToneCurves(
                        master = listOf(CurvePoint(0f, 0f), CurvePoint(0.25f, 0.18f), CurvePoint(0.75f, 0.85f), CurvePoint(1f, 1f)),
                        red = listOf(CurvePoint(0f, 0.1f), CurvePoint(1f, 1f)),
                        blue = listOf(CurvePoint(0f, 0f), CurvePoint(0.5f, 0.4f), CurvePoint(1f, 0.9f)),
                    ),
                ),
            )
            for (name in BuiltInLooks.names) add("look $name" to ColorGrade(filter = FilterChoice.builtin(name, intensity = 0.8f)))
            add(
                "everything" to ColorGrade(
                    adjustments = Adjustments(exposure = 0.2f, contrast = 0.3f, shadows = 0.4f, temperature = -0.3f, saturation = 0.2f, vignette = -0.4f),
                    hsl = mapOf(HslBand.ORANGE to HslShift(0.3f, 0.2f, -0.2f)),
                    curves = ToneCurves(green = listOf(CurvePoint(0f, 0f), CurvePoint(0.5f, 0.6f), CurvePoint(1f, 1f))),
                    filter = FilterChoice.builtin("film", 0.5f),
                ),
            )
        }

        val failures = grades.mapNotNull { (name, grade) ->
            val prepared = PreparedGrade.of(grade, grade.filter?.let { BuiltInLooks.lut(it.id.removePrefix(FilterChoice.BUILTIN_PREFIX)) })
            compare(name, pattern, prepared)
        }

        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }

    @Test
    fun sharpenMatchesColorMath() {
        val failures = listOf(0.3f, 1f).mapNotNull { amount ->
            val prepared = PreparedGrade.of(ColorGrade(adjustments = Adjustments(sharpness = amount)), null)
            compare("sharpen $amount on an edge", edge, prepared) ?: compare("sharpen $amount on noise", pattern, prepared)
        }

        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }

    /** A description of the worst pixel when the GPU and [ColorMath] differ by more than 3 levels, else null. */
    private fun compare(name: String, source: Bitmap, grade: PreparedGrade): String? {
        val gpu = renderOnGpu(source, grade)
        var worst = 0
        var where = ""
        for (y in 0 until SIZE) for (x in 0 until SIZE) {
            val expected = reference(source, x, y, grade)
            val actual = gpu[y * SIZE + x]
            for (c in 0..2) {
                val difference = abs(expected[c] - actual[c])
                if (difference > worst) {
                    worst = difference
                    where = "($x, $y) expected ${expected.toList()} got ${actual.toList()}"
                }
            }
        }
        return if (worst > TOLERANCE) "$name: off by $worst at $where" else null
    }

    private fun reference(source: Bitmap, x: Int, y: Int, grade: PreparedGrade): IntArray {
        val pixel = channels(source.getPixel(x, y))
        val sharpness = grade.grade.adjustments.sharpness
        if (sharpness != 0f) {
            var sum = 0f
            for (dy in -1..1) for (dx in -1..1) {
                val n = channels(source.getPixel((x + dx).coerceIn(0, SIZE - 1), (y + dy).coerceIn(0, SIZE - 1)))
                sum += ColorMath.luma(n[0], n[1], n[2])
            }
            ColorMath.sharpen(pixel, sum / 9f, sharpness)
        }
        ColorMath.apply(pixel, (x + 0.5f) / SIZE, (y + 0.5f) / SIZE, grade)
        return IntArray(3) { (pixel[it] * 255f).roundToInt() }
    }

    private fun channels(colour: Int) = floatArrayOf(Color.red(colour) / 255f, Color.green(colour) / 255f, Color.blue(colour) / 255f)

    /** The graded picture, row 0 at the top, as 0..255 RGB per pixel. */
    private fun renderOnGpu(source: Bitmap, grade: PreparedGrade): List<IntArray> = runBlocking {
        gl.run {
            val sourceTexture = GlUtil.createTexture(source)
            val target = GlUtil.createTexture(SIZE, SIZE, false)
            val fbo = GlUtil.createFboForTexture(target)
            try {
                GlUtil.focusFramebufferUsingCurrentContext(fbo, SIZE, SIZE)
                program.setGrade(grade)
                // The bitmap's top row is at v = 0, and the output's top is the frame's top.
                program.draw(sourceTexture, floatArrayOf(0f, 0f, 1f, 0f, 0f, 1f, 1f, 1f), floatArrayOf(1f / SIZE, 1f / SIZE))
                val pixels = ByteBuffer.allocateDirect(SIZE * SIZE * 4).order(ByteOrder.nativeOrder())
                GLES20.glReadPixels(0, 0, SIZE, SIZE, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, pixels)
                GlUtil.checkGlError()
                List(SIZE * SIZE) { i ->
                    val x = i % SIZE
                    val y = i / SIZE
                    // glReadPixels returns the bottom row first.
                    val offset = ((SIZE - 1 - y) * SIZE + x) * 4
                    IntArray(3) { c -> pixels.get(offset + c).toInt() and 0xFF }
                }
            } finally {
                GlUtil.deleteFbo(fbo)
                GlUtil.deleteTexture(target)
                GlUtil.deleteTexture(sourceTexture)
            }
        }
    }

    companion object {
        private const val SIZE = 16
        private const val TOLERANCE = 3

        // One context and one program for the class, as an editor keeps them: each grade is set
        // on the same program, so changing tables is tested too.
        private lateinit var gl: GlThread
        private lateinit var program: GradeGlProgram

        @JvmStatic
        @BeforeClass
        fun startGl() {
            gl = GlThread("shader-test")
            program = runBlocking { gl.run { GradeGlProgram(ApplicationProvider.getApplicationContext()) } }
        }

        @JvmStatic
        @AfterClass
        fun stopGl() {
            runBlocking { gl.run { program.release() } }
            gl.close()
        }
    }
}
