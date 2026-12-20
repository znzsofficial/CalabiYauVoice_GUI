package com.nekolaska.calabiyau.feature.wiki.hub

import android.view.ViewGroup
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.viewinterop.AndroidView
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.core.util.bestEffort
import com.nekolaska.calabiyau.core.wiki.WikiAuthHelper

private val noopWebViewClient = object : WebViewClient() {
    override fun onRenderProcessGone(view: WebView?, detail: RenderProcessGoneDetail?): Boolean = true
}

private fun destroyWikiWebView(webView: WebView?, rendererGone: Boolean = false) {
    webView ?: return
    if (!rendererGone) {
        bestEffort { webView.stopLoading() }
        bestEffort { webView.webViewClient = noopWebViewClient }
        bestEffort { webView.webChromeClient = null }
    }
    bestEffort { (webView.parent as? ViewGroup)?.removeView(webView) }
    bestEffort { webView.removeAllViews() }
    bestEffort { webView.destroy() }
}

/** Owns the active native view. A renderer restart replaces only the view, never the picker. */
internal class WikiWebViewHost(
    val lifetime: WikiWebViewLifetime<WebView>,
    private val fileChooser: WikiWebFileChooser
) {
    var view by mutableStateOf<WikiWebPageView?>(null)
        private set
    var recoveryProblem by mutableStateOf<WikiWebProblem?>(null)
        private set
    var currentUrl by mutableStateOf<String?>(null)
        private set
    var pageTitle by mutableStateOf("Wiki")
        private set
    var isToolbarVisible by mutableStateOf(true)
        private set
    var imageUrl by mutableStateOf<String?>(null)
        private set

    fun dismissImage() { imageUrl = null }

    private fun invalidate(owner: WebView) {
        fileChooser.invalidate(owner)
        if (view === owner) {
            isToolbarVisible = true
            dismissImage()
        }
    }

    private fun release(owner: WikiWebPageView, rendererGone: Boolean = false) {
        invalidate(owner)
        lifetime.release(owner, rendererGone)
        if (view === owner) view = null
    }

    fun close() {
        fileChooser.dispose()
        lifetime.close()
        view = null
    }

    @Composable
    fun Content(
        allowedInitialUrl: String,
        loginMode: WikiLoginMode?,
        textZoomLevel: Int,
        onInitialUrlConsumed: (() -> Unit)?,
        onPassportDetected: () -> Unit,
        pendingApkDownloads: MutableMap<Long, PendingApkDownload>,
        showSnack: (String) -> Unit
    ) {
        val resources = LocalResources.current
        val webViewBackgroundColor = MaterialTheme.colorScheme.background.toArgb()
        var webViewGeneration by remember(allowedInitialUrl, loginMode) { mutableIntStateOf(0) }
        var recoveryUrl by remember(allowedInitialUrl, loginMode) { mutableStateOf<String?>(null) }
        key(allowedInitialUrl, loginMode, webViewGeneration) {
            AndroidView(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background),
                factory = { ctx ->
                    createWikiWebView(
                        context = ctx,
                        lifetime = lifetime,
                        initialTextZoom = textZoomLevel,
                        loginMode = loginMode,
                        backgroundColor = webViewBackgroundColor,
                        onPageUrlChanged = { url -> currentUrl = url },
                        onDocumentInvalidated = ::invalidate,
                        onRendererProcessGone = { crashedWebView, detail ->
                            if (view !== crashedWebView) return@createWikiWebView
                            val problem = crashedWebView.pageLoad.problem
                            recoveryUrl = crashedWebView.rendererReloadUrl() ?: allowedInitialUrl
                            recoveryProblem = problem
                            release(crashedWebView, rendererGone = true)
                            webViewGeneration++
                            // This callback is API 26+, but Lint cannot carry that contract through the lambda.
                            val reason = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O && detail.didCrash()) {
                                resources.getString(R.string.web_crashed)
                            } else {
                                resources.getString(R.string.web_stopped)
                            }
                            if (problem == null) showSnack(resources.getString(R.string.web_reloading, reason))
                            else showSnack(resources.getString(R.string.web_history_lost, reason))
                        },
                        onTitleChanged = { title ->
                            if (title.isNotBlank() && !title.startsWith("http")) {
                                pageTitle = title
                            }
                        },
                        onScrollDirectionChanged = { isToolbarVisible = it },
                        onFileChooser = fileChooser::show,
                        onPassportDetected = onPassportDetected,
                        pendingApkDownloads = pendingApkDownloads,
                        showSnack = showSnack
                    ).also { wv ->
                        view?.let { release(it) }
                        lifetime.attach(wv)
                        view = wv
                        wv.setOnLongClickListener {
                            if (!lifetime.isMain(wv)) return@setOnLongClickListener false
                            val result = wv.hitTestResult
                            when (result.type) {
                                WebView.HitTestResult.IMAGE_TYPE,
                                WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE -> {
                                    result.extra?.let { url ->
                                        imageUrl = url
                                    }
                                    true
                                }

                                else -> false
                            }
                        }
                        val problem = recoveryProblem.takeIf { webViewGeneration != 0 }
                        recoveryProblem = null
                        if (problem == null) wv.loadWikiUrl(recoveryUrl ?: allowedInitialUrl, null)
                        else wv.restoreProblem(problem)
                        if (webViewGeneration == 0) {
                            onInitialUrlConsumed?.invoke()
                        }
                    }
                },
                onReset = null,
                onRelease = { release(it) },
                update = { wv ->
                    if (lifetime.isMain(wv)) {
                        wv.setBackgroundColor(webViewBackgroundColor)
                        wv.settings.textZoom = textZoomLevel
                    }
                }
            )
        }
    }
}

@Composable
internal fun rememberWikiWebViewHost(): WikiWebViewHost {
    val viewLifetime = remember { WikiWebViewLifetime<WebView>(destroy = ::destroyWikiWebView, setResumed = { view, resumed ->
        if (resumed) view.onResume() else view.onPause()
    }) }
    val hostLifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    DisposableEffect(hostLifecycle, viewLifetime) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, _ ->
            viewLifetime.setHostResumed(hostLifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED))
        }
        hostLifecycle.addObserver(observer)
        viewLifetime.setHostResumed(hostLifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED))
        onDispose { hostLifecycle.removeObserver(observer) }
    }
    val chooser = rememberWikiFileChooser(viewLifetime)
    val host = remember(viewLifetime, chooser) { WikiWebViewHost(viewLifetime, chooser) }
    DisposableEffect(host) {
        onDispose {
            host.close()
            WikiAuthHelper.refreshCookies()
        }
    }
    return host
}
