package com.nekolaska.calabiyau.feature.wiki.hub

import java.net.URI

internal sealed interface WikiWebProblem {
    data class Network(val error: WikiWebLoadError) : WikiWebProblem
    data class Blocked(val url: String) : WikiWebProblem
}

internal enum class WikiWebPageAction { STOP, REFRESH, RETRY, BACK, HOME }

/** The problem also owns the hidden WebView during recovery, until a new document can be drawn. */
internal data class WikiWebLoadState(
    val problem: WikiWebProblem? = null,
    val attempt: Attempt? = null,
    val progress: Int = 0,
    private val stoppedUrl: String? = null,
    val waitingForBlank: Boolean = false,
    val visibleUrl: String? = null
) {
    data class Attempt(
        val url: String,
        val historyIndex: Int? = null,
        val started: Boolean = false,
        val committed: Boolean = false,
        val finished: Boolean = false
    )

    val isLoading: Boolean
        get() = waitingForBlank || attempt?.let {
            (it.started || it.historyIndex == null || problem != null) && (!it.finished || problem != null)
        } == true

    fun action(canReturn: Boolean): WikiWebPageAction = when {
        isLoading -> WikiWebPageAction.STOP
        problem is WikiWebProblem.Network && problem.error.canRetry -> WikiWebPageAction.RETRY
        problem is WikiWebProblem.Network && canReturn -> WikiWebPageAction.BACK
        problem != null -> WikiWebPageAction.HOME
        else -> WikiWebPageAction.REFRESH
    }

    // The renderer has no surviving history. Restore errors in place; never reconstruct a form as GET.
    fun rendererReloadUrl(lastGetUrl: String?): String? {
        if (problem != null) return null
        val destination = attempt?.url ?: visibleUrl ?: return null
        return destination.takeIf {
            sameWikiWebDocument(it, lastGetUrl) && WikiNavigationPolicy.mayLoadDocument(it)
        }
    }

    fun begin(url: String, historyIndex: Int? = null): WikiWebLoadState =
        replaceAttempt(Attempt(url, historyIndex))

    private fun replaceAttempt(load: Attempt): WikiWebLoadState = copy(
        attempt = load,
        progress = 0,
        stoppedUrl = stoppedUrlUnlessNavigatingTo(load.url),
        waitingForBlank = false
    )

    fun displaysDocument(url: String?): Boolean =
        problem == null && attempt?.committed != false && sameWikiWebDocument(visibleUrl, url)

    fun isFragmentJump(currentUrl: String?, destination: String): Boolean =
        displaysDocument(currentUrl) && sameWikiWebDocument(currentUrl, destination) &&
            currentUrl.wikiWebFragment() != destination.wikiWebFragment()

    fun started(url: String, hasNewSubmission: Boolean = false): WikiWebLoadState {
        val load = attempt
        if (problem != null || load?.started == false) {
            if (!sameWikiWebDocument(load?.url, url)) return this
        }
        // A fresh intercepted form request can start at the same URL without an override callback.
        if (sameWikiWebDocument(stoppedUrl, url) && (load != null || !hasNewSubmission)) return this
        val pending = load?.takeIf { !it.committed && !it.finished && sameWikiWebDocument(it.url, url) }
        return replaceAttempt(Attempt(url, pending?.historyIndex, started = true))
    }

    fun redirected(url: String): WikiWebLoadState {
        val load = attempt?.takeUnless { it.committed || it.finished } ?: return this
        return copy(attempt = load.copy(url = url, started = true), stoppedUrl = stoppedUrlUnlessNavigatingTo(url))
    }

    fun acceptsError(url: String): Boolean =
        attempt?.let { !it.finished && sameWikiWebDocument(it.url, url) } == true

    fun committed(url: String): WikiWebLoadState {
        val load = attempt?.takeIf { it.started && !it.committed && sameWikiWebDocument(it.url, url) } ?: return this
        return copy(problem = null, attempt = load.copy(committed = true), visibleUrl = url)
    }

    fun finished(url: String): WikiWebLoadState {
        val load = attempt?.takeIf { it.started && !it.finished && sameWikiWebDocument(it.url, url) } ?: return this
        return copy(attempt = load.copy(finished = true), progress = 100)
    }

    fun withProgress(value: Int): WikiWebLoadState =
        if (attempt?.started == true && !attempt.finished) copy(progress = value) else this

    fun sameDocumentVisit(url: String, historyIndex: Int, knownEntry: Boolean): WikiWebLoadState? {
        if (problem != null || visibleUrl == null) return null
        val load = attempt
        // A fragment or History API update must not finish the committed document's remaining load.
        if (load?.committed == true) return copy(visibleUrl = url)
        val isSameDocument = when {
            load == null -> knownEntry || isFragmentJump(visibleUrl, url)
            load.started -> false
            else -> knownEntry && load.historyIndex == historyIndex && sameWikiWebDocument(load.url, url)
        }
        return if (isSameDocument) copy(attempt = null, progress = 100, visibleUrl = url) else null
    }

    fun stopped(): WikiWebLoadState = copy(
        attempt = null,
        progress = 0,
        stoppedUrl = attempt?.takeUnless { it.committed }?.url ?: stoppedUrl,
        waitingForBlank = false
    )

    fun allowPageNavigation(url: String, hasGesture: Boolean): WikiWebLoadState {
        if (problem != null) return this
        val state = if (hasGesture && attempt?.started == false && !sameWikiWebDocument(attempt.url, url)) {
            stopped()
        } else this
        return if (sameWikiWebDocument(state.stoppedUrl, url) && !state.isFragmentJump(state.visibleUrl, url)) {
            state.copy(stoppedUrl = null)
        } else state
    }

    private fun stoppedUrlUnlessNavigatingTo(url: String): String? =
        stoppedUrl?.takeUnless { sameWikiWebDocument(it, url) }
}

private fun String?.wikiWebFragment(): String = this?.substringAfter('#', "").orEmpty()

internal fun sameWikiWebDocument(first: String?, second: String?): Boolean {
    if (first == null || second == null) return false
    if (first.substringBefore('#') == second.substringBefore('#')) return true
    // An app URL can be Unicode or omit the root slash; the WebView reports its canonical URL.
    return runCatching {
        val a = URI(URI(first).normalize().toASCIIString())
        val b = URI(URI(second).normalize().toASCIIString())
        a.host != null && b.host != null && a.scheme.equals(b.scheme, ignoreCase = true) &&
            a.host.equals(b.host, ignoreCase = true) &&
            a.rawUserInfo == b.rawUserInfo && a.rawQuery == b.rawQuery &&
            (if (a.port == -1) 443 else a.port) == (if (b.port == -1) 443 else b.port) &&
            a.rawPath.orEmpty().ifEmpty { "/" } == b.rawPath.orEmpty().ifEmpty { "/" }
    }.getOrDefault(false)
}

internal data class WikiWebHistorySnapshot(val currentIndex: Int, val urls: List<String?>)

/** WebHistoryItem cannot distinguish a successful form page from a failed POST to the same URL. */
internal class WikiWebHistory {
    private data class VisibleEntry(val url: String, val document: Int)

    private val visibleEntries = mutableMapOf<Int, VisibleEntry>()
    private var lastVisibleIndex = -1
    private var document = 0

    fun recordVisible(snapshot: WikiWebHistorySnapshot, sameDocument: Boolean = false) {
        retainMatchingEntries(snapshot)
        val url = snapshot.urls.getOrNull(snapshot.currentIndex) ?: return
        if (!WikiNavigationPolicy.mayLoadDocument(url)) return
        if (!sameDocument) document++
        visibleEntries[snapshot.currentIndex] = VisibleEntry(url, document)
        lastVisibleIndex = snapshot.currentIndex
    }

    fun discardFailed(snapshot: WikiWebHistorySnapshot, failedIndex: Int?) {
        retainMatchingEntries(snapshot)
        if (failedIndex != null) {
            visibleEntries.remove(failedIndex)
        } else {
            // A fresh load can replace the old forward list with an error, even at the same URL.
            visibleEntries.keys.removeAll { it > lastVisibleIndex }
        }
        if (snapshot.currentIndex != lastVisibleIndex) visibleEntries.remove(snapshot.currentIndex)
    }

    fun isStillOnVisibleEntry(snapshot: WikiWebHistorySnapshot): Boolean =
        snapshot.currentIndex == lastVisibleIndex && isVisible(snapshot, lastVisibleIndex)

    fun isSameDocument(snapshot: WikiWebHistorySnapshot): Boolean {
        val entry = visibleEntries[snapshot.currentIndex] ?: return false
        if (entry.url != snapshot.urls.getOrNull(snapshot.currentIndex)) return false
        val lastUrl = visibleEntries[lastVisibleIndex]?.url
        return entry.document == document || (entry.url != lastUrl && sameWikiWebDocument(entry.url, lastUrl))
    }

    fun visitSameDocument(
        snapshot: WikiWebHistorySnapshot,
        callbackUrl: String,
        isReload: Boolean,
        load: WikiWebLoadState,
        hasPendingSubmission: Boolean = false
    ): WikiWebLoadState? {
        if (isReload || hasPendingSubmission) return null
        val url = snapshot.urls.getOrNull(snapshot.currentIndex) ?: return null
        // A late callback for a different anchor must not replace the current history entry.
        if (!sameWikiWebDocument(url, callbackUrl) || url.wikiWebFragment() != callbackUrl.wikiWebFragment()) {
            return null
        }
        val next = load.sameDocumentVisit(url, snapshot.currentIndex, knownEntry = isSameDocument(snapshot)) ?: return null
        recordVisible(snapshot, sameDocument = true)
        return next
    }

    fun step(snapshot: WikiWebHistorySnapshot, forward: Boolean): Int? {
        val from = snapshot.currentIndex
        if (from !in snapshot.urls.indices) return null
        val candidates = if (forward) from + 1 until snapshot.urls.size else from - 1 downTo 0
        return candidates.firstOrNull { isVisible(snapshot, it) }?.minus(from)
    }

    private fun isVisible(snapshot: WikiWebHistorySnapshot, index: Int): Boolean =
        visibleEntries[index]?.url?.let { it == snapshot.urls.getOrNull(index) } == true

    private fun retainMatchingEntries(snapshot: WikiWebHistorySnapshot) {
        visibleEntries.keys.removeAll { !isVisible(snapshot, it) }
    }
}
