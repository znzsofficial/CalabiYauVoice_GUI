package com.nekolaska.calabiyau.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.material.icons.outlined.InstallMobile
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.core.ui.smoothCornerShape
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

/** Stateless so large-text and translated actions can be previewed without starting a download. */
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
    val strings = LocalResources.current
    val (ui, progress, progressText, message, reconciling, installing) = download
    Surface(
        modifier = Modifier
            .widthIn(max = 420.dp)
            .fillMaxWidth(),
        shape = smoothCornerShape(30.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 6.dp
    ) {
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Surface(
                    shape = smoothCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                ) {
                    Icon(
                        Icons.Outlined.SystemUpdate,
                        contentDescription = null,
                        modifier = Modifier.padding(13.dp).size(26.dp)
                    )
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        strings.getString(R.string.ui_update_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Surface(
                            shape = smoothCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                        ) {
                            Text(info.versionName, style = MaterialTheme.typography.labelLarge.tacticalTabular(),
                                fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp))
                        }
                        Text(
                            strings.getString(R.string.ui_current, currentVersion),
                            modifier = Modifier.align(Alignment.CenterVertically),
                            style = MaterialTheme.typography.bodySmall.tacticalTabular(),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            UpdateContent(info.body)

            if (ui == ApkDownloadUi.Downloading) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (progress > 0f) {
                        LinearProgressIndicator(
                            progress = { progress },
                            modifier = Modifier.fillMaxWidth().height(6.dp).clip(smoothCornerShape(3.dp)),
                        )
                    } else {
                        LinearProgressIndicator(
                            modifier = Modifier.fillMaxWidth().height(6.dp).clip(smoothCornerShape(3.dp)),
                        )
                    }
                    Text(
                        progressText,
                        style = MaterialTheme.typography.bodySmall.tacticalTabular(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if ((ui == ApkDownloadUi.Failed || ui == ApkDownloadUi.Paused) && message != null) {
                Text(
                    message,
                    style = MaterialTheme.typography.bodySmall.tacticalTabular(),
                    color = if (ui == ApkDownloadUi.Failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when (ui) {
                    ApkDownloadUi.Ready -> {
                        FilledTonalButton(
                            enabled = !installing,
                            onClick = onInstall,
                            modifier = Modifier.fillMaxWidth(),
                            shape = smoothCornerShape(16.dp)
                        ) {
                            Icon(Icons.Outlined.InstallMobile, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(strings.getString(R.string.ui_install))
                        }
                    }
                    ApkDownloadUi.Downloading -> {
                        FilledTonalButton(
                            onClick = {},
                            enabled = false,
                            modifier = Modifier.fillMaxWidth(),
                            shape = smoothCornerShape(16.dp)
                        ) {
                            Text(strings.getString(R.string.ui_downloading))
                        }
                    }
                    ApkDownloadUi.Paused -> {
                        FilledTonalButton(onClick = onCancel, enabled = !reconciling,
                            modifier = Modifier.fillMaxWidth(), shape = smoothCornerShape(16.dp)) { Text(strings.getString(R.string.ui_cancel_download)) }
                    }
                    else -> {
                        FilledTonalButton(
                            enabled = !reconciling,
                            onClick = onDownload,
                            modifier = Modifier.fillMaxWidth(),
                            shape = smoothCornerShape(16.dp)
                        ) {
                            Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                when (ui) {
                                    ApkDownloadUi.Failed -> strings.getString(R.string.ui_retry_download)
                                    else -> strings.getString(R.string.ui_download_apk)
                                }
                            )
                        }
                    }
                }
                val canSkip = ui == ApkDownloadUi.Idle || ui == ApkDownloadUi.Failed
                if (ui != ApkDownloadUi.Downloading) {
                    TextButton(
                        onClick = onOpenBrowser, enabled = !installing,
                        modifier = Modifier.fillMaxWidth(), shape = smoothCornerShape(16.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(strings.getString(R.string.ui_browser))
                    }
                }
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (canSkip && onSkip != null) {
                        TextButton(onClick = onSkip, enabled = !reconciling && !installing, shape = smoothCornerShape(16.dp)) {
                            Text(strings.getString(R.string.ui_skip_version))
                        }
                    }
                    val downloading = ui == ApkDownloadUi.Downloading
                    TextButton(
                        enabled = !installing && (!downloading || !reconciling),
                        onClick = if (downloading) onCancel else onDismiss,
                        shape = smoothCornerShape(16.dp)
                    ) {
                        Text(strings.getString(when {
                            downloading -> R.string.ui_cancel_download
                            onSkip == null -> R.string.core_ui_close
                            else -> R.string.ui_remind_in_week
                        }))
                    }
                }
            }
        }
    }
}

@Composable
private fun UpdateContent(body: String) {
    val strings = LocalResources.current
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            strings.getString(R.string.ui_release_notes),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary
        )
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = smoothCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh
        ) {
            Column(
                modifier = Modifier
                    .heightIn(max = 240.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                val lines = updateLines(body)
                if (lines.isEmpty()) {
                    Text(
                        strings.getString(R.string.ui_a_new_version_is_ready_to_download),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    lines.forEach { line -> UpdateLine(line) }
                }
            }
        }
    }
}

@Composable
private fun UpdateLine(line: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
        Box(
            modifier = Modifier
                .padding(top = 7.dp)
                .size(6.dp)
                .clip(smoothCornerShape(3.dp))
        ) {
            Surface(
                modifier = Modifier.size(6.dp),
                shape = smoothCornerShape(3.dp),
                color = MaterialTheme.colorScheme.primary
            ) {}
        }
        Text(
            line.removePrefix("•").removePrefix("-").trim(),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f)
        )
    }
}

private fun updateLines(body: String): List<String> {
    return body
        .lineSequence()
        .map { it.trim() }
        .filter { it.isNotBlank() }
        .map { line -> line.removePrefix("•").removePrefix("-").trim() }
        .filter { it.isNotBlank() }
        .toList()
}
