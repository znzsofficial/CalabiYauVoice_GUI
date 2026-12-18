package com.nekolaska.calabiyau.feature.tools

import com.nekolaska.calabiyau.R
import android.content.Context
import android.content.Intent
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.system.Os
import android.system.OsConstants
import android.system.ErrnoException
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import com.nekolaska.calabiyau.core.preferences.AppPrefs
import java.io.File
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.log10
import kotlin.math.pow

/** lstat observes the link itself; File.isDirectory follows it and canonical-path heuristics are not sufficient. */
internal fun isAndroidFileLink(file: File): Boolean = try {
    OsConstants.S_ISLNK(Os.lstat(file.absolutePath).st_mode)
} catch (e: ErrnoException) {
    if (e.errno == OsConstants.ENOENT) false else throw e
}

fun formatFileSize(bytes: Long): String {
    if (bytes <= 0) return "0 B"
    val units = arrayOf("B", "KB", "MB", "GB")
    val digitGroups = (log10(bytes.toDouble()) / log10(1024.0)).toInt()
    val idx = digitGroups.coerceIn(0, units.size - 1)
    // Locale.US keeps "1.5 MB" consistent regardless of device decimal separator.
    return DecimalFormat("#,##0.#", DecimalFormatSymbols(Locale.US))
        .format(bytes / 1024.0.pow(idx.toDouble())) + " " + units[idx]
}

fun formatDateTime(timestamp: Long): String {
    if (timestamp <= 0) return ""
    return SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.getDefault()).format(Date(timestamp))
}

fun getMimeType(file: File): String {
    val ext = MimeTypeMap.getFileExtensionFromUrl(file.name)
    if (ext.equals("apk", ignoreCase = true)) return "application/vnd.android.package-archive"
    return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
}

fun getFileUri(context: Context, file: File): Uri {
    return try {
        FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
    } catch (_: Exception) {
        Uri.fromFile(file)
    }
}

fun openFile(context: Context, file: File, onError: (String) -> Unit) {
    try {
        val uri = getFileUri(context, file)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, getMimeType(file))
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    } catch (_: Exception) {
        onError(context.getString(R.string.media_cannot_open_file))
    }
}

fun openDirectory(context: Context, directory: File, onError: (String) -> Unit) {
    try {
        val uri = getFileUri(context, directory)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, DocumentsContract.Document.MIME_TYPE_DIR)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    } catch (_: Exception) {
        onError(context.getString(R.string.media_cannot_open_folder))
    }
}

fun shareFile(context: Context, file: File, onError: (String) -> Unit) {
    try {
        val uri = getFileUri(context, file)
        val intent = Intent.createChooser(
            Intent(Intent.ACTION_SEND).apply {
                type = getMimeType(file)
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            },
            null
        )
        context.startActivity(intent)
    } catch (_: Exception) {
        onError(context.getString(R.string.media_sharing_failed))
    }
}

fun shareFiles(context: Context, fileList: List<File>, onError: (String) -> Unit) {
    if (fileList.isEmpty()) return
    if (fileList.size == 1) {
        shareFile(context, fileList.first(), onError)
        return
    }
    try {
        val uris = ArrayList<Uri>()
        for (file in fileList) {
            uris.add(getFileUri(context, file))
        }
        val intent = Intent.createChooser(
            Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                type = "*/*"
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            },
            null
        )
        context.startActivity(intent)
    } catch (_: Exception) {
        onError(context.getString(R.string.media_sharing_failed))
    }
}

fun scanMediaLibrary(context: Context, files: List<File>) {
    checkToolCancellation()
    val targets = files.filter { it.exists() && it.isFile }
    if (targets.isEmpty()) return
    checkToolCancellation()
    MediaScannerConnection.scanFile(
        context,
        targets.map { it.absolutePath }.toTypedArray(),
        null,
        null
    )
}

fun resolveOutputDirectory(basePath: String = AppPrefs.toolsOutputPath, child: String? = null): File {
    val base = File(basePath)
    if (!base.exists()) base.mkdirs()
    if (child.isNullOrBlank()) return base
    val target = File(base, child)
    if (!target.exists()) target.mkdirs()
    return target
}

fun getPathFromUri(uri: Uri): String? {
    if (uri.authority !in LOCAL_TREE_AUTHORITIES) return null
    val docId = try {
        DocumentsContract.getTreeDocumentId(uri)
    } catch (_: Exception) {
        return null
    }

    if (docId.startsWith("raw:")) return docId.removePrefix("raw:").takeIf { it.isNotBlank() }

    val separator = docId.indexOf(':')
    if (separator <= 0) return null
    val volume = docId.substring(0, separator)
    val relativePath = docId.substring(separator + 1).trimStart('/')
    if (!volume.equals("primary", ignoreCase = true) && !volume.matches(Regex("[A-Za-z0-9_-]+"))) {
        return null
    }
    return runCatching {
        val root = if (volume.equals("primary", ignoreCase = true)) {
            Environment.getExternalStorageDirectory()
        } else {
            File("/storage", volume)
        }.canonicalFile
        val target = File(root, relativePath).canonicalFile
        target.absolutePath.takeIf {
            target == root || target.path.startsWith(root.path + File.separator)
        }
    }.getOrNull()
}

private val LOCAL_TREE_AUTHORITIES = setOf(
    "com.android.externalstorage.documents",
    "com.android.providers.downloads.documents"
)

fun getWritablePathFromTreeUri(uri: Uri): String? {
    val path = getPathFromUri(uri) ?: return null
    val directory = runCatching { File(path).canonicalFile }.getOrNull() ?: return null
    if ((!directory.exists() && !directory.mkdirs()) || !directory.isDirectory) return null

    val probe = File(directory, ".calabiyau_write_probe_${System.nanoTime()}")
    return runCatching {
        probe.outputStream().use { }
        if (!probe.delete()) return@runCatching null
        directory.absolutePath
    }.getOrNull()
}

fun Context.queryDisplayName(uri: Uri): String? {
    return contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
        ?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }
}

fun Context.readTextFromUri(uri: Uri): String? {
    return contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
}
