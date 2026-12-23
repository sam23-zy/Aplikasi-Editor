package com.frameflow.studio.core.media.preview

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.GlTextureInfo
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.DefaultGlObjectsProvider
import androidx.media3.effect.GlShaderProgram
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@OptIn(UnstableApi::class)
@RunWith(AndroidJUnit4::class)
class LeadInDropEffectTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun framesBeforeTheStartAreHandedBack_laterOnesPassThroughUncopied() {
        val program = LeadInDropEffect(firstFrameUs = 10_000_000).toGlShaderProgram(context, useHdr = false)
        val processed = mutableListOf<Int>()
        val shown = mutableListOf<Pair<Int, Long>>()
        program.setInputListener(object : GlShaderProgram.InputListener {
            override fun onInputFrameProcessed(inputTexture: GlTextureInfo) {
                processed += inputTexture.texId
            }
        })
        program.setOutputListener(object : GlShaderProgram.OutputListener {
            override fun onOutputFrameAvailable(outputTexture: GlTextureInfo, presentationTimeUs: Long) {
                shown += outputTexture.texId to presentationTimeUs
            }
        })
        val objects = DefaultGlObjectsProvider()

        // Two frames decoded from the key frame before the trim, then the trim's first frame.
        program.queueInputFrame(objects, texture(1), 9_933_333)
        program.queueInputFrame(objects, texture(2), 9_966_667)
        program.queueInputFrame(objects, texture(3), 10_000_000)

        assertEquals(listOf(1, 2), processed)
        assertEquals(listOf(3 to 10_000_000L), shown)
        program.releaseOutputFrame(texture(3))
        assertEquals(listOf(1, 2, 3), processed)
    }

    @Test
    fun aFrameWithinAMillisecondOfTheStartIsItsFirst() {
        val effect = LeadInDropEffect(firstFrameUs = 10_000_000)

        assertTrue(effect.keeps(10_000_000))
        assertTrue(effect.keeps(9_999_000))
        assertFalse(effect.keeps(9_998_999))
        assertTrue(effect.keeps(12_000_000))
    }

    private fun texture(id: Int) = GlTextureInfo(id, -1, -1, 16, 16)
}
