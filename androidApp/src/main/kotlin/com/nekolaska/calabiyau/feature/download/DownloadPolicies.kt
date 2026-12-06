package com.nekolaska.calabiyau.feature.download

import android.system.ErrnoException
import android.system.OsConstants
import data.DownloadRecord
import data.ResourceDownloadBatchFailure
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal const val RESUME_RECORD_SAVE_WARNING =
    "无法保存恢复记录，本次下载仍会继续；重启后可能无法继续原任务"
internal const val RESUME_RECORD_CLEAR_WARNING = "下载任务已结束，但无法确认恢复记录已清除"
internal const val PARTIAL_DOWNLOAD_STATUS = "partial"

/** The error snackbar replaces whatever is showing, so the warning has to travel with it. */
internal fun downloadFailureMessage(warnings: List<String>, detail: String?, savedCount: Int = 0): String {
    val failure = when {
        savedCount > 0 && !detail.isNullOrBlank() -> "已保存 $savedCount 个文件，下载未全部完成：$detail"
        savedCount > 0 -> "已保存 $savedCount 个文件，下载未全部完成"
        !detail.isNullOrBlank() -> "下载失败: $detail"
        else -> "下载失败"
    }
    return if (warnings.isEmpty()) failure else (warnings.distinct() + failure).joinToString("\n")
}

internal fun Throwable.downloadStorageHint(): String? =
    generateSequence(this) { it.cause }.take(16).firstNotNullOfOrNull { cause ->
        when (cause) {
            is SecurityException -> "权限不足"
            is ErrnoException -> when (cause.errno) {
                OsConstants.EACCES, OsConstants.EPERM -> "没有存储访问权限"
                OsConstants.ENOSPC -> "存储空间不足"
                OsConstants.EROFS -> "保存目录只读"
                else -> null
            }
            is IOException -> when {
                cause.message == "另一进程正在下载到此目录" -> "另一进程正在下载到此目录"
                cause.message?.startsWith("Could not create download directory: ") == true -> "无法创建保存目录"
                cause.message?.startsWith("Could not list download directory: ") == true -> "无法读取保存目录"
                cause.message?.startsWith("Download target is not a directory: ") == true -> "保存位置不是目录"
                else -> null
            }
            else -> null
        }
    }

private val wikiReadStatus = Regex("HTTP [1-5][0-9]{2}")
private val wikiReadCooldown = Regex("Wiki (?:暂时限制访问|暂未恢复)，请稍后重试（[0-9]+ 秒）")
private val voiceScanIncomplete = Regex("有 [0-9]+ 个角色的台词未能读取，可重试搜索。")
private val safeWikiReadReasons = setOf(
    "Wiki API 返回错误", "Wiki 返回了 HTML", "Wiki 响应不是有效的 JSON 对象", "Wiki 响应缺少公开查询结果",
    "Wiki 暂时无法核实文件，请稍后重试", "Wiki 文件查询返回了无效的分页标记",
    "Wiki 分页结果的新旧状态不一致，部分文件未查完", "Wiki 未返回有效的文件列表",
    "Wiki 返回的角色目录不完整", "Wiki 未找到此角色的语音页", "语音页未解析到台词",
    "无效的语音文件名", "Wiki 未找到此语音文件", "无法取得语音文件地址",
    "Wiki 正在冷却，已保留部分搜索结果。请稍后重试。", "Wiki 暂时不可用，已停止继续查询。请稍后重试。",
    "查询已中断，请重试", "搜索已中断，请重试", "读取已中断，请重试"
)

/** Copy only app-defined reasons or a status, since transport exceptions can include URLs and paths. */
internal fun wikiReadFailureDetails(message: String): String {
    val reason = message.removePrefix("搜索失败: ").removePrefix("分类扫描失败：").substringBefore('；').trim()
    return reason.takeIf {
        it in safeWikiReadReasons || wikiReadStatus.matches(it) || wikiReadCooldown.matches(it) || voiceScanIncomplete.matches(it)
    }.orEmpty()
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
    val failure: Exception? = null,
    val failureSummary: String? = null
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
        val summary = "${e.failedCount} 个文件下载失败$missing"
        ResourceDownloadResult(
            e.completedFiles, IOException(summary, e),
            listOfNotNull(summary, e.downloadStorageHint()).joinToString("；")
        )
    } catch (e: Exception) {
        ResourceDownloadResult(emptyList(), e, e.downloadStorageHint())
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
    val failureSummaries = mutableListOf<String>()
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
            downloadFailures += "$name: ${error.message ?: error::class.simpleName}"
            failureSummaries += "$name：${result.failureSummary ?: "未能下载"}"
        }
    }

    val failure = if (downloadFailures.isNotEmpty() || resolved.failures.isNotEmpty()) {
        IOException(
            incompleteDownloadMessage(downloadFailures.joinToString("; "), resolved.failures),
            firstFailure ?: resolved.firstFailure
        )
    } else null
    if (resolved.failures.isNotEmpty()) failureSummaries += "${resolved.failures.size} 个分类获取失败"
    return ResourceDownloadResult(completed.toList(), failure, failureSummaries.joinToString("；").ifBlank { null })
}

internal fun incompleteDownloadMessage(downloadError: String?, fetchFailures: List<String>): String {
    val fetchSummary = fetchFailures.takeIf { it.isNotEmpty() }
        ?.let { "${it.size} 个分类获取失败: ${it.joinToString("; ")}" }
    return listOfNotNull(downloadError?.takeIf { it.isNotBlank() }, fetchSummary)
        .joinToString("；")
        .ifBlank { "下载未完成" }
}
