package com.nekolaska.calabiyau.feature.download

import data.SearchMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal class CategoryFileSelectionFailure(val issue: LookupIssue)

/** One request belongs to one dialog/category/mode; late responses cannot replace another dialog. */
internal class CategoryFileSelectionState(
    private val scope: CoroutineScope,
    private val isActive: () -> Boolean,
    private val fetch: suspend (String, Boolean, Boolean) -> List<Pair<String, String>>
) {
    constructor(scope: CoroutineScope, fetch: suspend (String, Boolean) -> List<Pair<String, String>>) :
        this(scope, { true }, { category, audioOnly, _ -> fetch(category, audioOnly) })

    private data class Request(
        val category: String,
        val mode: SearchMode,
        val manualUrls: Set<String>?,
        val forceRefresh: Boolean = false
    )

    private val _visible = MutableStateFlow(false)
    val visible = _visible.asStateFlow()
    private val _category = MutableStateFlow("")
    val category = _category.asStateFlow()
    private val _files = MutableStateFlow<List<Pair<String, String>>>(emptyList())
    val files = _files.asStateFlow()
    private val _selected = MutableStateFlow<Set<String>>(emptySet())
    val selected = _selected.asStateFlow()
    private val _loading = MutableStateFlow(false)
    val loading = _loading.asStateFlow()
    private val _error = MutableStateFlow<CategoryFileSelectionFailure?>(null)
    val error = _error.asStateFlow()
    private var request: Request? = null
    private var interruptedRequest: Request? = null
    private var job: Job? = null

    fun open(category: String, mode: SearchMode, manual: List<Pair<String, String>>?) {
        if (!isActive()) return
        load(Request(category, mode, manual?.map { it.second }?.toSet()))
    }

    fun retry(expected: CategoryFileSelectionFailure) {
        val failed = request ?: return
        if (!isActive() || _error.value !== expected) return
        load(failed.copy(forceRefresh = true))
    }

    private fun load(request: Request) {
        close()
        this.request = request
        _category.value = request.category
        _loading.value = true
        _visible.value = true
        job = scope.launch {
            try {
                val rows = fetch(request.category, request.mode == SearchMode.VOICE_ONLY, request.forceRefresh).distinctBy { it.second }
                currentCoroutineContext().ensureActive()
                if (!owns(request)) return@launch
                _files.value = rows
                _selected.value = rows.map { it.second }.filter { request.manualUrls == null || it in request.manualUrls }.toSet()
            } catch (e: CancellationException) {
                currentCoroutineContext().ensureActive()
                if (owns(request)) _error.value = CategoryFileSelectionFailure(LookupIssue.ReadInterrupted)
            } catch (e: Exception) {
                currentCoroutineContext().ensureActive()
                if (owns(request)) _error.value = CategoryFileSelectionFailure(e.lookupIssue())
            } finally {
                if (owns(request)) _loading.value = false
            }
        }
    }

    private fun owns(request: Request): Boolean = isActive() && this.request === request

    fun pause() {
        if (_loading.value) {
            interruptedRequest = request
            request = null
            job?.cancel()
            job = null
            _loading.value = false
        }
        _error.value?.let { _error.value = CategoryFileSelectionFailure(it.issue) }
    }

    fun resume() {
        val interrupted = interruptedRequest ?: return
        if (isActive()) load(interrupted.copy())
    }

    fun close() {
        interruptedRequest = null
        request = null
        job?.cancel()
        job = null
        _visible.value = false; _loading.value = false; _error.value = null
        _files.value = emptyList(); _selected.value = emptySet()
    }

    fun toggle(url: String) {
        if (!isActive() || _loading.value || _error.value != null || _files.value.none { it.second == url }) return
        _selected.value = if (url in _selected.value) _selected.value - url else _selected.value + url
    }
    fun selectAll() { if (isActive() && !_loading.value && _error.value == null) _selected.value = _files.value.map { it.second }.toSet() }
    fun clear() { if (isActive()) _selected.value = emptySet() }
    fun invert() { if (isActive() && !_loading.value && _error.value == null) _selected.value = _files.value.map { it.second }.toSet() - _selected.value }

    fun confirm(currentMode: SearchMode): Pair<String, List<Pair<String, String>>>? {
        if (!isActive() || !_visible.value || _loading.value || _error.value != null || request?.mode != currentMode) return null
        val result = _category.value to _files.value.filter { it.second in _selected.value }
        close()
        return result
    }
}
