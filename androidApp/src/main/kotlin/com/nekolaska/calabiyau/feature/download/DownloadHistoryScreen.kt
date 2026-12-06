package com.nekolaska.calabiyau.feature.download

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircleOutline
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.outlined.History
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nekolaska.calabiyau.core.ui.BackNavButton
import com.nekolaska.calabiyau.core.ui.smoothCornerShape
import data.DownloadRecord
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun DownloadHistoryScreen(
    downloadVM: DownloadViewModel,
    onBack: () -> Unit
) {
    val history by downloadVM.downloadHistory.collectAsState()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("下载历史") },
                navigationIcon = {
                    BackNavButton(onClick = onBack)
                },
                actions = {
                    if (history.isNotEmpty()) {
                        IconButton(onClick = { downloadVM.clearDownloadHistory() }) {
                            Icon(Icons.Default.DeleteSweep, "清空历史")
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        if (history.isEmpty()) {
            Box(
                Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Surface(
                        modifier = Modifier.size(80.dp),
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Outlined.History, null,
                                modifier = Modifier.size(36.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                            )
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    Text(
                        "暂无下载记录",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyLarge
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.padding(innerPadding),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(history.size) { index ->
                    val record = history[index]
                    DownloadHistoryItem(record = record)
                }
            }
        }
    }
}

@Composable
private fun DownloadHistoryItem(record: DownloadRecord) {
    val isError = record.status == "error"
    val isPartial = record.status == PARTIAL_DOWNLOAD_STATUS
    val (statusIcon, statusDescription) = when (record.status) {
        "success" -> Icons.Default.CheckCircleOutline to "下载成功"
        "error" -> Icons.Default.ErrorOutline to "下载失败"
        PARTIAL_DOWNLOAD_STATUS -> Icons.Default.ErrorOutline to "部分完成"
        else -> Icons.Outlined.History to "完成状态未确认"
    }
    val dateFormat = remember {
        SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
    }

    Card(
        shape = smoothCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isError)
                MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.3f)
            else
                MaterialTheme.colorScheme.surfaceContainerLow
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // 状态图标
            Surface(
                modifier = Modifier.size(44.dp),
                shape = smoothCornerShape(14.dp),
                color = when {
                    isError -> MaterialTheme.colorScheme.errorContainer
                    isPartial -> MaterialTheme.colorScheme.tertiaryContainer
                    else -> MaterialTheme.colorScheme.primaryContainer
                }
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        statusIcon,
                        contentDescription = statusDescription.takeUnless { isPartial },
                        modifier = Modifier.size(24.dp),
                        tint = when {
                            isError -> MaterialTheme.colorScheme.onErrorContainer
                            isPartial -> MaterialTheme.colorScheme.onTertiaryContainer
                            else -> MaterialTheme.colorScheme.onPrimaryContainer
                        }
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = record.historyTitle(),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = dateFormat.format(Date(record.timestamp)),
                        softWrap = false,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (record.fileCount > 0) {
                        Text(
                            text = "${record.fileCount} 个文件",
                            softWrap = false,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (isPartial) Text(
                        statusDescription,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.tertiary
                    )
                }
                if (isPartial && record.savePath.isNotBlank()) {
                    Text(
                        "保存目录：${record.savePath}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
