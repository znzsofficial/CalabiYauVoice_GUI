package com.nekolaska.calabiyau.feature.download

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import data.NativeVoiceSearchResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

internal const val MAX_SAVED_VOICE_TEXT_LENGTH = 1_024

internal data class NativeVoiceSearchSnapshot(val query: String = "", val wasSubmitted: Boolean = false)

internal data class NativeVoiceSearchUiState(
    val query: String = "",
    val result: NativeVoiceSearchResult? = null,
    val wasCancelled: Boolean = false,
    val error: LookupIssue? = null,
    val resultIssue: LookupIssue? = null,
    val needsRestore: Boolean = false,
    internal val attempt: Any? = null,
    internal val generation: Long = 0
) {
    fun withResult(value: NativeVoiceSearchResult) = copy(
        result = if (value.message == null) value else value.copy(message = null),
        resultIssue = value.message?.let(::legacyLookupIssue)
    )

    val isSearching: Boolean get() = attempt != null
    val hasSearched: Boolean get() = needsRestore || isSearching || result != null || wasCancelled || error != null
}

/** Progress may arrive on a repository dispatcher. Each update must still own this search. */
internal class NativeVoiceSearchState(
    private val scope: CoroutineScope,
    saved: NativeVoiceSearchSnapshot = NativeVoiceSearchSnapshot(),
    private val search: suspend (String, (NativeVoiceSearchResult) -> Unit) -> NativeVoiceSearchResult
) {
    private val _state = MutableStateFlow(
        NativeVoiceSearchUiState(query = saved.query, needsRestore = saved.wasSubmitted && saved.query.isNotBlank())
    )
    val state = _state.asStateFlow()
    private var searchJob: Job? = null

    fun setQuery(query: String) {
        val current = _state.value
        if (current.query == query) return
        _state.value = NativeVoiceSearchUiState(query, generation = current.generation + 1)
        searchJob?.cancel()
        searchJob = null
    }

    fun snapshotForRestore(): NativeVoiceSearchSnapshot {
        val current = state.value
        if (current.query.length > MAX_SAVED_VOICE_TEXT_LENGTH) return NativeVoiceSearchSnapshot()
        return NativeVoiceSearchSnapshot(current.query, current.hasSearched)
    }

    fun restoreSearchIfNeeded(isVisible: () -> Boolean) {
        val current = state.value
        if (current.needsRestore) find(current, isVisible)
    }

    fun find(expected: NativeVoiceSearchUiState, isVisible: () -> Boolean = { true }) {
        if (!isVisible() || _state.value !== expected || expected.isSearching || expected.query.isBlank()) return
        val attempt = Any()
        // Keep equal responses from conflating with the snapshot that owned the previous retry action.
        _state.value = expected.copy(
            attempt = attempt, wasCancelled = false, error = null, needsRestore = false,
            generation = expected.generation + 1
        )
        searchJob = scope.launch {
            if (!isVisible()) return@launch
            val context = currentCoroutineContext()
            fun publish(change: (NativeVoiceSearchUiState) -> NativeVoiceSearchUiState) {
                _state.update {
                    if (it.attempt === attempt && context.isActive && isVisible()) change(it) else it
                }
            }
            try {
                val result = search(expected.query.trim()) { progress ->
                    publish { it.withResult(progress) }
                }
                publish { it.withResult(result).copy(attempt = null) }
            } catch (e: CancellationException) {
                context.ensureActive()
                publish { it.copy(attempt = null, error = LookupIssue.SearchInterrupted) }
            } catch (e: Exception) {
                publish { it.copy(attempt = null, error = e.lookupIssue()) }
            }
        }
    }

    fun cancel() {
        _state.update { if (it.isSearching) it.copy(attempt = null, wasCancelled = true) else it }
        searchJob?.cancel()
        searchJob = null
    }
}

/** A pending load is only executed by the visible page's effect. Keep last-good data on refresh failure. */
internal class NativeVoiceLoadState<T>(initial: T) {
    class Request(val forceRefresh: Boolean)

    var data by mutableStateOf(initial)
        private set
    var error by mutableStateOf<LookupIssue?>(null)
        private set
    var pendingRequest by mutableStateOf<Request?>(Request(forceRefresh = false))
        private set
    val isLoading: Boolean get() = pendingRequest != null

    fun refresh() {
        if (isLoading) return
        error = null
        pendingRequest = Request(forceRefresh = true)
    }

    suspend fun load(request: Request, isVisible: () -> Boolean, fetch: suspend (Boolean) -> T) {
        if (!isVisible() || pendingRequest !== request) return
        val outcome = try {
            Result.success(fetch(request.forceRefresh))
        } catch (e: Exception) {
            Result.failure(e)
        }
        currentCoroutineContext().ensureActive()
        if (!isVisible() || pendingRequest !== request) return
        outcome.fold(
            onSuccess = {
                data = it
                error = null
            },
            onFailure = { error = it.lookupIssue() }
        )
        pendingRequest = null
    }
}

@Composable
internal fun <T> rememberNativeVoiceLoadState(
    initial: T,
    isVisible: () -> Boolean,
    fetch: suspend (Boolean) -> T
): NativeVoiceLoadState<T> {
    val active by rememberUpdatedState(isVisible)
    val read by rememberUpdatedState(fetch)
    val state = remember { NativeVoiceLoadState(initial) }
    val request = state.pendingRequest
    LaunchedEffect(isVisible(), request) {
        if (request != null) state.load(request, { active() }, read)
    }
    return state
}
