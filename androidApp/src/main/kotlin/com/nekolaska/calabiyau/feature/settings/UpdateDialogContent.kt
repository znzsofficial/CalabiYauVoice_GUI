package com.nekolaska.calabiyau.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.InstallMobile
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedIconButton
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.core.ui.TacticalBadge
import com.nekolaska.calabiyau.core.ui.TacticalCard
import com.nekolaska.calabiyau.core.ui.TacticalDot
import com.nekolaska.calabiyau.core.ui.TacticalFramedIcon
import com.nekolaska.calabiyau.core.ui.TacticalStyle
import com.nekolaska.calabiyau.core.ui.tacticalTabular

internal enum class ApkDownloadUi {
    Idle, Downloading, Paused, Ready, Failed
}

internal data class UpdateDownloadState(
    val ui: ApkDownloadUi = ApkDownloadUi.Idle,
    val progress: Float = 0f,
    val progressText: String = "",
    val message: String? = null,
    val reconciling: Boolean = false,
    val installing: Boolean = false
)

@Composable
internal fun UpdateDialogContent(
    currentVersion: String,
    info: UpdateApi.UpdateInfo,
    download: UpdateDownloadState,
    onDownload: () -> Unit,
    onInstall: () -> Unit,
    onCancel: () -> Unit,
    onOpenBrowser: () -> Unit,
    onDismiss: () -> Unit,
    onSkip: (() -> Unit)?
) {
    BoxWithConstraints(Modifier.widthIn(max = 460.dp).padding(20.dp)) {
        // Short landscape windows need a single scroll range, including the actions.
        val fontScale = LocalDensity.current.fontScale
        val scrollAll = maxHeight / fontScale < 320.dp
        val compact = maxWidth / fontScale < 236.dp
        val scroll = rememberScrollState()
        TacticalCard(accentColor = MaterialTheme.colorScheme.primary) {
            Column(if (scrollAll) Modifier.verticalScroll(scroll) else Modifier) {
                val body = if (scrollAll) Modifier else Modifier.weight(1f, fill = false)
                    .heightIn(max = 420.dp * fontScale).verticalScroll(scroll)
                Column(body.padding(18.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    UpdateHeader(currentVersion, info.versionName, compact)
                    UpdateContent(info.body)
                }
                HorizontalDivider(color = TacticalStyle.dividerColor())
                Column(
                    Modifier.padding(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (download.ui == ApkDownloadUi.Downloading) {
                        DownloadProgress(download, onCancel)
                    } else {
                        if (download.ui == ApkDownloadUi.Failed || download.ui == ApkDownloadUi.Paused) {
                            download.message?.let { UpdateMessage(it, download.ui == ApkDownloadUi.Failed) }
                        }
                        UpdateActions(download, compact, onDownload, onInstall, onCancel, onOpenBrowser)
                        ReminderActions(download, onSkip, onDismiss)
                    }
                }
            }
        }
    }
}

@Composable
private fun UpdateHeader(currentVersion: String, newVersion: String, compact: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (!compact) TacticalFramedIcon(Icons.Outlined.SystemUpdate, size = 44.dp, iconSize = 24.dp, highlighted = true)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(R.string.ui_update_title),
                style = if (compact) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                TacticalBadge(newVersion, tabular = true)
                Text(stringResource(R.string.ui_current, currentVersion), Modifier.align(Alignment.CenterVertically),
                    style = MaterialTheme.typography.bodySmall.tacticalTabular(), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun UpdateContent(body: String) {
    val lines = remember(body) {
        body.lineSequence().map { it.trim().removePrefix("•").removePrefix("-").trim() }.filter { it.isNotBlank() }.toList()
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.ui_release_notes), style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
        val style = MaterialTheme.typography.bodyMedium
        val color = MaterialTheme.colorScheme.onSurfaceVariant
        if (lines.isEmpty()) Text(stringResource(R.string.ui_a_new_version_is_ready_to_download), style = style, color = color)
        val lineHeight = with(LocalDensity.current) { style.lineHeight.toDp() }
        lines.forEach { line ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.heightIn(min = lineHeight), contentAlignment = Alignment.Center) {
                    TacticalDot(MaterialTheme.colorScheme.primary)
                }
                Text(line, Modifier.weight(1f), style = style, color = color)
            }
        }
    }
}

@Composable
private fun UpdateMessage(message: String, failed: Boolean) {
    Row(Modifier.heightIn(max = 96.dp).verticalScroll(rememberScrollState()).padding(bottom = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (failed) Icon(Icons.Outlined.ErrorOutline, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.error)
        Text(message, style = MaterialTheme.typography.bodySmall.tacticalTabular(), color = MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
private fun DownloadProgress(download: UpdateDownloadState, onCancel: () -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(stringResource(R.string.ui_downloading), style = MaterialTheme.typography.labelLarge)
            Text(download.progressText, style = MaterialTheme.typography.bodySmall.tacticalTabular(),
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (download.progress > 0f) {
            LinearProgressIndicator(progress = { download.progress }, modifier = Modifier.fillMaxWidth())
        } else {
            LinearProgressIndicator(Modifier.fillMaxWidth())
        }
        OutlinedButton(onClick = onCancel, enabled = !download.reconciling,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp), shape = TacticalStyle.tileShape) {
            Text(stringResource(R.string.ui_cancel_download), textAlign = TextAlign.Center)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun UpdateActions(
    download: UpdateDownloadState,
    compact: Boolean,
    onDownload: () -> Unit,
    onInstall: () -> Unit,
    onCancel: () -> Unit,
    onOpenBrowser: () -> Unit
) {
    val ready = download.ui == ApkDownloadUi.Ready
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        val action = Modifier.weight(1f).heightIn(min = 48.dp)
        if (download.ui == ApkDownloadUi.Paused) {
            OutlinedButton(onClick = onCancel, enabled = !download.reconciling, modifier = action,
                shape = TacticalStyle.tileShape, contentPadding = PaddingValues(8.dp)) {
                Text(stringResource(R.string.ui_cancel_download), textAlign = TextAlign.Center)
            }
        } else {
            Button(onClick = if (ready) onInstall else onDownload, modifier = action,
                enabled = if (ready) !download.installing else !download.reconciling,
                shape = TacticalStyle.tileShape, contentPadding = PaddingValues(8.dp)) {
                if (!compact) {
                    Icon(if (ready) Icons.Outlined.InstallMobile else Icons.Outlined.Download, null, Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                }
                Text(stringResource(when (download.ui) {
                    ApkDownloadUi.Ready -> R.string.ui_install
                    ApkDownloadUi.Failed -> R.string.ui_retry_download
                    else -> R.string.ui_download_apk
                }), textAlign = TextAlign.Center)
            }
        }
        val browser = stringResource(R.string.ui_browser)
        TooltipBox(positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
            tooltip = { PlainTooltip { Text(browser) } }, state = rememberTooltipState()) {
            OutlinedIconButton(onClick = onOpenBrowser, enabled = !download.installing,
                modifier = Modifier.size(48.dp), shape = TacticalStyle.tileShape, border = TacticalStyle.cardBorder()) {
                Icon(Icons.AutoMirrored.Filled.OpenInNew, browser, Modifier.size(20.dp))
            }
        }
    }
}

@Composable
private fun ReminderActions(download: UpdateDownloadState, onSkip: (() -> Unit)?, onDismiss: () -> Unit) {
    val dismissLabel = if (onSkip == null) R.string.core_ui_close else R.string.ui_remind_in_week
    val canSkip = download.ui == ApkDownloadUi.Idle || download.ui == ApkDownloadUi.Failed
    val padding = PaddingValues(horizontal = 6.dp, vertical = 8.dp)
    if (onSkip == null || !canSkip) {
        FilledTonalButton(onClick = onDismiss, enabled = !download.installing, shape = TacticalStyle.tileShape,
            contentPadding = padding,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Text(stringResource(dismissLabel), textAlign = TextAlign.Center)
        }
        return
    }
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
        TextButton(onClick = onSkip, enabled = !download.installing && !download.reconciling,
            shape = TacticalStyle.tileShape, contentPadding = padding, modifier = Modifier.heightIn(min = 48.dp),
            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant)) {
            Text(stringResource(R.string.ui_skip_version), textAlign = TextAlign.Center)
        }
        TextButton(onClick = onDismiss, enabled = !download.installing, shape = TacticalStyle.tileShape,
            contentPadding = padding, modifier = Modifier.heightIn(min = 48.dp)) {
            Text(stringResource(dismissLabel), textAlign = TextAlign.Center)
        }
    }
}
