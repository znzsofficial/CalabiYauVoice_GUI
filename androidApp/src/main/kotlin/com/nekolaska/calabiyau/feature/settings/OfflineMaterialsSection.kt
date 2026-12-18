package com.nekolaska.calabiyau.feature.settings

import androidx.compose.ui.platform.LocalResources
import com.nekolaska.calabiyau.R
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
    val strings = LocalResources.current
    val count = entries.values.count { it.readable }
    val size = entries.values.sumOf { it.file?.size ?: 0L }
    val summary = when {
        active != null -> if (removing) strings.getString(R.string.ui_removing_cache) else strings.getString(R.string.ui_updating, active.displayTitle(strings))
        inspecting -> strings.getString(R.string.ui_loading)
        inspectionFailed -> strings.getString(R.string.ui_cache_information_unavailable)
        size == 0L && count == 0 -> strings.getString(R.string.ui_not_cached)
        else -> null
    }
    SettingsItem(
        icon = Icons.Outlined.OfflinePin,
        title = strings.getString(R.string.ui_offline_pages),
        subtitle = summary ?: strings.getString(R.string.ui_cached_page_count, count),
        value = if (summary == null) formatFileSize(size) else null,
        tabularValue = true,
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
    val strings = LocalResources.current
    var confirm by remember { mutableStateOf<OfflineMaterial?>(null) }
    val colors = MaterialTheme.colorScheme
    Text(strings.getString(R.string.ui_offline_pages), Modifier.padding(horizontal = AppSpacing.screen), style = MaterialTheme.typography.titleLarge)
    LazyColumn(
        modifier = Modifier.fillMaxWidth().weight(1f, fill = false).heightIn(max = 560.dp),
        contentPadding = PaddingValues(vertical = AppSpacing.small)
    ) {
        item {
            Text(
                if (inspectionFailed) strings.getString(R.string.ui_cache_information_unavailable) else strings.getString(R.string.ui_saves_text_and_indexes_only_images_media),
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
                    Text(item.displayTitle(strings), style = AppTextStyles.settingsItemTitle, modifier = Modifier.align(Alignment.CenterVertically))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (active == item) {
                            CircularProgressIndicator(Modifier.size(AppSizes.iconSmall), strokeWidth = 2.dp)
                        }
                        TextButton(
                            enabled = enabled,
                            onClick = { onUpdate(listOf(item)) }
                        ) {
                            Text(when {
                                active == item -> if (removing) strings.getString(R.string.ui_removing) else strings.getString(R.string.ui_updating_now)
                                state?.readable == true -> strings.getString(R.string.ui_update)
                                file != null -> strings.getString(R.string.ui_download_again)
                                else -> strings.getString(R.string.ui_save_offline)
                            })
                        }
                        if (file != null) {
                            IconButton(enabled = enabled, onClick = { confirm = item }) {
                                Icon(Icons.Outlined.Delete, strings.getString(R.string.ui_cache_remove, item.displayTitle(strings)), modifier = Modifier.size(AppSizes.iconSmall))
                            }
                        }
                    }
                }
                val size = file?.let { formatFileSize(it.size).replace(' ', '\u00a0') }
                val details = when {
                    state == null -> strings.getString(R.string.ui_loading)
                    file == null -> strings.getString(R.string.ui_not_cached)
                    !state.readable -> strings.getString(R.string.ui_cache_missing)
                    file.updatedAt <= 0 -> strings.getString(R.string.ui_cache_date_unknown)
                    else -> strings.getString(R.string.ui_cache_date, formatDateTime(file.updatedAt))
                }
                if (item in failedUpdates) {
                    Text(strings.getString(R.string.ui_refresh_failed), style = MaterialTheme.typography.labelMedium, color = colors.error)
                }
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(details, modifier = Modifier.padding(end = AppSpacing.small), style = MaterialTheme.typography.bodySmall.tacticalTabular(),
                        color = colors.onSurfaceVariant)
                    if (size != null) {
                        Text(size, style = MaterialTheme.typography.labelMedium.tacticalTabular(), color = colors.onSurface)
                    }
                }
            }
        }
    }
    HorizontalDivider()
    val status = when {
        active != null -> if (removing) strings.getString(R.string.ui_removing_cache) else strings.getString(R.string.ui_updating, active.displayTitle(strings))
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
                inspectionFailed -> strings.getString(R.string.ui_retry)
                entries.values.any { it.readable } -> strings.getString(R.string.ui_update_all)
                else -> strings.getString(R.string.ui_save_all)
            })
        }
        FilledTonalButton(onClick = onDismiss, shape = SettingsIconFrameShape) { Text(strings.getString(R.string.core_ui_close)) }
    }
    confirm?.let { item ->
        SettingsDialog(
            onDismissRequest = { confirm = null },
            title = { Text(strings.getString(R.string.ui_remove_offline_copy)) },
            text = { Text(strings.getString(R.string.ui_remove_copy, item.displayTitle(strings))) },
            confirmButton = {
                TextButton(enabled = enabled, onClick = { confirm = null; onRemove(item) }) {
                    Text(strings.getString(R.string.ui_delete), color = colors.error)
                }
            },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text(strings.getString(R.string.cancel)) } }
        )
    }
}

internal fun OfflineMaterial.displayTitle(strings: android.content.res.Resources): String {
    return strings.getString(when (this) {
        OfflineMaterial.TIPS -> R.string.ui_offline_tips
        OfflineMaterial.STORY -> R.string.ui_offline_story
        OfflineMaterial.HISTORY -> R.string.ui_offline_history
        OfflineMaterial.BGM -> R.string.ui_offline_bgm
        OfflineMaterial.GUIDE -> R.string.ui_offline_guide
        OfflineMaterial.STRINGIFY -> R.string.ui_offline_stringify
        OfflineMaterial.ROLES -> R.string.ui_offline_roles
        OfflineMaterial.AUGMENTATION -> R.string.ui_offline_augmentation
    })
}
