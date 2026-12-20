package com.nekolaska.calabiyau.feature.wiki.hub

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Handler
import android.webkit.CookieManager
import com.nekolaska.calabiyau.core.wiki.WikiAuthHelper
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.core.net.toUri
import com.nekolaska.calabiyau.core.util.bestEffort
import java.io.ByteArrayInputStream

internal fun blockedWikiResponse() = WebResourceResponse("text/plain", "UTF-8", 403, "Blocked", emptyMap(),
    ByteArrayInputStream("Navigation blocked".toByteArray()))

private fun isWikiLoginCompletionHost(host: String, loginMode: WikiLoginMode?): Boolean =
    host.equals("m.bilibili.com", ignoreCase = true) ||
        (loginMode != null && (host.equals("www.bilibili.com", true) || host.equals("bilibili.com", true)))

internal fun handleWikiNavigation(
    context: Context,
    url: String,
    loadInWebView: (String) -> Unit
): Boolean {
    when (val navigation = WikiNavigationPolicy.classify(url)) {
        is WikiNavigation.Internal -> loadInWebView(navigation.url)
        is WikiNavigation.External -> {
            bestEffort {
                if (navigation.intent) {
                    val parsed = Intent.parseUri(navigation.url, Intent.URI_INTENT_SCHEME)
                    val data = parsed.data ?: return@bestEffort
                    if (WikiNavigationPolicy.classify(data.toString()) is WikiNavigation.Blocked) return@bestEffort
                    context.startActivity(Intent(Intent.ACTION_VIEW, data).addCategory(Intent.CATEGORY_BROWSABLE))
                } else context.startActivity(Intent(Intent.ACTION_VIEW, navigation.url.toUri()))
            }
        }
        WikiNavigation.Blocked -> Unit
    }
    return true
}

internal fun WikiWebPageView.installDocumentClient(
    lifetime: WikiWebViewLifetime<WebView>,
    mainHandler: Handler,
    desktopMode: Boolean,
    loginMode: WikiLoginMode?,
    onDocumentInvalidated: (WebView) -> Unit,
    onRendererProcessGone: (WikiWebPageView, RenderProcessGoneDetail) -> Unit,
    onPageUrlChanged: (String) -> Unit,
    onTitleChanged: (String) -> Unit,
    onPassportDetected: () -> Unit
) {
    val pageView = this
    webViewClient = object : WebViewClient() {
        private var awaitingPassportReturn = false

        override fun onRenderProcessGone(
            view: WebView?,
            detail: RenderProcessGoneDetail?
        ): Boolean {
            if (!lifetime.isMain(view)) return true
            onRendererProcessGone(pageView, detail ?: return true)
            return true
        }

        private fun consumeLoginReturn(url: String): Boolean {
            if (!awaitingPassportReturn || !isAllowedWebViewUrl(url)) return false
            val host = url.toUri().host ?: return false
            if (!isWikiLoginCompletionHost(host, loginMode)) return false
            awaitingPassportReturn = false
            return true
        }

        private fun maybeRedirectLoginCompletion(url: String): Boolean {
            if (!consumeLoginReturn(url)) return false
            val version = pageView.navigationVersion
            mainHandler.post {
                if (lifetime.isMain(pageView) && version == pageView.navigationVersion) {
                    pageView.loadWikiUrl(WIKI_HOME_URL, null)
                }
            }
            return true
        }

        override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
            super.onPageStarted(view, url, favicon)
            if (!lifetime.isMain(view) || url == null || url == WIKI_EMPTY_DOCUMENT) return
            // A final-origin check also covers redirects, which request interception alone cannot cover.
            if (!isAllowedWebViewUrl(url)) {
                pageView.showBlockedPage(url, fromPageStart = true, onDocumentInvalidated = onDocumentInvalidated)
                return
            }

            if (!pageView.pageStarted(url)) return
            onDocumentInvalidated(pageView)
            if (maybeRedirectLoginCompletion(url)) return
            onPageUrlChanged(url)

            // 检测进入登录页，弹出提示
            if (url.toUri().host.equals(
                    "passport.bilibili.com",
                    ignoreCase = true
                )
                && !awaitingPassportReturn
            ) {
                awaitingPassportReturn = true
                if (loginMode == null) onPassportDetected()
            }
        }

        override fun onPageCommitVisible(view: WebView?, url: String?) {
            if (!lifetime.isMain(view) || url == null) return
            if ((url == WIKI_EMPTY_DOCUMENT || isAllowedWebViewUrl(url)) && pageView.pageCommitted(url)) {
                onPageUrlChanged(url)
                pageView.title?.let(onTitleChanged)
            }
        }

        override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
            if (!lifetime.isMain(view) || url == null) return
            if (url == WIKI_EMPTY_DOCUMENT || isAllowedWebViewUrl(url)) {
                pageView.visitedHistory(url, isReload)?.let(onPageUrlChanged)
            }
        }

        override fun onPageFinished(view: WebView?, url: String?) {
            super.onPageFinished(view, url)
            if (!lifetime.isMain(view) || url == null || (url != WIKI_EMPTY_DOCUMENT && !isAllowedWebViewUrl(url))) return
            if (!pageView.pageFinished(url) || maybeRedirectLoginCompletion(url)) return

            val load = pageView.pageLoad
            onPageUrlChanged(load.visibleUrl.takeIf { load.attempt?.committed == true } ?: url)
            // 刷新 Cookie
            CookieManager.getInstance().flush()
            WikiAuthHelper.refreshCookies()

            // 桌面模式：强制 viewport 宽度为 1280px，欺骗 CSS @media 查询
            if (desktopMode) {
                view?.evaluateJavascript(
                    """
                    (function() {
                        var meta = document.querySelector('meta[name="viewport"]');
                        if (!meta) { meta = document.createElement('meta'); meta.name = 'viewport'; document.head.appendChild(meta); }
                        meta.content = 'width=1280';
                    })();
                    """.trimIndent(), null
                )
            }

            // 注入 CSS 优化体验（隐藏不必要的广告/侧栏等）
            if (!url.toUri().host.equals("wiki.biligame.com", ignoreCase = true)) return
            view?.evaluateJavascript(
                """
                (function() {
                    var style = document.createElement('style');
                    style.textContent = `
                        .wiki-nav-ad, .wiki-side-ad, .game-ad-box,
                        .mw-footer, .footer-wiki { display: none !important; }
                        #float-btn-group, .float-btn-group {
                            display: flex !important;
                            visibility: visible !important;
                            opacity: 1 !important;
                            pointer-events: auto !important;
                            z-index: 2147483647 !important;
                        }
                    `;
                    document.head.appendChild(style);
                })();
                """.trimIndent(),
                null
            )
        }

        override fun shouldOverrideUrlLoading(
            view: WebView?,
            request: WebResourceRequest?
        ): Boolean {
            val url = request?.url?.toString() ?: return false
            if (!lifetime.isMain(view)) return true
            // Login stays in the embedded browser, including app links and intent: redirects.
            val navigation = WikiNavigationPolicy.classify(url)
            if (loginMode != null && navigation is WikiNavigation.External) return true
            if (!request.isForMainFrame) return navigation is WikiNavigation.Blocked
            if (pageView.pageLoad.problem != null && pageView.pageLoad.attempt == null) return true

            if (consumeLoginReturn(url)) {
                pageView.loadWikiUrl(WIKI_HOME_URL, null)
                return true
            }

            // 主流程中的网页链接优先留在 WebView，避免登录完成后被外部浏览器接管
            if (isAllowedWebViewUrl(url)) {
                if (request.isRedirect) pageView.redirectPage(url)
                else pageView.allowPageNavigation(url, request.hasGesture())
                return false
            }

            if (request.isRedirect && navigation !is WikiNavigation.Internal) {
                pageView.cancelPageLoad()
            }
            return handleWikiNavigation(context, url) { navigatedUrl ->
                if (lifetime.isMain(view)) pageView.loadWikiUrl(navigatedUrl)
            }
        }

        override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
            if (!lifetime.isMain(view)) return blockedWikiResponse()
            val url = request?.url?.toString()
            if (url == WIKI_EMPTY_DOCUMENT) return null // Internal error/recovery document, no network request.
            if (request?.isForMainFrame == true && url != null) {
                if (!isAllowedWebViewUrl(url)) {
                    // shouldOverrideUrlLoading never sees form POSTs. Do not send their bodies to an external origin.
                    val version = pageView.noteInterceptedBlock(url)
                    mainHandler.post {
                        if (lifetime.isMain(view) && version == pageView.navigationVersion) {
                            pageView.showBlockedPage(url, fromPageStart = false, onDocumentInvalidated = onDocumentInvalidated)
                        }
                    }
                    return blockedWikiResponse()
                }
                pageView.noteDocumentRequest(url, request.method.orEmpty())
            }
            return super.shouldInterceptRequest(view, request)
        }

        override fun onReceivedError(
            view: WebView?,
            request: WebResourceRequest?,
            error: WebResourceError?
        ) {
            if (!lifetime.isMain(view) || request?.isForMainFrame != true || error == null) return
            val failedUrl = request.url.toString()
            if (!isAllowedWebViewUrl(failedUrl)) return
            val loadError = WikiWebLoadError.fromWebView(
                failedUrl, request.method.orEmpty(), error.errorCode, error.description.toString()
            ) ?: return

            pageView.showNetworkFailure(loadError, onDocumentInvalidated)
        }
    }
}
