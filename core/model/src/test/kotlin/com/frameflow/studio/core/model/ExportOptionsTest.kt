package com.frameflow.studio.core.model

import kotlin.test.Test
import kotlin.test.assertEquals

class ExportOptionsTest {
    @Test
    fun codecsAreTheTwoMp4VideoTypes() {
        assertEquals(listOf("video/avc", "video/hevc"), VideoCodec.entries.map { it.mimeType })
    }

    @Test
    fun qualitiesGoFromSmallerToHigherWithTheirBitrateFactors() {
        assertEquals(listOf(0.6f, 1f, 1.5f), ExportQuality.entries.map { it.factor })
        assertEquals(listOf(ExportQuality.SMALLER, ExportQuality.RECOMMENDED, ExportQuality.HIGHER), ExportQuality.entries)
    }

    @Test
    fun photoFormatsKeepTheirTypes() {
        assertEquals(listOf("jpg" to "image/jpeg", "png" to "image/png", "webp" to "image/webp"), PhotoFormat.entries.map { it.extension to it.mimeType })
    }
}
