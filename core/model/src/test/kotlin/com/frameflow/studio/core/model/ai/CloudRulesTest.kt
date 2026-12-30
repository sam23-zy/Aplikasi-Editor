package com.frameflow.studio.core.model.ai

import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CloudRulesTest {
    @Test
    fun aKeyIsEightToTwoHundredFiftySixPrintableCharacters() {
        assertTrue(CloudRules.isValidKey("gsk_1234"))
        assertFalse(CloudRules.isValidKey("gsk_123"))
        assertFalse(CloudRules.isValidKey("a".repeat(257)))
        assertTrue(CloudRules.isValidKey("a".repeat(256)))
        assertFalse(CloudRules.isValidKey("gsk_12 34"))
        assertFalse(CloudRules.isValidKey("gsk_1234\u00e9"))
        assertFalse(CloudRules.isValidKey("gsk_1234\t"))
    }

    @Test
    fun theUsageMonthFollowsThePhonesZone() {
        val newYearUtc = Instant.parse("2026-12-31T23:30:00Z").toEpochMilli()
        assertEquals("2026-12", CloudRules.usageMonth(newYearUtc, ZoneOffset.UTC))
        assertEquals("2027-01", CloudRules.usageMonth(newYearUtc, ZoneId.of("Asia/Kuala_Lumpur")))
    }

    @Test
    fun limitsAreOffAndFiveSteps() = assertEquals(listOf(null, 10, 25, 50, 100, 250), CloudRules.MONTHLY_LIMITS)

    @Test
    fun musicAndVideoLengthsAreTheProvidersOwn() {
        assertEquals(5..180, CloudRules.MUSIC_SECONDS)
        assertEquals(listOf(4, 6, 8), CloudRules.VIDEO_SECONDS)
        assertEquals(1000, CloudRules.PROMPT_MAX_LENGTH)
        assertEquals(7, CloudRules.RESULT_DAYS)
    }

    @Test
    fun eachProviderHasItsOneHost() {
        assertEquals("api.groq.com", AiProviderId.GROQ.host)
        assertEquals("api.stability.ai", AiProviderId.STABILITY.host)
        assertEquals("generativelanguage.googleapis.com", AiProviderId.GEMINI.host)
    }

    @Test
    fun eachProviderHasItsKeyPage() {
        assertEquals("https://console.groq.com/keys", AiProviderId.GROQ.keyPageUrl)
        assertEquals("https://platform.stability.ai/account/keys", AiProviderId.STABILITY.keyPageUrl)
        assertEquals("https://aistudio.google.com/apikey", AiProviderId.GEMINI.keyPageUrl)
    }

    @Test
    fun eachProviderPowersItsOwnCapabilities() {
        assertEquals(listOf(AiCapability.TRANSCRIPTION), AiProviderId.GROQ.capabilities)
        assertEquals(
            listOf(AiCapability.IMAGE_EDIT, AiCapability.IMAGE_GENERATION, AiCapability.MUSIC_GENERATION),
            AiProviderId.STABILITY.capabilities,
        )
        assertEquals(listOf(AiCapability.VIDEO_GENERATION, AiCapability.AUTO_EDIT), AiProviderId.GEMINI.capabilities)
    }

    @Test
    fun theChoicesCarryTheProvidersNames() {
        assertEquals("whisper-large-v3-turbo", GroqModel.TURBO.id)
        assertEquals("whisper-large-v3", GroqModel.LARGE.id)
        assertEquals(listOf("1:1", "16:9", "9:16", "4:5", "3:2", "2:3"), ImageAspect.entries.map { it.ratio })
        assertEquals("3d-model", ImageStyle.THREE_D_MODEL.preset)
        assertEquals("digital-art", ImageStyle.DIGITAL_ART.preset)
        assertEquals(listOf("16:9", "9:16"), VideoAspect.entries.map { it.ratio })
    }
}
