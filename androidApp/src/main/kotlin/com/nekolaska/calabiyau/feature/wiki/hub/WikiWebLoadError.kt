package com.nekolaska.calabiyau.feature.wiki.hub

import android.webkit.WebViewClient
import java.net.URI

internal enum class WikiWebLoadFailure(val title: String, val hint: String) {
    OFFLINE("网络未连接", "Wi-Fi 或移动数据恢复后可重新加载。"),
    PROXY_CONNECTION("无法连接到代理", "代理服务未响应，或设备上的代理地址不可用。"),
    PROXY_AUTH("代理需要身份验证", "代理的登录状态或账号设置可能有问题。"),
    DNS("找不到站点", "当前网络暂时无法识别站点地址，切换网络后可重试。"),
    TIMEOUT("网页加载超时", "站点未及时响应，可稍后重试。"),
    SECURE_CONNECTION("无法建立安全连接", "网站证书或设备时间可能异常。"),
    REDIRECT_LOOP("网页反复跳转", "站点未能打开最终页面。"),
    CONNECTION("无法连接到站点", "连接未能建立或中途断开。"),
    OTHER("网页暂时无法打开", "如需反馈，可复制错误信息。")
}

internal class WikiWebLoadError private constructor(
    val url: String,
    val method: String,
    val failure: WikiWebLoadFailure,
    private val errorCode: Int,
    private val chromiumCode: String?
) {
    // WebView.loadUrl can only replay GET. Even HEAD must not be turned into a GET.
    val canRetry: Boolean get() = method == "GET"

    val diagnostics: String
        get() = buildString {
            runCatching { URI(url).host }.getOrNull()?.let { appendLine("站点：$it") }
            chromiumCode?.let { appendLine("错误：$it") }
            append("WebView 错误码：$errorCode")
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
