package com.nekolaska.calabiyau.feature.download

import data.ExactFileEntry
import data.ExactFileLookupResult
import data.ExactFileStatus
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ExactFileSearchStateTest {
    private val url = "https://example.test/audio.mp3"

    @Test
    fun immediateEqualResultPublishesAUsableSnapshotEvenWhenTheCollectorMissesLoading() = withSearchScope {
        val reply = ExactFileLookupResult(listOf(ExactFileEntry("a.mp3", ExactFileStatus.FOUND, url)))
        val calls = mutableListOf<Boolean>()
        val search = ExactFileSearchState(this) { _, force -> calls += force; reply }
        search.setInput("a.mp3")
        search.find(search.state.value, forceRefresh = false)

        val first = search.state.value
        var rendered = first
        val resumeCollector = CompletableDeferred<Unit>()
        launch {
            search.state.collect { snapshot ->
                rendered = snapshot
                if (snapshot === first) resumeCollector.await()
            }
        }
        search.find(rendered, forceRefresh = true)
        assertFalse(search.state.value.isSearching)
        assertEquals(first.result, search.state.value.result)
        resumeCollector.complete(Unit)

        search.find(first, forceRefresh = true) // Callback from before the second search.
        assertEquals(listOf(false, true), calls)
        search.find(rendered, forceRefresh = false)
        assertEquals(listOf(false, true, false), calls)
    }

    @Test
    fun failedRefreshKeepsOriginalSelectionAndTypedReasonWithoutDiagnostics() = withSearchScope {
        val name = "香奈美语音-角色选择BGM.mp3"
        val search = ExactFileSearchState(this) { input, force ->
            if (force) data.WikiExactFileLookup.lookup(input) { throw java.net.SocketTimeoutException("HTTP 567") }
            else ExactFileLookupResult(listOf(ExactFileEntry(input, ExactFileStatus.FOUND, url)))
        }
        search.setInput(name)
        search.find(search.state.value, forceRefresh = false)
        search.toggle(name)
        search.find(search.state.value, forceRefresh = true)
        assertEquals(LookupIssue.Reason(com.nekolaska.calabiyau.R.string.download_lookup_timeout), search.state.value.error)
        assertNull(search.state.value.result?.error)
        assertTrue(search.state.value.result!!.entries.single().stale)
        assertEquals(listOf(name to url), search.selectedTask()?.files)
    }

    @Test
    fun sameUrlAliasesAreSelectedByNameEvenIfTheBatchIsIncomplete() = withSearchScope {
        val entries = listOf(
            ExactFileEntry("A.mp3", ExactFileStatus.FOUND, url),
            ExactFileEntry("alias.mp3", ExactFileStatus.FOUND, url),
            ExactFileEntry("missing.mp3", ExactFileStatus.MISSING),
            ExactFileEntry("bad#name", ExactFileStatus.INVALID),
            ExactFileEntry("unresolved.mp3", ExactFileStatus.UNRESOLVED)
        )
        val calls = mutableListOf<Pair<String, Boolean>>()
        val input = "A.mp3, alias.mp3\nmissing.mp3, bad#name, unresolved.mp3"
        val search = ExactFileSearchState(this) { draft, force ->
            calls += draft to force
            ExactFileLookupResult(entries, if (!force) "后续查询失败" else null)
        }

        search.setInput(input)
        search.find(search.state.value, forceRefresh = false)
        assertEquals(entries, search.state.value.result?.entries)
        assertEquals(LookupIssue.Unknown, search.state.value.error)
        assertNull(search.state.value.result?.error)
        search.toggle("missing.mp3")
        assertNull(search.selectedTask())

        search.toggle("alias.mp3")
        assertEquals(listOf("alias.mp3" to url), search.selectedTask()?.files)
        search.toggleAll()
        assertEquals(listOf("A.mp3" to url, "alias.mp3" to url), search.selectedTask()?.files)

        search.find(search.state.value, forceRefresh = true)
        assertEquals(listOf(input to false, input to true), calls)
        assertEquals(listOf("A.mp3" to url, "alias.mp3" to url), search.selectedTask()?.files)
    }

    @Test
    fun editsAndCancelKeepOldResponsesAndRetryActionsFromReplacingTheCurrentDraft() = withSearchScope {
        val old = CompletableDeferred<ExactFileLookupResult>()
        val next = CompletableDeferred<ExactFileLookupResult>()
        val calls = mutableListOf<String>()
        val search = ExactFileSearchState(this) { draft, _ ->
            calls += draft
            withContext(NonCancellable) { (if (draft == "old.mp3") old else next).await() }
        }
        search.setInput("old.mp3")
        val oldDraft = search.state.value
        search.find(oldDraft, forceRefresh = false)
        search.setInput("new.mp3")
        search.find(oldDraft, forceRefresh = true)
        search.find(search.state.value, forceRefresh = false)

        old.complete(ExactFileLookupResult(listOf(ExactFileEntry("old.mp3", ExactFileStatus.FOUND, url))))
        assertEquals(listOf("old.mp3", "new.mp3"), calls)
        assertTrue(search.state.value.isSearching)
        assertNull(search.state.value.result)

        search.cancel()
        next.complete(ExactFileLookupResult(listOf(ExactFileEntry("new.mp3", ExactFileStatus.FOUND, url))))
        assertEquals("new.mp3", search.state.value.input)
        assertFalse(search.state.value.isSearching)
        assertNull(search.state.value.result)
    }

    @Test
    fun refreshKeepsTheLastSelectionOnConnectionFailureButAcceptsConfirmedMissing() = withSearchScope {
        val found = ExactFileEntry("a.mp3", ExactFileStatus.FOUND, url)
        var reply = ExactFileLookupResult(listOf(found))
        val search = ExactFileSearchState(this) { _, _ -> reply }
        search.setInput(found.name)
        search.find(search.state.value, forceRefresh = false)
        search.toggle(found.name)

        reply = ExactFileLookupResult(listOf(found.copy(status = ExactFileStatus.UNRESOLVED, url = null)), "查询失败")
        search.find(search.state.value, forceRefresh = true)
        assertEquals(listOf(found.name to url), search.selectedTask()?.files)
        assertTrue(search.state.value.error != null)
        assertTrue(search.state.value.result?.entries?.single()?.stale == true)

        reply = ExactFileLookupResult(listOf(found.copy(status = ExactFileStatus.MISSING, url = null)))
        search.find(search.state.value, forceRefresh = true)
        assertNull(search.selectedTask())
        assertEquals(reply, search.state.value.result)
    }

    @Test
    fun cancellingARefreshKeepsConfirmedMatchesMarkedAsPreviousUntilTheyAreQueriedAgain() = withSearchScope {
        val entry = ExactFileEntry("a.mp3", ExactFileStatus.FOUND, url)
        val previous = ExactFileLookupResult(listOf(entry))
        val interrupted = CompletableDeferred<ExactFileLookupResult>()
        var calls = 0
        val search = ExactFileSearchState(this) { _, _ ->
            if (++calls == 2) withContext(NonCancellable) { interrupted.await() } else previous
        }
        search.setInput(entry.name)
        search.find(search.state.value, forceRefresh = false)
        search.toggle(entry.name)
        assertFalse(search.state.value.showingPreviousResults)

        search.find(search.state.value, forceRefresh = true)
        assertTrue(search.state.value.showingPreviousResults)
        search.cancel()
        interrupted.complete(ExactFileLookupResult(emptyList()))
        assertTrue(search.state.value.showingPreviousResults)
        assertEquals(previous, search.state.value.result)
        assertEquals(listOf(entry.name to url), search.selectedTask()?.files)

        search.find(search.state.value, forceRefresh = true)
        assertFalse(search.state.value.showingPreviousResults)
        assertEquals(3, calls)
    }

    @Test
    fun pauseResumesAnInterruptedFirstLookupButPreservesAnAlreadyUsableSelection() = withSearchScope {
        val entry = ExactFileEntry("a.mp3", ExactFileStatus.FOUND, url)
        val late = CompletableDeferred<ExactFileLookupResult>()
        val refresh = CompletableDeferred<ExactFileLookupResult>()
        var active = true
        val calls = mutableListOf<Boolean>()
        val search = ExactFileSearchState(this, { active }) { _, force ->
            calls += force
            when (calls.size) {
                1 -> withContext(NonCancellable) { late.await() }
                2 -> ExactFileLookupResult(listOf(entry))
                else -> withContext(NonCancellable) { refresh.await() }
            }
        }
        search.setInput(entry.name)
        search.find(search.state.value, forceRefresh = false)
        active = false
        late.complete(ExactFileLookupResult(emptyList()))
        assertNull(search.state.value.result)
        search.pause()

        active = true
        search.resume()
        search.toggleAll()
        val previous = search.state.value
        search.find(previous, forceRefresh = true)
        active = false
        search.pause()
        refresh.complete(ExactFileLookupResult(emptyList()))
        active = true
        search.resume()
        search.find(previous, forceRefresh = true)

        assertEquals(listOf(false, false, true), calls)
        assertEquals(listOf(entry.name to url), search.selectedTask()?.files)
        assertTrue(search.state.value.showingPreviousResults)
    }

    private fun withSearchScope(block: CoroutineScope.() -> Unit) {
        val scope = CoroutineScope(Dispatchers.Unconfined + Job())
        try { scope.block() } finally { scope.cancel() }
    }
}
