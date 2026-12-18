package com.nekolaska.calabiyau.feature.wiki.hub

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewFeature
import com.nekolaska.calabiyau.core.preferences.AppPrefs
import com.nekolaska.calabiyau.core.wiki.WikiUserAgent

private fun WebView.applyWikiWebKitCompat() {
    if (WebViewFeature.isFeatureSupported(WebViewFeature.SAFE_BROWSING_ENABLE)) {
        WebSettingsCompat.setSafeBrowsingEnabled(settings, true)
    }
    if (WebViewFeature.isFeatureSupported(WebViewFeature.OFF_SCREEN_PRERASTER)) {
        WebSettingsCompat.setOffscreenPreRaster(settings, true)
    }
}

@SuppressLint("SetJavaScriptEnabled")
internal fun createWikiWebView(
    context: Context,
    lifetime: WikiWebViewLifetime<WebView>,
    initialTextZoom: Int,
    loginMode: WikiLoginMode?,
    backgroundColor: Int,
    onPageUrlChanged: (String) -> Unit,
    onDocumentInvalidated: (WebView) -> Unit,
    onTitleChanged: (String) -> Unit,
    onScrollDirectionChanged: (isUp: Boolean) -> Unit,
    onRendererProcessGone: (WikiWebPageView, RenderProcessGoneDetail) -> Unit,
    onPassportDetected: () -> Unit,
    onFileChooser: (WebView, ValueCallback<Array<Uri>>, WebChromeClient.FileChooserParams?) -> Boolean,
    pendingApkDownloads: MutableMap<Long, PendingApkDownload>,
    showSnack: (String) -> Unit
): WikiWebPageView {
    // 确保 Cookie 持久化
    val cookieManager = CookieManager.getInstance()
    cookieManager.setAcceptCookie(true)
    val mainHandler = Handler(Looper.getMainLooper())

    return object : WikiWebPageView(context) {
        override fun onScrollChanged(l: Int, t: Int, oldl: Int, oldt: Int) {
            super.onScrollChanged(l, t, oldl, oldt)
            if (!lifetime.isMain(this) || visibility != View.VISIBLE) return
            val dy = t - oldt
            if (dy > 10 && t > 0) {
                onScrollDirectionChanged(false) // 向下滚动，隐藏
            } else if (dy < -10) {
                onScrollDirectionChanged(true)  // 向上滚动，显示
            }
        }
    }.apply {
        layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
        setBackgroundColor(backgroundColor)

        // ── Settings ──
        val desktopMode = loginMode?.desktop ?: AppPrefs.wikiDesktopMode
        settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true

            // 缓存策略：标准浏览器缓存（资源复用 + 内容及时更新）
            cacheMode = WebSettings.LOAD_DEFAULT

            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW

            allowFileAccess = false
            allowContentAccess = true

            // 视口和缩放
            useWideViewPort = true
            loadWithOverviewMode = true
            setSupportZoom(true)
            builtInZoomControls = true
            displayZoomControls = false

            // User-Agent
            userAgentString = WikiUserAgent.randomProfile(desktopMode).userAgent

            // 支持多窗口（处理 target=_blank）
            setSupportMultipleWindows(true)

            // 地理定位关闭
            setGeolocationEnabled(false)

            // 文本缩放（跟随系统字体大小）
            textZoom = initialTextZoom

            // 媒体自动播放
            mediaPlaybackRequiresUserGesture = false

            // 更偏向真实浏览器访问行为，减少被误判的概率
            loadsImagesAutomatically = true
            blockNetworkImage = false
        }

        applyWikiWebKitCompat()
        installWikiDownloads(lifetime, loginMode, pendingApkDownloads, showSnack)
        installDocumentClient(
            lifetime, mainHandler, desktopMode, loginMode, onDocumentInvalidated,
            onRendererProcessGone, onPageUrlChanged, onTitleChanged, onPassportDetected
        )
        installChromeClient(lifetime, mainHandler, loginMode, onTitleChanged, onFileChooser, showSnack)

        // 确保第三方 Cookie 可用（登录需要）
        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
    }
}
