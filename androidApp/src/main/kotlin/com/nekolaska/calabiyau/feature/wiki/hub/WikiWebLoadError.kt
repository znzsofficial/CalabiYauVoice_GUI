package com.nekolaska.calabiyau.feature.wiki.hub

import com.nekolaska.calabiyau.R
import android.webkit.WebViewClient
import java.net.URI

internal enum class WikiWebLoadFailure(val title: Int, val hint: Int) {
    OFFLINE(R.string.web_load_offline, R.string.web_load_offline_hint),
    PROXY_CONNECTION(R.string.web_load_proxy_connection, R.string.web_load_proxy_connection_hint),
    PROXY_AUTH(R.string.web_load_proxy_auth, R.string.web_load_proxy_auth_hint),
    DNS(R.string.web_load_dns, R.string.web_load_dns_hint),
    TIMEOUT(R.string.web_load_timeout, R.string.web_load_timeout_hint),
    SECURE_CONNECTION(R.string.web_load_secure_connection, R.string.web_load_secure_connection_hint),
    REDIRECT_LOOP(R.string.web_load_redirect_loop, R.string.web_load_redirect_loop_hint),
    CONNECTION(R.string.web_load_connection, R.string.web_load_connection_hint),
    OTHER(R.string.web_load_other, R.string.web_load_other_hint)
}

internal class WikiWebLoadError private constructor(
    val url: String,
    val method: String,
    val failure: WikiWebLoadFailure,
    val errorCode: Int,
    val chromiumCode: String?
) {
    // WebView.loadUrl can only replay GET. Even HEAD must not be turned into a GET.
    val canRetry: Boolean get() = method == "GET"

    val host: String? get() = runCatching { URI(url).host }.getOrNull()

    fun diagnostics(strings: android.content.res.Resources): String = buildString {
        host?.let { appendLine(strings.getString(R.string.web_host, it)) }
        chromiumCode?.let { appendLine(strings.getString(R.string.web_code, it)) }
        append(strings.getString(R.string.web_error_number, errorCode))
    }

    companion object {
        private val chromiumError = Regex("net::ERR_[A-Z0-9_]{1,80}")

        fun fromWebView(url: String, method: String, code: Int, description: String): WikiWebLoadError? {
            val chromiumCode = description.trim().takeIf(chromiumError::matches)
            if (code == WebViewClient.ERROR_UNSAFE_RESOURCE || chromiumCode == "net::ERR_ABORTED") return null
            if (code == WebViewClient.ERROR_UNKNOWN && !description.trimStart().startsWith("net::ERR_")) return null

            val failure = when (chromiumCode) {
                "net::ERR_INTERNET_DISCONNECTED" -> WikiWebLoadFailure.OFFLINE
                "net::ERR_PROXY_AUTH_REQUESTED",
                "net::ERR_PROXY_AUTH_UNSUPPORTED",
                "net::ERR_UNEXPECTED_PROXY_AUTH" -> WikiWebLoadFailure.PROXY_AUTH
                "net::ERR_PROXY_CONNECTION_FAILED",
                "net::ERR_TUNNEL_CONNECTION_FAILED",
                "net::ERR_NO_SUPPORTED_PROXIES",
                "net::ERR_MANDATORY_PROXY_CONFIGURATION_FAILED" -> WikiWebLoadFailure.PROXY_CONNECTION
                "net::ERR_NAME_NOT_RESOLVED",
                "net::ERR_NAME_RESOLUTION_FAILED" -> WikiWebLoadFailure.DNS
                "net::ERR_ADDRESS_INVALID",
                "net::ERR_ADDRESS_UNREACHABLE" -> WikiWebLoadFailure.CONNECTION
                else -> if (chromiumCode?.startsWith("net::ERR_CERT_") == true) {
                    WikiWebLoadFailure.SECURE_CONNECTION
                } else when (code) {
                    WebViewClient.ERROR_PROXY_AUTHENTICATION -> WikiWebLoadFailure.PROXY_CONNECTION
                    WebViewClient.ERROR_HOST_LOOKUP -> WikiWebLoadFailure.DNS
                    WebViewClient.ERROR_TIMEOUT -> WikiWebLoadFailure.TIMEOUT
                    WebViewClient.ERROR_FAILED_SSL_HANDSHAKE -> WikiWebLoadFailure.SECURE_CONNECTION
                    WebViewClient.ERROR_REDIRECT_LOOP -> WikiWebLoadFailure.REDIRECT_LOOP
                    WebViewClient.ERROR_CONNECT, WebViewClient.ERROR_IO -> WikiWebLoadFailure.CONNECTION
                    else -> WikiWebLoadFailure.OTHER
                }
            }
            return WikiWebLoadError(url, method, failure, code, chromiumCode)
        }
    }
}
