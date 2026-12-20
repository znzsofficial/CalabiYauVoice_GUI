package com.nekolaska.calabiyau.feature.wiki.hub

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import com.nekolaska.calabiyau.core.cache.OfflineCache
import com.nekolaska.calabiyau.core.ui.LoadState
import com.nekolaska.calabiyau.feature.wiki.map.api.MapListApi
import com.nekolaska.calabiyau.feature.wiki.map.model.GameModeData
import data.ApiResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** The picker always has every mode. Empty rows represent unread templates, never successful reads. */
internal class HubMapState(
    restored: List<GameModeData>? = HubListDataSnapshot.gameModes,
    private val readMode: suspend (Int, Boolean) -> ApiResult<GameModeData> = MapListApi::fetchSelected,
    private val readNames: suspend (Boolean) -> ApiResult<List<String>> = MapListApi::fetchSearchNames,
    private val now: () -> Long = System::currentTimeMillis
) {
    var modes by mutableStateOf(restored ?: MapListApi.GAME_MODES.map { [name, template] ->
        GameModeData(name, template, emptyList())
    })
        private set
    private val verified = mutableMapOf<Int, Long>().apply {
        if (restored != null) {
            val checked = HubListDataSnapshot.mapsCheckedAt ?: now()
            restored.indices.forEach { put(it, checked) }
        }
    }
    var supplementalNames by mutableStateOf(emptyList<String>())
        private set

    private val restoreLock = Mutex()
    var indexPending by mutableStateOf(restored == null)
        private set

    suspend fun restoreDisk(read: suspend () -> ApiResult<List<GameModeData>> = {
        MapListApi.fetchAllModes(cacheOnly = true)
    }) = restoreLock.withLock {
        if (!indexPending) return@withLock
        val cached = (read() as? ApiResult.Success)?.value.orEmpty().associateBy { it.templateName }
        currentCoroutineContext().ensureActive()
        // A map selected while the disk scan was running takes precedence over its older copy.
        modes = modes.map { row ->
            if (row.maps.isNotEmpty()) row
            else cached[row.templateName]?.takeIf { it.maps.isNotEmpty() } ?: row
        }
        loadNames(cacheOnly = true)
        indexPending = false
    }

    suspend fun loadNames(cacheOnly: Boolean) {
        if (supplementalNames.isNotEmpty() || modes.all { it.maps.isNotEmpty() }) return
        val result = readNames(cacheOnly) as? ApiResult.Success ?: return
        currentCoroutineContext().ensureActive()
        if (!cacheOnly || supplementalNames.isEmpty()) supplementalNames = result.value
    }

    internal inner class Selection(private val index: Int, scope: CoroutineScope) {
        private var completedAt: Long? = null
        val state = LoadState(modes, scope, mutableStateOf(::fetch))

        private suspend fun fetch(force: Boolean): ApiResult<List<GameModeData>> {
            val result = select(index, force)
            currentCoroutineContext().ensureActive()
            completedAt = verified[index] ?: now()
            return result
        }

        fun resume() {
            if (completedAt?.let { now() - it in 0L until OfflineCache.LIST_FRESH_MS } != true) state.reload()
        }
    }

    suspend fun select(index: Int, force: Boolean): ApiResult<List<GameModeData>> {
        val time = now()
        verified.entries.removeAll { time - it.value !in 0L until OfflineCache.LIST_FRESH_MS }
        if (!force && index in verified) return ApiResult.Success(modes)
        return HubListDataSnapshot.capture("maps", fetch = {
            val result = readMode(index, force)
            currentCoroutineContext().ensureActive()
            verified.remove(index)
            when (result) {
                is ApiResult.Error -> result
                is ApiResult.Success -> {
                    modes = modes.toMutableList().also { it[index] = result.value }
                    if (!result.isOffline && result.cacheAgeMs == 0L && result.value.loadError == null) verified[index] = now()
                    ApiResult.Success(modes, result.isOffline, result.cacheAgeMs, result.fallbackKind)
                }
            }
        }, complete = { verified.size == it.size }, publish = {
            HubListDataSnapshot.publishMaps(it, verified.values.minOrNull() ?: now())
        })
    }
}

@Composable
internal fun rememberHubMaps(generation: Long) = remember(generation) { HubMapState() }

/** Changing the selection or hiding its route cancels the old request, including queued reads. */
@Composable
internal fun HubMapState.rememberSelection(index: Int, active: Boolean) = key(this, index) {
    val scope = rememberCoroutineScope()
    val selection = remember { this@rememberSelection.Selection(index, scope) }
    if (active) DisposableEffect(selection) {
        selection.resume()
        onDispose { selection.state.cancelPending() }
    }
    selection.state
}
