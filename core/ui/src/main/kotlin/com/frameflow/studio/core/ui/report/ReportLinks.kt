package com.frameflow.studio.core.ui.report

import com.frameflow.studio.core.ui.BuildConfig
import java.net.URLEncoder

/**
 * Where reports of AI results open: a page address holding `{title}`, `{feature}`, `{provider}`,
 * `{reason}`, `{details}`, `{prompt}` and `{app}`, each filled in URL-encoded.
 */
object ReportLinks {
    /** This repository's issue form for content reports, prefilled through its field ids. */
    const val DEFAULT_TEMPLATE =
        "https://github.com/sam23-zy/Aplikasi-Editor/issues/new?template=content-report.yml" +
            "&title={title}&feature={feature}&provider={provider}&reason={reason}&details={details}&prompt={prompt}&app={app}"

    /** The template this build opens: the one it was built with (`-Pframeflow.reportUrl`), else [DEFAULT_TEMPLATE]. */
    val current: String get() = template(BuildConfig.REPORT_URL)

    /** [configured], or [DEFAULT_TEMPLATE] when it is blank. */
    fun template(configured: String): String = configured.trim().ifEmpty { DEFAULT_TEMPLATE }

    /** [template] with each `{name}` replaced by its value URL-encoded, spaces as `%20`; a name with no value becomes empty. */
    fun fill(template: String, values: Map<String, String>): String =
        FIELD.replace(template) { match -> encode(values[match.groupValues[1]].orEmpty()) }

    /** Whether reports opened at [url] can be read by anyone: GitHub's pages are public. */
    fun isPublic(url: String): Boolean = host(url) in PUBLIC_HOSTS

    // The charset-name form: the Charset one needs Android 13.
    private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8").replace("+", "%20")

    /** The lower-case host of [url], read by hand, as a template's braces are not allowed in a URI. */
    private fun host(url: String): String? =
        HOST.find(url.trim())?.groupValues?.get(1)?.substringAfterLast('@')?.substringBefore(':')?.lowercase()

    private val FIELD = Regex("\\{([A-Za-z]+)\\}")
    private val HOST = Regex("^[A-Za-z][A-Za-z0-9+.-]*://([^/?#]+)")
    private val PUBLIC_HOSTS = setOf("github.com", "www.github.com")
}
