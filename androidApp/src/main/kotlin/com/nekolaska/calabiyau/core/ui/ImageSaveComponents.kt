package com.nekolaska.calabiyau.core.ui

import androidx.compose.ui.res.stringResource
import com.nekolaska.calabiyau.R
import android.content.Context
import android.webkit.URLUtil
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import com.nekolaska.calabiyau.core.preferences.AppPrefs
import com.nekolaska.calabiyau.core.util.enqueueDownload
import java.io.File

/** Enqueue only: completion is owned by DownloadManager, never reported here as already saved. */
fun enqueueImageSave(context: Context, url: String, showMessage: (String) -> Unit) {
    try {
        require(url.startsWith("https://", true) || url.startsWith("http://", true)) { "不支持的图片地址" }
        val fileName = URLUtil.guessFileName(url, null, null).ifBlank { "image" }
        context.enqueueDownload(url = url, dir = File(AppPrefs.savePath), fileName = fileName, description = context.getString(R.string.core_ui_saving))
        showMessage(context.getString(R.string.core_ui_started, fileName))
    } catch (e: Exception) {
        showMessage(context.getString(R.string.core_ui_failed_save, e.message))
    }
}

@Composable
internal fun ConfirmImageSaveDialog(label: String, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(onDismissRequest = onDismiss, title = { Text(stringResource(R.string.core_ui_save_image)) }, text = { Text(label) },
        confirmButton = { FilledTonalButton(onClick = onConfirm) { Text(stringResource(R.string.core_ui_save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.core_ui_cancel)) } }, shape = AppShapes.sheet)
}
