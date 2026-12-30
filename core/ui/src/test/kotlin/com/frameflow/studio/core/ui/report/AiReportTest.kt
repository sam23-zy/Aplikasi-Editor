package com.frameflow.studio.core.ui.report

import java.time.Instant
import java.time.ZoneId
import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Test

class AiReportTest {
    private val subject = ReportSubject(ReportFeature.IMAGE, provider = "Stability AI", model = "Stable Image Core", prompt = "a red fox")

    private fun report(details: String = "", includePrompt: Boolean = false, about: ReportSubject = subject) =
        AiReport(about, ReportReason.VIOLENCE, details, includePrompt, appVersion = "1.0.0", dayUtc = "2026-12-28")

    @Test
    fun promptIsLeftOutUnlessTicked() {
        assertEquals("", report().values().getValue("prompt"))
        assertEquals("a red fox", report(includePrompt = true).values().getValue("prompt"))
        assertEquals("", report(includePrompt = true, about = subject.copy(prompt = null)).values().getValue("prompt"))
    }

    @Test
    fun detailsAreCutAt500AndThePromptAt1000() {
        val values = report(details = "d".repeat(600), includePrompt = true, about = subject.copy(prompt = "p".repeat(1200))).values()

        assertEquals("d".repeat(500), values.getValue("details"))
        assertEquals("p".repeat(1000), values.getValue("prompt"))
    }

    @Test
    fun appLineHoldsVersionAndUtcDay() {
        assertEquals("FRAMEFLOW Studio 1.0.0, 2026-12-28", report().values().getValue("app"))
    }

    @Test
    fun providerLineHoldsTheModel() {
        val values = report().values()

        assertEquals("Stability AI · Stable Image Core", values.getValue("provider"))
        assertEquals("Image generation", values.getValue("feature"))
        assertEquals("Violence or gore", values.getValue("reason"))
        assertEquals("Content report: Image generation", values.getValue("title"))
    }

    @Test
    fun autoEditIsReportedByName() {
        val values = report(about = ReportSubject(ReportFeature.AUTO_EDIT, provider = "Google Gemini API", model = "Gemini 3.0 Flash", prompt = null)).values()

        assertEquals("Auto Edit", ReportFeature.AUTO_EDIT.english)
        assertEquals("Auto Edit", values.getValue("feature"))
        assertEquals("Content report: Auto Edit", values.getValue("title"))
        assertEquals("Google Gemini API · Gemini 3.0 Flash", values.getValue("provider"))
    }

    @Test
    fun theDayIsTheDayInUtc() {
        val zone = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone(ZoneId.of("Asia/Kuala_Lumpur")))
        try {
            // 07:30 on 29 December in Kuala Lumpur is still 28 December in UTC.
            assertEquals("2026-12-28", AiReport.utcDay(Instant.parse("2026-12-28T23:30:00Z").toEpochMilli()))
        } finally {
            TimeZone.setDefault(zone)
        }
    }
}
