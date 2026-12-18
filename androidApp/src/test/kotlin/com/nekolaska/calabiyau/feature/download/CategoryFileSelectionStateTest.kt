package com.nekolaska.calabiyau.feature.download

import data.SearchMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancel
import kotlinx.coroutines.withContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CategoryFileSelectionStateTest {
    @Test
    fun aLateResponseCannotPopulateOrUnlockANewerDialog() {
        val scope = CoroutineScope(Dispatchers.Unconfined + Job())
        try {
            val a = CompletableDeferred<List<Pair<String, String>>>()
            val b = CompletableDeferred<List<Pair<String, String>>>()
            val state = CategoryFileSelectionState(scope) { cat, _ ->
                withContext(NonCancellable) { if (cat == "A") a.await() else b.await() }
            }
            state.open("A", SearchMode.VOICE_ONLY, null)
            state.open("B", SearchMode.VOICE_ONLY, null)
            a.complete(listOf("A.wav" to "a"))
            assertEquals("B", state.category.value); assertTrue(state.loading.value)
            assertTrue(state.files.value.isEmpty())
            b.complete(listOf("B.wav" to "b"))
            assertEquals("B" to listOf("B.wav" to "b"), state.confirm(SearchMode.VOICE_ONLY))
            assertFalse(state.visible.value)
        } finally { scope.cancel() }
    }

    @Test
    fun failuresCannotBeConfirmedAsAnEmptyManualSelectionAndRetryUsesSameCategory() {
        val scope = CoroutineScope(Dispatchers.Unconfined + Job())
        try {
            var fail = true
            val calls = mutableListOf<Pair<String, Boolean>>()
            val state = CategoryFileSelectionState(scope, { true }) { category, audio, forceRefresh ->
                assertTrue(audio)
                calls += category to forceRefresh
                if (fail) throw util.HttpStatusFailure(567) else listOf("A.wav" to "a", "A.wav" to "a")
            }
            state.open("A", SearchMode.VOICE_ONLY, emptyList())
            val first = assertNotNull(state.error.value)
            assertEquals(util.HttpStatusFailure(567).lookupIssue(), first.issue)
            assertNull(state.confirm(SearchMode.VOICE_ONLY))
            state.open("A", SearchMode.VOICE_ONLY, emptyList())
            state.retry(first)
            val current = assertNotNull(state.error.value)
            fail = false
            state.retry(current)
            assertEquals(listOf("A" to false, "A" to false, "A" to true), calls)
            assertTrue(state.selected.value.isEmpty())
            state.selectAll(); assertEquals(setOf("a"), state.selected.value)
            assertNull(state.confirm(SearchMode.ALL_CATEGORIES))
            assertEquals("A" to listOf("A.wav" to "a"), state.confirm(SearchMode.VOICE_ONLY))
        } finally { scope.cancel() }
    }

    @Test
    fun anInterruptedPickerResumesWithoutRefetchingAUsableSelection() {
        val scope = CoroutineScope(Dispatchers.Unconfined + Job())
        try {
            val late = CompletableDeferred<List<Pair<String, String>>>()
            var active = true
            val calls = mutableListOf<Boolean>()
            val state = CategoryFileSelectionState(scope, { active }) { _, _, force ->
                calls += force
                if (calls.size == 1) withContext(NonCancellable) { late.await() }
                else listOf("A.wav" to "a", "B.wav" to "b")
            }
            state.open("A", SearchMode.VOICE_ONLY, null)
            active = false
            state.pause()
            late.complete(listOf("old.wav" to "old"))
            active = true
            state.resume()
            state.toggle("b")
            active = false
            state.pause()
            active = true
            state.resume()

            assertEquals(listOf(false, false), calls)
            assertEquals("A" to listOf("A.wav" to "a"), state.confirm(SearchMode.VOICE_ONLY))
        } finally { scope.cancel() }
    }

    @Test
    fun upstreamInterruptionCannotConfirmAnEmptySelectionAndAForcedRetrySurvivesLeaving() {
        val scope = CoroutineScope(Dispatchers.Unconfined + Job())
        val late = CompletableDeferred<List<Pair<String, String>>>()
        var active = true
        val calls = mutableListOf<Triple<String, Boolean, Boolean>>()
        try {
            val state = CategoryFileSelectionState(scope, { active }) { category, audio, force ->
                calls += Triple(category, audio, force)
                when (calls.size) {
                    1 -> throw CancellationException("upstream")
                    2 -> withContext(NonCancellable) { late.await() }
                    else -> emptyList()
                }
            }
            state.open("A", SearchMode.VOICE_ONLY, listOf("A.wav" to "a"))
            val error = assertNotNull(state.error.value)
            assertNull(state.confirm(SearchMode.VOICE_ONLY))
            state.retry(error)
            active = false
            state.pause()
            late.complete(listOf("old.wav" to "old"))
            active = true
            state.resume()

            assertEquals(
                listOf(Triple("A", true, false), Triple("A", true, true), Triple("A", true, true)),
                calls
            )
            assertEquals("A" to emptyList<Pair<String, String>>(), state.confirm(SearchMode.VOICE_ONLY))
        } finally {
            late.complete(emptyList())
            scope.cancel()
        }
    }

    @Test
    fun closeOrModeSwitchInvalidatesEvenUncancellableReads() {
        val scope = CoroutineScope(Dispatchers.Unconfined + Job())
        try {
            val read = CompletableDeferred<List<Pair<String, String>>>()
            val state = CategoryFileSelectionState(scope) { _, _ -> withContext(NonCancellable) { read.await() } }
            state.open("A", SearchMode.VOICE_ONLY, null)
            state.close()
            read.complete(listOf("A.wav" to "a"))
            assertFalse(state.visible.value); assertFalse(state.loading.value)
            assertTrue(state.files.value.isEmpty()); assertNull(state.confirm(SearchMode.VOICE_ONLY))
        } finally { scope.cancel() }
    }
}
