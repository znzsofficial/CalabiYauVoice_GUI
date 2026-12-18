package com.nekolaska.calabiyau.feature.wiki.hub

import android.annotation.SuppressLint
import android.app.Activity
import android.app.DownloadManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.util.Base64
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.ActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.outlined.ExitToApp
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.OpenInBrowser
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.WifiOff
import androidx.compose.material.icons.outlined.ZoomIn
import androidx.compose.material.icons.outlined.ZoomOut
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewFeature
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.core.preferences.AppPrefs
import com.nekolaska.calabiyau.core.ui.rememberPlainTextClipboardCopier
import com.nekolaska.calabiyau.core.ui.smoothCornerShape
import com.nekolaska.calabiyau.core.util.bestEffort
import com.nekolaska.calabiyau.core.util.enqueueDownload
import com.nekolaska.calabiyau.core.wiki.WikiUserAgent
import com.nekolaska.calabiyau.feature.tools.openFile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import java.util.concurrent.atomic.AtomicReference

/** Wiki 主页地址 */
const val WIKI_HOME_URL = "https://wiki.biligame.com/klbq/%E9%A6%96%E9%A1%B5"

private val WIKI_BOTTOM_TOOLBAR_SNACKBAR_OFFSET = 88.dp
private const val MAX_IN_MEMORY_DOWNLOAD_BYTES = 64L * 1024 * 1024
private const val WIKI_EMPTY_DOCUMENT = "about:blank"

private data class PendingApkDownload(
    val file: File,
    val fileName: String
)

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

private fun PendingApkDownload.withCompletedDownload(
    cursor: android.database.Cursor,
    context: Context,
    downloadId: Long
): PendingApkDownload {
    val localUri = runCatching {
        cursor.getString(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_LOCAL_URI))
    }.getOrNull()
    val completedFile = localUri
        ?.let(Uri::parse)
        ?.takeIf { it.scheme.equals("file", ignoreCase = true) }
        ?.path
        ?.let(::File)
        // API 29+ 常缺失 LOCAL_URI 或为 content scheme：按 id 从 MediaStore 反查绝对路径
        ?: resolveMediaStoreFile(context, downloadId)
    return if (completedFile != null) {
        copy(file = completedFile, fileName = completedFile.name)
    } else {
        this
    }
}

private fun resolveMediaStoreFile(context: Context, downloadId: Long): File? {
    if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.Q) return null
    return runCatching {
        context.contentResolver.query(
            android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI,
            arrayOf(android.provider.MediaStore.MediaColumns.DATA),
            "${android.provider.MediaStore.MediaColumns._ID} = ?",
            arrayOf(downloadId.toString()),
            null
        )?.use { c ->
            if (c.moveToFirst()) c.getString(0)?.let(::File) else null
        }
    }.getOrNull()
}

private fun wikiRequestHeaders(referer: String? = null): Map<String, String> {
    return buildMap {
        put(
            "Accept",
            "text/html,application/xhtml+xml,application/xml;q=0.9,image/avif,image/webp,image/apng,*/*;q=0.8"
        )
        put("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.8")
        put("Upgrade-Insecure-Requests", "1")
        put("Sec-Fetch-Dest", "document")
        put("Sec-Fetch-Mode", "navigate")
        put("Sec-Fetch-Site", "same-origin")
        referer?.takeIf { it.isHttpOrHttpsUrl() }?.let { put("Referer", it) }
    }
}

private fun isAllowedWebViewUrl(url: String): Boolean {
    return WikiNavigationPolicy.mayLoadDocument(url)
}

private fun blockedWikiResponse() = WebResourceResponse("text/plain", "UTF-8", 403, "Blocked", emptyMap(),
    ByteArrayInputStream("Navigation blocked".toByteArray()))

private open class WikiWebPageView(context: Context) : WebView(context) {
    private data class InterceptedBlock(val url: String, val version: Long)
    private data class NonGetRequest(val url: String, val method: String, val version: Long)

    var pageLoad by mutableStateOf(WikiWebLoadState())
        private set
    var historyControls by mutableStateOf(false to false)
        private set

    // The request interceptor posts to the UI thread; do not apply its notification to a newer load.
    @Volatile var navigationVersion = 0L
        private set
    @Volatile private var interceptedBlock: InterceptedBlock? = null
    private val interceptedNonGet = AtomicReference<NonGetRequest?>()

    private val wikiHistory = WikiWebHistory()
    private var blankPending = false

    private fun historySnapshot(): WikiWebHistorySnapshot {
        val history = copyBackForwardList()
        return WikiWebHistorySnapshot(history.currentIndex, List(history.size) { history.getItemAtIndex(it)?.url })
    }

    private fun returnAfterBlank(snapshot: WikiWebHistorySnapshot): Boolean =
        pageLoad.problem != null && wikiHistory.isStillOnVisibleEntry(snapshot)

    private fun updateHistory(snapshot: WikiWebHistorySnapshot = historySnapshot()) {
        historyControls = (returnAfterBlank(snapshot) || wikiHistory.step(snapshot, forward = false) != null) to
            (wikiHistory.step(snapshot, forward = true) != null)
    }

    private fun begin(url: String, historyIndex: Int? = null) {
        navigationVersion++
        blankPending = false
        pageLoad = pageLoad.begin(url, historyIndex)
    }

    fun loadWikiUrl(url: String, referer: String? = this.url) {
        val destination = WikiNavigationPolicy.documentUrl(url) ?: return
        // Fragment navigation within a visible document does not have onPageStarted.
        if (!pageLoad.isFragmentJump(this.url, destination)) begin(destination)
        loadUrl(destination, wikiRequestHeaders(referer))
    }

    fun performPageAction(action: WikiWebPageAction, fallbackUrl: String) {
        val snapshot = historySnapshot()
        updateHistory(snapshot)
        // A late click must not turn a displayed Back or Stop action into Home or Refresh.
        if (pageLoad.action(historyControls.first) != action) return
        when (action) {
            WikiWebPageAction.STOP -> {
                val waitingForBlank = pageLoad.waitingForBlank
                cancelPageLoad()
                if (!waitingForBlank) stopLoading()
            }
            WikiWebPageAction.REFRESH -> {
                val current = url?.takeIf(::isAllowedWebViewUrl)
                if (current == null) {
                    loadWikiUrl(fallbackUrl, null)
                } else {
                    begin(current, snapshot.currentIndex.takeIf { it >= 0 })
                    reload()
                }
            }
            WikiWebPageAction.RETRY -> {
                val error = (pageLoad.problem as WikiWebProblem.Network).error
                loadWikiUrl(error.url, error.url)
            }
            WikiWebPageAction.BACK -> navigateHistory(forward = false)
            WikiWebPageAction.HOME -> loadWikiUrl(WIKI_HOME_URL, null)
        }
    }

    fun navigateHistory(forward: Boolean) {
        val snapshot = historySnapshot()
        if (!forward && returnAfterBlank(snapshot)) {
            // The form is still current (or a canceled recovery already moved to it). Step 0 could reload it.
            cancelPageLoad()
            pageLoad = pageLoad.copy(waitingForBlank = true)
            if (!blankPending) clearHiddenDocument()
            return
        }
        val step = wikiHistory.step(snapshot, forward) ?: return
        val index = snapshot.currentIndex + step
        val destination = snapshot.urls[index] ?: return
        begin(destination, index)
        goBackOrForward(step)
    }

    fun cancelPageLoad() {
        navigationVersion++
        pageLoad = pageLoad.stopped()
    }

    fun allowPageNavigation(url: String, hasGesture: Boolean) {
        val next = pageLoad.allowPageNavigation(url, hasGesture)
        if (next === pageLoad) return
        navigationVersion++
        pageLoad = next
    }

    fun redirectPage(url: String) {
        pageLoad = pageLoad.redirected(url)
    }

    fun pageStarted(url: String): Boolean {
        val next = pageLoad.started(url, hasNewSubmission = interceptedSubmission(url) != null)
        if (next === pageLoad) return false
        if (pageLoad.attempt?.started != false) navigationVersion++
        pageLoad = next
        updateHistory()
        return true
    }

    fun pageCommitted(url: String): Boolean {
        if (handleEmptyDocument(url) || !sameWikiWebDocument(this.url, url)) return false
        val next = pageLoad.committed(url)
        if (next === pageLoad) return false
        interceptedSubmission(url)?.let { interceptedNonGet.compareAndSet(it, null) }
        val snapshot = historySnapshot()
        if (sameWikiWebDocument(snapshot.urls.getOrNull(snapshot.currentIndex), url)) {
            wikiHistory.recordVisible(snapshot)
        }
        pageLoad = next
        visibility = View.VISIBLE
        updateHistory(snapshot)
        return true
    }

    fun pageFinished(url: String): Boolean {
        if (handleEmptyDocument(url) || (pageLoad.problem != null && !sameWikiWebDocument(this.url, url))) return false
        val next = pageLoad.finished(url)
        if (next === pageLoad) return false
        pageLoad = next
        updateHistory()
        return true
    }

    fun visitedHistory(url: String, isReload: Boolean): String? {
        if (handleEmptyDocument(url) || !sameWikiWebDocument(this.url, url)) return null
        val snapshot = historySnapshot()
        val load = pageLoad
        // A POST can change the history URL before onPageStarted, even after removing a fragment.
        val hasPendingSubmission = interceptedSubmission(url) != null
        val next = wikiHistory.visitSameDocument(snapshot, url, isReload, load, hasPendingSubmission)
        if (next != null) {
            if (next != load) navigationVersion++
            pageLoad = next
        }
        updateHistory(snapshot)
        return next?.visibleUrl
    }

    fun pageProgress(progress: Int) {
        if (url != WIKI_EMPTY_DOCUMENT) pageLoad = pageLoad.withProgress(progress)
    }

    fun noteInterceptedBlock(url: String): Long =
        InterceptedBlock(url, navigationVersion).also { interceptedBlock = it }.version

    fun noteNonGetRequest(url: String, method: String) {
        interceptedNonGet.set(NonGetRequest(url, method, navigationVersion))
    }

    private fun interceptedSubmission(url: String): NonGetRequest? = interceptedNonGet.get()?.takeIf {
        it.version == navigationVersion && sameWikiWebDocument(it.url, url)
    }

    fun showNetworkFailure(error: WikiWebLoadError, onDocumentInvalidated: (WebView) -> Unit) {
        // A form request can already fail while the previous document is still current.
        val showingPreviousDocument = pageLoad.displaysDocument(pageLoad.visibleUrl)
        val newerRequest = showingPreviousDocument && interceptedSubmission(error.url)?.method == error.method
        if (newerRequest) begin(error.url)
        else if (!pageLoad.acceptsError(error.url)) return
        hideFailedPage(WikiWebProblem.Network(error), onDocumentInvalidated)
    }

    fun showBlockedPage(url: String, fromPageStart: Boolean, onDocumentInvalidated: (WebView) -> Unit) {
        val attempt = pageLoad.attempt
        val currentDocument = sameWikiWebDocument(this.url, url)
        if (pageLoad.problem != null && attempt == null) {
            if (fromPageStart && currentDocument && !blankPending) clearHiddenDocument()
            return
        }
        val appliesToCurrentLoad = if (fromPageStart) {
            val block = interceptedBlock
            block == null || block.url != url || block.version == navigationVersion
        } else {
            attempt == null || attempt.committed || attempt.finished || sameWikiWebDocument(attempt.url, url)
        }
        if (currentDocument || appliesToCurrentLoad) {
            hideFailedPage(WikiWebProblem.Blocked(url), onDocumentInvalidated)
        }
    }

    private fun hideFailedPage(problem: WikiWebProblem, onDocumentInvalidated: (WebView) -> Unit) {
        val snapshot = historySnapshot()
        val attempt = pageLoad.attempt
        val pendingIndex = attempt?.takeUnless { it.finished || it.committed }?.historyIndex
        val failedIndex = pendingIndex ?: snapshot.currentIndex.takeIf {
            problem is WikiWebProblem.Network && attempt?.committed == true
        }
        wikiHistory.discardFailed(snapshot, failedIndex)
        // Hide the native error document before Compose draws its overlay.
        restoreProblem(problem)
        onDocumentInvalidated(this)
        clearHiddenDocument()
        updateHistory()
    }

    fun restoreProblem(problem: WikiWebProblem) {
        navigationVersion++
        visibility = View.INVISIBLE
        pageLoad = WikiWebLoadState(problem = problem)
    }

    private fun clearHiddenDocument() {
        blankPending = true
        stopLoading()
        loadUrl(WIKI_EMPTY_DOCUMENT)
    }

    private fun handleEmptyDocument(callbackUrl: String): Boolean {
        if (callbackUrl != WIKI_EMPTY_DOCUMENT) return false
        if (blankPending && url == WIKI_EMPTY_DOCUMENT) {
            val snapshot = historySnapshot()
            if (snapshot.urls.getOrNull(snapshot.currentIndex) == WIKI_EMPTY_DOCUMENT) {
                blankPending = false
                if (pageLoad.waitingForBlank) {
                    cancelPageLoad()
                    navigateHistory(forward = false)
                }
                updateHistory()
            }
        }
        return true
    }
}

private val WikiWebPageAction.icon
    get() = when (this) {
        WikiWebPageAction.STOP -> Icons.Default.Close
        WikiWebPageAction.BACK -> Icons.AutoMirrored.Filled.ArrowBack
        WikiWebPageAction.HOME -> Icons.Default.Home
        WikiWebPageAction.REFRESH, WikiWebPageAction.RETRY -> Icons.Default.Refresh
    }

private fun ensureWikiSaveDirectory(): File {
    return File(AppPrefs.savePath).apply { mkdirs() }
}

internal fun normalizeWikiDownloadFileName(fileName: String): String? = fileName
    .replace('\\', '/')
    .substringAfterLast('/')
    .replace(Regex("[\\u0000-\\u001F\\u007F]"), "_")
    .trim()
    .takeIf { it.isNotBlank() && it != "." && it != ".." }

internal fun reserveUniqueDownloadFile(directory: File, fileName: String): Pair<File, String>? {
    val safeFileName = normalizeWikiDownloadFileName(fileName)
        ?: "download_${System.currentTimeMillis()}"
    val canonicalDirectory = runCatching {
        if (!directory.exists() && !directory.mkdirs()) return null
        directory.canonicalFile
    }.getOrNull() ?: return null
    val extensionIndex = safeFileName.lastIndexOf('.').takeIf { it > 0 } ?: safeFileName.length
    val stem = safeFileName.substring(0, extensionIndex)
    val extension = safeFileName.substring(extensionIndex)

    repeat(1_000) { index ->
        val candidateName = if (index == 0) safeFileName else "$stem ($index)$extension"
        val candidate = runCatching { File(canonicalDirectory, candidateName).canonicalFile }.getOrNull()
            ?: return@repeat
        if (candidate.parentFile == canonicalDirectory && runCatching { candidate.createNewFile() }.getOrDefault(false)) {
            return candidate to candidateName
        }
    }
    return null
}

private fun saveWikiDownloadBytes(fileName: String, data: ByteArray): String? {
    val [file, safeFileName] = reserveUniqueDownloadFile(ensureWikiSaveDirectory(), fileName) ?: return null
    return try {
        file.outputStream().use { it.write(data) }
        safeFileName
    } catch (e: Exception) {
        file.delete()
        throw e
    }
}

private fun maxBase64EncodedLength(): Long =
    ((MAX_IN_MEMORY_DOWNLOAD_BYTES + 2L) / 3L) * 4L

internal fun decodePercentEncodedDataUrl(
    value: String,
    maxBytes: Long,
    startIndex: Int = 0
): ByteArray? {
    if (maxBytes < 0 || startIndex !in 0..value.length) return null
    val output = ByteArrayOutputStream(minOf(value.length - startIndex, 8192))

    fun writeByte(value: Int): Boolean {
        if (output.size().toLong() >= maxBytes) return false
        output.write(value)
        return true
    }

    var index = startIndex
    while (index < value.length) {
        val char = value[index]
        if (char == '%' && index + 2 < value.length) {
            val high = value[index + 1].digitToIntOrNull(16)
            val low = value[index + 2].digitToIntOrNull(16)
            if (high != null && low != null) {
                if (!writeByte((high shl 4) or low)) return null
                index += 3
                continue
            }
        }

        val codePoint = when {
            char.isHighSurrogate() && index + 1 < value.length && value[index + 1].isLowSurrogate() -> {
                val value = Character.toCodePoint(char, value[index + 1])
                index += 2
                value
            }
            char.isSurrogate() -> {
                index++
                0xFFFD
            }
            else -> {
                index++
                char.code
            }
        }
        val written = when {
            codePoint <= 0x7F -> writeByte(codePoint)
            codePoint <= 0x7FF ->
                writeByte(0xC0 or (codePoint shr 6)) &&
                    writeByte(0x80 or (codePoint and 0x3F))
            codePoint <= 0xFFFF ->
                writeByte(0xE0 or (codePoint shr 12)) &&
                    writeByte(0x80 or ((codePoint shr 6) and 0x3F)) &&
                    writeByte(0x80 or (codePoint and 0x3F))
            else ->
                writeByte(0xF0 or (codePoint shr 18)) &&
                    writeByte(0x80 or ((codePoint shr 12) and 0x3F)) &&
                    writeByte(0x80 or ((codePoint shr 6) and 0x3F)) &&
                    writeByte(0x80 or (codePoint and 0x3F))
        }
        if (!written) return null
    }
    return output.toByteArray()
}

private fun String.isHttpOrHttpsUrl(): Boolean {
    return startsWith("https://", ignoreCase = true) || startsWith("http://", ignoreCase = true)
}

private fun isWikiLoginCompletionHost(host: String, loginMode: WikiLoginMode?): Boolean =
    host.equals("m.bilibili.com", ignoreCase = true) ||
        (loginMode != null && (host.equals("www.bilibili.com", true) || host.equals("bilibili.com", true)))

private fun handleWikiNavigation(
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

private fun WebChromeClient.FileChooserParams?.normalizedAcceptTypes(): List<String> {
    return this?.acceptTypes
        .orEmpty()
        .flatMap { acceptType ->
            acceptType.split(',').map { it.trim() }
        }
        .filter { it.isNotEmpty() }
        .distinct()
        .ifEmpty { listOf("*/*") }
}

private fun buildWikiFileChooserIntent(
    params: WebChromeClient.FileChooserParams?
): Intent {
    val mimeTypes = params.normalizedAcceptTypes()
    val allowsMultiple = params?.mode == WebChromeClient.FileChooserParams.MODE_OPEN_MULTIPLE
    val action = Intent.ACTION_OPEN_DOCUMENT

    return Intent(action).apply {
        addCategory(Intent.CATEGORY_OPENABLE)
        type = if (mimeTypes.size == 1) mimeTypes.first() else "*/*"
        putExtra(Intent.EXTRA_ALLOW_MULTIPLE, allowsMultiple)
        if (mimeTypes.isNotEmpty() && mimeTypes != listOf("*/*")) {
            putExtra(Intent.EXTRA_MIME_TYPES, mimeTypes.toTypedArray())
        }
    }
}

private fun WebView.applyWikiWebKitCompat() {
    if (WebViewFeature.isFeatureSupported(WebViewFeature.SAFE_BROWSING_ENABLE)) {
        WebSettingsCompat.setSafeBrowsingEnabled(settings, true)
    }
    if (WebViewFeature.isFeatureSupported(WebViewFeature.OFF_SCREEN_PRERASTER)) {
        WebSettingsCompat.setOffscreenPreRaster(settings, true)
    }
}

private fun extractChosenUris(result: ActivityResult): Array<Uri>? {
    val parsedUris = WebChromeClient.FileChooserParams.parseResult(result.resultCode, result.data)
    if (!parsedUris.isNullOrEmpty()) {
        return parsedUris
    }

    if (result.resultCode != Activity.RESULT_OK) {
        return null
    }

    val data = result.data ?: return null
    val clipData = data.clipData
    return when {
        clipData != null -> Array(clipData.itemCount) { index -> clipData.getItemAt(index).uri }
        data.data != null -> arrayOf(data.data!!)
        else -> null
    }
}

/**
 * 带完整浏览器体验的 Wiki WebView 页面。
 *
 * 功能:
 * - 保存登录状态 (CookieManager 持久化)
 * - 支持文件下载 (DownloadManager)
 * - 支持文件上传 (<input type="file"> / camera)
 * - 前进/后退/刷新
 * - 加载进度条
 * - 溢出菜单 (外部浏览器打开、分享)
 */
/**
 * 快速从 Cookie 检测是否登录（不发起网络请求）。
 * 若 Cookie 中有 DedeUserID 则认为已登录。
 */
fun hasWikiLoginCookie(): Boolean {
    return try {
        val cm = CookieManager.getInstance()
        val rootCookies = cm.getCookie("https://wiki.biligame.com").orEmpty()
        val klbqCookies = cm.getCookie("https://wiki.biligame.com/klbq/").orEmpty()
        "$rootCookies; $klbqCookies".split(";").any { it.trim().startsWith("DedeUserID=") }
    } catch (_: Exception) {
        false
    }
}


@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun WikiWebViewScreen(
    onExitWiki: (() -> Unit)? = null,
    initialUrl: String = WIKI_HOME_URL,
    onInitialUrlConsumed: (() -> Unit)? = null,
    loginMode: WikiLoginMode? = null,
    onChangeLoginMode: (WikiLoginMode) -> Unit = {},
    useTopBarMode: Boolean = false
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val allowedInitialUrl = remember(initialUrl) { WikiNavigationPolicy.documentUrl(initialUrl) }
    if (allowedInitialUrl == null) {
        LaunchedEffect(initialUrl) {
            handleWikiNavigation(context, initialUrl) {}
            onInitialUrlConsumed?.invoke()
            onExitWiki?.invoke()
        }
        return
    }
    val webViewBackgroundColor = MaterialTheme.colorScheme.background.toArgb()

    // 状态
    var webView by remember { mutableStateOf<WikiWebPageView?>(null) }
    var webViewGeneration by remember(initialUrl) { mutableIntStateOf(0) }
    var recoveryUrl by remember(initialUrl) { mutableStateOf<String?>(null) }
    var recoveryProblem by remember(initialUrl) { mutableStateOf<WikiWebProblem?>(null) }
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

    var currentUrl by remember { mutableStateOf(initialUrl) }
    var pageTitle by remember { mutableStateOf("Wiki") }
    var showMenu by remember { mutableStateOf(false) }
    var textZoomLevel by remember { mutableIntStateOf(100) }
    var isToolbarVisible by remember { mutableStateOf(true) }

    val actionOwner = webView
    val pageLoad = actionOwner?.pageLoad ?: WikiWebLoadState(problem = recoveryProblem)
    val library = rememberWikiLibrary()
    val article = remember(pageLoad.visibleUrl, pageLoad.problem, pageLoad.attempt?.committed) {
        pageLoad.libraryEntry()
    }
    fun articleVisible() = actionOwner != null && viewLifetime.isMain(actionOwner) &&
        actionOwner.pageLoad.libraryEntry() == article
    LaunchedEffect(actionOwner, article) {
        if (article != null && articleVisible()) library.visit(article)
    }
    val [canGoBack, canGoForward] = actionOwner?.historyControls ?: (false to false)
    val isLoading = pageLoad.isLoading || (actionOwner == null && recoveryProblem == null)
    val pageAction = if (isLoading) WikiWebPageAction.STOP else pageLoad.action(canGoBack)
    val networkError = (pageLoad.problem as? WikiWebProblem.Network)?.error
    val blockedNavigationUrl = (pageLoad.problem as? WikiWebProblem.Blocked)?.url
    val pageAddress = pageLoad.visibleUrl.takeIf { pageLoad.problem == null && pageLoad.attempt == null } ?: currentUrl
    val latestCurrentUrl = rememberUpdatedState(pageAddress)
    val displayUrl = networkError?.url ?: pageAddress
    val performPageAction: () -> Unit = perform@{
        val owner = actionOwner?.takeIf(viewLifetime::isMain) ?: return@perform
        val activeLoad = owner.pageLoad
        if (activeLoad.problem != pageLoad.problem || activeLoad.attempt?.url != pageLoad.attempt?.url) return@perform
        owner.performPageAction(pageAction, pageAddress)
    }
    val goBack: () -> Unit = { webView?.takeIf(viewLifetime::isMain)?.navigateHistory(forward = false) }
    val goForward: () -> Unit = { webView?.takeIf(viewLifetime::isMain)?.navigateHistory(forward = true) }
    val goHome: () -> Unit = { webView?.takeIf(viewLifetime::isMain)?.loadWikiUrl(WIKI_HOME_URL, pageAddress) }
    val openInBrowser: (() -> Unit)? = if (networkError?.canRetry == false) null else {
        { context.startActivity(Intent(Intent.ACTION_VIEW, displayUrl.toUri())) }
    }

    // Snackbar
    val snackbarHostState = remember { SnackbarHostState() }
    val snackbarScope = rememberCoroutineScope()
    val showSnack: (String) -> Unit = remember(snackbarScope, snackbarHostState) {
        { msg -> snackbarScope.launch { snackbarHostState.showSnackbar(msg) }; }
    }
    val copyText = rememberPlainTextClipboardCopier { showSnack("链接已复制") }
    val copyError = rememberPlainTextClipboardCopier { showSnack("错误信息已复制") }
    val showInstallPrompt: (PendingApkDownload) -> Unit = remember(resources, snackbarScope, snackbarHostState) {
        { pending ->
            snackbarScope.launch {
                val result = snackbarHostState.showSnackbar(
                    message = "APK 下载完成：${pending.fileName}",
                    actionLabel = "安装",
                    withDismissAction = true,
                    duration = SnackbarDuration.Long
                )
                if (result == SnackbarResult.ActionPerformed) {
                    openFile(context, pending.file) { message -> showSnack(message) }
                }
            }
        }
    }
    val pendingApkDownloads = remember { mutableStateMapOf<Long, PendingApkDownload>() }

    DisposableEffect(context, pendingApkDownloads, showInstallPrompt, showSnack) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(receiverContext: Context, intent: Intent) {
                if (intent.action != DownloadManager.ACTION_DOWNLOAD_COMPLETE) return
                val downloadId = intent.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1L)
                val pending = pendingApkDownloads.remove(downloadId) ?: return

                val dm = receiverContext.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
                val completed = dm.query(DownloadManager.Query().setFilterById(downloadId))?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val status = cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
                        if (status == DownloadManager.STATUS_SUCCESSFUL) {
                            pending.withCompletedDownload(cursor, receiverContext, downloadId)
                        } else {
                            null
                        }
                    } else {
                        null
                    }
                }

                if (completed != null) {
                    showInstallPrompt(completed)
                } else {
                    showSnack("APK 下载失败：${pending.fileName}")
                }
            }
        }
        ContextCompat.registerReceiver(
            context,
            receiver,
            IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE),
            ContextCompat.RECEIVER_EXPORTED
        )
        onDispose {
            bestEffort { context.unregisterReceiver(receiver) }
            pendingApkDownloads.clear()
        }
    }
    val showLoginReturnSnack: () -> Unit = remember(resources, snackbarScope, snackbarHostState) {
        {
            snackbarScope.launch {
                val result = snackbarHostState.showSnackbar(
                    message = resources.getString(R.string.signin_return_hint),
                    actionLabel = resources.getString(R.string.signin_return),
                    withDismissAction = true,
                    duration = SnackbarDuration.Indefinite
                )
                if (result == SnackbarResult.ActionPerformed) {
                    webView?.takeIf(viewLifetime::isMain)?.loadWikiUrl(WIKI_HOME_URL, null)
                }
            }
        }
    }
    LaunchedEffect(loginMode) {
        if (loginMode == WikiLoginMode.Wiki) {
            snackbarHostState.showSnackbar(resources.getString(R.string.drawer_login_hint))
        }
    }
    // 长按图片保存
    var longPressImageUrl by remember { mutableStateOf<String?>(null) }

    // 文件上传回调
    var pickerPending by rememberSaveable { mutableStateOf(false) }
    val fileChooser = remember(viewLifetime) {
        WikiFileChooserState<WebView, Array<Uri>>(pickerPending, viewLifetime::isMain) { pickerPending = it }
    }
    val fileChooserLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result: ActivityResult ->
        val uris = extractChosenUris(result)
        fileChooser.complete(uris)
    }
    // 销毁时清理未完成的文件选择回调，防止 WebView 挂起
    DisposableEffect(Unit) {
        onDispose {
            fileChooser.dispose()
            viewLifetime.close()
            webView = null
        }
    }

    // 返回键拦截 —— 在 WebView 中可后退时拦截返回键
    BackHandler(enabled = canGoBack, onBack = goBack)
    // 顶栏模式：无法后退时按返回键退出 WebView
    BackHandler(enabled = useTopBarMode && !canGoBack && onExitWiki != null) {
        onExitWiki?.invoke()
    }

    // 侧栏模式 = 有退出回调且非顶栏模式（底部工具栏）
    // 顶栏模式 = useTopBarMode（仅顶栏，无底部工具栏）
    val isSidebarMode = onExitWiki != null && !useTopBarMode
    val overflowMenu: @Composable () -> Unit = {
        Box {
            IconButton(onClick = { showMenu = true }) {
                Icon(
                    Icons.Default.MoreVert,
                    contentDescription = "更多",
                    modifier = Modifier.size(if (isSidebarMode) 22.dp else 20.dp)
                )
            }
            WikiOverflowMenu(
                showMenu = showMenu,
                onDismiss = { showMenu = false },
                textZoomLevel = textZoomLevel,
                onZoomIn = { textZoomLevel = (textZoomLevel + 15).coerceAtMost(200) },
                onZoomOut = { textZoomLevel = (textZoomLevel - 15).coerceAtLeast(50) },
                onResetZoom = { textZoomLevel = 100 },
                onOpenInBrowser = openInBrowser,
                onShare = {
                    val intent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, displayUrl)
                        putExtra(Intent.EXTRA_TITLE, pageTitle)
                    }
                    context.startActivity(Intent.createChooser(intent, null))
                },
                onGoBack = goBack.takeIf { useTopBarMode && canGoBack },
                onGoHome = goHome.takeIf { !isSidebarMode && !useTopBarMode },
                onGoForward = goForward.takeIf { !isSidebarMode && canGoForward }
            )
        }
    }

    Scaffold(
        topBar = {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column {
                    if (loginMode != null) {
                        WikiLoginBar(loginMode, onChangeLoginMode, { onExitWiki?.invoke() }) {
                            webView?.takeIf(viewLifetime::isMain)?.loadWikiUrl(WIKI_HOME_URL, null)
                        }
                    } else Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .padding(
                                horizontal = if (isSidebarMode) 10.dp else 4.dp,
                                vertical = 4.dp
                            ),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (onExitWiki != null) {
                            // 有退出回调：显示退出按钮（侧栏模式 & 顶栏模式共用）
                            IconButton(onClick = { onExitWiki.invoke() }) {
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.secondaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            Icons.AutoMirrored.Outlined.ExitToApp,
                                            contentDescription = "退出 Wiki",
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                            Spacer(Modifier.width(4.dp))
                        } else {
                            // 无退出回调：后退按钮
                            IconButton(
                                onClick = goBack,
                                enabled = canGoBack
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Filled.ArrowBack,
                                    "后退",
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }

                        // 标题 + URL
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(smoothCornerShape(16.dp))
                                .background(
                                    MaterialTheme.colorScheme.surfaceContainerHighest.copy(
                                        alpha = 0.5f
                                    )
                                )
                                .clickable {
                                    copyText("URL", displayUrl)
                                }
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = pageTitle,
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                 text = displayUrl.removePrefix("https://").removePrefix("http://"),
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        if (article != null) WikiFavoriteButton(library, article, isActive = ::articleVisible)
                        if (!isSidebarMode) {
                            // 主页模式：刷新/停止 + 溢出菜单
                            IconButton(
                                onClick = performPageAction
                            ) {
                                Icon(
                                    pageAction.icon,
                                    pageAction.label,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            overflowMenu()
                        } else {
                            // 侧栏模式：加载和错误时，也能从顶栏操作。
                            if (isLoading || pageLoad.problem != null) {
                                IconButton(
                                    onClick = performPageAction
                                ) {
                                    Icon(
                                        pageAction.icon,
                                        pageAction.label,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }

                    // 加载进度条
                    AnimatedVisibility(
                        visible = isLoading,
                        enter = fadeIn() + expandVertically(),
                        exit = fadeOut() + shrinkVertically()
                    ) {
                        LinearProgressIndicator(
                            progress = { pageLoad.progress / 100f },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(2.dp),
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest.copy(
                                alpha = 0.5f
                            )
                        )
                    }
                }
            }
        },
        bottomBar = {},
        snackbarHost = {
            val snackbarBottomPadding = if (isSidebarMode && isToolbarVisible) {
                WIKI_BOTTOM_TOOLBAR_SNACKBAR_OFFSET
            } else {
                0.dp
            }
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier.padding(bottom = snackbarBottomPadding)
            ) { data ->
                Snackbar(
                    snackbarData = data,
                    shape = smoothCornerShape(16.dp),
                    containerColor = MaterialTheme.colorScheme.inverseSurface,
                    contentColor = MaterialTheme.colorScheme.inverseOnSurface,
                    actionColor = MaterialTheme.colorScheme.inversePrimary
                )
            }
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            Box(
                modifier = Modifier.fillMaxSize()
            ) {
                key(allowedInitialUrl, webViewGeneration) {
                    AndroidView(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.background),
                        factory = { ctx ->
                            createWikiWebView(
                                context = ctx,
                                lifetime = viewLifetime,
                                initialTextZoom = textZoomLevel,
                                loginMode = loginMode,
                                backgroundColor = webViewBackgroundColor,
                                onPageUrlChanged = { url -> currentUrl = url },
                                onDocumentInvalidated = { owner ->
                                    fileChooser.invalidate(owner)
                                    isToolbarVisible = true
                                },
                                onRendererProcessGone = { crashedWebView, detail ->
                                    if (webView !== crashedWebView) return@createWikiWebView
                                    val problem = crashedWebView.pageLoad.problem
                                    val failedUrl = (crashedWebView.pageLoad.attempt?.url
                                        ?: crashedWebView.pageLoad.visibleUrl ?: latestCurrentUrl.value)
                                        .takeIf(::isAllowedWebViewUrl) ?: allowedInitialUrl
                                    fileChooser.invalidate(crashedWebView)
                                    viewLifetime.release(crashedWebView, rendererGone = true)
                                    webView = null
                                    recoveryProblem = problem
                                    recoveryUrl = failedUrl
                                    webViewGeneration++
                                    isToolbarVisible = true
                                    // This callback is API 26+, but Lint cannot carry that contract through the lambda.
                                    val reason = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O && detail.didCrash()) {
                                        "网页渲染进程已崩溃"
                                    } else {
                                        "网页渲染进程已退出"
                                    }
                                    if (problem == null) showSnack("$reason，正在重新加载。前进后退记录会丢失")
                                    else showSnack("$reason，前进后退记录已丢失")
                                },
                                onTitleChanged = { title ->
                                    if (title.isNotBlank() && !title.startsWith("http")) {
                                        pageTitle = title
                                    }
                                },
                                onScrollDirectionChanged = { isUp ->
                                    if (isToolbarVisible != isUp) {
                                        isToolbarVisible = isUp
                                    }
                                },
                                onFileChooser = { owner, callback, params ->
                                    val multiple = params?.mode == WebChromeClient.FileChooserParams.MODE_OPEN_MULTIPLE
                                    val ticket = fileChooser.begin(owner) { values ->
                                        callback.onReceiveValue(if (multiple) values else values?.take(1)?.toTypedArray())
                                    }
                                    if (ticket != null) {
                                        try { fileChooserLauncher.launch(buildWikiFileChooserIntent(params)) }
                                        catch (_: Exception) { fileChooser.launchFailed(ticket) }
                                    }
                                    true
                                },
                                onPassportDetected = showLoginReturnSnack,
                                pendingApkDownloads = pendingApkDownloads,
                                downloadScope = com.nekolaska.calabiyau.core.AppScopes.io,
                                showSnack = showSnack
                            ).also { wv ->
                                viewLifetime.attach(wv)
                                webView = wv
                                // 长按图片检测
                                wv.setOnLongClickListener {
                                    val result = wv.hitTestResult
                                    when (result.type) {
                                        WebView.HitTestResult.IMAGE_TYPE,
                                        WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE -> {
                                            result.extra?.let { url ->
                                                longPressImageUrl = url
                                            }
                                            true
                                        }

                                        else -> false
                                    }
                                }
                                val problem = recoveryProblem
                                if (problem == null) wv.loadWikiUrl(recoveryUrl ?: allowedInitialUrl, null)
                                else wv.restoreProblem(problem)
                                if (webViewGeneration == 0) {
                                    onInitialUrlConsumed?.invoke()
                                }
                            }
                        },
                        onReset = null,
                        onRelease = { wv -> fileChooser.invalidate(wv); viewLifetime.release(wv) },
                        update = { wv ->
                            if (viewLifetime.isMain(wv)) {
                                wv.setBackgroundColor(webViewBackgroundColor)
                                wv.settings.textZoom = textZoomLevel
                            }
                        }
                    )
                }

                AnimatedVisibility(
                    visible = isLoading && pageLoad.attempt?.committed != true && pageLoad.progress < 20,
                    enter = fadeIn(),
                    exit = fadeOut()
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.background)
                    )
                }

                // 网络错误覆盖层
                if (pageLoad.problem != null) {
                    val error = networkError
                    var showErrorDetails by remember(pageLoad.problem) { mutableStateOf(false) }
                    Surface(
                        modifier = Modifier.fillMaxSize(),
                        color = MaterialTheme.colorScheme.background
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .padding(horizontal = 32.dp)
                                .padding(top = 32.dp, bottom = if (isSidebarMode) 80.dp else 32.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Surface(
                                modifier = Modifier.size(108.dp),
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.6f)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        if (blockedNavigationUrl != null) Icons.Outlined.OpenInBrowser else Icons.Outlined.WifiOff,
                                        contentDescription = null,
                                        modifier = Modifier.size(56.dp),
                                        tint = MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                            Spacer(Modifier.height(24.dp))
                            Text(
                                if (blockedNavigationUrl != null) "已阻止外部页面"
                                else error?.failure?.title ?: WikiWebLoadFailure.OTHER.title,
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                                textAlign = TextAlign.Center
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(
                                when {
                                    blockedNavigationUrl != null -> "此外站页面需在系统浏览器中打开"
                                    error?.canRetry == false -> "这次请求无法在此重新提交。"
                                    else -> error?.failure?.hint ?: WikiWebLoadFailure.OTHER.hint
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                            Spacer(Modifier.height(24.dp))
                            FilledTonalButton(onClick = performPageAction) {
                                Icon(
                                    pageAction.icon,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(pageAction.label)
                            }
                            if (error != null) {
                                TextButton(onClick = { showErrorDetails = !showErrorDetails }) {
                                    Text(if (showErrorDetails) "收起错误详情" else "查看错误详情")
                                }
                                if (showErrorDetails) {
                                    val diagnostics = error.diagnostics
                                    Text(
                                        diagnostics,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        textAlign = TextAlign.Center
                                    )
                                    TextButton(onClick = { copyError("网页加载错误", diagnostics) }) {
                                        Text("复制错误信息")
                                    }
                                }
                            }
                            blockedNavigationUrl?.takeIf { loginMode == null && WikiNavigationPolicy.classify(it) is WikiNavigation.External }?.let { url ->
                                TextButton(onClick = { handleWikiNavigation(context, url) {} }) { Text("在系统浏览器中打开") }
                            }
                        }
                    }
                }
            } // content Box

            // 悬浮式底部工具栏，实现下滑隐藏，上滑出现
            if (isSidebarMode) {
                AnimatedVisibility(
                    visible = isToolbarVisible,
                    enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
                    exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(),
                    modifier = Modifier.align(Alignment.BottomCenter)
                ) {
                    WikiBottomToolbar(
                        canGoBack = canGoBack,
                        canGoForward = canGoForward,
                        pageAction = pageAction,
                        onGoBack = goBack,
                        onGoForward = goForward,
                        onPageAction = performPageAction,
                        onGoHome = goHome,
                        overflowMenu = overflowMenu
                    )
                }
            }
        } // outer Box
    }

    // ── 长按图片保存对话框 ──
    if (longPressImageUrl != null) {
        val imageUrl = longPressImageUrl!!
        AlertDialog(
            onDismissRequest = { longPressImageUrl = null },
            title = { Text("保存图片") },
            text = {
                Text(
                    imageUrl.substringAfterLast('/').take(60),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            },
            shape = smoothCornerShape(28.dp),
            confirmButton = {
                FilledTonalButton(onClick = {
                    longPressImageUrl = null
                    try {
                        val fileName = URLUtil.guessFileName(imageUrl, null, null)
                        val dir = ensureWikiSaveDirectory()
                        context.enqueueDownload(
                            url = imageUrl,
                            dir = dir,
                            fileName = fileName,
                            description = "正在保存图片...",
                            headers = buildMap {
                                CookieManager.getInstance().getCookie(imageUrl)?.let { put("Cookie", it) }
                                webView?.settings?.userAgentString?.let { put("User-Agent", it) }
                            }
                        )
                        showSnack("图片已保存：$fileName")
                    } catch (e: Exception) {
                        showSnack("图片保存失败：${e.message}")
                    }
                }) { Text("保存") }
            },
            dismissButton = {
                TextButton(onClick = { longPressImageUrl = null }) { Text("取消") }
            }
        )
    }
}

// ─────────────────────── 底部工具栏 ───────────────────────

/**
 * Wiki 底部工具栏 —— 导航 + 溢出菜单。
 * 采用 BottomAppBar 风格，按钮宽松分布，易于单手操作。
 */
@Composable
private fun WikiBottomToolbar(
    canGoBack: Boolean,
    canGoForward: Boolean,
    pageAction: WikiWebPageAction,
    onGoBack: () -> Unit,
    onGoForward: () -> Unit,
    onPageAction: () -> Unit,
    onGoHome: () -> Unit,
    overflowMenu: @Composable () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 24.dp, start = 16.dp, end = 16.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.95f),
            contentColor = MaterialTheme.colorScheme.onSurface,
            shadowElevation = 6.dp,
            modifier = Modifier.height(64.dp)
        ) {
            // 等距分布 5 个按钮
            Row(
                modifier = Modifier.padding(horizontal = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // ← 后退
                IconButton(
                    onClick = onGoBack,
                    enabled = canGoBack
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "后退",
                        modifier = Modifier.size(22.dp)
                    )
                }

                // → 前进
                IconButton(
                    onClick = onGoForward,
                    enabled = canGoForward
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowForward,
                        contentDescription = "前进",
                        modifier = Modifier.size(22.dp)
                    )
                }

                // 🏠 首页 (稍微突出一点的视觉设计)
                IconButton(onClick = onGoHome) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(44.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Default.Home,
                                contentDescription = "首页",
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                }

                // 刷新、停止或错误恢复
                IconButton(onClick = onPageAction) {
                    Icon(
                        pageAction.icon,
                        contentDescription = pageAction.label,
                        modifier = Modifier.size(22.dp)
                    )
                }

                overflowMenu()
            }
        }
    }
}

// ─────────────────────── 溢出菜单（共用） ───────────────────────

@Composable
private fun WikiOverflowMenu(
    showMenu: Boolean,
    onDismiss: () -> Unit,
    textZoomLevel: Int,
    onZoomIn: () -> Unit,
    onZoomOut: () -> Unit,
    onResetZoom: () -> Unit,
    onOpenInBrowser: (() -> Unit)?,
    onShare: () -> Unit,
    onGoBack: (() -> Unit)? = null,
    onGoHome: (() -> Unit)? = null,
    onGoForward: (() -> Unit)? = null
) {
    DropdownMenu(
        expanded = showMenu,
        onDismissRequest = onDismiss,
        shape = smoothCornerShape(16.dp)
    ) {
        // 额外导航项
        if (onGoBack != null) {
            DropdownMenuItem(
                text = { Text("后退") },
                onClick = { onGoBack(); onDismiss() },
                leadingIcon = {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        null,
                        modifier = Modifier.size(20.dp)
                    )
                }
            )
        }
        if (onGoForward != null) {
            DropdownMenuItem(
                text = { Text("前进") },
                onClick = { onGoForward(); onDismiss() },
                leadingIcon = {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowForward,
                        null,
                        modifier = Modifier.size(20.dp)
                    )
                }
            )
        }
        if (onGoHome != null) {
            DropdownMenuItem(
                text = { Text("Wiki 首页") },
                onClick = { onGoHome(); onDismiss() },
                leadingIcon = { Icon(Icons.Default.Home, null, modifier = Modifier.size(20.dp)) }
            )
        }
        if (onGoBack != null || onGoForward != null || onGoHome != null) {
            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
        }

        if (onOpenInBrowser != null) {
            DropdownMenuItem(
                text = { Text("在浏览器中打开") },
                onClick = { onOpenInBrowser(); onDismiss() },
                leadingIcon = { Icon(Icons.Outlined.OpenInBrowser, null, modifier = Modifier.size(20.dp)) }
            )
        }
        DropdownMenuItem(
            text = { Text("分享") },
            onClick = { onShare(); onDismiss() },
            leadingIcon = { Icon(Icons.Outlined.Share, null, modifier = Modifier.size(20.dp)) }
        )
        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
        DropdownMenuItem(
            text = { Text("放大文字") },
            onClick = { onZoomIn(); onDismiss() },
            leadingIcon = { Icon(Icons.Outlined.ZoomIn, null, modifier = Modifier.size(20.dp)) },
            trailingIcon = {
                Text(
                    "${textZoomLevel}%", style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        )
        DropdownMenuItem(
            text = { Text("缩小文字") },
            onClick = { onZoomOut(); onDismiss() },
            leadingIcon = { Icon(Icons.Outlined.ZoomOut, null, modifier = Modifier.size(20.dp)) }
        )
        DropdownMenuItem(
            text = { Text("重置缩放") },
            onClick = { onResetZoom(); onDismiss() },
            enabled = textZoomLevel != 100,
            leadingIcon = { Icon(Icons.Outlined.RestartAlt, null, modifier = Modifier.size(20.dp)) }
        )
    }
}

// ─────────────────────── WebView 工厂 ───────────────────────

@SuppressLint("SetJavaScriptEnabled")
private fun createWikiWebView(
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
    onPassportDetected: () -> Unit = {},
    onFileChooser: (WebView, ValueCallback<Array<Uri>>, WebChromeClient.FileChooserParams?) -> Boolean,
    pendingApkDownloads: MutableMap<Long, PendingApkDownload>,
    downloadScope: CoroutineScope,
    showSnack: (String) -> Unit
): WikiWebPageView {
    // 确保 Cookie 持久化
    val cookieManager = CookieManager.getInstance()
    cookieManager.setAcceptCookie(true)
    val blobDownloadToken = UUID.randomUUID().toString()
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

        // ── Blob 下载桥接 ──
        addJavascriptInterface(object {
            @JavascriptInterface
            fun onBlobError(token: String, message: String) {
                if (token == blobDownloadToken && lifetime.isMain(this@apply)) showSnack(message)
            }

            @JavascriptInterface
            fun onBlobData(token: String, base64Data: String, mimeType: String, fileName: String) {
                if (token != blobDownloadToken || !lifetime.isMain(this@apply)) return
                if (base64Data.isBlank()) {
                    showSnack("文件保存失败：无法读取文件内容")
                    return
                }
                if (base64Data.length.toLong() > maxBase64EncodedLength()) {
                    showSnack("文件保存失败：文件超过 64 MB 限制")
                    return
                }

                downloadScope.launch(Dispatchers.IO) {
                    try {
                        val data = Base64.decode(base64Data, Base64.DEFAULT)
                        if (data.isEmpty() || data.size.toLong() > MAX_IN_MEMORY_DOWNLOAD_BYTES) {
                            showSnack(if (data.isEmpty()) "文件保存失败：文件内容为空" else "文件保存失败：文件超过 64 MB 限制")
                            return@launch
                        }
                        val safeFileName = saveWikiDownloadBytes(fileName, data)
                            ?: run {
                                showSnack("文件保存失败：无法创建目标文件")
                                return@launch
                            }
                        showSnack("文件已保存：$safeFileName")
                    } catch (e: Exception) {
                        showSnack("文件保存失败：${e.message}")
                    }
                }
            }
        }, "_blobDownloader")

        applyWikiWebKitCompat()

        // ── 下载监听 ──
        setDownloadListener { url, userAgent, contentDisposition, mimeType, _ ->
            if (loginMode != null || !lifetime.isMain(this) || !isAllowedWebViewUrl(this.url.orEmpty())) return@setDownloadListener
            // blob: URL 通过 JS 读取内容后传回 native 保存
            if (url.startsWith("blob:")) {
                val guessedName = URLUtil.guessFileName(url, contentDisposition, mimeType)
                    .let { if (it == "downloadfile.bin" || it.isBlank()) "download_${System.currentTimeMillis()}" else it }
                val safeMime = mimeType ?: "application/octet-stream"
                val jsEscape = { s: String ->
                    s.replace("\\", "\\\\").replace("'", "\\'").replace("\n", "\\n").replace("\r", "\\r")
                }
                evaluateJavascript(
                    """
                    (function() {
                        var xhr = new XMLHttpRequest();
                        xhr.open('GET', '${jsEscape(url)}', true);
                        xhr.responseType = 'blob';
                        xhr.onload = function() {
                            if (!xhr.response || xhr.response.size > $MAX_IN_MEMORY_DOWNLOAD_BYTES) {
                                _blobDownloader.onBlobError('${jsEscape(blobDownloadToken)}', '文件保存失败：文件超过 64 MB 限制');
                                return;
                            }
                            var reader = new FileReader();
                            reader.onloadend = function() {
                                var base64 = reader.result.split(',')[1] || '';
                                _blobDownloader.onBlobData('${jsEscape(blobDownloadToken)}', base64, '${jsEscape(safeMime)}', '${jsEscape(guessedName)}');
                            };
                            reader.readAsDataURL(xhr.response);
                        };
                        xhr.onerror = function() {
                            _blobDownloader.onBlobError('${jsEscape(blobDownloadToken)}', '文件保存失败：无法读取文件内容');
                        };
                        xhr.send();
                    })();
                """.trimIndent(), null
                )
                return@setDownloadListener
            }

            // data: URL 直接解码保存
            if (url.startsWith("data:")) {
                downloadScope.launch(Dispatchers.IO) {
                    try {
                        val guessedName = URLUtil.guessFileName("data:", contentDisposition, mimeType)
                        val commaIdx = url.indexOf(',')
                        if (commaIdx > 0) {
                            val metadata = url.substring(0, commaIdx)
                            val data = if (metadata.contains(";base64", ignoreCase = true)) {
                                val encodedLength = url.length.toLong() - commaIdx - 1L
                                if (encodedLength > maxBase64EncodedLength()) {
                                    showSnack("文件保存失败：文件超过 64 MB 限制")
                                    return@launch
                                }
                                Base64.decode(url.substring(commaIdx + 1), Base64.DEFAULT)
                            } else {
                                decodePercentEncodedDataUrl(
                                    value = url,
                                    maxBytes = MAX_IN_MEMORY_DOWNLOAD_BYTES,
                                    startIndex = commaIdx + 1
                                ) ?: run {
                                    showSnack("文件保存失败：文件超过 64 MB 限制")
                                    return@launch
                                }
                            }
                            if (data.isEmpty() || data.size.toLong() > MAX_IN_MEMORY_DOWNLOAD_BYTES) {
                                showSnack(if (data.isEmpty()) "文件保存失败：文件内容为空" else "文件保存失败：文件超过 64 MB 限制")
                                return@launch
                            }
                            val safeFileName = saveWikiDownloadBytes(guessedName, data)
                                ?: run {
                                    showSnack("文件保存失败：无法创建目标文件")
                                    return@launch
                                }
                            showSnack("文件已保存：$safeFileName")
                        }
                    } catch (e: Exception) {
                        showSnack("文件保存失败：${e.message}")
                    }
                }
                return@setDownloadListener
            }

            try {
                val fileName = URLUtil.guessFileName(url, contentDisposition, mimeType)
                val saveDir = ensureWikiSaveDirectory()
                val outputFile = File(saveDir, fileName)
                val downloadId = context.enqueueDownload(
                    url = url,
                    dir = saveDir,
                    fileName = fileName,
                    description = "正在下载文件...",
                    headers = buildMap {
                        CookieManager.getInstance().getCookie(url)?.let { put("Cookie", it) }
                        userAgent?.let { put("User-Agent", it) }
                    },
                    mimeType = mimeType ?: "application/octet-stream"
                )
                if (isApkDownload(fileName, mimeType)) {
                    pendingApkDownloads[downloadId] = PendingApkDownload(outputFile, fileName)
                }
                showSnack("已加入下载队列：$fileName")
            } catch (_: SecurityException) {
                showSnack("下载失败：缺少存储权限")
            } catch (_: IllegalArgumentException) {
                showSnack("下载失败：无法处理该文件")
            } catch (e: Exception) {
                showSnack("下载失败：${e.message}")
            }
        }

        // ── WebViewClient ──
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
                    val method = request.method.orEmpty()
                    if (method != "GET") pageView.noteNonGetRequest(url, method)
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

        // ── WebChromeClient ──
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
                        if (url == "about:blank") return false
                        if (loginMode != null && WikiNavigationPolicy.classify(url) is WikiNavigation.External) {
                            lifetime.closePopup(tempWebView)
                            return true
                        }
                        if (!request.isForMainFrame) return WikiNavigationPolicy.classify(url) is WikiNavigation.Blocked
                        return try {
                            handleWikiNavigation(parentWebView.context, url) { navigatedUrl ->
                                    if (lifetime.isMain(parentWebView)) pageView.loadWikiUrl(navigatedUrl)
                            }
                        } finally { lifetime.closePopup(tempWebView) }
                    }

                    override fun shouldInterceptRequest(v: WebView?, request: WebResourceRequest?): WebResourceResponse? {
                        if (!lifetime.isPopup(tempWebView) || !lifetime.isMain(parentWebView)) return blockedWikiResponse()
                        if (request?.url?.toString() == "about:blank") return null
                        if (request?.isForMainFrame == true &&
                            (request.method !in setOf("GET", "HEAD") || !isAllowedWebViewUrl(request.url.toString()))) {
                            mainHandler.post {
                                if (lifetime.isPopup(tempWebView) && lifetime.isMain(parentWebView)) {
                                    showSnack("此弹窗无法在内置浏览器中打开")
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

        // 确保第三方 Cookie 可用（登录需要）
        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
    }
}

private fun isApkDownload(fileName: String, mimeType: String?): Boolean {
    return fileName.endsWith(".apk", ignoreCase = true) ||
        mimeType.equals("application/vnd.android.package-archive", ignoreCase = true)
}
