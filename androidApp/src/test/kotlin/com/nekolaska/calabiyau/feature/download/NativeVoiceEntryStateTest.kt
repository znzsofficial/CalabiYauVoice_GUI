package com.nekolaska.calabiyau.feature.download

import data.NativeVoiceHit
import data.NativeVoiceLine
import data.NativeVoiceSearchResult
import data.NativeVoiceSection
import data.nativeVoiceHitKey
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NativeVoiceEntryStateTest {
    private val line = NativeVoiceLine("问候", "a.mp3", "你好", "", "", "", "Hello")
    private val hit = NativeVoiceHit("角色 A", "普通语音", line)

    @Test
    fun cancelledProgressRemainsUsableUntilTheQueryIsEdited() {
        val scope = CoroutineScope(Dispatchers.Unconfined + Job())
        val lateResult = CompletableDeferred<NativeVoiceSearchResult>()
        val partial = NativeVoiceSearchResult(listOf(hit), 1, 2)
        val late = NativeVoiceSearchResult(emptyList(), 2, 2)
        val newResult = NativeVoiceSearchResult(emptyList(), 0, 1, "diagnostic", data.WikiLookupIssue.Cooldown(12))
        val search = NativeVoiceSearchState(scope) { query, publish ->
            if (query == "你好") {
                publish(partial)
                withContext(NonCancellable) { lateResult.await().also(publish) }
            } else newResult
        }
        try {
            search.setQuery("你好")
            search.find(search.state.value)
            search.cancel()
            assertTrue(search.state.value.wasCancelled)
            assertEquals(partial, search.state.value.result)

            search.setQuery("再见")
            assertNull(search.state.value.result)
            search.find(search.state.value)
            lateResult.complete(late)
            assertEquals(newResult.copy(message = null), search.state.value.result)
            assertEquals(LookupIssue.Cooldown(12), search.state.value.resultIssue)
            search.setQuery("下一条")
            assertNull(search.state.value.resultIssue)
        } finally {
            lateResult.complete(late)
            scope.cancel()
        }
    }

    @Test
    fun submittedQueryReconstructsHitsWhenReturningToTheRestoredCatalog() {
        val scope = CoroutineScope(Dispatchers.Unconfined + Job())
        val queries = mutableListOf<String>()
        val result = NativeVoiceSearchResult(listOf(hit), 1, 1)
        val read: suspend (String, (NativeVoiceSearchResult) -> Unit) -> NativeVoiceSearchResult = { query, _ ->
            queries += query
            result
        }
        try {
            val existing = NativeVoiceSearchState(scope, search = read)
            existing.setQuery(" 你好 ")
            existing.find(existing.state.value)
            val restored = NativeVoiceSearchState(scope, existing.snapshotForRestore(), read)
            assertEquals(" 你好 ", restored.state.value.query)
            assertTrue(restored.state.value.needsRestore)
            assertNull(restored.state.value.result)
            restored.restoreSearchIfNeeded { false } // Detail still visible after restoration.
            assertEquals(listOf("你好"), queries)

            restored.restoreSearchIfNeeded { true }
            restored.restoreSearchIfNeeded { true }
            assertEquals(listOf("你好", "你好"), queries)
            assertEquals(result, restored.state.value.result)
            assertFalse(restored.state.value.needsRestore)

            restored.setQuery("新草稿")
            assertEquals(NativeVoiceSearchSnapshot("新草稿", wasSubmitted = false), restored.snapshotForRestore())
            val longQuery = "台".repeat(MAX_SAVED_VOICE_TEXT_LENGTH + 1)
            restored.setQuery(longQuery)
            restored.find(restored.state.value)
            assertEquals(longQuery, restored.state.value.query)
            assertEquals(NativeVoiceSearchSnapshot(), restored.snapshotForRestore())
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun searchCannotPublishProgressAfterTheRouteHasHidden() {
        val scope = CoroutineScope(Dispatchers.Unconfined + Job())
        val lateResult = CompletableDeferred<NativeVoiceSearchResult>()
        val first = NativeVoiceSearchResult(listOf(hit), 1, 2)
        val late = NativeVoiceSearchResult(emptyList(), 2, 2)
        val search = NativeVoiceSearchState(scope) { _, publish ->
            publish(first)
            lateResult.await().also(publish)
        }
        try {
            var visible = true
            search.setQuery("你好")
            search.find(search.state.value) { visible }
            visible = false
            lateResult.complete(late) // Before the UI has run its cancellation effect.
            search.cancel()
            assertEquals(first, search.state.value.result)
            assertTrue(search.state.value.wasCancelled)
        } finally {
            lateResult.complete(late)
            scope.cancel()
        }
    }

    @Test
    fun partialResultKeepsHitsWithoutPublishingRawDiagnostics() {
        val result = NativeVoiceSearchResult(listOf(hit), 1, 2, "https://example.test/?token=private")
        val state = NativeVoiceSearchUiState().withResult(result)
        assertEquals(listOf(hit), state.result?.hits)
        assertNull(state.result?.message)
        assertEquals(LookupIssue.Unknown, state.resultIssue)
        assertNull(state.withResult(result.copy(message = null, issue = null)).resultIssue)
    }

    @Test
    fun repeatedIdenticalSearchFailurePublishesTheNextRetryWithoutAcceptingTheOldAction() {
        val scope = CoroutineScope(Dispatchers.Unconfined + Job())
        val queries = mutableListOf<String>()
        val search = NativeVoiceSearchState(scope) { query, _ ->
            queries += query
            throw util.HttpStatusFailure(503)
        }
        try {
            search.setQuery("你好")
            search.find(search.state.value)
            val first = search.state.value
            search.find(first)
            val second = search.state.value
            assertEquals(first.error, second.error)
            assertTrue(first != second)

            search.find(first)
            assertEquals(listOf("你好", "你好"), queries)
            search.find(second)
            assertEquals(listOf("你好", "你好", "你好"), queries)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun hiddenLoadRetainsLastGoodDataAndRejectsACancelledRefreshAfterReturn() = runBlocking {
        val load = NativeVoiceLoadState(emptyList<String>())
        var visible = true
        val initial = assertNotNull(load.pendingRequest)
        load.load(initial, { visible }) { force ->
            assertFalse(force)
            listOf("last good")
        }
        load.refresh()
        val refresh = assertNotNull(load.pendingRequest)
        val lateResult = CompletableDeferred<List<String>>()
        val old = launch(Dispatchers.Unconfined) {
            load.load(refresh, { visible }) { force ->
                assertTrue(force)
                withContext(NonCancellable) { lateResult.await() }
            }
        }
        try {
            visible = false
            old.cancel()
            var readsWhileHidden = 0
            load.load(refresh, { visible }) {
                readsWhileHidden++
                emptyList()
            }
            assertEquals(0, readsWhileHidden)
            assertEquals(listOf("last good"), load.data)
            assertTrue(load.isLoading)

            visible = true
            lateResult.complete(listOf("stale"))
            old.join()
            assertEquals(listOf("last good"), load.data)
            assertTrue(load.isLoading)

            load.load(refresh, { visible }) { throw IOException("timeout") }
            assertEquals(listOf("last good"), load.data)
            assertEquals(LookupIssue.Unknown, load.error)
            assertFalse(load.isLoading)
        } finally {
            lateResult.complete(emptyList())
        }
    }

    @Test
    fun hitLocationUsesSectionAndAllLineFieldsWhenRowsMove() {
        val sameText = line.copy(cnAudio = "other.mp3")
        val sections = listOf(
            NativeVoiceSection("特殊语音", listOf(line)),
            NativeVoiceSection("普通语音", listOf(sameText, line.copy()))
        )
        val key = nativeVoiceHitKey(hit.copy(chapterIndex = 1, lineIndex = 1))
        assertEquals(4, findNativeVoiceHit(sections, key))
        assertEquals(-1, findNativeVoiceHit(sections.take(1), key))
    }
}
