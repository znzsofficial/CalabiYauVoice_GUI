package com.nekolaska.calabiyau.feature.wiki.extraction

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import com.nekolaska.calabiyau.core.ui.LoadState
import com.nekolaska.calabiyau.core.ui.isWikiListPending
import com.nekolaska.calabiyau.core.ui.rememberLoadState
import com.nekolaska.calabiyau.feature.wiki.extraction.api.extractionDropRateApi
import com.nekolaska.calabiyau.feature.wiki.extraction.api.fetchExtractionDropPage
import com.nekolaska.calabiyau.feature.wiki.extraction.api.rememberDropArtwork
import com.nekolaska.calabiyau.feature.wiki.extraction.model.DropArtworkIndex
import com.nekolaska.calabiyau.feature.wiki.extraction.model.DropDifficulty
import com.nekolaska.calabiyau.feature.wiki.extraction.model.DropLocation
import com.nekolaska.calabiyau.feature.wiki.extraction.model.DropRate
import com.nekolaska.calabiyau.feature.wiki.extraction.model.DropTask
import com.nekolaska.calabiyau.feature.wiki.extraction.model.ExtractionEntry
import com.nekolaska.calabiyau.feature.wiki.extraction.source.ExtractionDropPage
import com.nekolaska.calabiyau.feature.wiki.extraction.model.DropSourceRecord
import com.nekolaska.calabiyau.feature.wiki.extraction.model.buildDropLookup
import com.nekolaska.calabiyau.feature.wiki.extraction.model.dropSourceRecords
import com.nekolaska.calabiyau.feature.wiki.extraction.model.ExtractionDropHit
import com.nekolaska.calabiyau.feature.wiki.extraction.model.ExtractionDropItem
import data.ApiResult

@Composable
private fun <T> rememberDifficultyLoadState(
    initial: T, difficulty: DropDifficulty, enabled: Boolean,
    fetch: suspend (cacheOnly: Boolean, force: Boolean) -> ApiResult<T>
) = if (difficulty.isLegacy) rememberLoadState(initial, enabled = enabled) { fetch(true, false) }
else rememberLoadState(initial, enabled = enabled, cachedFetch = { fetch(true, false) }, fetch = { fetch(false, it) })

/** One difficulty owns its table and catalog. Only a selected item's rate tab owns a shard. */
internal class DropResources(
    val difficulty: DropDifficulty,
    val location: DropLocation,
    val containers: LoadState<List<ExtractionEntry>>,
    val catalog: LoadState<List<ExtractionEntry>>,
    val rates: LoadState<List<DropRate>>?,
    val artwork: DropArtworkIndex,
    val pageActive: Boolean,
    lookupIndex: Lazy<Map<ExtractionDropItem, List<ExtractionDropHit>>>,
    sourceIndex: Lazy<List<DropSourceRecord>>,
    private val isCurrent: () -> Boolean
) {
    val lookup by lookupIndex
    val sourceRecords by sourceIndex
    val browsingSources = location.task == DropTask.SOURCES && location.reference == null
    val primary = if (location.reference != null) catalog else containers
    val originalPage = if (location.reference != null || rates != null) difficulty.catalogPage else difficulty.containersPage
    private val refreshTarget = rates ?: primary
    private val pending get() = refreshTarget.isWikiListPending || (browsingSources && catalog.isWikiListPending)
    private val refreshable get() = pageActive && !difficulty.isLegacy && !location.hasDetail
    val canRefresh get() = refreshable && !pending
    val refreshing get() = refreshable && pending && when {
        browsingSources -> sourceRecords.isNotEmpty()
        else -> refreshTarget.data.isNotEmpty()
    }

    fun refreshCurrent() {
        if (!canRefresh) return
        refresh(refreshTarget)
        if (browsingSources) refresh(catalog)
    }

    fun refresh(resource: LoadState<*>) {
        if (!difficulty.isLegacy && isCurrent() && !resource.isWikiListPending) resource.reload(forceRefresh = true)
    }

    fun retry(resource: LoadState<*>, error: ApiResult.Error?) {
        if (error != null && resource.error === error) refresh(resource)
    }
}

internal val LoadState<*>.settledError get() = error.takeUnless { isWikiListPending }
internal val LoadState<*>.offlineAge get() = cacheAgeMs.takeIf { isOffline && !isShowingCachedPrefetch }

@Composable
internal fun rememberDropResources(
    difficulty: DropDifficulty, location: DropLocation, pageActive: Boolean, isCurrent: () -> Boolean
): DropResources {
    var started by remember { mutableStateOf(false) }
    LaunchedEffect(pageActive) { if (pageActive) started = true }
    // Typing, changing quality and browsing sources do not request probability shards. A different
    // name owns a separate LoadState so a late response cannot appear under the new item's header.
    val rates = location.itemName?.takeIf { location.showItemRates && location.task == DropTask.ITEMS && location.reference == null }?.let { name ->
        key(name) {
            val api = extractionDropRateApi(difficulty)
            rememberDifficultyLoadState(emptyList<DropRate>(), difficulty, enabled = started) { cacheOnly, force ->
                api.fetch(name, cacheOnly = cacheOnly, forceRefresh = force)
            }
        }
    }
    val containers = rememberDifficultyLoadState(emptyList<ExtractionEntry>(), difficulty, enabled = started) { cacheOnly, force ->
        fetchExtractionDropPage(difficulty, ExtractionDropPage.TABLE, cacheOnly, force)
    }
    val containersPending = containers.isWikiListPending
    var catalogRequested by remember { mutableStateOf(false) }
    // Prefetch source notes once the first core request settles (success or failure), before any
    // optional image network work. A cached prefetch alone does not mean the request has settled.
    val catalogRequired = location.task == DropTask.SOURCES || location.reference != null || location.hasDetail || !containersPending
    LaunchedEffect(pageActive, catalogRequired) { if (pageActive && catalogRequired) catalogRequested = true }
    val catalog = rememberDifficultyLoadState(emptyList<ExtractionEntry>(), difficulty, enabled = catalogRequested) { cacheOnly, force ->
        fetchExtractionDropPage(difficulty, ExtractionDropPage.CATALOG, cacheOnly, force)
    }
    // Disk artwork can appear early. LoadState starts loading=true even while disabled, so this
    // also closes the first enabled frame before its reload effect actually starts.
    val artwork = rememberDropArtwork(enabled = pageActive && containers.data.isNotEmpty(), catalogEntries = catalog.data,
        allowNetwork = !difficulty.isLegacy && !containersPending && catalogRequested && !catalog.isWikiListPending)
    // Keep indexes across visits, but never build the reverse lookup just to browse sources.
    val table = containers.data
    val notes = catalog.data
    val lookup = remember(table) { lazy(LazyThreadSafetyMode.NONE) { buildDropLookup(table) } }
    val records = remember(table, notes) { lazy(LazyThreadSafetyMode.NONE) { dropSourceRecords(table, notes) } }
    return DropResources(difficulty, location, containers, catalog, rates, artwork, pageActive, lookup, records, isCurrent)
}
