package com.nekolaska.calabiyau.feature.wiki.extraction

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.core.ui.ErrorState
import com.nekolaska.calabiyau.core.ui.OfflineBanner
import com.nekolaska.calabiyau.core.ui.WikiListGroupError
import com.nekolaska.calabiyau.core.ui.isWikiListPending
import com.nekolaska.calabiyau.core.ui.wikiDiagnostic
import com.nekolaska.calabiyau.feature.wiki.extraction.model.DropDifficulty
import com.nekolaska.calabiyau.feature.wiki.extraction.model.DropNavigation
import com.nekolaska.calabiyau.feature.wiki.extraction.model.DropSourceRecord
import com.nekolaska.calabiyau.feature.wiki.extraction.model.extractionEntriesForView
import data.ApiResult
import data.ErrorKind

private fun dropLoadMessage(texts: android.content.res.Resources, subject: String, kind: ErrorKind) = when (kind) {
    ErrorKind.PARSE -> texts.getString(R.string.combat_incomplete_data_for, subject)
    ErrorKind.TIMEOUT -> texts.getString(R.string.combat_timed_out_loading, subject)
    ErrorKind.CDN_BLOCKED -> texts.getString(R.string.combat_wiki_access_restricted_could_not_load, subject)
    else -> texts.getString(R.string.combat_failed_to_load, subject)
}

private fun dropSourceDiagnostics(texts: android.content.res.Resources, container: ApiResult.Error?, catalog: ApiResult.Error?) = listOfNotNull(
    container?.let { texts.getString(R.string.combat_container_drops_alt, it.wikiDiagnostic(texts)) }, catalog?.let { texts.getString(R.string.combat_source_notes_alt, it.wikiDiagnostic(texts)) }
).joinToString("\n")

@Composable
internal fun DropLoadIssue(
    difficulty: DropDifficulty,
    subject: String,
    error: ApiResult.Error,
    hasPreviousContent: Boolean = false,
    onRetry: () -> Unit
) {
    val texts = LocalResources.current
    if (difficulty.isLegacy) {
        Text(texts.getString(R.string.combat_no_cached_data_for, subject), style = MaterialTheme.typography.bodySmall)
    } else {
        WikiListGroupError(
            message = error.wikiDiagnostic(texts),
            loading = false,
            title = if (hasPreviousContent) texts.getString(R.string.extraction_field, subject, texts.extractionRefreshError(error.kind))
                else dropLoadMessage(texts, subject, error.kind),
            modifier = Modifier,
            retryLabel = texts.getString(R.string.combat_retry, subject),
            onRetry = onRetry
        )
    }
}

@Composable
internal fun DropResources.DropListContent(
    backToDetail: Boolean, goBack: () -> Unit, navigate: ((DropNavigation) -> DropNavigation) -> Unit
) {
    val texts = LocalResources.current
    val reference = location.reference
    if (browsingSources) {
        DropSources { record, query ->
            navigate {
                if (record.isContainer) it.openContainer(record.entry.id, query)
                else it.openSource(record.entry.id, query)
            }
        }
        return
    }
    val active = primary
    val activeError = active.settledError
    val pending = active.isWikiListPending
    val blockingError: (@Composable () -> Unit)? = if (activeError != null &&
        !difficulty.isLegacy && location.itemName == null && active.data.isEmpty()) {
        {
            ErrorState(message = activeError.wikiDiagnostic(texts), kind = activeError.kind, onRetry = {
                retry(active, activeError)
            })
        }
    } else null
    val status: @Composable () -> Unit = {
        active.offlineAge?.let { OfflineBanner(ageMs = it) }
        activeError?.let { error ->
            val subject = if (reference != null) texts.getString(R.string.combat_drop_catalog) else texts.getString(R.string.combat_container_drops)
            DropLoadIssue(difficulty, subject, error, active.data.isNotEmpty()) {
                retry(active, error)
            }
        }
    }
    if (reference != null) {
        val referenceRecords = remember(catalog.data, reference) {
            extractionEntriesForView(catalog.data, reference).map { DropSourceRecord(it, false) }
        }
        ExtractionDropBrowser(
            referenceRecords, artwork,
            isActive = pageActive,
            filtersAuthoritative = !pending && activeError == null,
            view = reference, loading = pending, loadFailed = activeError != null,
            blockingError = blockingError,
            status = status, onSelect = { record, query -> navigate { it.openSource(record.entry.id, query) } }
        )
    } else {
        ExtractionDropLookupList(
            lookup, location.itemName, location.itemQuality,
            onChooseItem = { item -> if (item == null) goBack() else navigate { it.openItem(item) } },
            onSource = { source -> navigate { it.openContainer(source.id, location.itemName.orEmpty(), location.itemQuality) } },
            artwork = artwork, isActive = pageActive, rates = rates, onShowRates = { show -> navigate { it.showItemRates(show) } },
            onRefreshRates = if (rates != null && !difficulty.isLegacy) ({ refresh(rates) }) else null,
            loading = pending, loadFailed = activeError != null, status = status,
            blockingError = blockingError,
            filtersAuthoritative = !pending && activeError == null,
            backLabel = if (backToDetail) texts.getString(R.string.combat_back_to_source_details) else texts.getString(R.string.combat_back_to_items)
        )
    }
}

@Composable
private fun DropResources.DropSources(onSelect: (DropSourceRecord, String) -> Unit) {
    val texts = LocalResources.current
    val containerError = containers.settledError
    val catalogError = catalog.settledError
    fun retrySourceErrors() {
        retry(containers, containerError)
        retry(catalog, catalogError)
    }
    val error = containerError ?: catalogError
    val pending = containers.isWikiListPending || catalog.isWikiListPending
    ExtractionDropBrowser(
        sourceRecords, artwork, catalogEntries = catalog.data,
        isActive = pageActive,
        partialSources = containers.data.isEmpty() != catalog.data.isEmpty(),
        loading = pending,
        loadFailed = error != null,
        filtersAuthoritative = !pending && error == null,
        blockingError = if (!difficulty.isLegacy && !pending && sourceRecords.isEmpty() && error != null) {
            {
                val kind = if (containerError != null && catalogError != null &&
                    containerError.kind != catalogError.kind) ErrorKind.UNKNOWN else error.kind
                ErrorState(message = dropSourceDiagnostics(texts, containerError, catalogError),
                    kind = kind, onRetry = ::retrySourceErrors)
            }
        } else null,
        status = {
            if (containers.isOffline && !containers.isShowingCachedPrefetch) {
                Text(texts.getString(R.string.combat_container_drops), style = MaterialTheme.typography.labelMedium)
                OfflineBanner(ageMs = containers.cacheAgeMs)
            }
            if (catalog.isOffline && !catalog.isShowingCachedPrefetch) {
                Text(texts.getString(R.string.combat_source_notes), style = MaterialTheme.typography.labelMedium)
                OfflineBanner(ageMs = catalog.cacheAgeMs)
            }
            if (sourceRecords.isNotEmpty() || !pending) when {
                containerError != null && catalogError != null -> {
                    if (difficulty.isLegacy) {
                        Text(texts.getString(R.string.combat_no_cached_drop_sources), style = MaterialTheme.typography.bodySmall)
                    } else WikiListGroupError(
                        message = dropSourceDiagnostics(texts, containerError, catalogError),
                        loading = false,
                        title = texts.getString(R.string.combat_could_not_refresh_sources_showing_previous_data),
                        retryLabel = texts.getString(R.string.combat_retry_drop_sources),
                        onRetry = ::retrySourceErrors
                    )
                }
                containerError != null -> DropLoadIssue(difficulty, texts.getString(R.string.combat_container_drops), containerError,
                    containers.data.isNotEmpty(), onRetry = ::retrySourceErrors)
                catalogError != null -> DropLoadIssue(difficulty, texts.getString(R.string.combat_source_notes), catalogError,
                    catalog.data.isNotEmpty(), onRetry = ::retrySourceErrors)
                else -> Unit
            }
        },
        onSelect = onSelect
    )
}
