package com.nekolaska.calabiyau.feature.wiki.hub

import android.app.DownloadManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.util.Base64
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.URLUtil
import android.webkit.WebView
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.core.content.ContextCompat
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.core.util.bestEffort
import com.nekolaska.calabiyau.core.util.enqueueDownload
import com.nekolaska.calabiyau.feature.tools.openFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID

internal data class PendingApkDownload(
    val file: File,
    val fileName: String
)

private fun PendingApkDownload.withCompletedDownload(
    cursor: android.database.Cursor,
    context: Context,
    downloadId: Long
): PendingApkDownload {
    val localUri = runCatching {
        cursor.getString(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_LOCAL_URI))
    }.getOrNull()
    val completedFile = localUri
        ?.let(Uri::parse)
        ?.takeIf { it.scheme.equals("file", ignoreCase = true) }
        ?.path
        ?.let(::File)
        // API 29+ 常缺失 LOCAL_URI 或为 content scheme：按 id 从 MediaStore 反查绝对路径
        ?: resolveMediaStoreFile(context, downloadId)
    return if (completedFile != null) {
        copy(file = completedFile, fileName = completedFile.name)
    } else {
        this
    }
}

private fun resolveMediaStoreFile(context: Context, downloadId: Long): File? {
    if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.Q) return null
    return runCatching {
        context.contentResolver.query(
            android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI,
            arrayOf(android.provider.MediaStore.MediaColumns.DATA),
            "${android.provider.MediaStore.MediaColumns._ID} = ?",
            arrayOf(downloadId.toString()),
            null
        )?.use { c ->
            if (c.moveToFirst()) c.getString(0)?.let(::File) else null
        }
    }.getOrNull()
}

@Composable
internal fun rememberWikiApkDownloads(
    snackbarHostState: SnackbarHostState,
    showSnack: (String) -> Unit
): MutableMap<Long, PendingApkDownload> {
    val context = LocalContext.current
    val resources = LocalResources.current
    val snackbarScope = rememberCoroutineScope()
    val showInstallPrompt: (PendingApkDownload) -> Unit = remember(context, resources, snackbarScope, snackbarHostState) {
        { pending ->
            snackbarScope.launch {
                val result = snackbarHostState.showSnackbar(
                    message = resources.getString(R.string.web_apk_ready, pending.fileName),
                    actionLabel = resources.getString(R.string.ui_install),
                    withDismissAction = true,
                    duration = SnackbarDuration.Long
                )
                if (result == SnackbarResult.ActionPerformed) {
                    openFile(context, pending.file) { message -> showSnack(message) }
                }
            }
        }
    }
    val pendingApkDownloads = remember { mutableStateMapOf<Long, PendingApkDownload>() }

    DisposableEffect(context, pendingApkDownloads, showInstallPrompt, showSnack) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(receiverContext: Context, intent: Intent) {
                if (intent.action != DownloadManager.ACTION_DOWNLOAD_COMPLETE) return
                val downloadId = intent.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1L)
                val pending = pendingApkDownloads.remove(downloadId) ?: return

                val dm = receiverContext.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
                val completed = dm.query(DownloadManager.Query().setFilterById(downloadId))?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val status = cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
                        if (status == DownloadManager.STATUS_SUCCESSFUL) {
                            pending.withCompletedDownload(cursor, receiverContext, downloadId)
                        } else {
                            null
                        }
                    } else {
                        null
                    }
                }

                if (completed != null) {
                    showInstallPrompt(completed)
                } else {
                    showSnack(resources.getString(R.string.web_apk_failed, pending.fileName))
                }
            }
        }
        ContextCompat.registerReceiver(
            context,
            receiver,
            IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE),
            ContextCompat.RECEIVER_EXPORTED
        )
        onDispose {
            bestEffort { context.unregisterReceiver(receiver) }
            pendingApkDownloads.clear()
        }
    }
    return pendingApkDownloads
}

internal fun WikiWebPageView.installWikiDownloads(
    lifetime: WikiWebViewLifetime<WebView>,
    loginMode: WikiLoginMode?,
    pendingApkDownloads: MutableMap<Long, PendingApkDownload>,
    showSnack: (String) -> Unit
) {
    val context = this.context
    val downloadScope = com.nekolaska.calabiyau.core.AppScopes.io
    val blobDownloadToken = UUID.randomUUID().toString()
    // ── Blob 下载桥接 ──
    addJavascriptInterface(object {
        @JavascriptInterface
        fun onBlobError(token: String, message: String) {
            if (token == blobDownloadToken && lifetime.isMain(this@installWikiDownloads)) {
                showSnack(context.getString(if (message == "too_large") R.string.web_large else R.string.web_read_failed))
            }
        }

        @JavascriptInterface
        fun onBlobData(token: String, base64Data: String, mimeType: String, fileName: String) {
            if (token != blobDownloadToken || !lifetime.isMain(this@installWikiDownloads)) return
            if (base64Data.isBlank()) {
                showSnack(context.getString(R.string.web_read_failed))
                return
            }
            if (base64Data.length.toLong() > maxBase64EncodedLength()) {
                showSnack(context.getString(R.string.web_large))
                return
            }

            downloadScope.launch(Dispatchers.IO) {
                try {
                    val data = Base64.decode(base64Data, Base64.DEFAULT)
                    showSnack(context.wikiSaveMessage(fileName, data))
                } catch (_: Exception) {
                    showSnack(context.getString(R.string.web_read_failed))
                }
            }
        }
    }, "_blobDownloader")

    // ── 下载监听 ──
    setDownloadListener { url, userAgent, contentDisposition, mimeType, _ ->
        if (loginMode != null || !lifetime.isMain(this) || !isAllowedWebViewUrl(this.url.orEmpty())) return@setDownloadListener
        // blob: URL 通过 JS 读取内容后传回 native 保存
        if (url.startsWith("blob:")) {
            val guessedName = URLUtil.guessFileName(url, contentDisposition, mimeType)
                .let { if (it == "downloadfile.bin" || it.isBlank()) "download_${System.currentTimeMillis()}" else it }
            val safeMime = mimeType ?: "application/octet-stream"
            val jsEscape = { s: String ->
                s.replace("\\", "\\\\").replace("'", "\\'").replace("\n", "\\n").replace("\r", "\\r")
            }
            evaluateJavascript(
                """
                (function() {
                    var xhr = new XMLHttpRequest();
                    xhr.open('GET', '${jsEscape(url)}', true);
                    xhr.responseType = 'blob';
                    xhr.onload = function() {
                        if (!xhr.response || xhr.response.size > $MAX_IN_MEMORY_DOWNLOAD_BYTES) {
                            _blobDownloader.onBlobError('${jsEscape(blobDownloadToken)}', 'too_large');
                            return;
                        }
                        var reader = new FileReader();
                        reader.onloadend = function() {
                            var base64 = reader.result.split(',')[1] || '';
                            _blobDownloader.onBlobData('${jsEscape(blobDownloadToken)}', base64, '${jsEscape(safeMime)}', '${jsEscape(guessedName)}');
                        };
                        reader.readAsDataURL(xhr.response);
                    };
                    xhr.onerror = function() {
                        _blobDownloader.onBlobError('${jsEscape(blobDownloadToken)}', 'read_failed');
                    };
                    xhr.send();
                })();
            """.trimIndent(), null
            )
            return@setDownloadListener
        }

        // data: URL 直接解码保存
        if (url.startsWith("data:")) {
            downloadScope.launch(Dispatchers.IO) {
                try {
                    val guessedName = URLUtil.guessFileName("data:", contentDisposition, mimeType)
                    val commaIdx = url.indexOf(',')
                    if (commaIdx > 0) {
                        val metadata = url.substring(0, commaIdx)
                        val data = if (metadata.contains(";base64", ignoreCase = true)) {
                            val encodedLength = url.length.toLong() - commaIdx - 1L
                            if (encodedLength > maxBase64EncodedLength()) {
                                showSnack(context.getString(R.string.web_large))
                                return@launch
                            }
                            Base64.decode(url.substring(commaIdx + 1), Base64.DEFAULT)
                        } else {
                            decodePercentEncodedDataUrl(
                                value = url,
                                maxBytes = MAX_IN_MEMORY_DOWNLOAD_BYTES,
                                startIndex = commaIdx + 1
                            ) ?: run {
                                showSnack(context.getString(R.string.web_large))
                                return@launch
                            }
                        }
                        showSnack(context.wikiSaveMessage(guessedName, data))
                    }
                } catch (_: Exception) {
                    showSnack(context.getString(R.string.web_read_failed))
                }
            }
            return@setDownloadListener
        }

        try {
            val fileName = URLUtil.guessFileName(url, contentDisposition, mimeType)
            val saveDir = ensureWikiSaveDirectory()
            val outputFile = File(saveDir, fileName)
            val downloadId = context.enqueueDownload(
                url = url,
                dir = saveDir,
                fileName = fileName,
                description = context.getString(R.string.web_downloading),
                headers = buildMap {
                    CookieManager.getInstance().getCookie(url)?.let { put("Cookie", it) }
                    userAgent?.let { put("User-Agent", it) }
                },
                mimeType = mimeType ?: "application/octet-stream"
            )
            if (isApkDownload(fileName, mimeType)) {
                pendingApkDownloads[downloadId] = PendingApkDownload(outputFile, fileName)
            }
            showSnack(context.getString(R.string.web_queued, fileName))
        } catch (e: Exception) {
            showSnack(context.wikiDownloadFailure(e))
        }
    }
}

private fun isApkDownload(fileName: String, mimeType: String?): Boolean {
    return fileName.endsWith(".apk", ignoreCase = true) ||
        mimeType.equals("application/vnd.android.package-archive", ignoreCase = true)
}
