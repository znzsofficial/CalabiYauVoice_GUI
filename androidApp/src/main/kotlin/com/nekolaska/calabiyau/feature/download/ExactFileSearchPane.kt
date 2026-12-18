package com.nekolaska.calabiyau.feature.download

import androidx.compose.ui.platform.LocalResources
import com.nekolaska.calabiyau.R
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nekolaska.calabiyau.core.ui.AppSizes
import com.nekolaska.calabiyau.core.ui.AppSpacing
import com.nekolaska.calabiyau.core.ui.TacticalBadge
import com.nekolaska.calabiyau.core.ui.TacticalCard
import com.nekolaska.calabiyau.core.ui.TacticalEmptyResults
import com.nekolaska.calabiyau.core.ui.TacticalFilterChip
import com.nekolaska.calabiyau.core.ui.TacticalSectionHeader
import com.nekolaska.calabiyau.core.ui.TacticalStyle
import com.nekolaska.calabiyau.core.ui.WikiListGroupError
import com.nekolaska.calabiyau.core.ui.tacticalTabular
import data.ExactFileEntry
import data.ExactFileStatus

@Composable
internal fun ExactFileSearchPane(
    state: ExactFileSearchUiState,
    editingWithIme: Boolean,
    bottomContentPadding: Dp,
    onInputChange: (String) -> Unit,
    onFind: (ExactFileSearchUiState, forceRefresh: Boolean) -> Unit,
    onCancel: () -> Unit,
    onToggle: (String) -> Unit,
    onToggleAll: () -> Unit
) {
    val strings = LocalResources.current
    val entries = state.result?.entries.orEmpty()
    val error = state.error
    val showingPreviousResults = state.showingPreviousResults
    val previousCount = remember(entries, showingPreviousResults) {
        entries.count { (showingPreviousResults || it.stale) && it.confirmedUrl != null }
    }
    val confirmedCount = state.confirmedFiles.size
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val compact = editingWithIme || maxHeight < 300.dp
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = downloadListPadding(bottom = bottomContentPadding),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.itemGap)
        ) {
            item(key = "query") {
                ExactFileQueryCard(
                    state = state,
                    compact = compact,
                    onInputChange = onInputChange,
                    onFind = onFind,
                    onCancel = onCancel
                )
            }
            if (!state.isSearching && error != null) {
                item(key = "query-error") {
                    val title = when {
                        showingPreviousResults && state.requestError != null -> strings.getString(R.string.ui_lookup_failed_showing_previous_results)
                        showingPreviousResults -> strings.getString(R.string.ui_previous_lookup_incomplete)
                        previousCount > 0 && entries.none { it.status == ExactFileStatus.UNRESOLVED } -> strings.getString(R.string.ui_includes_previous_results)
                        else -> strings.getString(R.string.ui_lookup_incomplete)
                    }
                    WikiListGroupError(
                        message = wikiReadFailureDetails(error),
                        loading = false,
                        title = title,
                        tactical = true,
                        onRetry = { onFind(state, true) }
                    )
                }
            } else if (!state.isSearching && entries.isEmpty()) {
                item(key = "query-empty") {
                    TacticalEmptyResults(
                        message = if (state.result == null) strings.getString(R.string.ui_look_up_files_then_select_what_to)
                        else strings.getString(R.string.ui_enter_at_least_one_full_file_name)
                    )
                }
            }
            if (entries.isNotEmpty()) {
                item(key = "result-summary") {
                    Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.xSmall)) {
                        TacticalSectionHeader(title = strings.getString(R.string.ui_results), countText = strings.getString(R.string.ui_item_count, entries.size))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(AppSpacing.itemGap),
                            verticalArrangement = Arrangement.spacedBy(AppSpacing.xSmall)
                        ) {
                            if (!showingPreviousResults) {
                                TacticalBadge(
                                    text = strings.getString(R.string.ui_found_now, confirmedCount - previousCount),
                                    modifier = Modifier.align(Alignment.CenterVertically),
                                    highlighted = confirmedCount > previousCount,
                                    tabular = true
                                )
                            }
                            if (showingPreviousResults || previousCount > 0) {
                                TacticalBadge(
                                    text = if (showingPreviousResults) strings.getString(R.string.ui_found_last, previousCount)
                                    else strings.getString(R.string.ui_kept, previousCount),
                                    modifier = Modifier.align(Alignment.CenterVertically),
                                    tabular = true,
                                    dotColor = MaterialTheme.colorScheme.tertiary
                                )
                            }
                            if (confirmedCount > 0) {
                                val allSelected = state.selectedNames.size == confirmedCount
                                TacticalFilterChip(
                                    label = if (allSelected) strings.getString(R.string.ui_deselect_all) else strings.getString(R.string.ui_select_all),
                                    selected = allSelected,
                                    onClick = onToggleAll,
                                    enabled = !state.isSearching
                                )
                            }
                        }
                    }
                }
                items(entries, key = { "result:${it.name}" }, contentType = { "exact-file" }) { entry ->
                    ExactFileResultRow(
                        entry = entry,
                        previousResult = showingPreviousResults || entry.stale,
                        selected = entry.confirmedUrl != null && entry.name in state.selectedNames,
                        enabled = !state.isSearching,
                        onToggle = { onToggle(entry.name) }
                    )
                }
            }
        }
    }
}

@Composable
private fun ExactFileQueryCard(
    state: ExactFileSearchUiState,
    compact: Boolean,
    onInputChange: (String) -> Unit,
    onFind: (ExactFileSearchUiState, Boolean) -> Unit,
    onCancel: () -> Unit
) {
    val strings = LocalResources.current
    val colors = MaterialTheme.colorScheme
    TacticalCard(accentColor = colors.primary) {
        Column(
            modifier = Modifier.padding(AppSpacing.large),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.itemGap)
        ) {
            if (!compact) TacticalSectionHeader(title = strings.getString(R.string.ui_exact_lookup))
            OutlinedTextField(
                value = state.input,
                onValueChange = onInputChange,
                modifier = Modifier.fillMaxWidth(),
                label = { Text(strings.getString(R.string.ui_full_file_names)) },
                shape = TacticalStyle.tileShape,
                textStyle = MaterialTheme.typography.bodyLarge.tacticalTabular(),
                minLines = if (compact) 1 else 2,
                maxLines = if (compact) 2 else 3,
                // Preserve the return key: a newline is also a filename separator.
                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
                trailingIcon = if (state.input.isNotEmpty()) {
                    {
                        IconButton(onClick = { onInputChange("") }, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.Filled.Close, contentDescription = strings.getString(R.string.ui_clear_file_names))
                        }
                    }
                } else null
            )
            if (!compact) {
                Text(
                    strings.getString(R.string.ui_separate_names_with_commas_or_line_breaks),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant
                )
            }
            if (state.isSearching || state.error == null) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(AppSpacing.itemGap),
                    verticalArrangement = Arrangement.spacedBy(AppSpacing.xSmall)
                ) {
                    Button(
                        onClick = { onFind(state, false) },
                        enabled = state.input.isNotBlank() && !state.isSearching,
                        modifier = Modifier.heightIn(min = 48.dp),
                        shape = TacticalStyle.tileShape
                    ) {
                        Icon(Icons.Filled.Search, contentDescription = null, modifier = Modifier.size(AppSizes.iconSmall))
                        Spacer(Modifier.width(AppSpacing.itemGap))
                        Text(strings.getString(R.string.ui_find_files))
                    }
                    when {
                        state.isSearching -> FilledTonalButton(
                            onClick = onCancel,
                            modifier = Modifier.heightIn(min = 48.dp),
                            shape = TacticalStyle.tileShape
                        ) { Text(strings.getString(R.string.ui_cancel_lookup)) }
                        state.result?.entries?.isNotEmpty() == true -> TextButton(
                            onClick = { onFind(state, true) },
                            modifier = Modifier.heightIn(min = 48.dp),
                            shape = TacticalStyle.tileShape
                        ) { Text(strings.getString(R.string.ui_refresh_results)) }
                    }
                }
            }
            if (state.isSearching) DownloadLookupProgress(strings.getString(R.string.ui_looking_up_files))
        }
    }
}

@Composable
private fun ExactFileResultRow(
    entry: ExactFileEntry,
    previousResult: Boolean,
    selected: Boolean,
    enabled: Boolean,
    onToggle: () -> Unit
) {
    val strings = LocalResources.current
    val selectable = entry.confirmedUrl != null
    val colors = MaterialTheme.colorScheme
    val [status, dotColor] = when {
        entry.status == ExactFileStatus.INVALID -> strings.getString(R.string.ui_invalid_name) to colors.error
        entry.status == ExactFileStatus.MISSING && previousResult -> strings.getString(R.string.ui_previously_missing) to colors.tertiary
        entry.status == ExactFileStatus.MISSING -> strings.getString(R.string.ui_file_not_found) to colors.onSurfaceVariant
        !selectable -> strings.getString(R.string.ui_not_checked) to colors.secondary
        previousResult -> strings.getString(R.string.ui_found_earlier) to colors.tertiary
        else -> strings.getString(R.string.ui_lookup_found) to colors.primary
    }
    val selection = if (selectable) {
        Modifier.toggleable(value = selected, enabled = enabled, role = Role.Checkbox, onValueChange = { onToggle() })
    } else Modifier.semantics(mergeDescendants = true) {}
    TacticalCard(
        compact = true,
        highlighted = selected,
        containerColor = if (selected) colors.primaryContainer else colors.surfaceContainerLow
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .then(selection)
                .padding(horizontal = AppSpacing.large, vertical = AppSpacing.medium),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.itemGap)
        ) {
            DownloadFileGlyph(name = entry.name, highlighted = selected)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(AppSpacing.xSmall)) {
                Text(
                    entry.name,
                    style = MaterialTheme.typography.bodyMedium.tacticalTabular(),
                    color = if (selected) colors.onPrimaryContainer else colors.onSurface
                )
                TacticalBadge(text = status, dotColor = dotColor, highlighted = selectable && !previousResult && !selected)
            }
            if (selectable) Checkbox(checked = selected, onCheckedChange = null, enabled = enabled)
        }
    }
}
