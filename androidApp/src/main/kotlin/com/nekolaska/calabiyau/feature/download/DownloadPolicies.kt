package com.nekolaska.calabiyau.feature.download

import data.DownloadRecord
import data.ResourceDownloadBatchFailure
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal const val RESUME_RECORD_SAVE_WARNING =
    "无法保存恢复记录，本次下载仍会继续；关闭应用后不能继续原任务"
internal const val RESUME_RECORD_CLEAR_WARNING = "文件已保存，但无法清除恢复记录"
internal const val PARTIAL_DOWNLOAD_STATUS = "partial"

/** The error snackbar replaces whatever is showing, so the warning has to travel with it. */
internal fun downloadFailureMessage(warnings: List<String>, detail: String, savedCount: Int = 0): String {
    val failure = if (savedCount > 0) "已保存 $savedCount 个文件，下载未全部完成：$detail" else "下载失败: $detail"
    return if (warnings.isEmpty()) failure else (warnings.distinct() + failure).joinToString("\n")
}

internal data class CategoryFileBatch(
    val category: String,
    val files: List<Pair<String, String>>
)

internal data class CategoryFileResolution(
    val batches: List<CategoryFileBatch>,
    val failures: List<String>,
    val firstFailure: Exception? = null
)

internal data class ResourceDownloadResult(
    val completedFiles: List<File>,
    val failure: Exception? = null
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
        val missing = if (e.missingCount > 0) "（其中 ${e.missingCount} 个源文件已不存在）" else ""
        ResourceDownloadResult(e.completedFiles, IOException("${e.failedCount} 个文件下载失败$missing", e))
    } catch (e: Exception) {
        ResourceDownloadResult(emptyList(), e)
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
    warn: (String) -> Unit
): Boolean {
    suspend fun writeRecord(value: String?, warning: String): Boolean {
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

    writeRecord(request.encode(), RESUME_RECORD_SAVE_WARNING)
    currentCoroutineContext().ensureActive()
    download(request)
    currentCoroutineContext().ensureActive()
    return writeRecord(null, RESUME_RECORD_CLEAR_WARNING)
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
    val failures = mutableListOf<String>()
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
                failures += "${categoryDisplayName(category)}: ${e.message ?: e::class.simpleName.orEmpty()}"
                continue
            }
        }
        val unique = files.distinctBy { it.second }
        if (unique.isNotEmpty()) batches += CategoryFileBatch(category, unique)
    }
    return CategoryFileResolution(batches, failures, firstFailure)
}

internal suspend fun downloadResolvedCategories(
    resolved: CategoryFileResolution,
    onCompleted: suspend (List<File>) -> Unit,
    onProgress: (category: String, current: Int, total: Int, name: String) -> Unit,
    download: suspend (CategoryFileBatch, (Int, Int, String) -> Unit) -> List<File>
): ResourceDownloadResult {
    val totalFiles = resolved.batches.sumOf { it.files.size }
    val completed = linkedSetOf<File>()
    val downloadFailures = mutableListOf<String>()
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
            downloadFailures += "${categoryDisplayName(batch.category)}: ${error.message ?: error::class.simpleName}"
        }
    }

    val failure = if (downloadFailures.isNotEmpty() || resolved.failures.isNotEmpty()) {
        IOException(
            incompleteDownloadMessage(downloadFailures.joinToString("; "), resolved.failures),
            firstFailure ?: resolved.firstFailure
        )
    } else null
    return ResourceDownloadResult(completed.toList(), failure)
}

internal fun incompleteDownloadMessage(downloadError: String?, fetchFailures: List<String>): String {
    val fetchSummary = fetchFailures.takeIf { it.isNotEmpty() }
        ?.let { "${it.size} 个分类获取失败: ${it.joinToString("; ")}" }
    return listOfNotNull(downloadError?.takeIf { it.isNotBlank() }, fetchSummary)
        .joinToString("；")
        .ifBlank { "下载未完成" }
}
