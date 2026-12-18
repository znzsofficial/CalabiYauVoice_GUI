package com.nekolaska.calabiyau.feature.download

import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalResources
import com.nekolaska.calabiyau.R
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircleOutline
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.outlined.History
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import com.nekolaska.calabiyau.core.ui.AppSizes
import com.nekolaska.calabiyau.core.ui.AppSpacing
import com.nekolaska.calabiyau.core.ui.BackNavButton
import com.nekolaska.calabiyau.core.ui.TacticalBadge
import com.nekolaska.calabiyau.core.ui.TacticalCard
import com.nekolaska.calabiyau.core.ui.TacticalEmptyResults
import com.nekolaska.calabiyau.core.ui.TacticalFramedIcon
import com.nekolaska.calabiyau.core.ui.TacticalSectionHeader
import com.nekolaska.calabiyau.core.ui.TacticalStyle
import com.nekolaska.calabiyau.core.ui.tacticalTabular
import data.DownloadRecord
import java.text.SimpleDateFormat
import java.util.Date

@Composable
fun DownloadHistoryScreen(
    downloadVM: DownloadViewModel,
    onBack: () -> Unit
) {
    val history by downloadVM.downloadHistory.collectAsState()
    DownloadHistoryContent(
        history = history,
        onBack = onBack,
        onClearHistory = { if (downloadVM.downloadHistory.value.isNotEmpty()) downloadVM.clearDownloadHistory() }
    )
}

@Composable
internal fun DownloadHistoryContent(history: List<DownloadRecord>, onBack: () -> Unit, onClearHistory: () -> Unit) {
    val strings = LocalResources.current
    val colors = MaterialTheme.colorScheme
    var confirmClear by remember { mutableStateOf(false) }
    Scaffold(
        containerColor = colors.background,
        topBar = {
            TopAppBar(
                title = { Text(strings.getString(R.string.ui_download_history), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = { BackNavButton(onClick = onBack) },
                actions = {
                    if (history.isNotEmpty()) {
                        FilledTonalIconButton(
                            onClick = { confirmClear = true },
                            modifier = Modifier.padding(end = AppSpacing.medium),
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = colors.surfaceContainerHigh
                            )
                        ) {
                            Icon(
                                imageVector = Icons.Default.DeleteSweep,
                                contentDescription = strings.getString(R.string.ui_clear_history),
                                modifier = Modifier.size(AppSizes.iconMedium)
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = colors.background,
                    scrolledContainerColor = colors.background
                )
            )
        }
    ) { innerPadding ->
        val records = remember(history) {
            val occurrences = mutableMapOf<Long, Int>()
            // Older records may share a timestamp. Number these from the oldest so a new
            // record prepended by an active download does not reuse the current row's key.
            history.asReversed().map { record ->
                val ordinal = (occurrences[record.timestamp] ?: 0) + 1
                occurrences[record.timestamp] = ordinal
                "${record.timestamp}:$ordinal" to record
            }.asReversed()
        }
        val locale = LocalConfiguration.current.locales[0]
        val dateFormat = remember(locale) { SimpleDateFormat("yyyy-MM-dd HH:mm", locale) }
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(innerPadding).consumeWindowInsets(innerPadding),
            contentPadding = PaddingValues(AppSpacing.screen),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.itemGap)
        ) {
            if (records.isEmpty()) {
                item(key = "empty") {
                    TacticalEmptyResults(
                        message = strings.getString(R.string.ui_no_downloads_yet),
                        icon = Icons.Outlined.History
                    )
                }
            } else {
                item(key = "heading") {
                    TacticalSectionHeader(title = strings.getString(R.string.ui_download_records), countText = strings.getString(R.string.ui_records, records.size))
                }
                items(records, key = { it.first }, contentType = { "record" }) { [_, record] ->
                    val timestamp = remember(record.timestamp, dateFormat) { dateFormat.format(Date(record.timestamp)) }
                    DownloadHistoryItem(record, timestamp)
                }
            }
        }
    }

    if (confirmClear && history.isNotEmpty()) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            shape = TacticalStyle.cardShape,
            title = { Text(strings.getString(R.string.ui_clear_download_history)) },
            text = { Text(strings.getString(R.string.ui_all_records_will_be_removed_downloaded_files)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (confirmClear) {
                            confirmClear = false
                            onClearHistory()
                        }
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = colors.error),
                    shape = TacticalStyle.tileShape
                ) { Text(strings.getString(R.string.ui_clear_records)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }, shape = TacticalStyle.tileShape) { Text(strings.getString(R.string.cancel)) }
            }
        )
    }
}

@Composable
private fun DownloadHistoryItem(record: DownloadRecord, timestamp: String) {
    val strings = LocalResources.current
    val colors = MaterialTheme.colorScheme
    val isPartial = record.status == PARTIAL_DOWNLOAD_STATUS
    val [icon, status, statusColor] = when (record.status) {
        "success" -> Triple(Icons.Default.CheckCircleOutline, strings.getString(R.string.ui_downloaded), colors.primary)
        "error" -> Triple(Icons.Default.ErrorOutline, strings.getString(R.string.ui_download_failed), colors.error)
        PARTIAL_DOWNLOAD_STATUS -> Triple(Icons.Default.ErrorOutline, strings.getString(R.string.ui_partially_completed), colors.tertiary)
        else -> Triple(Icons.Outlined.History, strings.getString(R.string.ui_completion_unconfirmed), colors.onSurfaceVariant)
    }
    TacticalCard(compact = true) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(AppSpacing.large),
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.large)
        ) {
            TacticalFramedIcon(icon, iconTint = statusColor)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(AppSpacing.xSmall)) {
                Text(
                    text = record.localizedTitle(strings),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(AppSpacing.itemGap),
                    verticalArrangement = Arrangement.spacedBy(AppSpacing.xSmall),
                    itemVerticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = timestamp,
                        style = MaterialTheme.typography.bodySmall.tacticalTabular(),
                        color = colors.onSurfaceVariant
                    )
                    if (record.fileCount > 0) {
                        TacticalBadge(text = strings.getString(R.string.ui_file_count, record.fileCount), tabular = true)
                    }
                    Text(
                        status,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant
                    )
                }
                if (isPartial && record.savePath.isNotBlank()) {
                    Text(
                        strings.getString(R.string.ui_saved_folder, record.savePath),
                        style = MaterialTheme.typography.bodySmall.tacticalTabular(),
                        color = colors.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
