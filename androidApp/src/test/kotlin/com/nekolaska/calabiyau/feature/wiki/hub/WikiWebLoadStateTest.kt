package com.nekolaska.calabiyau.feature.wiki.hub

import android.webkit.WebViewClient
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class WikiWebLoadStateTest {
    private val wiki = "https://wiki.biligame.com/klbq/"
    private val form = "${wiki}Form"
    private val article = "${wiki}Article"
    private val home = "${wiki}Home"
    private val blank = "about:blank"

    @Test
    fun rendererRecoveryRequiresMatchingGetAndNeverBypassesAnError() {
        val visible = WikiWebLoadState().begin(article).started(article).committed(article)
        assertEquals(article, visible.rendererReloadUrl(article))
        assertNull(visible.rendererReloadUrl(null))
        assertNull(visible.started(form, hasNewSubmission = true).rendererReloadUrl(article))
        assertNull(visible.started(article, hasNewSubmission = true).rendererReloadUrl(null))
        assertNull(WikiWebLoadState(failure(form, "POST")).rendererReloadUrl(form))
        assertNull(WikiWebLoadState(failure(article, "GET")).begin(article).rendererReloadUrl(article))
        assertNull(WikiWebLoadState().begin(blank).rendererReloadUrl(blank))
    }

    @Test
    fun retryKeepsOnlyVisibleArticlesInBackAndForwardHistory() {
        val history = WikiWebHistory()
        val lines = "${article}/Lines"
        val urls = listOf(home, article, lines, blank, lines)
        fun at(index: Int) = WikiWebHistorySnapshot(index, urls)
        history.recordVisible(at(0))
        history.recordVisible(at(1))
        history.discardFailed(at(2), null)
        val retry = WikiWebLoadState(failure(lines, "GET")).begin(lines).started(lines)
        assertEquals(-2, history.step(at(3), forward = false))
        assertNull(history.step(at(1), forward = true))
        assertNull(retry.committed(lines).problem)
        history.recordVisible(at(4))
        assertEquals(-3, history.step(at(4), forward = false))
        assertEquals(-1, history.step(at(1), forward = false))
        assertEquals(3, history.step(at(1), forward = true))
    }

    @Test
    fun stoppingRetryKeepsOriginalErrorAndRejectsLateCallbacks() {
        val problem = failure(article, "GET")
        val retry = WikiWebLoadState(problem).begin(article).started(article).withProgress(45)
        assertSame(problem, retry.problem)
        assertEquals(WikiWebPageAction.STOP, retry.action(canReturn = false))

        val stopped = retry.stopped()
        assertSame(problem, stopped.problem)
        assertFalse(stopped.isLoading)
        assertEquals(0, stopped.progress)
        assertEquals(WikiWebPageAction.RETRY, stopped.action(canReturn = false))
        assertSame(stopped, stopped.started(article))
        assertSame(stopped, stopped.committed(article))
        assertSame(stopped, stopped.finished(article))
        assertSame(stopped, stopped.withProgress(100))
        assertFalse(stopped.acceptsError(article))

        val retried = stopped.begin(article).started(article).committed(article)
        assertNull(retried.problem)
        assertEquals(article, retried.visibleUrl)
    }

    @Test
    fun recoveryCanFinishBeforeTheVisibleCommitAndDoesNotAcceptAnotherDestination() {
        val problem = failure(article, "GET")
        val recovery = WikiWebLoadState(problem).begin(home)
        assertSame(recovery, recovery.started(article))
        assertFalse(recovery.acceptsError(article))

        val loaded = recovery.started(home).finished(home)
        assertSame(problem, loaded.problem)
        assertTrue(loaded.isLoading)
        assertSame(loaded, loaded.committed(article))
        val visible = loaded.committed(home)
        assertNull(visible.problem)
        assertFalse(visible.isLoading)
    }

    @Test
    fun ordinaryStopDoesNotTurnLateCompletionIntoAProblemOrPreventAnotherPage() {
        val pending = WikiWebLoadState().begin(article)
        val canceledBeforeStart = pending.stopped()
        assertSame(canceledBeforeStart, canceledBeforeStart.started(article))

        val stopped = pending.started(article).withProgress(30).stopped()
        assertFalse(stopped.isLoading)
        assertEquals(0, stopped.progress)
        assertNull(stopped.problem)
        assertFalse(stopped.acceptsError(article))
        assertSame(stopped, stopped.finished(article))
        assertTrue(stopped.started(home).isLoading)
    }

    @Test
    fun stoppingAfterCommitKeepsFragmentNavigationAndHistory() {
        val history = WikiWebHistory()
        history.recordVisible(WikiWebHistorySnapshot(0, listOf(article)))
        val committed = WikiWebLoadState().begin(article).started(article).committed(article).withProgress(45)
        val stopped = committed.stopped()
        assertNull(stopped.attempt)
        assertEquals(article, stopped.visibleUrl)
        assertEquals(WikiWebPageAction.REFRESH, stopped.action(canReturn = false))
        assertSame(stopped, stopped.finished(article))

        val anchor = "$article#details"
        val atAnchor = WikiWebHistorySnapshot(1, listOf(article, anchor))
        assertTrue(stopped.isFragmentJump(article, anchor))
        assertNull(history.visitSameDocument(atAnchor, "$article#other", isReload = false, load = stopped))
        assertNull(history.step(atAnchor.copy(currentIndex = 0), forward = true))

        val visited = assertNotNull(history.visitSameDocument(atAnchor, anchor, isReload = false, load = stopped))
        assertEquals(anchor, visited.visibleUrl)
        assertFalse(visited.isLoading)
        assertEquals(-1, history.step(atAnchor, forward = false))
        val atArticle = atAnchor.copy(currentIndex = 0)
        val returning = visited.begin(article, historyIndex = 0)
        val returned = assertNotNull(history.visitSameDocument(atArticle, article, isReload = false, load = returning))
        assertEquals(article, returned.visibleUrl)
        assertNull(returned.attempt)
        assertEquals(1, history.step(atArticle, forward = true))
        val revisiting = returned.begin(anchor, historyIndex = 1)
        val revisited = history.visitSameDocument(atAnchor, anchor, isReload = false, load = revisiting)
        assertEquals(anchor, revisited?.visibleUrl)
    }

    @Test
    fun stoppingBeforeCommitKeepsThePreviousDocumentAndDoesNotRestoreTheCanceledLoad() {
        val history = WikiWebHistory()
        history.recordVisible(WikiWebHistorySnapshot(0, listOf(home)))
        val visible = WikiWebLoadState().begin(home).started(home).committed(home).finished(home)
        val pending = visible.begin(article)
        for (inFlight in listOf(pending, pending.started(article))) {
            val stopped = inFlight.stopped()
            assertEquals(home, stopped.visibleUrl)
            assertTrue(stopped.isFragmentJump(home, "$home#details"))
            assertSame(stopped, stopped.started(article))
            assertSame(stopped, stopped.committed(article))
            assertFalse(stopped.acceptsError(article))
            assertTrue(stopped.started(article, hasNewSubmission = true).isLoading)

            val canceledEntry = WikiWebHistorySnapshot(1, listOf(home, article))
            assertNull(history.visitSameDocument(canceledEntry, article, isReload = false, load = stopped))
            assertEquals(-1, history.step(canceledEntry, forward = false))
            assertNull(history.step(canceledEntry.copy(currentIndex = 0), forward = true))

            val newer = stopped.begin(form).started(form)
            assertSame(newer, newer.started(article))
            assertSame(newer, newer.started(article, hasNewSubmission = true))
            assertSame(newer, newer.finished(article))
            assertFalse(newer.acceptsError(article))
            val oldAnchor = WikiWebHistorySnapshot(1, listOf(home, "$home#details"))
            assertNull(history.visitSameDocument(oldAnchor, "$home#details", isReload = false, load = newer))
            assertEquals(form, newer.committed(form).visibleUrl)
        }
    }

    @Test
    fun cancelingRecoveryFromBlockedNavigationKeepsTheBlockedAction() {
        val blocked = WikiWebProblem.Blocked("https://example.invalid/form")
        val stopped = WikiWebLoadState(blocked).begin(home).started(home).stopped()

        assertSame(blocked, stopped.problem)
        assertEquals(WikiWebPageAction.HOME, stopped.action(canReturn = true))
        assertSame(stopped, stopped.committed(home))
    }

    @Test
    fun nonGetFailuresReturnThroughHistoryOrOfferWikiHome() {
        for (method in listOf("POST", "HEAD", "PUT", "", "get")) {
            val problem = failure(form, method)
            val state = WikiWebLoadState(problem)
            assertEquals(method, problem.error.method)
            assertEquals(WikiWebPageAction.BACK, state.action(canReturn = true), method)
            assertEquals(WikiWebPageAction.HOME, state.action(canReturn = false), method)
        }
        assertEquals(WikiWebPageAction.RETRY, WikiWebLoadState(failure(article, "GET")).action(canReturn = true))
    }

    @Test
    fun backFromSelfPostingFormSkipsTheFailedEntryWithTheSameUrlAndTheInternalBlank() {
        val history = WikiWebHistory()
        history.recordVisible(WikiWebHistorySnapshot(0, listOf(form)))
        val stopped = WikiWebLoadState().begin(form).started(form).committed(form).stopped()
        val unconfirmedPost = WikiWebHistorySnapshot(1, listOf(form, form))
        assertNull(history.visitSameDocument(unconfirmedPost, form, isReload = false, load = stopped))
        val stillOnForm = WikiWebHistorySnapshot(0, listOf(form))
        history.discardFailed(stillOnForm, failedIndex = null)
        assertTrue(history.isStillOnVisibleEntry(stillOnForm))

        val afterBlank = WikiWebHistorySnapshot(2, listOf(form, form, blank))
        assertEquals(-2, history.step(afterBlank, forward = false))
        assertNull(history.step(afterBlank.copy(currentIndex = 0), forward = true))

        val waiting = WikiWebLoadState(failure(form, "POST"), waitingForBlank = true)
        assertEquals(WikiWebPageAction.STOP, waiting.action(canReturn = true))
        assertEquals(WikiWebPageAction.BACK, waiting.stopped().action(canReturn = true))
    }

    @Test
    fun aSubmissionThatDropsTheVisibleFragmentDoesNotBecomeVisibleHistory() {
        val anchoredForm = "$form#submit"
        val visible = WikiWebLoadState().begin(anchoredForm).started(anchoredForm).committed(anchoredForm)
        val afterSubmit = WikiWebHistorySnapshot(1, listOf(anchoredForm, form))

        for (load in listOf(visible, visible.finished(anchoredForm), visible.stopped())) {
            val history = WikiWebHistory()
            history.recordVisible(WikiWebHistorySnapshot(0, listOf(anchoredForm)))
            assertTrue(load.isFragmentJump(anchoredForm, form))
            val visited = history.visitSameDocument(
                afterSubmit, form, isReload = false, load = load, hasPendingSubmission = true
            )
            assertNull(visited)
            assertEquals(-1, history.step(afterSubmit, forward = false))
            assertNull(history.step(afterSubmit.copy(currentIndex = 0), forward = true))
        }
    }

    @Test
    fun newInstanceAndUnconfirmedHistoryAreNotSafeFormDestinations() {
        val history = WikiWebHistory()
        assertNull(history.step(WikiWebHistorySnapshot(1, listOf(form, blank)), forward = false))
        assertNull(history.step(WikiWebHistorySnapshot(-1, emptyList()), forward = false))
    }

    @Test
    fun aKnownFailedHistoryTargetIsNotReusedEvenIfItsUrlStillMatches() {
        val history = WikiWebHistory()
        val original = WikiWebHistorySnapshot(0, listOf(form))
        history.recordVisible(original)
        history.discardFailed(original, failedIndex = 0)

        assertFalse(history.isStillOnVisibleEntry(original))
        assertNull(history.step(WikiWebHistorySnapshot(1, listOf(form, blank)), forward = false))
    }

    @Test
    fun verifiedOrdinaryPagesRemainReachableOnBothSidesOfASuppressedError() {
        val history = WikiWebHistory()
        history.recordVisible(WikiWebHistorySnapshot(0, listOf(home)))
        history.recordVisible(WikiWebHistorySnapshot(1, listOf(home, form)))
        history.discardFailed(WikiWebHistorySnapshot(2, listOf(home, form, article)), failedIndex = null)
        val recovered = WikiWebHistorySnapshot(4, listOf(home, form, article, blank, "${wiki}Other"))
        history.recordVisible(recovered)

        assertEquals(-3, history.step(recovered, forward = false))
        assertEquals(-1, history.step(recovered.copy(currentIndex = 1), forward = false))
        assertEquals(3, history.step(recovered.copy(currentIndex = 1), forward = true))
    }

    @Test
    fun ordinaryHistoryEntriesCreatedInTheSameDocumentStillAllowBackAndForward() {
        val history = WikiWebHistory()
        history.recordVisible(WikiWebHistorySnapshot(0, listOf(form)))
        val updated = WikiWebHistorySnapshot(1, listOf(form, "$form#details"))
        history.recordVisible(updated, sameDocument = true)

        assertEquals(-1, history.step(updated, forward = false))
        assertTrue(history.isSameDocument(updated.copy(currentIndex = 0)))
        assertEquals(1, history.step(updated.copy(currentIndex = 0), forward = true))
    }

    @Test
    fun visibleFragmentJumpsDoNotStartAnAttemptThatRequiresAPageStartCallback() {
        val visible = WikiWebLoadState().begin(article).started(article).committed(article).finished(article)
        assertTrue(visible.isFragmentJump(article, "$article#details"))
        assertTrue(visible.isFragmentJump("$article#details", article))
        assertFalse(visible.isFragmentJump(article, article))
        assertFalse(visible.isFragmentJump(article, "$home#details"))
        assertFalse(WikiWebLoadState().begin(article).isFragmentJump(article, "$article#details"))
        assertFalse(WikiWebLoadState(failure(article, "GET")).isFragmentJump(article, "$article#details"))
    }

    private fun failure(url: String, method: String): WikiWebProblem.Network = WikiWebProblem.Network(
        assertNotNull(WikiWebLoadError.fromWebView(url, method, WebViewClient.ERROR_TIMEOUT, "net::ERR_TIMED_OUT"))
    )
}
