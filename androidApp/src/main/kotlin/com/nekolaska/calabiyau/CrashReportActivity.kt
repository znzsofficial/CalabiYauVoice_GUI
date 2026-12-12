package com.nekolaska.calabiyau

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.core.net.toUri
import com.nekolaska.calabiyau.core.ui.tacticalTabular
import kotlinx.coroutines.launch

class CrashReportActivity : ComponentActivity() {

    private var reportId: String? = null

    companion object {
        private const val GITHUB_ISSUE_URL =
            "https://github.com/znzsofficial/CalabiYauVoice_GUI/issues/new?labels=bug&title=%5BCrash%5D+"
        private const val EXTRA_SKIP_PENDING_CRASH = "extra_skip_pending_crash"

        fun shouldSkipPendingCrash(intent: Intent?): Boolean =
            intent?.getBooleanExtra(EXTRA_SKIP_PENDING_CRASH, false) == true
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val id = savedInstanceState?.getString(CrashHandler.EXTRA_CRASH_ID)
            ?: intent.getStringExtra(CrashHandler.EXTRA_CRASH_ID) ?: CrashHandler.pendingId(this)
        val report = id?.let { CrashHandler.open(this, it) }
        if (id == null || report == null) {
            finish()
            return
        }
        reportId = id

        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                CrashReportScreen(
                    crashLog = report.log,
                    reportId = id,
                    diagnostic = report.diagnostic,
                    onCopy = { copyToClipboard(report.log) },
                    onReport = { openGitHubIssue(report.log) },
                    onRestart = { restartApp() }
                )
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString(CrashHandler.EXTRA_CRASH_ID, reportId)
        super.onSaveInstanceState(outState)
    }

    private fun copyToClipboard(text: String) {
        val clipboard = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("崩溃日志", text))
        Toast.makeText(this, "已复制到剪贴板", Toast.LENGTH_SHORT).show()
    }

    private fun openGitHubIssue(log: String) {
        copyToClipboard(log)
        try {
            startActivity(Intent(Intent.ACTION_VIEW, GITHUB_ISSUE_URL.toUri()))
        } catch (_: Exception) {
            Toast.makeText(this, "无法打开浏览器，日志已复制到剪贴板。", Toast.LENGTH_LONG).show()
        }
    }

    private fun restartApp() {
        reportId?.let { CrashHandler.finishReport(this, it) }
        val launchIntent = packageManager.getLaunchIntentForPackage(packageName)?.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            putExtra(EXTRA_SKIP_PENDING_CRASH, true)
        }
        if (launchIntent != null) {
            startActivity(launchIntent)
        }
        finish()
    }
}

@Composable
private fun CrashReportScreen(
    crashLog: String,
    reportId: String,
    diagnostic: CrashDiagnostic?,
    onCopy: () -> Unit,
    onReport: () -> Unit,
    onRestart: () -> Unit
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Outlined.BugReport,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(24.dp)
                        )
                        Spacer(Modifier.size(10.dp))
                        Text("应用发生崩溃", fontWeight = FontWeight.Bold)
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
        ) {
            Text(
                text = if (diagnostic == null) "应用意外退出。崩溃日志可复制并反馈给开发者。"
                    else "应用意外退出。可预览并发送诊断报告，也可复制完整日志。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(12.dp))

            if (diagnostic != null) {
                CrashUploadButton(reportId, diagnostic)
                Spacer(Modifier.height(8.dp))
            }

            OutlinedButton(
                onClick = onCopy,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    imageVector = Icons.Outlined.ContentCopy,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.size(8.dp))
                Text("复制崩溃日志")
            }

            Spacer(Modifier.height(8.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = onReport,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.BugReport,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.size(6.dp))
                    Text("反馈问题")
                }
                OutlinedButton(
                    onClick = onRestart,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Refresh,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.size(6.dp))
                    Text("重新启动")
                }
            }

            Spacer(Modifier.height(12.dp))

            Surface(
                tonalElevation = 1.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                SelectionContainer {
                    Text(
                        text = crashLog,
                        fontFamily = FontFamily.Monospace,
                        style = MaterialTheme.typography.labelSmall.tacticalTabular(),
                        lineHeight = 1.5.em,
                        modifier = Modifier
                            .horizontalScroll(rememberScrollState())
                            .padding(12.dp)
                    )
                }
            }

            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun CrashUploadButton(reportId: String, diagnostic: CrashDiagnostic) {
    var showPreview by rememberSaveable(reportId) { mutableStateOf(false) }
    var sent by rememberSaveable(reportId) { mutableStateOf(false) }
    var lastFailure by rememberSaveable(reportId) { mutableStateOf<String?>(null) }
    var sending by remember(reportId) { mutableStateOf(false) }
    var confirmationRevision by remember(reportId) { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()

    FilledTonalButton(
        onClick = {
            if (!sent && !sending && !showPreview) {
                confirmationRevision++
                showPreview = true
            }
        },
        enabled = !sent,
        modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }
    ) {
        Text(if (sent) "报告已发送" else "发送崩溃报告")
    }
    if (!showPreview || sent) return

    val revision = confirmationRevision
    val error = lastFailure.takeUnless { sending }
    val dismiss: () -> Unit = { if (revision == confirmationRevision && !sending) showPreview = false }
    val preview = remember(diagnostic) {
        buildString {
            appendLine("应用版本：${diagnostic.versionName}（${diagnostic.versionCode}）")
            appendLine("系统：Android API ${diagnostic.androidApi}")
            appendLine("异常：${diagnostic.exception}")
            diagnostic.frames.forEach { frame ->
                appendLine("${frame.className}.${frame.methodName}:${frame.line.takeIf { it > 0 } ?: "?"}")
            }
        }.trimEnd()
    }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text("发送崩溃报告？") },
        text = {
            val scroll = key(error) { rememberScrollState() }
            Column(
                Modifier.heightIn(max = 280.dp).verticalScroll(scroll),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("以下诊断会发给开发者。同类报告会合并保存。")
                error?.let { message ->
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = MaterialTheme.colorScheme.onSurface
                    ) {
                        Text(
                            message,
                            Modifier.padding(horizontal = 12.dp, vertical = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
                SelectionContainer {
                    Text(preview, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall.tacticalTabular())
                }
            }
        },
        confirmButton = {
            TextButton(enabled = !sending, onClick = {
                if (!showPreview || sent || sending || revision != confirmationRevision) return@TextButton
                confirmationRevision++
                sending = true
                // If recreated during upload, the restored preview offers an explicit retry of this report ID.
                lastFailure = CRASH_REPORT_UNCONFIRMED
                scope.launch {
                    try {
                        lastFailure = uploadCrashReport(reportId, diagnostic)
                        if (lastFailure == null) {
                            sent = true
                            showPreview = false
                        }
                    } finally {
                        sending = false
                    }
                }
            }) {
                Text(when {
                    sending -> "发送中…"
                    error != null -> "重试发送"
                    else -> "确认发送"
                })
            }
        },
        dismissButton = { TextButton(enabled = !sending, onClick = dismiss) { Text("取消") } }
    )
}
