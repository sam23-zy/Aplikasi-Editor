package com.frameflow.studio.core.media.export

import android.media.MediaCodecInfo
import android.media.MediaCodecInfo.CodecCapabilities
import android.media.MediaFormat
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.EncoderSelector
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.collect.ImmutableList
import kotlin.test.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.shadows.MediaCodecInfoBuilder

@OptIn(UnstableApi::class)
@RunWith(AndroidJUnit4::class)
class SoftwareEncoderSelectorTest {
    private fun encoder(name: String, softwareOnly: Boolean): MediaCodecInfo {
        val format = MediaFormat().apply { setString(MediaFormat.KEY_MIME, MediaFormat.MIMETYPE_VIDEO_AVC) }
        val capabilities = MediaCodecInfoBuilder.CodecCapabilitiesBuilder.newBuilder()
            .setMediaFormat(format)
            .setIsEncoder(true)
            .setColorFormats(intArrayOf(CodecCapabilities.COLOR_FormatSurface))
            .build()
        return MediaCodecInfoBuilder.newBuilder().setName(name).setIsEncoder(true).setIsSoftwareOnly(softwareOnly)
            .setCapabilities(capabilities).build()
    }

    private val hardware = encoder("c2.vendor.avc.encoder", softwareOnly = false)
    private val software = encoder("c2.android.avc.encoder", softwareOnly = true)

    private fun selectorOf(vararg encoders: MediaCodecInfo) = EncoderSelector { ImmutableList.copyOf(encoders) }

    @Test
    fun onlyTheSoftwareEncodersAreOffered() {
        val chosen = softwareEncoderSelector(selectorOf(hardware, software)).selectEncoderInfos(MediaFormat.MIMETYPE_VIDEO_AVC)

        assertEquals(listOf("c2.android.avc.encoder"), chosen.map { it.name })
    }

    @Test
    fun aTypeWithNoSoftwareEncoderKeepsItsEncoders() {
        val chosen = softwareEncoderSelector(selectorOf(hardware)).selectEncoderInfos(MediaFormat.MIMETYPE_VIDEO_AVC)

        assertEquals(listOf("c2.vendor.avc.encoder"), chosen.map { it.name })
    }
}
