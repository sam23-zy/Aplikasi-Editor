package com.frameflow.studio.core.ui.report

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReportLinksTest {
    @Test
    fun fillEncodesEveryValue() {
        val url = ReportLinks.fill(
            "https://reports.test/r?a={a}&b={b}&c={c}&d={d}&e={e}",
            mapOf("a" to "Sexual content", "b" to "a&b=c", "c" to "ü", "d" to "line\nnext", "e" to "#1"),
        )

        assertEquals("https://reports.test/r?a=Sexual%20content&b=a%26b%3Dc&c=%C3%BC&d=line%0Anext&e=%231", url)
    }

    @Test
    fun absentValuesBecomeEmpty() {
        val url = ReportLinks.fill("https://reports.test/r?reason={reason}&prompt={prompt}", mapOf("reason" to "Hate or harassment"))

        assertEquals("https://reports.test/r?reason=Hate%20or%20harassment&prompt=", url)
    }

    @Test
    fun defaultTemplateFillsToTheIssueForm() {
        val url = ReportLinks.fill(ReportLinks.DEFAULT_TEMPLATE, mapOf("title" to "Content report: Erase"))

        assertTrue(
            url,
            url.startsWith("https://github.com/sam23-zy/Aplikasi-Editor/issues/new?template=content-report.yml&title=Content%20report%3A%20Erase&feature="),
        )
        assertFalse("every field is filled in: $url", url.contains('{'))
    }

    @Test
    fun gitHubPagesArePublicAndFormsAreNot() {
        assertTrue(ReportLinks.isPublic(ReportLinks.DEFAULT_TEMPLATE))
        assertTrue(ReportLinks.isPublic("https://GitHub.com/owner/repo/issues/new?title={title}"))
        assertFalse(ReportLinks.isPublic("https://docs.google.com/forms/d/e/x/viewform?entry.1={reason}"))
        assertFalse("a look-alike host is not GitHub", ReportLinks.isPublic("https://github.com.example.org/r?x={reason}"))
    }

    @Test
    fun anEmptyTemplateMeansTheDefault() {
        assertEquals(ReportLinks.DEFAULT_TEMPLATE, ReportLinks.template(""))
        assertEquals(ReportLinks.DEFAULT_TEMPLATE, ReportLinks.template("   "))
        assertEquals("https://example.org/r?x={reason}", ReportLinks.template("https://example.org/r?x={reason}"))
    }

    @Test
    fun everyFieldTheLinkFillsIsOnTheIssueForm() {
        // Tests run in the module's folder; the form is at the repository's root.
        val form = File("../../.github/ISSUE_TEMPLATE/content-report.yml").readText()
        val ids = Regex("(?m)^\\s*id:\\s*(\\S+)\\s*$").findAll(form).map { it.groupValues[1] }.toSet()
        val filled = Regex("&([a-z]+)=\\{").findAll(ReportLinks.DEFAULT_TEMPLATE).map { it.groupValues[1] }.toSet()

        assertEquals(setOf("feature", "provider", "reason", "details", "prompt", "app"), ids)
        assertEquals(ids + "title", filled)
        assertTrue(form.contains("labels: [\"content-report\"]"))
        assertTrue(form.contains("public"))
    }
}
