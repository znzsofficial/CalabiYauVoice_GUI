package com.nekolaska.calabiyau.feature.download

import data.ExactFileEntry
import data.ExactFileLookupResult
import data.ExactFileStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal val ExactFileEntry.confirmedUrl: String?
    get() = url?.takeIf { status == ExactFileStatus.FOUND && it.isNotBlank() }

internal data class ExactFileSearchUiState(
    val input: String = "",
    val result: ExactFileLookupResult? = null,
    val selectedNames: Set<String> = emptySet(),
    val isSearching: Boolean = false,
    val requestError: LookupIssue? = null,
    val resultIssue: LookupIssue? = result?.error?.let(::legacyLookupIssue),
    val showingPreviousResults: Boolean = false,
    val generation: Long = 0
) {
    val confirmedFiles = result?.entries.orEmpty().mapNotNull { entry ->
        entry.confirmedUrl?.let { entry.name to it }
    }.distinctBy { it.first }
    val error: LookupIssue? get() = requestError ?: resultIssue
}

/** Exact names have an independent draft and selection; two aliases can point to the same URL. */
internal class ExactFileSearchState(
    private val scope: CoroutineScope,
    private val isActive: () -> Boolean = { true },
    private val lookup: suspend (String, Boolean) -> ExactFileLookupResult
) {
    private val _state = MutableStateFlow(ExactFileSearchUiState())
    val state = _state.asStateFlow()
    private var searchJob: Job? = null
    private var resumeInterrupted = false

    fun setInput(input: String) {
        val current = _state.value
        if (!isActive() || input == current.input) return
        resumeInterrupted = false
        val oldJob = searchJob
        searchJob = null
        _state.value = ExactFileSearchUiState(input = input, generation = current.generation + 1)
        oldJob?.cancel()
    }

    fun find(expected: ExactFileSearchUiState, forceRefresh: Boolean) {
        val current = _state.value
        if (!canUse(expected) || current.input.isBlank()) return
        // A cache hit can skip the loading emission. The completed state still needs a new generation.
        val loading = current.copy(
            isSearching = true,
            showingPreviousResults = current.result?.entries?.isNotEmpty() == true,
            generation = current.generation + 1
        )
        _state.value = loading
        searchJob = scope.launch {
            try {
                val result = lookup(current.input, forceRefresh)
                currentCoroutineContext().ensureActive()
                if (!isCurrent(loading.generation)) return@launch
                val retained = result.retainUnresolvedFrom(current.result)
                val resolved = loading.copy(
                    isSearching = false,
                    result = retained.copy(error = null),
                    resultIssue = retained.error?.let(::legacyLookupIssue),
                    requestError = null,
                    showingPreviousResults = false
                )
                val selectable = resolved.confirmedFiles.map { it.first }
                _state.value = resolved.copy(selectedNames = current.selectedNames.intersect(
                    selectable.toSet()
                ))
            } catch (e: CancellationException) {
                currentCoroutineContext().ensureActive()
                if (isCurrent(loading.generation)) {
                    _state.value = loading.copy(isSearching = false, requestError = LookupIssue.QueryInterrupted)
                }
            } catch (e: Exception) {
                currentCoroutineContext().ensureActive()
                if (isCurrent(loading.generation)) {
                    _state.value = loading.copy(isSearching = false, requestError = e.lookupIssue())
                }
            }
        }
    }

    fun cancel(expected: ExactFileSearchUiState = _state.value) {
        if (expected.isSearching && _state.value.isSearching && isCurrent(expected.generation)) invalidate()
    }

    fun invalidate() {
        val current = _state.value
        resumeInterrupted = false
        _state.value = current.copy(isSearching = false, generation = current.generation + 1)
        searchJob?.cancel()
        searchJob = null
    }

    fun pause() {
        val current = _state.value
        val result = current.result
        val usable = result != null && (current.resultIssue == null || result.entries.any { it.status != ExactFileStatus.UNRESOLVED })
        invalidate()
        resumeInterrupted = current.isSearching && !usable
    }

    fun resume() {
        if (!resumeInterrupted) return
        resumeInterrupted = false
        find(_state.value, forceRefresh = false)
    }

    private fun isCurrent(generation: Long) = isActive() && _state.value.generation == generation

    private fun canUse(expected: ExactFileSearchUiState) =
        !expected.isSearching && !_state.value.isSearching && isCurrent(expected.generation)

    fun toggle(name: String, expected: ExactFileSearchUiState = _state.value) {
        val current = _state.value
        if (!canUse(expected) || current.confirmedFiles.none { it.first == name }) return
        _state.value = current.copy(selectedNames = if (name in current.selectedNames) {
            current.selectedNames - name
        } else {
            current.selectedNames + name
        })
    }

    fun toggleAll(expected: ExactFileSearchUiState = _state.value) {
        val current = _state.value
        if (!canUse(expected)) return
        val names = current.confirmedFiles.map { it.first }.toSet()
        _state.value = current.copy(selectedNames = if (names == current.selectedNames) emptySet() else names)
    }

    fun selectedTask(expected: ExactFileSearchUiState = _state.value): DownloadTask.ExactFiles? {
        val current = _state.value
        if (!canUse(expected)) return null
        val files = current.confirmedFiles.filter { [name, _] -> name in current.selectedNames }
        return files.takeIf { it.isNotEmpty() }?.let { DownloadTask.ExactFiles(it) }
    }
}
