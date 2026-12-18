package com.nekolaska.calabiyau.feature.wiki.hub

import android.webkit.WebViewClient
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class WikiWebLoadErrorTest {
    private val article = "https://wiki.biligame.com/klbq/维里昂裂隙?token=private#互动地图"

    @Test
    fun mapsPlatformCodesAndDistinguishesChromiumErrorsSharingOneCode() {
        val cases = listOf(
            Triple(WebViewClient.ERROR_PROXY_AUTHENTICATION, "net::ERR_PROXY_CONNECTION_FAILED", WikiWebLoadFailure.PROXY_CONNECTION),
            Triple(WebViewClient.ERROR_PROXY_AUTHENTICATION, "net::ERR_PROXY_AUTH_REQUESTED", WikiWebLoadFailure.PROXY_AUTH),
            Triple(WebViewClient.ERROR_FAILED_SSL_HANDSHAKE, "net::ERR_TUNNEL_CONNECTION_FAILED", WikiWebLoadFailure.PROXY_CONNECTION),
            Triple(WebViewClient.ERROR_FAILED_SSL_HANDSHAKE, "net::ERR_SSL_PROTOCOL_ERROR", WikiWebLoadFailure.SECURE_CONNECTION),
            Triple(WebViewClient.ERROR_HOST_LOOKUP, "net::ERR_INTERNET_DISCONNECTED", WikiWebLoadFailure.OFFLINE),
            Triple(WebViewClient.ERROR_HOST_LOOKUP, "net::ERR_NAME_NOT_RESOLVED", WikiWebLoadFailure.DNS),
            Triple(WebViewClient.ERROR_HOST_LOOKUP, "net::ERR_ADDRESS_UNREACHABLE", WikiWebLoadFailure.CONNECTION),
            Triple(WebViewClient.ERROR_TIMEOUT, "连接超时", WikiWebLoadFailure.TIMEOUT),
            Triple(WebViewClient.ERROR_REDIRECT_LOOP, "net::ERR_TOO_MANY_REDIRECTS", WikiWebLoadFailure.REDIRECT_LOOP),
            Triple(WebViewClient.ERROR_UNKNOWN, "net::ERR_FAILED", WikiWebLoadFailure.OTHER)
        )
        for ((code, description, expected) in cases) {
            assertEquals(expected, WikiWebLoadError.fromWebView(article, "GET", code, description)?.failure, description)
        }
    }

    @Test
    fun ignoresCanceledNavigationAndSafeBrowsing() {
        assertNull(WikiWebLoadError.fromWebView(article, "GET", WebViewClient.ERROR_UNKNOWN, "net::ERR_ABORTED"))
        assertNull(WikiWebLoadError.fromWebView(article, "GET", WebViewClient.ERROR_UNKNOWN, ""))
        assertNull(WikiWebLoadError.fromWebView(article, "GET", WebViewClient.ERROR_UNSAFE_RESOURCE, "net::ERR_BLOCKED_BY_CLIENT"))
    }

    @Test
    fun keepsOriginalRetryUrlButOnlyCopiesHostAndCodes() {
        val code = WebViewClient.ERROR_PROXY_AUTHENTICATION
        val error = assertNotNull(WikiWebLoadError.fromWebView(article, "GET", code, "net::ERR_PROXY_CONNECTION_FAILED"))
        assertEquals(article, error.url)
        assertEquals("wiki.biligame.com", error.host)
        assertEquals("net::ERR_PROXY_CONNECTION_FAILED", error.chromiumCode)
        assertEquals(code, error.errorCode)

        val arbitraryDescription = assertNotNull(WikiWebLoadError.fromWebView(article, "GET", code, "net::ERR_FAILED at $article"))
        assertEquals("wiki.biligame.com", arbitraryDescription.host)
        assertEquals(null, arbitraryDescription.chromiumCode)
        assertEquals(code, arbitraryDescription.errorCode)
    }
}
