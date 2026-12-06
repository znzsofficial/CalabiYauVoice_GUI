package com.nekolaska.calabiyau.feature.download

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nekolaska.calabiyau.core.ui.AppShapes
import com.nekolaska.calabiyau.core.ui.AppSpacing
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
    val freshCount = entries.count { !it.stale && it.confirmedUrl != null }
    val staleCount = entries.count { it.stale && it.confirmedUrl != null }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = AppSpacing.screen, end = AppSpacing.screen,
            top = AppSpacing.itemGap, bottom = bottomContentPadding
        ),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.itemGap)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.itemGap)) {
                OutlinedTextField(
                    value = state.input,
                    onValueChange = onInputChange,
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("完整文件名") },
                    minLines = 2,
                    maxLines = if (editingWithIme) 2 else 5,
                    supportingText = if (!editingWithIme) {
                        { Text("用逗号或换行分隔，可带 File: 或 文件:。文件名有分隔符时，用英文双引号括起。") }
                    } else null
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(AppSpacing.itemGap),
                    verticalArrangement = Arrangement.spacedBy(AppSpacing.xSmall)
                ) {
                    Button(onClick = { onFind(state, false) }, enabled = state.input.isNotBlank() && !state.isSearching) {
                        Text("查找文件")
                    }
                    when {
                        state.isSearching -> TextButton(onClick = onCancel) { Text("取消查询") }
                        state.error != null -> TextButton(onClick = { onFind(state, true) }) { Text("重试") }
                        state.result != null && entries.isNotEmpty() -> TextButton(onClick = { onFind(state, true) }) {
                            Text("刷新结果")
                        }
                    }
                }
                if (state.isSearching) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    Text("正在查询文件…", style = MaterialTheme.typography.bodySmall)
                } else {
                    state.error?.let {
                        Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                    }
                    if (state.result != null && entries.isEmpty() && state.error == null) {
                        Text("请输入至少一个完整的文件名。", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
        if (entries.isNotEmpty()) {
            item {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(AppSpacing.itemGap),
                    verticalArrangement = Arrangement.spacedBy(AppSpacing.xSmall)
                ) {
                    Text(
                        "本次找到 $freshCount / ${entries.size} 个文件" +
                            if (staleCount > 0) " · 沿用上次 $staleCount 个" else "",
                        modifier = Modifier.align(Alignment.CenterVertically),
                        style = MaterialTheme.typography.titleSmall
                    )
                    if (state.confirmedFiles.isNotEmpty()) {
                        TextButton(onClick = onToggleAll, enabled = !state.isSearching) {
                            Text(if (state.selectedNames.size == state.confirmedFiles.size) "取消全选" else "全选")
                        }
                    }
                }
            }
            items(entries) { entry ->
                ExactFileResultRow(
                    entry = entry,
                    selected = entry.confirmedUrl != null && entry.name in state.selectedNames,
                    enabled = !state.isSearching,
                    onToggle = { onToggle(entry.name) }
                )
            }
        }
    }
}

@Composable
private fun ExactFileResultRow(entry: ExactFileEntry, selected: Boolean, enabled: Boolean, onToggle: () -> Unit) {
    val selectable = entry.confirmedUrl != null
    val status = when (entry.status) {
        ExactFileStatus.FOUND -> when {
            !selectable -> "查询未完成"
            entry.stale -> "上次找到"
            else -> "已确认"
        }
        ExactFileStatus.MISSING -> "未找到文件"
        ExactFileStatus.INVALID -> "文件名无效"
        ExactFileStatus.UNRESOLVED -> "查询未完成"
    }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = AppShapes.compactCard,
        color = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface
    ) {
        Row(
            modifier = Modifier
                .then(if (selectable) Modifier.toggleable(selected, enabled = enabled, role = Role.Checkbox, onValueChange = { onToggle() }) else Modifier)
                .heightIn(min = 48.dp)
                .padding(horizontal = AppSpacing.screen, vertical = AppSpacing.small),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.itemGap)
        ) {
            Column(Modifier.weight(1f)) {
                Text(entry.name, style = MaterialTheme.typography.bodyMedium)
                Text(
                    status,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (entry.status == ExactFileStatus.INVALID) MaterialTheme.colorScheme.error else LocalContentColor.current
                )
            }
            if (selectable) Checkbox(checked = selected, onCheckedChange = null, enabled = enabled)
        }
    }
}
