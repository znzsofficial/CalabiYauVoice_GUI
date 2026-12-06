package viewmodel

import data.CharacterGroup
import data.ExactFileLookupResult
import data.ExactFileStatus
import data.PortraitRepository
import data.ResourceDownloadBatchFailure
import data.SearchMode
import data.WikiEngine
import data.sanitizeFileName
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import portrait.CharacterPortraitCatalog
import portrait.PortraitCostume
import util.BatchAudioConversionException
import util.BitDepthTarget
import util.bitDepthOptionAt
import util.DEFAULT_BIT_DEPTH_INDEX
import util.postProcessDownloadedAudio
import java.io.File
import kotlin.coroutines.cancellation.CancellationException

internal sealed interface FileDialogContent {
    data object Loading : FileDialogContent
    data class Failed(val message: String) : FileDialogContent
    data class Ready(val files: List<Pair<String, String>>, val initialUrls: Set<String>) : FileDialogContent
}

internal data class FileDialogState(
    val requestId: Long,
    val category: String,
    val content: FileDialogContent,
    val filter: String = ""
)

private data class CategorySelection(
    val groups: List<CharacterGroup>,
    val group: CharacterGroup?,
    val categories: List<String>,
    val checkedCategories: List<String>,
    val error: String?,
    val interruptedRefresh: Boolean?
)

internal data class ExactFileSearchState(
    val input: String = "",
    val result: ExactFileLookupResult? = null,
    val selectedNames: Set<String> = emptySet(),
    val refreshError: String? = null
) {
    val foundFiles = result?.entries.orEmpty().mapNotNull { entry ->
        val url = entry.url
        if (entry.status == ExactFileStatus.FOUND && !url.isNullOrBlank()) entry.name to url else null
    }.distinctBy { it.first }
}

internal typealias DownloadBatch = suspend (
    files: List<Pair<String, String>>,
    saveDir: File,
    maxConcurrency: Int,
    onLog: (String) -> Unit,
    onProgress: (Int, Int, String) -> Unit
) -> List<File>

class MainViewModel internal constructor(
    private val scope: CoroutineScope,
    private val loadCategoryFiles: suspend (String, Boolean, Boolean) -> List<Pair<String, String>>,
    private val lookupExactFiles: suspend (String, Boolean) -> ExactFileLookupResult = { input, forceRefresh ->
        WikiEngine.lookupExactFiles(input, forceRefresh)
    },
    private val downloadExactBatch: DownloadBatch = { files, saveDir, concurrency, onLog, onProgress ->
        WikiEngine.downloadExactFiles(files, saveDir, concurrency, onLog, onProgress)
    },
    private val scanCategoryTrees: suspend (List<String>, Boolean) -> List<String> = WikiEngine::scanCategoryTrees,
    private val searchGroups: suspend (String, Boolean, Boolean) -> List<CharacterGroup> = WikiEngine::searchAndGroupCharacters,
    private val searchPortraits: suspend (String, Boolean) -> List<String> = { keyword, force ->
        PortraitRepository.searchCharacters(keyword, forceRefresh = force)
    },
    private val loadPortrait: suspend (String, Boolean) -> CharacterPortraitCatalog = { character, force ->
        PortraitRepository.loadCharacterPortraitCatalog(character, forceRefresh = force)
    },
    initialSavePath: String = util.AppPrefs.savePath,
    private val downloadBatch: DownloadBatch
) {
    constructor(
        scope: CoroutineScope,
        loadCategoryFiles: suspend (String, Boolean, Boolean) -> List<Pair<String, String>> = WikiEngine::fetchFilesInCategory
    ) : this(scope, loadCategoryFiles, downloadBatch = { files, saveDir, concurrency, onLog, onProgress ->
        WikiEngine.downloadSpecificFiles(files, saveDir, concurrency, onLog, onProgress)
    })

    // =========================================================
    // 搜索状态
    // =========================================================
    private val _searchKeyword = MutableStateFlow("角色")
    val searchKeyword: StateFlow<String> = _searchKeyword.asStateFlow()

    private val _searchMode = MutableStateFlow(SearchMode.VOICE_ONLY)
    val searchMode: StateFlow<SearchMode> = _searchMode.asStateFlow()


    private val _isSearching = MutableStateFlow(false)
    val isSearching: StateFlow<Boolean> = _isSearching.asStateFlow()

    private val _searchError = MutableStateFlow<String?>(null)
    val searchError: StateFlow<String?> = _searchError.asStateFlow()

    private val _characterGroups = MutableStateFlow<List<CharacterGroup>>(emptyList())
    val characterGroups: StateFlow<List<CharacterGroup>> = _characterGroups.asStateFlow()

    // 文件搜索模式结果
    private val _fileSearchResults = MutableStateFlow<List<Pair<String, String>>>(emptyList())
    val fileSearchResults: StateFlow<List<Pair<String, String>>> = _fileSearchResults.asStateFlow()

    private val _fileSearchSelectedUrls = MutableStateFlow<Set<String>>(emptySet())
    val fileSearchSelectedUrls: StateFlow<Set<String>> = _fileSearchSelectedUrls.asStateFlow()

    private val _searchByFileName = MutableStateFlow(false)
    internal val searchByFileName = _searchByFileName.asStateFlow()

    private val _exactFileSearch = MutableStateFlow(ExactFileSearchState())
    internal val exactFileSearch = _exactFileSearch.asStateFlow()

    private val _portraitCharacters = MutableStateFlow<List<String>>(emptyList())
    val portraitCharacters: StateFlow<List<String>> = _portraitCharacters.asStateFlow()

    private val _selectedPortraitCharacter = MutableStateFlow<String?>(null)
    val selectedPortraitCharacter: StateFlow<String?> = _selectedPortraitCharacter.asStateFlow()

    private val _portraitCostumes = MutableStateFlow<List<PortraitCostume>>(emptyList())
    val portraitCostumes: StateFlow<List<PortraitCostume>> = _portraitCostumes.asStateFlow()

    private val _selectedPortraitCostumeKey = MutableStateFlow<String?>(null)
    val selectedPortraitCostumeKey: StateFlow<String?> = _selectedPortraitCostumeKey.asStateFlow()

    private val _isPortraitLoading = MutableStateFlow(false)
    val isPortraitLoading: StateFlow<Boolean> = _isPortraitLoading.asStateFlow()

    private val _portraitError = MutableStateFlow<String?>(null)
    val portraitError: StateFlow<String?> = _portraitError.asStateFlow()

    // =========================================================
    // 角色选择 & 分类树状态
    // =========================================================
    private val _selectedGroup = MutableStateFlow<CharacterGroup?>(null)
    val selectedGroup: StateFlow<CharacterGroup?> = _selectedGroup.asStateFlow()

    private val _subCategories = MutableStateFlow<List<String>>(emptyList())
    val subCategories: StateFlow<List<String>> = _subCategories.asStateFlow()

    private val _checkedCategories = MutableStateFlow<List<String>>(emptyList())
    val checkedCategories: StateFlow<List<String>> = _checkedCategories.asStateFlow()

    private val _isScanningTree = MutableStateFlow(false)
    val isScanningTree: StateFlow<Boolean> = _isScanningTree.asStateFlow()

    private val _categoryTreeError = MutableStateFlow<String?>(null)
    val categoryTreeError: StateFlow<String?> = _categoryTreeError.asStateFlow()

    // =========================================================
    // 文件弹窗状态
    // =========================================================
    private val _fileDialog = MutableStateFlow<FileDialogState?>(null)
    internal val fileDialog = _fileDialog.asStateFlow()

    // =========================================================
    // 手动选择 & 总数缓存
    // =========================================================
    private val _manualSelectionMap = MutableStateFlow<Map<String, List<Pair<String, String>>>>(emptyMap())
    val manualSelectionMap: StateFlow<Map<String, List<Pair<String, String>>>> = _manualSelectionMap.asStateFlow()

    private val _categoryTotalCountMap = MutableStateFlow<Map<String, Int>>(emptyMap())
    val categoryTotalCountMap: StateFlow<Map<String, Int>> = _categoryTotalCountMap.asStateFlow()

    private val manualSelectionsByMode = mutableMapOf<SearchMode, MutableMap<String, List<Pair<String, String>>>>()
    private val categoryTotalsByMode = mutableMapOf<SearchMode, MutableMap<String, Int>>()

    // =========================================================
    // 下载状态
    // =========================================================
    private val _savePath = MutableStateFlow(initialSavePath)
    val savePath: StateFlow<String> = _savePath.asStateFlow()

    private val _maxConcurrencyStr = MutableStateFlow("16")
    val maxConcurrencyStr: StateFlow<String> = _maxConcurrencyStr.asStateFlow()

    private val _isDownloading = MutableStateFlow(false)
    val isDownloading: StateFlow<Boolean> = _isDownloading.asStateFlow()

    private val _canCancelDownload = MutableStateFlow(false)
    val canCancelDownload: StateFlow<Boolean> = _canCancelDownload.asStateFlow()

    private val _downloadIssue = MutableStateFlow<String?>(null)
    val downloadIssue: StateFlow<String?> = _downloadIssue.asStateFlow()

    private val _progress = MutableStateFlow(0f)
    val progress: StateFlow<Float> = _progress.asStateFlow()

    private val _progressText = MutableStateFlow("")
    val progressText: StateFlow<String> = _progressText.asStateFlow()

    /** 下载完成后是否将 MP3/FLAC 批量转为 WAV */
    private val _convertAfterDownload = MutableStateFlow(false)
    val convertAfterDownload: StateFlow<Boolean> = _convertAfterDownload.asStateFlow()

    /** 转换成功后是否删除原始 MP3/FLAC */
    private val _deleteOriginalMp3 = MutableStateFlow(true)
    val deleteOriginalMp3: StateFlow<Boolean> = _deleteOriginalMp3.asStateFlow()

    /** 目标采样率索引（对应 SAMPLE_RATE_OPTIONS；0 = 原采样率） */
    private val _targetSampleRateIndex = MutableStateFlow(0)
    val targetSampleRateIndex: StateFlow<Int> = _targetSampleRateIndex.asStateFlow()

    /** 目标位深索引（对应 BIT_DEPTH_OPTIONS；默认原位深） */
    private val _targetBitDepthIndex = MutableStateFlow(DEFAULT_BIT_DEPTH_INDEX)
    val targetBitDepthIndex: StateFlow<Int> = _targetBitDepthIndex.asStateFlow()

    /** 高位深转低位深时是否自动应用抖动 */
    private val _enableDitherOnDownsample = MutableStateFlow(false)
    val enableDitherOnDownsample: StateFlow<Boolean> = _enableDitherOnDownsample.asStateFlow()

    /** 转换后是否将所有 WAV 合并 */
    private val _mergeWav = MutableStateFlow(false)
    val mergeWav: StateFlow<Boolean> = _mergeWav.asStateFlow()

    /** 每个合并文件最多包含的源文件数（"0" = 全部合并为一个） */
    private val _mergeWavMaxCountStr = MutableStateFlow("0")
    val mergeWavMaxCountStr: StateFlow<String> = _mergeWavMaxCountStr.asStateFlow()

    // =========================================================
    // 日志
    // =========================================================
    private val _logLines = MutableStateFlow(listOf("欢迎使用卡拉彼丘 Wiki 资源下载器。"))
    val logLines: StateFlow<List<String>> = _logLines.asStateFlow()

    // =========================================================
    // 内部缓存 & Job 管理
    // =========================================================
    private var searchJob: Job? = null
    private var scanJob: Job? = null
    private var portraitJob: Job? = null
    private var pendingCategoryForce: Boolean? = null
    private var pendingPortraitForce: Boolean? = null
    private var fileDialogJob: Job? = null
    private val downloadLock = Any()
    private var downloadJob: Job? = null
    private var savePathPersistJob: Job? = null
    private var searchRequestId = 0L
    private var scanRequestId = 0L
    private var portraitRequestId = 0L
    private var fileDialogRequestId = 0L
    private var closed = false

    // 每个模式缓存的搜索关键词，用于切换 tab 时恢复
    private val cachedKeywords = mutableMapOf<SearchMode, String>(
        SearchMode.VOICE_ONLY to "角色",
        SearchMode.ALL_CATEGORIES to "角色",
        SearchMode.PORTRAIT to "角色",
        SearchMode.FILE_SEARCH to ""
    )
    // 记录哪些模式已经有搜索结果（无需再次自动搜索）
    private val loadedKeywords = mutableMapOf<SearchMode, String>()

    // 语音 / 分类 各自独立缓存搜索结果，切换 tab 时保存 & 恢复
    private val cachedCategorySelections = mutableMapOf<SearchMode, CategorySelection>()

    // =========================================================
    // 初始化
    // =========================================================
    init {
        scope.launch {
            if (searchRequestId == 0L) performSearch()
        }
    }

    // =========================================================
    // 搜索
    // =========================================================
    fun onSearchKeywordChange(value: String) {
        if (closed || _searchByFileName.value || _searchKeyword.value == value) return
        cancelSearch()
        cancelSearchDetails()
        _searchKeyword.value = value
        _searchError.value = null
        if (_searchMode.value == SearchMode.FILE_SEARCH) {
            loadedKeywords.remove(SearchMode.FILE_SEARCH)
            _fileSearchResults.value = emptyList()
            _fileSearchSelectedUrls.value = emptySet()
        }
    }

    internal fun onExactFileInputChange(value: String) {
        if (closed || !_searchByFileName.value || _exactFileSearch.value.input == value) return
        cancelSearch()
        _searchError.value = null
        _exactFileSearch.value = ExactFileSearchState(input = value)
    }

    fun onSearchModeChange(mode: SearchMode) = changeSearchMode(mode, byFileName = false)

    internal fun openExactFileSearch() = changeSearchMode(SearchMode.FILE_SEARCH, byFileName = true)

    private fun changeSearchMode(mode: SearchMode, byFileName: Boolean) {
        val prev = _searchMode.value
        if (closed || (prev == mode && _searchByFileName.value == byFileName)) return

        cancelSearch()
        _searchError.value = null
        cancelSearchDetails()

        // 先保存当前模式的关键词
        cachedKeywords[prev] = _searchKeyword.value
        persistManualSelections(prev)

        // 保存语音/分类模式的搜索结果缓存
        if (prev.isCategoryMode()) {
            cachedCategorySelections[prev] = CategorySelection(
                _characterGroups.value, _selectedGroup.value, _subCategories.value, _checkedCategories.value,
                _categoryTreeError.value, pendingCategoryForce
            )
        }

        _searchMode.value = mode
        _searchByFileName.value = byFileName

        if (mode == SearchMode.FILE_SEARCH) {
            // 文件搜索页：恢复上次关键词，若无缓存结果则清空
            _searchKeyword.value = cachedKeywords[mode] ?: ""
            if (mode !in loadedKeywords) {
                _fileSearchResults.value = emptyList()
                _fileSearchSelectedUrls.value = emptySet()
            }
        } else if (mode.isCategoryMode()) {
            // 语音/分类页：恢复各自独立的缓存
            _searchKeyword.value = cachedKeywords[mode] ?: "角色"
            restoreManualSelections(mode)
            val cached = cachedCategorySelections[mode]?.takeIf { mode in loadedKeywords || it.group != null }
            _characterGroups.value = cached?.groups.orEmpty()
            _selectedGroup.value = cached?.group
            _subCategories.value = cached?.categories.orEmpty()
            _checkedCategories.value = cached?.checkedCategories.orEmpty()
            _categoryTreeError.value = cached?.error
            pendingCategoryForce = cached?.interruptedRefresh
            if (cached != null) {
                val group = cached.group
                val force = cached.interruptedRefresh
                if (group != null && force != null) loadCategoryTree(group, force)
                return
            }
            performSearch()
        } else {
            // 立绘页
            _searchKeyword.value = cachedKeywords[mode] ?: "角色"
            if (mode in loadedKeywords) {
                val character = _selectedPortraitCharacter.value
                val force = pendingPortraitForce
                if (character != null && force != null) loadPortraitDetails(character, force)
                return
            }
            performSearch()
        }
    }

    private fun cancelSearch() {
        searchRequestId++
        searchJob?.cancel()
        searchJob = null
        _isSearching.value = false
    }

    private fun cancelSearchDetails() {
        clearFileDialog()
        scanRequestId++
        scanJob?.cancel()
        scanJob = null
        if (_isScanningTree.value) _categoryTreeError.value = "加载已取消，请重试。"
        _isScanningTree.value = false
        portraitRequestId++
        portraitJob?.cancel()
        portraitJob = null
        if (_isPortraitLoading.value) _portraitError.value = "加载已取消，请重试。"
        _isPortraitLoading.value = false
    }

    internal fun close() {
        closed = true
        cancelSearch()
        cancelSearchDetails()
        cancelDownload()
    }

    fun performSearch() = performSearch(forceRefresh = false)

    internal fun refreshSearch() = performSearch(forceRefresh = true)

    private fun performSearch(forceRefresh: Boolean) {
        if (closed) return
        val mode = _searchMode.value
        val byFileName = _searchByFileName.value
        val previousExact = _exactFileSearch.value
        val keyword = if (byFileName) previousExact.input else _searchKeyword.value.trim()
        cancelSearch()
        val requestId = searchRequestId
        if (mode != SearchMode.PORTRAIT && keyword.isBlank()) return

        val keepDetails = forceRefresh && mode != SearchMode.FILE_SEARCH && loadedKeywords[mode] == keyword
        cancelSearchDetails()

        // 手动搜索时，清除当前模式的旧缓存标记
        if (!byFileName && !keepDetails) loadedKeywords.remove(mode)

        _isSearching.value = true
        _searchError.value = null

        // 只清除当前模式相关的状态，不影响其他模式的缓存
        when {
            byFileName -> Unit
            mode == SearchMode.FILE_SEARCH -> {
                _fileSearchResults.value = emptyList()
                _fileSearchSelectedUrls.value = emptySet()
            }
            mode == SearchMode.PORTRAIT -> {
                if (!keepDetails) {
                    _portraitCharacters.value = emptyList()
                    clearPortraitDetails()
                }
            }
            else -> {
                if (!keepDetails) {
                    _characterGroups.value = emptyList()
                    clearCategoryTree()
                }
            }
        }

        searchJob = scope.launch {
            try {
                when {
                    byFileName -> {
                        val latest = lookupExactFiles(keyword, forceRefresh)
                        currentCoroutineContext().ensureActive()
                        if (requestId != searchRequestId) return@launch
                        val result = latest.retainUnresolvedFrom(previousExact.result)
                        val state = ExactFileSearchState(input = keyword, result = result)
                        val availableNames = state.foundFiles.map { it.first }.toSet()
                        val selectedNames = if (previousExact.foundFiles.isEmpty()) availableNames
                            else previousExact.selectedNames.intersect(availableNames)
                        _exactFileSearch.value = state.copy(selectedNames = selectedNames)
                        val reused = result.entries.asSequence()
                            .filter { it.stale && it.status == ExactFileStatus.FOUND && !it.url.isNullOrBlank() }
                            .map { it.name }.distinct().count()
                        val oldResults = if (reused == 0) "" else "（其中 $reused 项沿用上次结果）"
                        addLog("按文件名查找：${state.foundFiles.size} 个文件可选$oldResults。")
                        result.error?.let { addLog("按文件名查找未完成：$it") }
                    }
                    mode == SearchMode.FILE_SEARCH -> {
                        addLog("正在搜索文件: $keyword …")
                        val results = WikiEngine.searchFiles(keyword, audioOnly = false, forceRefresh = forceRefresh)
                        currentCoroutineContext().ensureActive()
                        if (requestId != searchRequestId) return@launch
                        _fileSearchResults.value = results
                        _fileSearchSelectedUrls.value = results.map { it.second }.toSet()
                        addLog("搜索完成，找到 ${results.size} 个文件。")
                    }
                    mode == SearchMode.PORTRAIT -> {
                        addLog("正在搜索角色立绘列表…")
                        val results = searchPortraits(keyword, forceRefresh)
                        currentCoroutineContext().ensureActive()
                        if (requestId != searchRequestId) return@launch
                        _portraitCharacters.value = results
                        addLog("搜索完成，找到 ${results.size} 个可预览角色。")
                        val character = _selectedPortraitCharacter.value?.takeIf { it in results } ?: results.firstOrNull()
                        if (character == null) clearPortraitDetails()
                        // The forced search has already refreshed the index used by the detail lookup.
                        else loadPortraitDetails(character, forceRefresh = false)
                    }
                    else -> {
                        val voiceOnly = mode == SearchMode.VOICE_ONLY
                        addLog("正在搜索: $keyword ${if (voiceOnly) "(仅语音)" else "(全部类型)"}...")
                        val res = searchGroups(keyword, voiceOnly, forceRefresh)
                        currentCoroutineContext().ensureActive()
                        if (requestId != searchRequestId) return@launch
                        _characterGroups.value = res
                        addLog("搜索完成，找到 ${res.size} 个角色。")
                        val selected = _selectedGroup.value
                        if (selected != null) {
                            val refreshed = res.firstOrNull { it.characterName == selected.characterName }
                            if (refreshed == null) clearCategoryTree()
                            else loadCategoryTree(refreshed, forceRefresh)
                        }
                    }
                }

                if (!byFileName) {
                    loadedKeywords[mode] = keyword
                    cachedKeywords[mode] = keyword
                }
            } catch (_: CancellationException) {
                if (requestId == searchRequestId) _searchError.value = "搜索已取消，请重试。"
            } catch (e: Exception) {
                if (isActive && requestId == searchRequestId) {
                    val message = e.message ?: e::class.simpleName.orEmpty()
                    if (byFileName) {
                        _exactFileSearch.value = if (previousExact.result != null) {
                            previousExact.copy(
                                result = previousExact.result.copy(entries = previousExact.result.entries.map { entry ->
                                    when (entry.status) {
                                        ExactFileStatus.FOUND -> entry.copy(stale = true)
                                        ExactFileStatus.MISSING -> entry.copy(status = ExactFileStatus.UNRESOLVED, stale = false)
                                        else -> entry
                                    }
                                }),
                                refreshError = message
                            )
                        } else {
                            ExactFileSearchState(input = keyword, result = ExactFileLookupResult(emptyList(), message))
                        }
                    } else {
                        _searchError.value = message
                    }
                    addLog("搜索失败: $message")
                }
            } finally {
                if (requestId == searchRequestId) {
                    _isSearching.value = false
                    searchJob = null
                }
            }
        }
    }

    fun toggleFileSearchSelection(url: String) {
        val current = _fileSearchSelectedUrls.value.toMutableSet()
        if (!current.add(url)) current.remove(url)
        _fileSearchSelectedUrls.value = current
    }

    fun selectAllFileSearchResults() {
        _fileSearchSelectedUrls.value = _fileSearchResults.value.map { it.second }.toSet()
    }

    fun clearFileSearchSelection() {
        _fileSearchSelectedUrls.value = emptySet()
    }

    internal fun setExactFileSelected(name: String, selected: Boolean) {
        if (!_searchByFileName.value || _isSearching.value) return
        _exactFileSearch.update { state ->
            if (state.foundFiles.none { it.first == name }) state
            else state.copy(selectedNames = if (selected) state.selectedNames + name else state.selectedNames - name)
        }
    }

    internal fun selectAllExactFiles(selected: Boolean) {
        if (!_searchByFileName.value || _isSearching.value) return
        _exactFileSearch.update { state ->
            state.copy(selectedNames = if (selected) state.foundFiles.map { it.first }.toSet() else emptySet())
        }
    }

    fun onSelectPortraitCharacter(characterName: String) {
        if (closed || _searchMode.value != SearchMode.PORTRAIT) return
        if (_selectedPortraitCharacter.value == characterName) {
            retryPortraitDetails(characterName)
        } else {
            loadPortraitDetails(characterName, forceRefresh = false)
        }
    }

    internal fun retryPortraitDetails(characterName: String) {
        if (closed || _searchMode.value != SearchMode.PORTRAIT || _selectedPortraitCharacter.value != characterName ||
            _isPortraitLoading.value || _isSearching.value || _portraitError.value == null
        ) return
        loadPortraitDetails(characterName, forceRefresh = true)
    }

    private fun clearPortraitDetails() {
        _selectedPortraitCharacter.value = null
        _portraitCostumes.value = emptyList()
        _selectedPortraitCostumeKey.value = null
        _portraitError.value = null
        pendingPortraitForce = null
    }

    private fun loadPortraitDetails(characterName: String, forceRefresh: Boolean) {
        val requestId = ++portraitRequestId
        portraitJob?.cancel()
        if (_selectedPortraitCharacter.value != characterName) clearPortraitDetails()
        _selectedPortraitCharacter.value = characterName
        _portraitError.value = null
        pendingPortraitForce = forceRefresh
        _isPortraitLoading.value = true

        portraitJob = scope.launch {
            try {
                addLog("正在加载 [$characterName] 的立绘与时装预览…")
                val catalog = loadPortrait(characterName, forceRefresh)
                currentCoroutineContext().ensureActive()
                if (requestId != portraitRequestId) return@launch
                val hadCostumes = _portraitCostumes.value.isNotEmpty()
                val previousKey = _selectedPortraitCostumeKey.value
                _portraitCostumes.value = catalog.costumes
                _selectedPortraitCostumeKey.value = when {
                    hadCostumes && previousKey == null -> null
                    catalog.costumes.any { it.key == previousKey } -> previousKey
                    else -> catalog.costumes.firstOrNull()?.key
                }
                addLog("加载完成，找到 ${catalog.costumes.size} 套时装。")
            } catch (_: CancellationException) {
                if (requestId == portraitRequestId) _portraitError.value = "加载已取消，请重试。"
            } catch (e: Exception) {
                if (isActive && requestId == portraitRequestId) {
                    val message = e.message ?: "请稍后重试。"
                    _portraitError.value = message
                    addLog("加载立绘失败：$message")
                }
            } finally {
                if (requestId == portraitRequestId) {
                    pendingPortraitForce = null
                    _isPortraitLoading.value = false
                    portraitJob = null
                }
            }
        }
    }

    fun togglePortraitCostume(costumeKey: String) {
        _selectedPortraitCostumeKey.value = if (_selectedPortraitCostumeKey.value == costumeKey) null else costumeKey
    }

    // =========================================================
    // 角色选择
    // =========================================================
    fun onSelectGroup(group: CharacterGroup) {
        if (closed || !_searchMode.value.isCategoryMode() || _isDownloading.value) return
        if (_selectedGroup.value == group) retryCategoryTree(group)
        else loadCategoryTree(group, forceRefresh = false)
    }

    internal fun retryCategoryTree(group: CharacterGroup) {
        if (closed || !_searchMode.value.isCategoryMode() || _selectedGroup.value != group ||
            _isScanningTree.value || _isSearching.value || _categoryTreeError.value == null
        ) return
        loadCategoryTree(group, forceRefresh = true)
    }

    private fun clearCategoryTree() {
        _selectedGroup.value = null
        _subCategories.value = emptyList()
        _checkedCategories.value = emptyList()
        _categoryTreeError.value = null
        pendingCategoryForce = null
    }

    private fun loadCategoryTree(group: CharacterGroup, forceRefresh: Boolean) {
        clearFileDialog()
        val requestId = ++scanRequestId
        scanJob?.cancel()
        if (_selectedGroup.value?.characterName != group.characterName) clearCategoryTree()
        _selectedGroup.value = group
        _categoryTreeError.value = null
        pendingCategoryForce = forceRefresh
        _isScanningTree.value = true

        val seeds = (listOf(group.rootCategory) + group.subCategories).distinct()
        scanJob = scope.launch {
            try {
                addLog("正在获取 [${group.characterName}] 的所有分类...")
                val tree = scanCategoryTrees(seeds, forceRefresh)
                ensureActive()
                if (requestId != scanRequestId) return@launch
                setListedCategories(tree)
                addLog("获取完成，共 ${tree.size} 个分类。")
            } catch (_: CancellationException) {
                if (requestId == scanRequestId) _categoryTreeError.value = "加载已取消，请重试。"
            } catch (e: Exception) {
                if (isActive && requestId == scanRequestId) {
                    val message = e.message ?: "请稍后重试。"
                    _categoryTreeError.value = message
                    setListedCategories((_subCategories.value + seeds).distinct())
                    addLog("获取分类失败：$message")
                }
            } finally {
                if (requestId == scanRequestId) {
                    pendingCategoryForce = null
                    _isScanningTree.value = false
                    scanJob = null
                }
            }
        }
    }

    // =========================================================
    // 分类勾选
    // =========================================================
    fun setCategoryChecked(cat: String, checked: Boolean) {
        val current = _checkedCategories.value.toMutableList()
        if (checked) { if (!current.contains(cat)) current.add(cat) }
        else current.remove(cat)
        _checkedCategories.value = current
    }

    fun checkAllCategories() { _checkedCategories.value = _subCategories.value.toList() }

    fun uncheckAllCategories() { _checkedCategories.value = emptyList() }

    // =========================================================
    // 文件弹窗
    // =========================================================
    fun openFileDialog(cat: String) = loadFileDialog(cat, forceRefresh = false)

    internal fun refreshFileDialog(requestId: Long) {
        val dialog = _fileDialog.value?.takeIf { it.requestId == requestId } ?: return
        loadFileDialog(dialog.category, forceRefresh = true)
    }

    internal fun setFileDialogFilter(requestId: Long, filter: String) {
        _fileDialog.update { dialog ->
            if (dialog?.requestId == requestId) dialog.copy(filter = filter) else dialog
        }
    }

    private fun setListedCategories(categories: List<String>) {
        val previouslyListed = _subCategories.value.toHashSet()
        val previouslyChecked = _checkedCategories.value.toHashSet()
        _subCategories.value = categories
        _checkedCategories.value = categories.filter { it !in previouslyListed || it in previouslyChecked }
    }

    private fun loadFileDialog(cat: String, forceRefresh: Boolean) {
        val selectionMode = _searchMode.value
        if (closed || !selectionMode.isCategoryMode()) return
        if (_selectedGroup.value != null && cat !in _subCategories.value) return
        val requestId = ++fileDialogRequestId
        fileDialogJob?.cancel()
        _fileDialog.value = FileDialogState(requestId, cat, FileDialogContent.Loading)
        val audioOnly = selectionMode == SearchMode.VOICE_ONLY

        fileDialogJob = scope.launch {
            try {
                val files = loadCategoryFiles(cat, audioOnly, forceRefresh)
                currentCoroutineContext().ensureActive()
                if (requestId != fileDialogRequestId) return@launch
                val totals = categoryTotalsByMode.getOrPut(selectionMode) { mutableMapOf() }
                totals[cat] = files.size
                _categoryTotalCountMap.value = totals.toMap()

                val manual = manualSelectionsByMode[selectionMode]?.get(cat)
                val available = files.mapTo(mutableSetOf()) { it.second }
                val initialUrls = manual?.map { it.second }?.intersect(available) ?: available
                updateFileDialogContent(requestId, FileDialogContent.Ready(files, initialUrls))
            } catch (_: CancellationException) {
                updateFileDialogContent(requestId, FileDialogContent.Failed("加载已取消，请重试。"))
            } catch (e: Exception) {
                if (requestId == fileDialogRequestId) {
                    val message = e.message ?: "请稍后重试"
                    updateFileDialogContent(requestId, FileDialogContent.Failed(message))
                    addLog("文件列表加载失败：$message")
                }
            } finally {
                if (requestId == fileDialogRequestId) {
                    fileDialogJob = null
                }
            }
        }
    }

    private fun updateFileDialogContent(requestId: Long, content: FileDialogContent) {
        _fileDialog.update { dialog ->
            if (dialog?.requestId == requestId) dialog.copy(content = content) else dialog
        }
    }

    internal fun closeFileDialog(requestId: Long) {
        if (_fileDialog.value?.requestId == requestId) clearFileDialog()
    }

    private fun clearFileDialog() {
        fileDialogRequestId++
        fileDialogJob?.cancel()
        fileDialogJob = null
        _fileDialog.value = null
    }

    fun confirmFileDialog(requestId: Long, selectedUrls: Set<String>) {
        val dialog = _fileDialog.value?.takeIf { it.requestId == requestId } ?: return
        val ready = dialog.content as? FileDialogContent.Ready ?: return
        val selectedFiles = ready.files.filter { it.second in selectedUrls }
        val cat = dialog.category
        val totalCount = ready.files.size
        val selectionMode = _searchMode.value
        clearFileDialog()

        val selections = manualSelectionsByMode.getOrPut(selectionMode) { mutableMapOf() }
        selections[cat] = selectedFiles
        _manualSelectionMap.value = selections.toMap()

        val totals = categoryTotalsByMode.getOrPut(selectionMode) { mutableMapOf() }
        totals[cat] = totalCount
        _categoryTotalCountMap.value = totals.toMap()

        val checked = _checkedCategories.value.toMutableList()
        if (selectedFiles.isNotEmpty() && !checked.contains(cat)) {
            checked.add(cat)
            _checkedCategories.value = checked
        }
    }

    private fun persistManualSelections(mode: SearchMode) {
        if (mode != SearchMode.VOICE_ONLY && mode != SearchMode.ALL_CATEGORIES) return
        manualSelectionsByMode[mode] = _manualSelectionMap.value.toMutableMap()
        categoryTotalsByMode[mode] = _categoryTotalCountMap.value.toMutableMap()
    }

    private fun restoreManualSelections(mode: SearchMode) {
        _manualSelectionMap.value = manualSelectionsByMode[mode]?.toMap().orEmpty()
        _categoryTotalCountMap.value = categoryTotalsByMode[mode]?.toMap().orEmpty()
    }

    // =========================================================
    // 下载配置
    // =========================================================
    fun onSavePathChange(value: String) {
        _savePath.value = value
        savePathPersistJob?.cancel()
        savePathPersistJob = scope.launch {
            delay(400)
            runCatching { withContext(Dispatchers.IO) { util.AppPrefs.savePath = value } }
                .onFailure { addLog("保存路径设置失败: ${it.message}") }
        }
    }

    fun onMaxConcurrencyChange(value: String) {
        if (value.isEmpty() || value.toIntOrNull()?.let { it in 1..32 } == true) {
            _maxConcurrencyStr.value = value
        }
    }

    fun onConvertAfterDownloadChange(value: Boolean) { _convertAfterDownload.value = value }

    fun onDeleteOriginalMp3Change(value: Boolean) { _deleteOriginalMp3.value = value }

    fun onTargetSampleRateIndexChange(index: Int) { _targetSampleRateIndex.value = index }

    fun onTargetBitDepthIndexChange(index: Int) { _targetBitDepthIndex.value = index }

    fun onEnableDitherOnDownsampleChange(value: Boolean) { _enableDitherOnDownsample.value = value }

    fun onMergeWavChange(value: Boolean) { _mergeWav.value = value }

    fun onMergeWavMaxCountStrChange(value: String) {
        if (value.all { it.isDigit() }) _mergeWavMaxCountStr.value = value
    }

    // =========================================================
    // 下载
    // =========================================================
    fun cancelDownload() {
        synchronized(downloadLock) {
            if (_canCancelDownload.value) downloadJob?.cancel()
        }
    }

    internal fun startOrCancelDownload() {
        if (_isDownloading.value) cancelDownload() else startDownload()
    }

    internal fun hasReadyDownloadSelection(): Boolean {
        if (_isSearching.value) return false
        return when (_searchMode.value) {
            SearchMode.PORTRAIT -> !_isPortraitLoading.value && _selectedPortraitCostumeKey.value != null
            SearchMode.FILE_SEARCH -> if (_searchByFileName.value) _exactFileSearch.value.selectedNames.isNotEmpty()
                else _fileSearchSelectedUrls.value.isNotEmpty()
            else -> !_isScanningTree.value && _checkedCategories.value.isNotEmpty()
        }
    }

    internal fun reportDownloadIssue(message: String) {
        _downloadIssue.value = message
        addLog(message)
    }

    internal fun dismissDownloadIssue() { _downloadIssue.value = null }

    private fun beginMediaCommit() {
        synchronized(downloadLock) {
            checkNotNull(downloadJob).ensureActive()
            _canCancelDownload.value = false
            _progressText.value = "正在保存 WAV…"
        }
    }

    fun startDownload() {
        val job = synchronized(downloadLock) {
            if (closed || downloadJob != null || !hasReadyDownloadSelection()) return
            val mode = _searchMode.value
            val saveRoot = _savePath.value
            if (saveRoot.isBlank()) {
                reportDownloadIssue("请先选择保存路径。")
                return
            }
            if (mode != SearchMode.PORTRAIT && _convertAfterDownload.value && _mergeWav.value) {
                if (bitDepthOptionAt(_targetBitDepthIndex.value).target == BitDepthTarget.ORIGINAL) {
                    reportDownloadIssue("合并 WAV 需要统一位深，请在下载配置中选择一个固定位深。")
                    return
                }
                val groupSize = _mergeWavMaxCountStr.value
                if (groupSize.isNotEmpty() && groupSize.toIntOrNull() == null) {
                    reportDownloadIssue("每组合并文件数无效，请输入较小的数字；0 表示不限。")
                    return
                }
            }
            val concurrency = (_maxConcurrencyStr.value.toIntOrNull() ?: 16).coerceIn(1, 32)
            val download = if (mode == SearchMode.PORTRAIT) {
                preparePortraitDownload(saveRoot, concurrency)
            } else {
                prepareRegularDownload(mode, saveRoot, concurrency)
            } ?: return
            dismissDownloadIssue()
            val task = scope.launch(start = CoroutineStart.LAZY) {
                try {
                    download()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: BatchAudioConversionException) {
                    ensureActive()
                    reportDownloadIssue("文件已下载，${e.failedCount} 个音频转换失败，源文件已保留。可查看运行日志。")
                } catch (e: Exception) {
                    ensureActive()
                    addLog("下载任务失败：${e.message}")
                    reportDownloadIssue("下载任务未完成。请检查保存目录或音频格式，详情见运行日志。")
                }
            }
            downloadJob = task
            _canCancelDownload.value = true
            _isDownloading.value = true
            task
        }

        // Release only after the batch and its cleanup finish, even if cancellation skips the body.
        job.invokeOnCompletion { cause ->
            synchronized(downloadLock) {
                if (downloadJob === job) {
                    if (cause is CancellationException) addLog("下载已取消。")
                    _progress.value = 0f
                    _progressText.value = ""
                    downloadJob = null
                    _canCancelDownload.value = false
                    _isDownloading.value = false
                }
            }
        }
        job.start()
    }

    private fun preparePortraitDownload(saveRoot: String, concurrency: Int): (suspend () -> Unit)? {
        val charName = _selectedPortraitCharacter.value
        val costumeKey = _selectedPortraitCostumeKey.value
        val costume = _portraitCostumes.value.find { it.key == costumeKey }
        if (charName == null || costume == null) {
            addLog("尚未选择可下载的时装")
            return null
        }

        val assets = listOfNotNull(costume.illustration, costume.frontPreview, costume.backPreview) + costume.extraAssets
        if (assets.isEmpty()) {
            addLog("该时装没有可下载的资源")
            return null
        }

        val targetDir = File(File(saveRoot, "立绘"), sanitizeFileName(charName))
        val saveDir = File(targetDir, sanitizeFileName(costume.name))
        val files = assets.map { it.title to it.url }
        return {
            addLog("开始下载 [${charName}/${costume.name}] 的 ${files.size} 个资产...")
            if (downloadFiles(files, saveDir, concurrency) != null) {
                addLog("下载完成！保存至: ${saveDir.absolutePath}")
            }
        }
    }

    private fun prepareRegularDownload(mode: SearchMode, saveRoot: String, concurrency: Int): suspend () -> Unit {
        val isFileSearch = mode == SearchMode.FILE_SEARCH
        val byFileName = isFileSearch && _searchByFileName.value
        val exactFiles = if (byFileName) {
            val state = _exactFileSearch.value
            state.foundFiles.filter { it.first in state.selectedNames }
        } else null
        val selectedUrls = _fileSearchSelectedUrls.value
        val checkedCategories = _checkedCategories.value

        val folderName = when {
            byFileName -> "按文件名"
            isFileSearch -> _searchKeyword.value
            else -> _selectedGroup.value?.characterName ?: "Unknown"
        }
        val targetDir = File(saveRoot, sanitizeFileName(folderName))
        val searchResults = _fileSearchResults.value
        val manualSelections = manualSelectionsByMode[mode]?.toMap().orEmpty()
        val treeIncomplete = mode.isCategoryMode() && _categoryTreeError.value != null
        val audioOnly = mode == SearchMode.VOICE_ONLY
        val convertAfterDownload = _convertAfterDownload.value
        val deleteOriginal = _deleteOriginalMp3.value
        val targetSampleRate = util.SAMPLE_RATE_OPTIONS.getOrNull(_targetSampleRateIndex.value)
        val targetBitDepth = bitDepthOptionAt(_targetBitDepthIndex.value).target
        val enableDither = _enableDitherOnDownsample.value
        val mergeMaxPerFile = if (_mergeWav.value) _mergeWavMaxCountStr.value.toIntOrNull() ?: 0 else null

        return download@{
            addLog("开始处理下载任务...")
            val failedCategories = mutableListOf<String>()
            val finalDownloadList = if (exactFiles != null) {
                exactFiles
            } else if (isFileSearch) {
                val files = searchResults.filter { it.second in selectedUrls }
                addLog("文件搜索模式：共 ${files.size} 个文件")
                files
            } else {
                val list = mutableListOf<Pair<String, String>>()
                for (cat in checkedCategories) {
                    currentCoroutineContext().ensureActive()
                    val manual = manualSelections[cat]
                    if (manual != null) {
                        list.addAll(manual)
                        addLog("[${cat.replace("Category:", "")}] 使用手动选择 (${manual.size}项)")
                    } else {
                        addLog("正在扫描 [${cat.replace("Category:", "")}] ...")
                        try {
                            list.addAll(loadCategoryFiles(cat, audioOnly, false))
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            currentCoroutineContext().ensureActive()
                            failedCategories += cat.substringAfter(':')
                            addLog("[$cat] 文件列表加载失败：${e.message}")
                        }
                    }
                }
                list.distinctBy { it.second }
            }

            currentCoroutineContext().ensureActive()
            val listingIssue = listOfNotNull(
                "分类树未刷新，只处理已知分类".takeIf { treeIncomplete },
                "${failedCategories.size} 个分类的文件列表未读完（${summarizeNames(failedCategories)}）"
                    .takeIf { failedCategories.isNotEmpty() }
            ).joinToString("；").takeIf(String::isNotEmpty)
            if (finalDownloadList.isEmpty()) {
                if (listingIssue == null) addLog("没有文件需要下载。")
                else reportDownloadIssue("$listingIssue；没有已确认可保存的文件。")
                return@download
            }
            addLog("共 ${finalDownloadList.size} 个文件，开始下载...")
            val batch = if (byFileName) downloadExactBatch else downloadBatch
            val downloadedFiles = downloadFiles(
                finalDownloadList, targetDir, concurrency, batch, listingIssue, convertAfterDownload
            ) ?: return@download
            if (listingIssue != null) {
                val wavNotice = if (convertAfterDownload) "已保留源文件，本次未进行 WAV 处理。" else ""
                reportDownloadIssue("$listingIssue；${savedFilesText(downloadedFiles)}。$wavNotice")
                return@download
            }
            addLog("全部下载完成！")

            if (!convertAfterDownload) return@download
            _progressText.value = "正在转换…"
            postProcessDownloadedAudio(
                dir = targetDir,
                sourceFiles = downloadedFiles,
                deleteOriginal = deleteOriginal,
                targetSampleRate = targetSampleRate,
                targetBitDepth = targetBitDepth,
                enableDitherOnDownsample = enableDither,
                mergeMaxPerFile = mergeMaxPerFile,
                beforeCommit = ::beginMediaCommit,
                onLog = ::addLog,
                onProgress = ::updateDownloadProgress
            )
        }
    }

    private suspend fun downloadFiles(
        files: List<Pair<String, String>>,
        saveDir: File,
        concurrency: Int,
        batch: DownloadBatch = downloadBatch,
        listingIssue: String? = null,
        convertAfterDownload: Boolean = false
    ): List<File>? {
        return try {
            batch(files, saveDir, concurrency, ::addLog, ::updateDownloadProgress).also {
                currentCoroutineContext().ensureActive()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: ResourceDownloadBatchFailure) {
            currentCoroutineContext().ensureActive()
            val missing = if (e.missingCount > 0) "，其中 ${e.missingCount} 个源文件已不存在" else ""
            val wavNotice = if (convertAfterDownload) "已保留源文件，本次未进行 WAV 处理。" else ""
            val message = "${savedFilesText(e.completedFiles)}，${e.failedCount} 个未保存$missing。${wavNotice}详情见运行日志。"
            reportDownloadIssue(listOfNotNull(listingIssue, message).joinToString("；"))
            null
        } catch (e: Exception) {
            currentCoroutineContext().ensureActive()
            addLog("下载失败：${e.message}")
            val message = "下载未完成，请检查网络或保存目录后重试。详情见运行日志。"
            reportDownloadIssue(listOfNotNull(listingIssue, message).joinToString("；"))
            null
        }
    }

    private fun updateDownloadProgress(current: Int, total: Int, name: String) {
        _progress.value = if (total > 0) current.toFloat() / total else 0f
        _progressText.value = if (name.isNotEmpty()) "$current / $total : $name" else ""
    }

    // =========================================================
    // 日志
    // =========================================================
    fun addLog(msg: String) {
        _logLines.update { current ->
            (current + msg).takeLast(100)
        }
    }
}

private fun SearchMode.isCategoryMode(): Boolean = this == SearchMode.VOICE_ONLY || this == SearchMode.ALL_CATEGORIES

private fun summarizeNames(names: List<String>): String = names.take(3).joinToString("、") +
    if (names.size > 3) "等" else ""

private fun savedFilesText(files: List<File>): String =
    "已保存 ${files.size} 个文件" + if (files.isNotEmpty()) "（${summarizeNames(files.map { it.name })}）" else ""
