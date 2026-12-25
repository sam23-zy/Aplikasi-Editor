package com.frameflow.studio.core.ai.cloud

import com.frameflow.studio.core.model.ai.AiProviderId
import com.frameflow.studio.core.model.ai.host
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl

/**
 * Where each provider is called, and where a download may be redirected to. A key goes only to
 * its provider's own [base]; a download redirect goes, without any key, only to a host that ends
 * in one of [downloadSuffixes].
 */
class CloudHosts(
    val base: Map<AiProviderId, HttpUrl>,
    val downloadSuffixes: List<String>,
    val requireHttps: Boolean,
) {
    fun isOwnHost(provider: AiProviderId, url: HttpUrl): Boolean {
        val own = base.getValue(provider)
        return url.scheme == own.scheme && url.host == own.host && url.port == own.port && schemeAllowed(url)
    }

    fun mayDownloadFrom(url: HttpUrl): Boolean =
        schemeAllowed(url) && downloadSuffixes.any { url.host == it || url.host.endsWith(it) }

    private fun schemeAllowed(url: HttpUrl): Boolean = url.isHttps || !requireHttps

    companion object {
        val PRODUCTION = CloudHosts(
            base = AiProviderId.entries.associateWith { "https://${it.host}/".toHttpUrl() },
            downloadSuffixes = listOf(".googleapis.com", ".googleusercontent.com"),
            requireHttps = true,
        )
    }
}
