package com.nekolaska.calabiyau.feature.wiki.hub

import android.net.Uri
import android.os.Handler
import android.os.Message
import android.view.View
import android.webkit.RenderProcessGoneDetail
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import com.nekolaska.calabiyau.R

internal fun WikiWebPageView.installChromeClient(
    lifetime: WikiWebViewLifetime<WebView>,
    mainHandler: Handler,
    loginMode: WikiLoginMode?,
    onTitleChanged: (String) -> Unit,
    onFileChooser: (WebView, ValueCallback<Array<Uri>>, WebChromeClient.FileChooserParams?) -> Boolean,
    showSnack: (String) -> Unit
) {
    val pageView = this
    webChromeClient = object : WebChromeClient() {
        override fun onProgressChanged(view: WebView?, newProgress: Int) {
            if (lifetime.isMain(view)) pageView.pageProgress(newProgress)
        }

        override fun onReceivedTitle(view: WebView?, title: String?) {
            if (!lifetime.isMain(view) || pageView.visibility != View.VISIBLE) return
            val url = pageView.url?.takeIf(::isAllowedWebViewUrl) ?: return
            if (pageView.pageLoad.displaysDocument(url)) title?.let(onTitleChanged)
        }

        // 文件上传支持
        override fun onShowFileChooser(
            webView: WebView?,
            filePathCallback: ValueCallback<Array<Uri>>?,
            fileChooserParams: FileChooserParams?
        ): Boolean {
            filePathCallback?.let {
                if (!lifetime.isMain(webView)) { it.onReceiveValue(null); return true }
                return onFileChooser(checkNotNull(webView), it, fileChooserParams)
            }
            return false
        }

        // 处理 target=_blank 链接：提取 URL 在当前 WebView 中打开
        override fun onCreateWindow(
            view: WebView?,
            isDialog: Boolean,
            isUserGesture: Boolean,
            resultMsg: Message?
        ): Boolean {
            val parentWebView = view ?: return false
            val message = resultMsg ?: return false
            val transport = message.obj as? WebView.WebViewTransport ?: return false
            if (!lifetime.isMain(parentWebView)) return false

            // 创建临时 WebView 来拦截 URL，避免父 WebView 承载自身弹窗
            val tempWebView = WebView(parentWebView.context)
            val timeout = Runnable { lifetime.closePopup(tempWebView) }
            if (!lifetime.addPopup(parentWebView, tempWebView) { mainHandler.removeCallbacks(timeout) }) return false
            mainHandler.postDelayed(timeout, 30_000L)
            tempWebView.webChromeClient = object : WebChromeClient() {
                override fun onCloseWindow(window: WebView?) { lifetime.closePopup(window ?: tempWebView) }
            }
            tempWebView.webViewClient = object : WebViewClient() {
                override fun onRenderProcessGone(
                    view: WebView?,
                    detail: RenderProcessGoneDetail?
                ): Boolean {
                    lifetime.closePopup(view ?: tempWebView, rendererGone = true)
                    return true
                }

                override fun shouldOverrideUrlLoading(
                    v: WebView?,
                    request: WebResourceRequest?
                ): Boolean {
                    val url = request?.url?.toString() ?: return false
                    if (!lifetime.isPopup(tempWebView) || !lifetime.isMain(parentWebView)) return true
                    if (url == WIKI_EMPTY_DOCUMENT) return false
                    if (loginMode != null && WikiNavigationPolicy.classify(url) is WikiNavigation.External) {
                        lifetime.closePopup(tempWebView)
                        return true
                    }
                    if (!request.isForMainFrame) return WikiNavigationPolicy.classify(url) is WikiNavigation.Blocked
                    // Only a GET link can be handed to the parent as loadUrl.
                    if (request.method != "GET") {
                        showSnack(context.getString(R.string.web_popup))
                        lifetime.closePopup(tempWebView)
                        return true
                    }
                    return try {
                        handleWikiNavigation(parentWebView.context, url) { navigatedUrl ->
                            if (lifetime.isMain(parentWebView)) pageView.loadWikiUrl(navigatedUrl)
                        }
                    } finally { lifetime.closePopup(tempWebView) }
                }

                override fun shouldInterceptRequest(v: WebView?, request: WebResourceRequest?): WebResourceResponse? {
                    if (!lifetime.isPopup(tempWebView) || !lifetime.isMain(parentWebView)) return blockedWikiResponse()
                    if (request?.url?.toString() == WIKI_EMPTY_DOCUMENT) return null
                    if (request?.isForMainFrame == true &&
                        (request.method !in setOf("GET", "HEAD") || !isAllowedWebViewUrl(request.url.toString()))) {
                        mainHandler.post {
                            if (lifetime.isPopup(tempWebView) && lifetime.isMain(parentWebView)) {
                                showSnack(context.getString(R.string.web_popup))
                                lifetime.closePopup(tempWebView)
                            }
                        }
                        return blockedWikiResponse()
                    }
                    return super.shouldInterceptRequest(v, request)
                }
            }
            transport.webView = tempWebView
            message.sendToTarget()
            return true
        }

        override fun onCloseWindow(window: WebView?) { window?.let { lifetime.closePopup(it) } }
    }
}
