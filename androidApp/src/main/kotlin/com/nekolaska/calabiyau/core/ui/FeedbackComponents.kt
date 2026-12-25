package com.nekolaska.calabiyau.core.ui

import androidx.compose.ui.res.stringResource
import com.nekolaska.calabiyau.R
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.launch

// ════════════════════════════════════════════════════════
//  Feedback, logs, and global snackbar helpers
// ════════════════════════════════════════════════════════

/**
 * Inline download progress surface shown by long-running file operations.
 */
@Composable
fun DownloadStatusBar(progress: Float, statusText: String, onCancel: (() -> Unit)? = null) {
    val colors = MaterialTheme.colorScheme
    val boundedProgress = if (progress.isFinite()) progress.coerceIn(0f, 1f) else 0f
    TacticalCard(
        modifier = Modifier.padding(horizontal = AppSpacing.screen, vertical = AppSpacing.xSmall),
        compact = true,
        accentColor = colors.primary
    ) {
        Column(
            modifier = Modifier.padding(horizontal = AppSpacing.large, vertical = AppSpacing.small),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.small)
        ) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(AppSpacing.itemGap),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TacticalFramedIcon(Icons.Outlined.Download, size = TacticalStyle.compactIconFrameSize)
                FlowRow(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(AppSpacing.itemGap),
                    verticalArrangement = Arrangement.spacedBy(AppSpacing.xSmall),
                    itemVerticalAlignment = Alignment.CenterVertically
                ) {
                    Text(stringResource(R.string.core_ui_downloading), style = MaterialTheme.typography.titleSmall)
                    TacticalBadge(
                        text = "${(boundedProgress * 100).toInt()}%",
                        highlighted = true,
                        tabular = true
                    )
                }
                if (onCancel != null) {
                    TextButton(
                        onClick = onCancel,
                        modifier = Modifier.heightIn(min = 48.dp),
                        shape = TacticalStyle.tileShape,
                        contentPadding = PaddingValues(horizontal = AppSpacing.itemGap, vertical = AppSpacing.xSmall)
                    ) { Text(stringResource(R.string.core_ui_cancel_download)) }
                }
            }
            LinearProgressIndicator(
                progress = { boundedProgress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(smoothCornerShape(4.dp)),
                trackColor = colors.surfaceContainerHighest
            )
            Text(
                text = statusText,
                style = MaterialTheme.typography.bodySmall.tacticalTabular(),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                color = colors.onSurfaceVariant
            )
        }
    }
}

/**
 * Full-screen log viewer used by tools/download flows.
 */
@Composable
fun LogsDialog(logs: List<String>, onDismiss: () -> Unit) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .padding(AppSpacing.dialogMargin),
            shape = AppShapes.dialog,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            tonalElevation = 0.dp
        ) {
            Column(Modifier.padding(AppSpacing.dialogContent)) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(stringResource(R.string.core_ui_log), style = AppTextStyles.dialogTitle)
                    FilledTonalIconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Default.Close, contentDescription = stringResource(R.string.core_ui_close_log), modifier = Modifier.size(18.dp))
                    }
                }
                Spacer(Modifier.height(AppSpacing.large))

                if (logs.isEmpty()) {
                    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Text(stringResource(R.string.core_ui_no_logs), color = AppTextColors.muted, style = MaterialTheme.typography.bodyMedium)
                    }
                } else {
                    LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(AppSpacing.tiny)) {
                        // Messages may repeat; list positions, not text, identify log rows.
                        items(logs.reversed()) { log ->
                            val isError = log.startsWith("[错误]")
                            Surface(
                                color = if (isError) MaterialTheme.colorScheme.errorContainer else Color.Transparent,
                                shape = AppShapes.badge
                            ) {
                                Text(
                                    text = log,
                                    style = AppTextStyles.monoLog,
                                    modifier = Modifier.padding(horizontal = AppSpacing.medium, vertical = AppSpacing.xSmall),
                                    color = if (isError) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Banner displayed when API content is being rendered from offline cache.
 */
@Composable
fun OfflineBanner(
    ageMs: Long,
    modifier: Modifier = Modifier
) {
    val label = offlineDataLabel(ageMs)
    Surface(
        color = MaterialTheme.colorScheme.tertiaryContainer,
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = AppSpacing.screen, vertical = AppSpacing.medium),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                Icons.Outlined.CloudOff,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                tint = MaterialTheme.colorScheme.onTertiaryContainer
            )
            Spacer(Modifier.width(AppSpacing.itemGap))
            Text(text = label, style = AppTextStyles.chipLabel.tacticalTabular(), color = MaterialTheme.colorScheme.onTertiaryContainer)
        }
    }
}

@Composable
internal fun offlineDataLabel(ageMs: Long): String {
    if (ageMs <= 0) return stringResource(R.string.core_ui_offline)
    val minutes = ageMs / 60_000
    val hours = minutes / 60
    val days = hours / 24
    val age = when {
        days >= 1 -> stringResource(R.string.core_ui_days, days)
        hours >= 1 -> stringResource(R.string.core_ui_hours, hours)
        minutes >= 1 -> stringResource(R.string.core_ui_minutes, minutes)
        else -> stringResource(R.string.core_ui_now)
    }
    return stringResource(R.string.core_ui_offline_age, age)
}

/**
 * App-level snackbar host injected by the main screen.
 */
val LocalSnackbarHostState = staticCompositionLocalOf<SnackbarHostState> {
    error("No SnackbarHostState provided. Wrap content in MainScreen's CompositionLocalProvider.")
}

/**
 * Returns a stable launcher for short global snackbar messages.
 */
@Composable
fun rememberSnackbarLauncher(): (String) -> Unit {
    val host = LocalSnackbarHostState.current
    val scope = rememberCoroutineScope()
    return remember(host, scope) {
        val launcher: (String) -> Unit = { msg ->
            scope.launch { host.showSnackbar(msg) }
        }
        launcher
    }
}
