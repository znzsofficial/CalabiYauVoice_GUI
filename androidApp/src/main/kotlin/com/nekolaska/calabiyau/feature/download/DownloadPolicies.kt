package com.nekolaska.calabiyau.feature.download

import com.nekolaska.calabiyau.R
import android.system.ErrnoException
import android.system.OsConstants
import data.DownloadRecord
import data.ResourceDownloadBatchFailure
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal const val PARTIAL_DOWNLOAD_STATUS = "partial"

internal fun Throwable.downloadStorageHint(): Int? =
    generateSequence(this) { it.cause }.take(16).firstNotNullOfOrNull { cause ->
        when (cause) {
            is SecurityException -> R.string.transfer_denied
            is ErrnoException -> when (cause.errno) {
                OsConstants.EACCES, OsConstants.EPERM -> R.string.transfer_permission
                OsConstants.ENOSPC -> R.string.transfer_space
                OsConstants.EROFS -> R.string.transfer_readonly
                else -> null
            }
            is IOException -> when {
                cause.message == "另一进程正在下载到此目录" -> R.string.transfer_busy
                cause.message?.startsWith("Could not create download directory: ") == true -> R.string.transfer_create
                cause.message?.startsWith("Could not list download directory: ") == true -> R.string.transfer_read
                cause.message?.startsWith("Download target is not a directory: ") == true -> R.string.transfer_folder
                else -> null
            }
            else -> null
        }
    }

internal data class CategoryFileBatch(
    val category: String,
    val files: List<Pair<String, String>>
)

internal data class CategoryFileResolution(
    val batches: List<CategoryFileBatch>,
    val failedCategories: List<String>,
    val firstFailure: Exception? = null
)

internal data class ResourceDownloadResult(
    val completedFiles: List<File>,
    val failure: Exception? = null,
    val details: List<DownloadIssue> = emptyList()
) {
    fun toRecord(name: String, saveDir: File, timestamp: Long): DownloadRecord = DownloadRecord(
        name = name,
        fileCount = completedFiles.size,
        timestamp = timestamp,
        status = when {
            failure == null -> "success"
            completedFiles.isEmpty() -> "error"
            else -> PARTIAL_DOWNLOAD_STATUS
        },
        savePath = saveDir.absolutePath
    )
}

/** Only the scheduler can confirm which paths passed the manifest checks. */
internal suspend fun collectCompletedDownloads(
    onCompleted: suspend (List<File>) -> Unit,
    download: suspend () -> List<File>
): ResourceDownloadResult {
    val result = try {
        ResourceDownloadResult(download())
    } catch (e: CancellationException) {
        throw e
    } catch (e: ResourceDownloadBatchFailure) {
        ResourceDownloadResult(
            e.completedFiles, e,
            buildList {
                add(DownloadIssue.Files(e.failedCount, e.missingCount))
                e.downloadStorageHint()?.let { add(DownloadIssue.Reason(it)) }
            }
        )
    } catch (e: Exception) {
        ResourceDownloadResult(emptyList(), e, listOfNotNull(e.downloadStorageHint()?.let { DownloadIssue.Reason(it) }))
    }
    currentCoroutineContext().ensureActive()
    if (result.completedFiles.isNotEmpty()) onCompleted(result.completedFiles)
    return result
}

/** Resume bookkeeping is optional. It must not reject a download or turn finished files into a failure. */
internal suspend fun runResourceDownload(
    request: ResourceDownloadRequest,
    persist: suspend (String?) -> Boolean,
    download: suspend (ResourceDownloadRequest) -> Unit,
    warn: (ResumeWarning) -> Unit
): Boolean {
    suspend fun writeRecord(value: String?, warning: ResumeWarning): Boolean {
        val written = try {
            persist(value)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }
        if (!written) warn(warning)
        return written
    }

    writeRecord(request.encode(), ResumeWarning.SAVE)
    currentCoroutineContext().ensureActive()
    download(request)
    currentCoroutineContext().ensureActive()
    return writeRecord(null, ResumeWarning.CLEAR)
}

internal fun categoryDisplayName(category: String): String =
    category.removePrefix("Category:").removePrefix("分类:")

/**
 * A failed category query is not an empty category. Successful queries stay downloadable.
 * Cancellation is never converted into a category failure.
 */
internal suspend fun resolveCategoryDownloads(
    categories: List<String>,
    manualSelectionMap: Map<String, List<Pair<String, String>>>,
    fetch: suspend (String) -> List<Pair<String, String>>
): CategoryFileResolution {
    val batches = mutableListOf<CategoryFileBatch>()
    val failedCategories = mutableListOf<String>()
    var firstFailure: Exception? = null
    for (category in categories.distinct()) {
        currentCoroutineContext().ensureActive()
        val files = if (category in manualSelectionMap) {
            manualSelectionMap.getValue(category)
        } else {
            try {
                fetch(category)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (firstFailure == null) firstFailure = e
                failedCategories += categoryDisplayName(category)
                continue
            }
        }
        val unique = files.distinctBy { it.second }
        if (unique.isNotEmpty()) batches += CategoryFileBatch(category, unique)
    }
    return CategoryFileResolution(batches, failedCategories, firstFailure)
}

internal suspend fun downloadResolvedCategories(
    resolved: CategoryFileResolution,
    onCompleted: suspend (List<File>) -> Unit,
    onProgress: (category: String, current: Int, total: Int, name: String) -> Unit,
    download: suspend (CategoryFileBatch, (Int, Int, String) -> Unit) -> List<File>
): ResourceDownloadResult {
    val totalFiles = resolved.batches.sumOf { it.files.size }
    val completed = linkedSetOf<File>()
    val details = mutableListOf<DownloadIssue>()
    var firstFailure: Exception? = null
    var completedInPriorBatches = 0

    for (batch in resolved.batches) {
        currentCoroutineContext().ensureActive()
        val offset = completedInPriorBatches
        val result = collectCompletedDownloads(onCompleted) {
            download(batch) { current, _, name -> onProgress(batch.category, offset + current, totalFiles, name) }
        }
        completed += result.completedFiles
        completedInPriorBatches += result.completedFiles.size
        result.failure?.let { error ->
            if (firstFailure == null) firstFailure = error
            val name = categoryDisplayName(batch.category)
            val issues = result.details.ifEmpty { listOf(DownloadIssue.Reason(R.string.ui_download_failed)) }
            details += issues.map { DownloadIssue.InCategory(name, it) }
        }
    }

    if (resolved.failedCategories.isNotEmpty()) {
        details += DownloadIssue.Categories(resolved.failedCategories.size)
    }
    return ResourceDownloadResult(completed.toList(), firstFailure ?: resolved.firstFailure, details)
}
