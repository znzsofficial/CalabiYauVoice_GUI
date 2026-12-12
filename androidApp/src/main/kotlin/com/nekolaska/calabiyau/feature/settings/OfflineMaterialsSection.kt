package com.nekolaska.calabiyau.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.OfflinePin
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nekolaska.calabiyau.core.ui.AppSizes
import com.nekolaska.calabiyau.core.ui.AppSpacing
import com.nekolaska.calabiyau.core.ui.AppTextStyles
import com.nekolaska.calabiyau.core.ui.tacticalTabular
import com.nekolaska.calabiyau.feature.tools.formatDateTime
import com.nekolaska.calabiyau.feature.tools.formatFileSize

@Composable
internal fun OfflineMaterialsItem(
    entries: Map<OfflineMaterial, OfflineMaterialState>,
    active: OfflineMaterial?,
    removing: Boolean,
    inspectionFailed: Boolean,
    inspecting: Boolean,
    onOpen: () -> Unit
) {
    val count = entries.values.count { it.readable }
    val size = entries.values.sumOf { it.file?.size ?: 0L }
    val summary = when {
        active != null -> if (removing) "正在删除缓存…" else "正在更新「${active.title}」…"
        inspecting -> "正在读取…"
        inspectionFailed -> "无法读取缓存信息"
        size == 0L && count == 0 -> "未缓存"
        else -> "已缓存 $count 项 · ${formatFileSize(size).replace(' ', '\u00a0')}"
    }
    SettingsItem(
        icon = Icons.Outlined.OfflinePin,
        title = "离线资料",
        subtitle = summary,
        tabularSubtitle = true,
        onClick = onOpen
    )
}

@Composable
internal fun ColumnScope.OfflineMaterialsContent(
    entries: Map<OfflineMaterial, OfflineMaterialState>,
    enabled: Boolean,
    active: OfflineMaterial?,
    removing: Boolean,
    inspectionFailed: Boolean,
    feedback: String?,
    failedUpdates: Set<OfflineMaterial> = emptySet(),
    onInspect: () -> Unit,
    onUpdate: (List<OfflineMaterial>) -> Unit,
    onRemove: (OfflineMaterial) -> Unit,
    onDismiss: () -> Unit
) {
    var confirm by remember { mutableStateOf<OfflineMaterial?>(null) }
    val colors = MaterialTheme.colorScheme
    Text("离线资料", Modifier.padding(horizontal = AppSpacing.screen), style = MaterialTheme.typography.titleLarge)
    LazyColumn(
        modifier = Modifier.fillMaxWidth().weight(1f, fill = false).heightIn(max = 560.dp),
        contentPadding = PaddingValues(vertical = AppSpacing.small)
    ) {
        item {
            Text(
                if (inspectionFailed) "无法读取缓存信息" else "仅缓存正文和目录，不含图片、音视频及链接页面。",
                modifier = Modifier.padding(horizontal = AppSpacing.screen, vertical = AppSpacing.small),
                style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant
            )
        }
        if (!inspectionFailed) items(OfflineMaterial.entries, key = { it.name }) { item ->
            val state = entries[item]
            val file = state?.file
            HorizontalDivider(Modifier.padding(horizontal = AppSpacing.screen), color = colors.outlineVariant)
            Column(Modifier.fillMaxWidth().padding(horizontal = AppSpacing.screen, vertical = AppSpacing.small)) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(item.title, style = AppTextStyles.settingsItemTitle, modifier = Modifier.align(Alignment.CenterVertically))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (active == item) {
                            CircularProgressIndicator(Modifier.size(AppSizes.iconSmall), strokeWidth = 2.dp)
                        }
                        TextButton(
                            enabled = enabled,
                            onClick = { onUpdate(listOf(item)) }
                        ) {
                            Text(when {
                                active == item -> if (removing) "删除中" else "更新中"
                                state?.readable == true -> "更新"
                                file != null -> "重新缓存"
                                else -> "缓存"
                            })
                        }
                        if (file != null) {
                            IconButton(enabled = enabled, onClick = { confirm = item }) {
                                Icon(Icons.Outlined.Delete, "删除缓存：${item.title}", modifier = Modifier.size(AppSizes.iconSmall))
                            }
                        }
                    }
                }
                val size = file?.let { formatFileSize(it.size).replace(' ', '\u00a0') }
                val details = when {
                    state == null -> "正在读取…"
                    file == null -> "未缓存"
                    !state.readable -> "缓存不可用 · $size"
                    file.updatedAt <= 0 -> "更新时间未知 · $size"
                    else -> "更新于 ${formatDateTime(file.updatedAt)} · $size"
                }
                Text(
                    text = if (item in failedUpdates) "更新失败 · $details" else details,
                    style = MaterialTheme.typography.bodySmall.tacticalTabular(), color = colors.onSurfaceVariant
                )
            }
        }
    }
    HorizontalDivider()
    val status = when {
        active != null -> if (removing) "正在删除缓存…" else "正在更新「${active.title}」…"
        inspectionFailed -> null
        else -> feedback
    }
    if (status != null) Text(status, Modifier.padding(horizontal = AppSpacing.screen, vertical = AppSpacing.xSmall),
        style = MaterialTheme.typography.bodySmall.tacticalTabular(), color = colors.onSurfaceVariant)
    FlowRow(
        Modifier.fillMaxWidth().padding(horizontal = AppSpacing.screen, vertical = AppSpacing.small),
        horizontalArrangement = Arrangement.SpaceBetween,
        itemVerticalAlignment = Alignment.CenterVertically
    ) {
        TextButton(
            onClick = { if (inspectionFailed) onInspect() else onUpdate(OfflineMaterial.entries) },
            enabled = enabled
        ) {
            Text(when {
                inspectionFailed -> "重试"
                entries.values.any { it.readable } -> "全部更新"
                else -> "全部缓存"
            })
        }
        FilledTonalButton(onClick = onDismiss, shape = SettingsIconFrameShape) { Text("关闭") }
    }
    confirm?.let { item ->
        SettingsDialog(
            onDismissRequest = { confirm = null },
            title = { Text("删除离线缓存？") },
            text = { Text("删除后，「${item.title}」需要联网才能查看。其他离线资料不受影响。") },
            confirmButton = {
                TextButton(enabled = enabled, onClick = { confirm = null; onRemove(item) }) {
                    Text("删除", color = colors.error)
                }
            },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text("取消") } }
        )
    }
}
