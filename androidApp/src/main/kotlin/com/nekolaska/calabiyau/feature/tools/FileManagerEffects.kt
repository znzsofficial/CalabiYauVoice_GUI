package com.nekolaska.calabiyau.feature.tools

import android.content.Context
import android.system.ErrnoException
import android.system.OsConstants
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.nekolaska.calabiyau.R
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class ApkFileInfo(
    val versionName: String?,
    val versionCode: Long?
)

@Composable
internal fun fileManagerEffects(
    state: FileManagerState,
    onDirectoryPicked: ((File) -> Unit)?,
    onFilesPicked: ((List<File>) -> Unit)?,
    showSnack: (String) -> Unit
): (FileOperation?) -> Unit {
    val context = LocalContext.current
    val strings = LocalResources.current
    val scope = rememberCoroutineScope()
    val active by rememberUpdatedState(state)
    val pickDirectory by rememberUpdatedState(onDirectoryPicked)
    val pickFiles by rememberUpdatedState(onFilesPicked)
    val read = state.request
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { state.refresh() }
    LaunchedEffect(state, read) {
        try {
            val snapshot = withContext(Dispatchers.IO) {
                val entries = readManagedDirectory(state.root, read.directory, ::isAndroidFileLink)
                DirectorySnapshot(entries, entries.associate { entry ->
                    val apk = if (!entry.directory && entry.file.isApkFile()) readApkFileInfo(context, entry.file) else null
                    entry.file.absolutePath to fileMetaText(strings, entry, apk)
                })
            }
            state.loaded(read, snapshot)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            currentCoroutineContext().ensureActive()
            state.failed(read, fileOperationFailureMessage(strings.getString(R.string.ui_could_not_read_files), e, strings))
        }
    }

    return { operation ->
        if (operation != null && active === state) scope.launch {
            val result = try {
                withContext(Dispatchers.IO) { operation.execute(state.root, ::isAndroidFileLink) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                currentCoroutineContext().ensureActive()
                if (active !== state) return@launch
                val message = when (operation) {
                    is FileOperation.PickFiles -> fileOperationFailureMessage(strings.getString(R.string.ui_selected_file_unavailable), e, strings)
                    is FileOperation.PickDirectory -> fileOperationFailureMessage(strings.getString(R.string.ui_folder_error), e, strings)
                    is FileOperation.Rename -> fileMutationFailureMessage(strings, strings.getString(R.string.ui_rename_failed), e)
                    is FileOperation.Delete -> fileMutationFailureMessage(strings, strings.getString(R.string.ui_deletion_incomplete), e)
                }
                if (state.finish(operation, message) && operation !is FileOperation.Rename) showSnack(message)
                return@launch
            }
            if (active !== state || !state.finish(operation)) return@launch
            when (result) {
                is FileResult.Directory -> pickDirectory?.invoke(result.directory)
                is FileResult.Files -> pickFiles?.invoke(result.files)
                FileResult.Renamed -> showSnack(strings.getString(R.string.ui_renamed))
                is FileResult.Deleted -> showSnack(when {
                    result.batch -> buildString {
                        append(strings.getString(R.string.ui_items_deleted, result.count))
                        if (result.failures > 0) append(strings.getString(R.string.ui_failed_count, result.failures))
                    }
                    result.failures == 0 -> strings.getString(R.string.ui_deleted)
                    else -> strings.getString(R.string.ui_deletion_incomplete_check_the_file_list_and)
                })
            }
        }
    }
}

private fun fileMutationFailureMessage(strings: android.content.res.Resources, fallback: String, error: Exception): String {
    val errno = error.fileErrno()
    Log.w("FileManager", "$fallback (${error.javaClass.simpleName}${errno?.let { ", errno=$it" }.orEmpty()})")
    return fileOperationFailureMessage(fallback, error, strings)
}

private fun Exception.fileErrno(): Int? = generateSequence<Throwable>(this) { it.cause }
    .take(16).filterIsInstance<ErrnoException>().firstOrNull()?.errno

/** Only app-defined reasons and known system codes may be displayed or copied. */
internal fun fileFailureLabel(error: Exception): Int? = when (error) {
    is FileOperationFailure -> error.label
    is InvalidFileSelection -> error.label
    is SecurityException -> R.string.ui_error_permission
    else -> when (error.fileErrno()) {
        OsConstants.EACCES, OsConstants.EPERM -> R.string.ui_error_permission
        OsConstants.ENOSPC -> R.string.ui_error_space
        OsConstants.EROFS -> R.string.ui_error_readonly
        else -> null
    }
}

private fun fileOperationFailureMessage(fallback: String, error: Exception, strings: android.content.res.Resources): String {
    val label = fileFailureLabel(error) ?: return fallback
    return when (label) {
        R.string.ui_error_permission, R.string.ui_error_space, R.string.ui_error_readonly -> strings.getString(label, fallback)
        else -> strings.getString(label)
    }
}

internal fun File.isApkFile(): Boolean = extension.equals("apk", ignoreCase = true)

private fun fileMetaText(strings: android.content.res.Resources, entry: ManagedFileEntry, apkInfo: ApkFileInfo? = null): String {
    val file = entry.file
    return buildString {
        if (entry.directory) {
            append(entry.childCount?.let { strings.getString(R.string.ui_item_count, it) } ?: strings.getString(R.string.ui_unreadable))
        } else {
            append(formatFileSize(entry.size))
            if (file.isApkFile()) {
                append(strings.getString(R.string.ui_apk_type))
                apkInfo?.versionName?.takeIf { it.isNotBlank() }?.let { versionName ->
                    append(" v")
                    append(versionName.removePrefix("v").removePrefix("V"))
                }
                apkInfo?.versionCode?.let { versionCode ->
                    append(" ($versionCode)")
                }
            }
        }
        append(", ")
        append(formatDateTime(entry.modified))
    }
}

@Suppress("DEPRECATION")
private fun readApkFileInfo(context: Context, file: File): ApkFileInfo? {
    return runCatching {
        val info = context.packageManager.getPackageArchiveInfo(file.absolutePath, 0) ?: return null
        val versionCode = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
            info.longVersionCode
        } else {
            info.versionCode.toLong()
        }
        ApkFileInfo(info.versionName, versionCode)
    }.getOrNull()
}
