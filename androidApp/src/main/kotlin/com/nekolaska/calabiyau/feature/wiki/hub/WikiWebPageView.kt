package com.nekolaska.calabiyau.feature.wiki.hub

import android.content.Context
import android.view.View
import android.webkit.WebView
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.concurrent.atomic.AtomicReference

internal const val WIKI_EMPTY_DOCUMENT = "about:blank"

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

internal fun isAllowedWebViewUrl(url: String): Boolean {
    return WikiNavigationPolicy.mayLoadDocument(url)
}

private fun String.isHttpOrHttpsUrl(): Boolean {
    return startsWith("https://", ignoreCase = true) || startsWith("http://", ignoreCase = true)
}

/** One history and recovery sequence per native view. Only interceptor notes cross threads. */
internal open class WikiWebPageView(context: Context) : WebView(context) {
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
    @Volatile private var lastGetUrl: String? = null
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
        lastGetUrl = destination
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

    fun rendererReloadUrl(): String? = pageLoad.rendererReloadUrl(lastGetUrl)

    fun noteDocumentRequest(url: String, method: String) {
        lastGetUrl = url.takeIf { method == "GET" }
        if (method != "GET") interceptedNonGet.set(NonGetRequest(url, method, navigationVersion))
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
