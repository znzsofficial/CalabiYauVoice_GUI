package com.nekolaska.calabiyau.feature.download

import com.nekolaska.calabiyau.core.usage.Outcome
import com.nekolaska.calabiyau.core.usage.UsageFeature
import com.nekolaska.calabiyau.core.usage.UsageStats

import android.app.Application
import android.media.MediaScannerConnection
import android.webkit.MimeTypeMap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.nekolaska.calabiyau.NotificationHelper
import com.nekolaska.calabiyau.core.preferences.AppPrefs
import com.nekolaska.calabiyau.core.network.NetworkMonitor
import com.nekolaska.calabiyau.core.wiki.WikiEngine
import data.DownloadRecord
import data.sanitizeFileName
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File

/** Android 端下载记录持久化辅助 */
private object DownloadRecordStore {
    fun loadAll(): List<DownloadRecord> =
        DownloadRecord.decodeFromJson(AppPrefs.downloadHistoryJson)

    fun saveAll(records: List<DownloadRecord>) {
        AppPrefs.downloadHistoryJson = DownloadRecord.encodeToJson(records)
    }
}

/**
 * 下载 & 历史 & 收藏相关状态。
 * 需要 Application 上下文用于 MediaScanner。
 */
class DownloadViewModel(application: Application) : AndroidViewModel(application) {
    private companion object {
        const val MEDIA_SCAN_BATCH_SIZE = 128
    }

    private class DownloadTarget(val name: String, val directory: File)

    // ========== 网络状态 ==========
    val isNetworkAvailable: StateFlow<Boolean> = NetworkMonitor
        .observeNetworkState(application)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    /** 一次性错误事件 */
    private val _errorEvent = MutableSharedFlow<ResourceDownloadFailure>(extraBufferCapacity = 1)
    val errorEvent = _errorEvent.asSharedFlow()
    private val _noticeEvent = MutableSharedFlow<String>(extraBufferCapacity = 2)
    val noticeEvent = _noticeEvent.asSharedFlow()
    private val _recoverableRequest = MutableStateFlow(ResourceDownloadRequest.restore(AppPrefs.pendingResourceDownload))
    val recoverableRequest = _recoverableRequest.asStateFlow()
    private var downloadJob: Job? = null

    // ========== 下载状态 ==========
    private val _isDownloading = MutableStateFlow(false)
    val isDownloading: StateFlow<Boolean> = _isDownloading.asStateFlow()

    private val _downloadProgress = MutableStateFlow(0f)
    val downloadProgress: StateFlow<Float> = _downloadProgress.asStateFlow()

    private val _downloadStatusText = MutableStateFlow("")
    val downloadStatusText: StateFlow<String> = _downloadStatusText.asStateFlow()

    private val _logs = MutableStateFlow<List<String>>(emptyList())
    val logs: StateFlow<List<String>> = _logs.asStateFlow()

    // ========== 下载历史 ==========
    private val _downloadHistory = MutableStateFlow(DownloadRecordStore.loadAll())
    val downloadHistory: StateFlow<List<DownloadRecord>> = _downloadHistory.asStateFlow()

    // ========== 收藏 ==========
    private val _favorites = MutableStateFlow(AppPrefs.favoriteCharacters)
    val favorites: StateFlow<Set<String>> = _favorites.asStateFlow()

    fun toggleFavorite(name: String) {
        AppPrefs.toggleFavorite(name)
        _favorites.value = AppPrefs.favoriteCharacters
    }

    fun clearDownloadHistory() {
        _downloadHistory.value = emptyList()
        DownloadRecordStore.saveAll(emptyList())
    }

    fun addLog(msg: String) {
        _logs.update { (it + msg).takeLast(1000) }
    }

    private fun addDownloadRecord(record: DownloadRecord) {
        val list = _downloadHistory.value.toMutableList()
        list.add(0, record)
        if (list.size > 100) list.subList(100, list.size).clear()
        _downloadHistory.value = list
        DownloadRecordStore.saveAll(list)

        // 发送通知
        if (record.status == "success") {
            UsageStats.result(UsageFeature.DOWNLOAD, Outcome.OK)
            NotificationHelper.notifyDownloadComplete(
                context = getApplication(),
                title = record.name,
                fileCount = record.fileCount,
                savePath = record.savePath
            )
        } else if (record.status == "error") {
            NotificationHelper.notifyDownloadError(
                context = getApplication(),
                message = record.name
            )
        }
    }

    /**
     * 启动下载。由 UI 层从 SearchViewModel / PortraitViewModel 收集数据后构造 [DownloadTask] 传入。
     */
    fun startDownload(task: DownloadTask) {
        startRequest(ResourceDownloadRequest.snapshot(task, AppPrefs.savePath, AppPrefs.maxConcurrency))
    }

    fun retryDownload(request: ResourceDownloadRequest? = _recoverableRequest.value) {
        request?.let(::startRequest)
    }

    fun cancelDownload() { downloadJob?.cancel() }

    fun discardRecoverableDownload() {
        if (_isDownloading.value) return
        _isDownloading.value = true
        _downloadStatusText.value = "清除任务记录..."
        viewModelScope.launch {
            try {
                if (withContext(Dispatchers.IO) { AppPrefs.persistResourceDownload(null) }) _recoverableRequest.value = null
            } finally { _isDownloading.value = false; _downloadStatusText.value = "" }
        }
    }

    private fun startRequest(request: ResourceDownloadRequest) {
        if (_isDownloading.value) return
        val target = downloadTarget(request)
        _isDownloading.value = true // Claim synchronously, before launch, to reject double taps.
        _recoverableRequest.value = request
        _downloadProgress.value = 0f
        _downloadStatusText.value = "准备下载..."
        downloadJob = viewModelScope.launch {
            val warnings = mutableListOf<String>()
            var result: ResourceDownloadResult? = null
            try {
                runResourceDownload(
                    request,
                    persist = { value -> withContext(Dispatchers.IO) { AppPrefs.persistResourceDownload(value) } },
                    download = { active ->
                        val downloaded = when (val task = active.task) {
                            is DownloadTask.Portrait -> downloadPortrait(task, target.directory, active.maxConcurrency)
                            is DownloadTask.FileSearch -> downloadFileSearch(task.files, target.directory, active.maxConcurrency)
                            is DownloadTask.ExactFiles -> downloadFileSearch(task.files, target.directory, active.maxConcurrency, exactNames = true)
                            is DownloadTask.Category -> downloadCategory(task, target.directory, active.maxConcurrency)
                        }
                        result = downloaded
                        downloaded.failure?.let { throw it }
                        // A failed journal cleanup does not make a completed download resumable in this session.
                        _recoverableRequest.value = null
                        if (downloaded.completedFiles.isNotEmpty()) {
                            addLog("下载完成！共 ${downloaded.completedFiles.size} 个文件，保存至: ${target.directory.absolutePath}")
                            recordDownload(target, downloaded)
                        }
                    },
                    warn = { message ->
                        warnings += message
                        addLog(message)
                        _noticeEvent.tryEmit(message)
                    }
                )
            } catch (e: CancellationException) {
                if (_recoverableRequest.value != null) addLog("下载已取消；已完成文件保留，可继续原任务")
                throw e
            } catch (e: Exception) {
                currentCoroutineContext().ensureActive()
                val detail = e.message?.takeIf { it.isNotBlank() } ?: e::class.simpleName.orEmpty()
                val transportFailure = generateSequence<Throwable>(e) { it.cause }.take(16).any {
                    it is java.net.SocketException || it is java.io.InterruptedIOException || it is java.net.UnknownHostException
                }
                UsageStats.result(UsageFeature.DOWNLOAD, if (transportFailure) Outcome.NETWORK else Outcome.OTHER)
                val failedResult = ResourceDownloadResult(result?.completedFiles.orEmpty(), e)
                val savedCount = failedResult.completedFiles.size
                val summary = result?.failureSummary ?: e.downloadStorageHint()
                val message = downloadFailureMessage(warnings, summary, savedCount)
                _errorEvent.tryEmit(ResourceDownloadFailure(message, request))
                addLog("[错误] ${downloadFailureMessage(warnings, detail, savedCount)}")
                recordDownload(target, failedResult)
            } finally {
                downloadJob = null
                _downloadStatusText.value = ""
                _isDownloading.value = false
            }
        }
    }

    private fun downloadTarget(request: ResourceDownloadRequest): DownloadTarget {
        val baseDir = File(request.savePath)
        return when (val task = request.task) {
            is DownloadTask.Portrait -> DownloadTarget(
                "${task.characterName} / ${task.costume.name}",
                File(File(File(baseDir, "立绘"), sanitizeFileName(task.characterName)), sanitizeFileName(task.costume.name))
            )
            is DownloadTask.FileSearch -> DownloadTarget(FILE_SEARCH_NAME, File(baseDir, FILE_SEARCH_NAME))
            is DownloadTask.ExactFiles -> DownloadTarget("按文件名", File(baseDir, FILE_SEARCH_NAME))
            is DownloadTask.Category -> DownloadTarget(task.group.characterName, File(baseDir, sanitizeFileName(task.group.characterName)))
        }
    }

    private fun recordDownload(target: DownloadTarget, result: ResourceDownloadResult) {
        addDownloadRecord(result.toRecord(target.name, target.directory, System.currentTimeMillis()))
    }

    private suspend fun downloadPortrait(
        task: DownloadTask.Portrait, saveDir: File, maxConcurrency: Int
    ): ResourceDownloadResult {
        val costume = task.costume
        val assets = buildList {
            costume.illustration?.let { add(it) }
            costume.frontPreview?.let { add(it) }
            costume.backPreview?.let { add(it) }
            addAll(costume.extraAssets)
        }
        if (assets.isEmpty()) {
            addLog("当前服装没有可下载的立绘资产")
            return ResourceDownloadResult(emptyList())
        }
        val files = assets.map { it.title to it.url }
        addLog("开始下载 [${task.characterName}/${costume.name}] ${files.size} 个立绘...")
        return downloadFiles(files, saveDir, maxConcurrency)
    }

    private suspend fun downloadFileSearch(
        files: List<Pair<String, String>>, saveDir: File, maxConcurrency: Int, exactNames: Boolean = false
    ): ResourceDownloadResult {
        if (files.isEmpty()) {
            addLog("未选择任何文件")
            return ResourceDownloadResult(emptyList())
        }
        addLog("开始下载 ${files.size} 个文件...")
        return downloadFiles(files, saveDir, maxConcurrency, exactNames)
    }

    private suspend fun downloadFiles(
        files: List<Pair<String, String>>, saveDir: File, maxConcurrency: Int, exactNames: Boolean = false
    ): ResourceDownloadResult = collectCompletedDownloads(::scanMediaFiles) {
        if (exactNames) {
            WikiEngine.downloadExactFiles(files, saveDir, maxConcurrency, ::addLog, ::updateDownloadProgress)
        } else {
            WikiEngine.downloadSpecificFiles(files, saveDir, maxConcurrency, ::addLog, ::updateDownloadProgress)
        }
    }

    private suspend fun downloadCategory(
        task: DownloadTask.Category, charDir: File, maxConcurrency: Int
    ): ResourceDownloadResult {
        val cats = task.checkedCategories
        if (cats.isEmpty()) {
            addLog("请至少勾选一个分类")
            return ResourceDownloadResult(emptyList())
        }
        val resolved = resolveCategoryDownloads(cats, task.manualSelectionMap) { cat ->
            _downloadStatusText.value = "正在读取分类：${categoryDisplayName(cat)}"
            WikiEngine.fetchFilesInCategory(cat, audioOnly = task.voiceOnly)
        }
        resolved.failures.forEach { addLog("[错误] 分类获取失败: $it") }
        if (resolved.batches.isEmpty() && resolved.failures.isEmpty()) {
            addLog("所选分类没有可下载的文件")
        }
        return downloadResolvedCategories(
            resolved,
            onCompleted = ::scanMediaFiles,
            onProgress = { category, current, total, name ->
                updateDownloadProgress(current, total, "${categoryDisplayName(category)}：$name")
            }
        ) { (category, files), progress ->
            val catName = categoryDisplayName(category)
            val saveDir = File(charDir, sanitizeFileName(catName))
            if (category in task.manualSelectionMap) addLog("[$catName] 使用手动选择 (${files.size}项)")
            _downloadStatusText.value = "正在下载分类：$catName"
            addLog("下载分类 [$catName]: ${files.size} 个文件")
            WikiEngine.downloadSpecificFiles(files, saveDir, maxConcurrency, ::addLog, progress)
        }
    }

    private fun updateDownloadProgress(current: Int, total: Int, name: String) {
        _downloadProgress.value = current.toFloat() / total
        _downloadStatusText.value = "[$current/$total] $name"
    }

    private suspend fun scanMediaFiles(files: List<File>) = try {
        withContext(Dispatchers.IO) { notifyMediaScanner(files) }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        addLog("文件已保存，但无法通知系统媒体库：${e.message ?: e::class.simpleName}")
    }

    private suspend fun notifyMediaScanner(files: List<File>) {
        val imageExtensions = setOf("png", "jpg", "jpeg", "gif", "webp", "bmp")
        val app = getApplication<Application>()
        val pathsBatch = ArrayList<String>(MEDIA_SCAN_BATCH_SIZE)
        val mimeTypesBatch = ArrayList<String>(MEDIA_SCAN_BATCH_SIZE)
        var totalScanned = 0

        fun flushBatch() {
            if (pathsBatch.isEmpty()) return
            MediaScannerConnection.scanFile(
                app,
                pathsBatch.toTypedArray(),
                mimeTypesBatch.toTypedArray()
            ) { _, _ -> }
            totalScanned += pathsBatch.size
            pathsBatch.clear()
            mimeTypesBatch.clear()
        }

        for (file in files.asSequence().distinctBy { it.absolutePath }) {
            currentCoroutineContext().ensureActive()
            val extension = file.extension.lowercase()
            if (extension !in imageExtensions || !file.isFile) continue
            pathsBatch += file.absolutePath
            mimeTypesBatch += MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension) ?: "image/*"
            if (pathsBatch.size >= MEDIA_SCAN_BATCH_SIZE) flushBatch()
        }

        flushBatch()
        if (totalScanned > 0) {
            addLog("已通知系统媒体库更新 $totalScanned 张图片")
        }
    }
}
