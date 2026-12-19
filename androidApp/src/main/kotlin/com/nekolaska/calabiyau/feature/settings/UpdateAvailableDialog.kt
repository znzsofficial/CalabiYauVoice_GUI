package com.nekolaska.calabiyau.feature.settings

import android.app.DownloadManager
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.core.preferences.AppPrefs
import com.nekolaska.calabiyau.feature.tools.getFileUri
import java.io.File
import java.util.Locale
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun UpdateAvailableDialog(
    info: UpdateApi.UpdateInfo,
    install: UpdateInstallFlight,
    currentVersion: String,
    onDismiss: () -> Unit,
    onSkip: (() -> Unit)?,
    onOpenBrowser: () -> Unit,
) {
    val strings = LocalResources.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // An installer result (including cancel) only unlocks retry. Cleanup still checks PackageManager.
    val installer = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { install.returned() }
    val dialogKey = "${info.versionCode}:${info.versionName}:${UpdateApi.resolveApkUrl(info)}"
    // Reconcile from DownloadManager on each entry; stale Bundle progress cannot authorize installation.
    var ui by remember(dialogKey) { mutableStateOf(ApkDownloadUi.Idle) }
    var progress by remember(dialogKey) { mutableFloatStateOf(0f) }
    var progressText by remember(dialogKey) { mutableStateOf("") }
    var errorText by remember(dialogKey) { mutableStateOf<String?>(null) }
    var pausedReason by remember(dialogKey) { mutableStateOf<String?>(null) }
    var downloadId by remember(dialogKey) { mutableLongStateOf(-1L) }
    var downloadFilePath by remember(dialogKey) { mutableStateOf<String?>(null) }
    var apkFilePath by remember(dialogKey) { mutableStateOf<String?>(null) }
    var reconciling by remember(dialogKey) { mutableStateOf(true) }

    fun installReadyFile() {
        val file = apkFilePath?.let(::File) ?: return
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            install.launch open@{
                val marker = PendingAppUpdateInstall(info.versionCode, info.versionName, file.absolutePath).encode()
                val failure = withContext(Dispatchers.IO) {
                    when {
                        !file.isFile -> strings.getString(R.string.ui_installer_not_found)
                        !AppPrefs.persistPendingAppUpdateInstall(marker) -> strings.getString(R.string.ui_could_not_save_installation_status_try_again)
                        else -> null
                    }
                }
                if (failure != null) {
                    errorText = failure
                    ui = ApkDownloadUi.Failed
                    return@open false
                }
                try {
                    installer.launch(Intent(Intent.ACTION_VIEW).apply {
                        setDataAndType(getFileUri(context, file), "application/vnd.android.package-archive")
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        putExtra(Intent.EXTRA_RETURN_RESULT, true)
                    })
                    true
                } catch (e: CancellationException) { throw e }
                catch (_: Exception) {
                    withContext(Dispatchers.IO) { AppPrefs.clearPendingAppUpdateInstall(marker) }
                    errorText = strings.getString(R.string.ui_cannot_open_file)
                    ui = ApkDownloadUi.Failed
                    false
                }
            }
        }
    }

    LaunchedEffect(dialogKey) {
        try {
            val existing = withContext(Dispatchers.IO) { UpdateDownloadOwner.resolve(context, info, false) }
            if (existing != null) {
                downloadFilePath = existing.file.absolutePath; downloadId = existing.id
                ui = ApkDownloadUi.Downloading
            } else if (downloadId < 0L) ui = ApkDownloadUi.Idle
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) {
            errorText = strings.getString(R.string.ui_cannot_read_system_download_history)
            ui = ApkDownloadUi.Failed
        }
        finally { reconciling = false }
    }

    fun cancelActiveDownload() {
        if (reconciling) return
        val currentId = downloadId
        reconciling = true
        scope.launch {
            try {
                if (currentId >= 0L) withContext(Dispatchers.IO) {
                    checkNotNull(context.getSystemService(DownloadManager::class.java)).remove(currentId)
                }
                downloadId = -1L; downloadFilePath = null; apkFilePath = null
                progress = 0f; progressText = ""; errorText = null; pausedReason = null
                ui = ApkDownloadUi.Idle
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { ui = ApkDownloadUi.Failed; errorText = strings.getString(R.string.ui_cannot_cancel_system_download) }
            finally { reconciling = false }
        }
    }

    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(downloadId, downloadFilePath, lifecycle, reconciling) {
        if (reconciling) return@LaunchedEffect
        if (downloadId < 0L) return@LaunchedEffect
        val fallbackFile = downloadFilePath?.let(::File) ?: return@LaunchedEffect
        val dm = context.getSystemService(DownloadManager::class.java)
        if (dm == null) {
            ui = ApkDownloadUi.Failed
            errorText = strings.getString(R.string.ui_download_service_unavailable)
            return@LaunchedEffect
        }
        val query = DownloadManager.Query().setFilterById(downloadId)
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
          while (isActive) {
            val snapshot = try {
                awaitDownloadRow(read = { withContext(Dispatchers.IO) { readDownloadSnapshot(dm, query) } })
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { errorText = strings.getString(R.string.ui_cannot_read_system_download_history); ui = ApkDownloadUi.Failed; break }
            if (snapshot == null) {
                ui = ApkDownloadUi.Failed; errorText = strings.getString(R.string.ui_system_download_no_longer_exists); downloadId = -1L; downloadFilePath = null
                break
            }
            when (snapshot.status) {
                DownloadManager.STATUS_SUCCESSFUL -> {
                    progress = 1f
                    progressText = strings.getString(R.string.ui_download_complete)
                    val resolved = withContext(Dispatchers.IO) { resolveDownloadedFile(fallbackFile, snapshot.localUri) }
                    apkFilePath = resolved?.absolutePath
                    ui = if (resolved != null) ApkDownloadUi.Ready else {
                        errorText = strings.getString(R.string.ui_installer_not_found)
                        ApkDownloadUi.Failed
                    }
                    break
                }
                DownloadManager.STATUS_FAILED -> {
                    ui = ApkDownloadUi.Failed
                    errorText = downloadFailureMessage(strings, snapshot.reason)
                    break
                }
                DownloadManager.STATUS_PAUSED -> {
                    // 系统暂停（等网络/重试等）：显示原因并解锁弹窗，但继续轮询——
                    // PAUSED_WAITING_TO_RETRY 等状态会自动恢复，恢复后回到 Downloading
                    pausedReason = downloadPausedMessage(strings, snapshot.reason)
                    ui = ApkDownloadUi.Paused
                }
                else -> {
                    ui = ApkDownloadUi.Downloading
                    if (snapshot.total > 0) {
                        progress = (snapshot.soFar.toFloat() / snapshot.total.toFloat()).coerceIn(0f, 1f)
                        val percent = (progress * 100).toInt()
                        progressText = "${formatBytes(snapshot.soFar)} / ${formatBytes(snapshot.total)} ($percent%)"
                    } else {
                        progress = 0f
                        progressText = if (snapshot.soFar > 0) formatBytes(snapshot.soFar) else strings.getString(R.string.ui_connecting)
                    }
                }
            }
            delay(250.milliseconds)
          }
        }
    }

    fun startDownload() {
        if (reconciling || ui == ApkDownloadUi.Downloading || install.busy) return
        reconciling = true
        scope.launch {
            try {
                errorText = null
                pausedReason = null
                apkFilePath = null
                progress = 0f
                progressText = strings.getString(R.string.ui_starting)
                ui = ApkDownloadUi.Downloading
                val started = withContext(Dispatchers.IO) { checkNotNull(UpdateDownloadOwner.resolve(context, info, true)) }
                downloadFilePath = started.file.absolutePath
                downloadId = started.id
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) {
                ui = ApkDownloadUi.Failed
                errorText = strings.getString(R.string.ui_download_failed)
            } finally { reconciling = false }
        }
    }

    Dialog(
        onDismissRequest = { if (!install.busy) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false,
            dismissOnBackPress = ui != ApkDownloadUi.Downloading && !install.busy,
            dismissOnClickOutside = ui != ApkDownloadUi.Downloading && !install.busy),
    ) {
        UpdateDialogContent(
            currentVersion = currentVersion, info = info,
            download = UpdateDownloadState(ui, progress, progressText, errorText ?: pausedReason, reconciling, install.busy),
            onDownload = ::startDownload, onInstall = ::installReadyFile,
            onCancel = ::cancelActiveDownload, onOpenBrowser = onOpenBrowser, onDismiss = onDismiss,
            onSkip = onSkip?.let { skip ->
                { if (!reconciling && (ui == ApkDownloadUi.Idle || ui == ApkDownloadUi.Failed)) skip() }
            }
        )
    }
}

private data class DownloadSnapshot(
    val status: Int,
    val soFar: Long,
    val total: Long,
    val reason: Int,
    val localUri: String?,
)

/** A newly enqueued row may be briefly invisible; a permanently removed row must be terminal. */
internal suspend fun <T : Any> awaitDownloadRow(read: suspend () -> T?, backoff: suspend () -> Unit = { delay(250.milliseconds) }): T? {
    repeat(4) { attempt ->
        read()?.let { return it }
        if (attempt < 3) backoff()
    }
    return null
}

private fun readDownloadSnapshot(dm: DownloadManager, query: DownloadManager.Query): DownloadSnapshot? =
    dm.query(query)?.use { cursor ->
        if (!cursor.moveToFirst()) return@use null
        fun int(column: String) = cursor.getInt(cursor.getColumnIndexOrThrow(column))
        fun long(column: String) = cursor.getLong(cursor.getColumnIndexOrThrow(column))
        val uri = cursor.getColumnIndex(DownloadManager.COLUMN_LOCAL_URI).takeIf { it >= 0 }?.let { cursor.getString(it) }
        DownloadSnapshot(int(DownloadManager.COLUMN_STATUS), long(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR),
            long(DownloadManager.COLUMN_TOTAL_SIZE_BYTES), int(DownloadManager.COLUMN_REASON), uri)
    }

private fun resolveDownloadedFile(fallback: File, localUri: String?): File? {
    val fromManager = localUri
        ?.let(Uri::parse)
        ?.takeIf { it.scheme.equals("file", ignoreCase = true) }
        ?.path
        ?.let(::File)
    return fromManager?.takeIf { it.isFile } ?: fallback.takeIf { it != fromManager && it.isFile }
}

private fun formatBytes(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024) return String.format(Locale.US, "%.1f KB", kb)
    return String.format(Locale.US, "%.1f MB", kb / 1024.0)
}

private fun downloadFailureMessage(strings: android.content.res.Resources, reason: Int): String = when (reason) {
    DownloadManager.ERROR_CANNOT_RESUME -> strings.getString(R.string.ui_download_interrupted_try_again)
    DownloadManager.ERROR_DEVICE_NOT_FOUND -> strings.getString(R.string.ui_storage_unavailable)
    DownloadManager.ERROR_FILE_ALREADY_EXISTS -> strings.getString(R.string.ui_installer_already_exists)
    DownloadManager.ERROR_FILE_ERROR -> strings.getString(R.string.ui_cannot_write_installer)
    DownloadManager.ERROR_HTTP_DATA_ERROR -> strings.getString(R.string.ui_network_transfer_failed)
    DownloadManager.ERROR_INSUFFICIENT_SPACE -> strings.getString(R.string.ui_not_enough_storage)
    DownloadManager.ERROR_TOO_MANY_REDIRECTS -> strings.getString(R.string.ui_invalid_download_url)
    DownloadManager.ERROR_UNHANDLED_HTTP_CODE -> strings.getString(R.string.ui_server_refused_download)
    else -> strings.getString(R.string.ui_download_failed)
}

private fun downloadPausedMessage(strings: android.content.res.Resources, reason: Int): String = when (reason) {
    DownloadManager.PAUSED_WAITING_FOR_NETWORK -> strings.getString(R.string.ui_waiting_for_network_you_can_enable_mobile)
    DownloadManager.PAUSED_QUEUED_FOR_WIFI -> strings.getString(R.string.ui_waiting_for_wi_fi)
    DownloadManager.PAUSED_WAITING_TO_RETRY -> strings.getString(R.string.ui_download_paused_retrying_soon)
    DownloadManager.PAUSED_UNKNOWN -> strings.getString(R.string.ui_download_paused)
    else -> strings.getString(R.string.ui_pause_reason, reason)
}
