package com.nekolaska.calabiyau.feature.download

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
                        showingPreviousResults && state.requestError != null -> "文件名查询失败，正在显示上次结果"
                        showingPreviousResults -> "上次文件名查询未完成"
                        previousCount > 0 && entries.none { it.status == ExactFileStatus.UNRESOLVED } -> "文件名查询包含上次结果"
                        else -> "文件名查询未完成"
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
                        message = if (state.result == null) "查找后可核对文件并勾选下载项。"
                        else "没有可查询的文件名。请至少输入一个完整文件名。"
                    )
                }
            }
            if (entries.isNotEmpty()) {
                item(key = "result-summary") {
                    Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.xSmall)) {
                        TacticalSectionHeader(title = "查询结果", countText = "${entries.size} 项")
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(AppSpacing.itemGap),
                            verticalArrangement = Arrangement.spacedBy(AppSpacing.xSmall)
                        ) {
                            if (!showingPreviousResults) {
                                TacticalBadge(
                                    text = "本次找到 ${confirmedCount - previousCount} 个",
                                    modifier = Modifier.align(Alignment.CenterVertically),
                                    highlighted = confirmedCount > previousCount,
                                    tabular = true
                                )
                            }
                            if (showingPreviousResults || previousCount > 0) {
                                TacticalBadge(
                                    text = if (showingPreviousResults) "上次找到 $previousCount 个"
                                    else "沿用上次 $previousCount 个",
                                    modifier = Modifier.align(Alignment.CenterVertically),
                                    tabular = true,
                                    dotColor = MaterialTheme.colorScheme.tertiary
                                )
                            }
                            if (confirmedCount > 0) {
                                val allSelected = state.selectedNames.size == confirmedCount
                                TacticalFilterChip(
                                    label = if (allSelected) "取消全选" else "全选",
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
    val colors = MaterialTheme.colorScheme
    TacticalCard(accentColor = colors.primary) {
        Column(
            modifier = Modifier.padding(AppSpacing.large),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.itemGap)
        ) {
            if (!compact) TacticalSectionHeader(title = "精确查找")
            OutlinedTextField(
                value = state.input,
                onValueChange = onInputChange,
                modifier = Modifier.fillMaxWidth(),
                label = { Text("完整文件名") },
                shape = TacticalStyle.tileShape,
                textStyle = MaterialTheme.typography.bodyLarge.tacticalTabular(),
                minLines = if (compact) 1 else 2,
                maxLines = if (compact) 2 else 3,
                // Preserve the return key: a newline is also a filename separator.
                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
                trailingIcon = if (state.input.isNotEmpty()) {
                    {
                        IconButton(onClick = { onInputChange("") }, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.Filled.Close, contentDescription = "清空文件名")
                        }
                    }
                } else null
            )
            if (!compact) {
                Text(
                    "用逗号或换行分隔，支持 File: 和 文件: 前缀。文件名内有分隔符时，用英文双引号括起。",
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
                        Text("查找文件")
                    }
                    when {
                        state.isSearching -> FilledTonalButton(
                            onClick = onCancel,
                            modifier = Modifier.heightIn(min = 48.dp),
                            shape = TacticalStyle.tileShape
                        ) { Text("取消查询") }
                        state.result?.entries?.isNotEmpty() == true -> TextButton(
                            onClick = { onFind(state, true) },
                            modifier = Modifier.heightIn(min = 48.dp),
                            shape = TacticalStyle.tileShape
                        ) { Text("刷新结果") }
                    }
                }
            }
            if (state.isSearching) DownloadLookupProgress("正在查询文件…")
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
    val selectable = entry.confirmedUrl != null
    val colors = MaterialTheme.colorScheme
    val (status, dotColor) = when {
        entry.status == ExactFileStatus.INVALID -> "文件名无效" to colors.error
        entry.status == ExactFileStatus.MISSING && previousResult -> "上次未找到" to colors.tertiary
        entry.status == ExactFileStatus.MISSING -> "未找到文件" to colors.onSurfaceVariant
        !selectable -> "未查完" to colors.secondary
        previousResult -> "上次找到" to colors.tertiary
        else -> "本次找到" to colors.primary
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
