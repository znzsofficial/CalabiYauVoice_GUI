package com.nekolaska.calabiyau.feature.download

import com.nekolaska.calabiyau.core.i18n.gameTerms
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nekolaska.calabiyau.core.preferences.AppPrefs
import com.nekolaska.calabiyau.core.wiki.WikiEngine
import data.CharacterGroup
import data.SearchMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.milliseconds

/** Identity belongs to a single failed attempt, including when the same group is reopened. */
internal class CategoryScanFailure(val group: CharacterGroup, val message: String)

/** The emitted object identifies the failed attempt even when its query and message repeat. */
internal class ResourceSearchFailure(val mode: SearchMode, val keyword: String, val message: String)

/**
 * 搜索 & 分类树相关状态。
 * 管理关键词搜索、角色分组、分类文件选择对话框等。
 */
class SearchViewModel : ViewModel {
    private val scanCategoryTrees: suspend (List<String>, Boolean) -> List<String>
    private val searchForFiles: suspend (String, Boolean) -> List<Pair<String, String>>
    private val recordSearchHistory: (String) -> Unit

    constructor() : super() {
        scanCategoryTrees = WikiEngine::scanCategoryTrees
        searchForFiles = { keyword, force ->
            WikiEngine.searchFiles(keyword, audioOnly = false, onLog = { onLog?.invoke(it) }, forceRefresh = force)
        }
        recordSearchHistory = AppPrefs::addSearchHistory
    }

    internal constructor(scope: CoroutineScope, scanCategoryTrees: suspend (List<String>) -> List<String>) :
        this(scope, scanCategoryTrees = { roots, _ -> scanCategoryTrees(roots) })

    internal constructor(
        scope: CoroutineScope,
        scanCategoryTrees: suspend (List<String>, Boolean) -> List<String>,
        searchForFiles: suspend (String, Boolean) -> List<Pair<String, String>> = { keyword, force ->
            WikiEngine.searchFiles(keyword, audioOnly = false, forceRefresh = force)
        }
    ) : super(scope) {
        this.scanCategoryTrees = scanCategoryTrees
        this.searchForFiles = searchForFiles
        this.recordSearchHistory = {}
    }

    /** 一次性错误事件（Snackbar 消费后即消失） */
    private val _errorEvent = MutableSharedFlow<ResourceSearchFailure>(extraBufferCapacity = 1)
    internal val errorEvent = _errorEvent.asSharedFlow()

    /** 最近一次搜索是否因网络问题失败 */
    private val _searchFailure = MutableStateFlow<ResourceSearchFailure?>(null)
    internal val searchFailure = _searchFailure.asStateFlow()

    private val _searchKeyword = MutableStateFlow("角色")
    val searchKeyword: StateFlow<String> = _searchKeyword.asStateFlow()

    private val _searchMode = MutableStateFlow(SearchMode.VOICE_ONLY)
    val searchMode: StateFlow<SearchMode> = _searchMode.asStateFlow()

    private val _isSearching = MutableStateFlow(false)
    val isSearching: StateFlow<Boolean> = _isSearching.asStateFlow()

    private val _hasSearched = MutableStateFlow(false)
    val hasSearched: StateFlow<Boolean> = _hasSearched.asStateFlow()

    private val _characterGroups = MutableStateFlow<List<CharacterGroup>>(emptyList())
    val characterGroups: StateFlow<List<CharacterGroup>> = _characterGroups.asStateFlow()

    private val _characterAvatars = MutableStateFlow<Map<String, String>>(emptyMap())
    val characterAvatars: StateFlow<Map<String, String>> = _characterAvatars.asStateFlow()

    // 选中的角色组
    private val _selectedGroup = MutableStateFlow<CharacterGroup?>(null)
    val selectedGroup: StateFlow<CharacterGroup?> = _selectedGroup.asStateFlow()

    private val _subCategories = MutableStateFlow<List<String>>(emptyList())
    val subCategories: StateFlow<List<String>> = _subCategories.asStateFlow()

    private val _checkedCategories = MutableStateFlow<List<String>>(emptyList())
    val checkedCategories: StateFlow<List<String>> = _checkedCategories.asStateFlow()

    private val _isScanningTree = MutableStateFlow(false)
    val isScanningTree: StateFlow<Boolean> = _isScanningTree.asStateFlow()

    private val _categoryScanFailure = MutableStateFlow<CategoryScanFailure?>(null)
    internal val categoryScanFailure = _categoryScanFailure.asStateFlow()

    // 文件搜索结果
    private val _fileSearchResults = MutableStateFlow<List<Pair<String, String>>>(emptyList())
    val fileSearchResults: StateFlow<List<Pair<String, String>>> = _fileSearchResults.asStateFlow()

    private val _fileSearchSelectedUrls = MutableStateFlow<Set<String>>(emptySet())
    val fileSearchSelectedUrls: StateFlow<Set<String>> = _fileSearchSelectedUrls.asStateFlow()

    private val _fileSearchByName = MutableStateFlow(false)
    internal val fileSearchByName = _fileSearchByName.asStateFlow()
    internal val exactFiles = ExactFileSearchState(
        viewModelScope, { isSearchPageActive() && isExactSearchVisible() }, WikiEngine::lookupExactFiles
    )

    // 分类文件选择对话框
    private val fileSelection = CategoryFileSelectionState(viewModelScope, { isPageActive() }, WikiEngine::fetchFilesInCategory)
    val showFileDialog = fileSelection.visible
    val dialogCategoryName = fileSelection.category
    val dialogFileList = fileSelection.files
    val dialogIsLoading = fileSelection.loading
    val dialogSelectedUrls = fileSelection.selected
    internal val dialogFailure = fileSelection.error

    // 手动选择的文件映射 (分类名 -> 选中的文件列表)
    private val _manualSelectionMap = MutableStateFlow<Map<String, List<Pair<String, String>>>>(emptyMap())
    val manualSelectionMap: StateFlow<Map<String, List<Pair<String, String>>>> = _manualSelectionMap.asStateFlow()
    private val manualSelectionsByMode = mutableMapOf<SearchMode, MutableMap<String, List<Pair<String, String>>>>()

    // 立绘角色列表（搜索结果）
    private val _portraitCharacters = MutableStateFlow<List<String>>(emptyList())
    val portraitCharacters: StateFlow<List<String>> = _portraitCharacters.asStateFlow()

    // 每个模式缓存的搜索关键词
    private val cachedKeywords = mutableMapOf<SearchMode, String>(
        SearchMode.VOICE_ONLY to "角色",
        SearchMode.ALL_CATEGORIES to "角色",
        SearchMode.PORTRAIT to "角色",
        SearchMode.FILE_SEARCH to ""
    )
    private val hasResultsCache = mutableSetOf<SearchMode>()
    private val cachedCharacterGroups = mutableMapOf<SearchMode, List<CharacterGroup>>()
    private val cachedCharacterAvatars = mutableMapOf<SearchMode, Map<String, String>>()
    private val cachedSelectedGroup = mutableMapOf<SearchMode, CharacterGroup?>()
    private val cachedSubCategories = mutableMapOf<SearchMode, List<String>>()
    private val cachedCheckedCategories = mutableMapOf<SearchMode, List<String>>()
    private val cachedPortraitCharacters = mutableMapOf<SearchMode, List<String>>()
    private var searchJob: Job? = null
    private var autoSearchJob: Job? = null
    private var searchRequestVersion = 0L
    private var activeSearchMode: SearchMode? = null
    private var activeSearchKeyword: String? = null
    private var isDownloaderVisible = false
    private var isPageActive: () -> Boolean = { true }
    private var resumeFileSearch = false
    private val hydratedAvatarModes = mutableSetOf<SearchMode>()
    private var avatarJob: Job? = null
    private var avatarRequestVersion = 0L
    private var categoryScanJob: Job? = null
    private var categoryScanVersion = 0L
    private var categoryScanForceRefresh = false
    private var interruptedCategoryForceRefresh: Boolean? = null

    /** 供 DownloadViewModel 追加日志 */
    var onLog: ((String) -> Unit)? = null

    /** Called on first download-screen entry, not application construction. */
    fun ensureLoaded() = ensureLoaded { true }

    internal fun ensureLoaded(isActive: () -> Boolean) {
        if (!isActive()) return
        isPageActive = isActive
        if (isDownloaderVisible) return
        isDownloaderVisible = true
        interruptedCategoryForceRefresh?.let { forceRefresh ->
            interruptedCategoryForceRefresh = null
            _selectedGroup.value?.let { scanGroup(it, forceRefresh) }
        }
        fileSelection.resume()
        val restartFileSearch = resumeFileSearch
        resumeFileSearch = false
        when {
            isExactSearchVisible() -> exactFiles.resume()
            _searchMode.value == SearchMode.FILE_SEARCH -> if (restartFileSearch) performSearch()
            !_hasSearched.value && _selectedGroup.value == null -> performSearch()
            else -> hydrateAvatars()
        }
    }

    internal fun onDownloaderHidden() {
        if (!isDownloaderVisible) return
        isDownloaderVisible = false
        isPageActive = { false }
        resumeFileSearch = _searchMode.value == SearchMode.FILE_SEARCH && !isExactSearchVisible() && _isSearching.value
        if (isExactSearchVisible()) exactFiles.pause() else exactFiles.invalidate()
        cancelSearch()
        renewSearchFailure()
        if (_isScanningTree.value) {
            val forceRefresh = categoryScanForceRefresh
            cancelCategoryScan()
            interruptedCategoryForceRefresh = forceRefresh
        } else {
            fileSelection.pause()
            _categoryScanFailure.value?.let { _categoryScanFailure.value = CategoryScanFailure(it.group, it.message) }
        }
    }

    fun onSearchKeywordChange(value: String) {
        if (!isPageActive() || _searchKeyword.value == value) return
        _searchKeyword.value = value
        cancelSearch()
        cancelCategoryScan()
        _hasSearched.value = false
        _searchFailure.value = null
        val mode = _searchMode.value
        hasResultsCache.remove(mode)
        clearResults(mode)
        if (mode != SearchMode.FILE_SEARCH && value.isNotBlank() && isSearchPageActive()) {
            autoSearchJob = viewModelScope.launch {
                delay(300.milliseconds)
                autoSearchJob = null
                performSearch()
            }
        }
    }

    fun onSearchModeChange(mode: SearchMode) {
        val prev = _searchMode.value
        if (!isPageActive() || mode == prev) return

        exactFiles.invalidate()
        cancelSearch()
        _searchFailure.value = null
        cachedKeywords[prev] = _searchKeyword.value
        persistManualSelections(prev)

        if (prev == SearchMode.VOICE_ONLY || prev == SearchMode.ALL_CATEGORIES) {
            cachedCharacterGroups[prev] = _characterGroups.value
            cachedCharacterAvatars[prev] = _characterAvatars.value
            // An unfinished tree has no usable detail page to restore on returning to this mode.
            cachedSelectedGroup[prev] = _selectedGroup.value.takeUnless { _isScanningTree.value || _categoryScanFailure.value != null }
            cachedSubCategories[prev] = _subCategories.value
            cachedCheckedCategories[prev] = _checkedCategories.value
        } else if (prev == SearchMode.PORTRAIT) {
            cachedPortraitCharacters[prev] = _portraitCharacters.value
            cachedCharacterAvatars[prev] = _characterAvatars.value
        }

        clearSelectedGroup()
        _searchMode.value = mode
        _hasSearched.value = false

        if (mode == SearchMode.FILE_SEARCH) {
            _searchKeyword.value = cachedKeywords[mode] ?: ""
            _hasSearched.value = mode in hasResultsCache
            if (!_hasSearched.value) {
                _fileSearchResults.value = emptyList()
                _fileSearchSelectedUrls.value = emptySet()
            }
        } else if (mode == SearchMode.VOICE_ONLY || mode == SearchMode.ALL_CATEGORIES) {
            _searchKeyword.value = cachedKeywords[mode] ?: "角色"
            restoreManualSelections(mode)
            if (mode in hasResultsCache) {
                _characterGroups.value = cachedCharacterGroups[mode] ?: emptyList()
                _characterAvatars.value = cachedCharacterAvatars[mode] ?: emptyMap()
                _selectedGroup.value = cachedSelectedGroup[mode]
                _subCategories.value = cachedSubCategories[mode] ?: emptyList()
                _checkedCategories.value = cachedCheckedCategories[mode] ?: emptyList()
                _hasSearched.value = true
                hydrateAvatars()
                return
            }
            clearResults(mode)
            performSearch()
        } else {
            _searchKeyword.value = cachedKeywords[mode] ?: "角色"
            if (mode in hasResultsCache) {
                _portraitCharacters.value = cachedPortraitCharacters[mode] ?: emptyList()
                _characterAvatars.value = cachedCharacterAvatars[mode] ?: emptyMap()
                _hasSearched.value = true
                hydrateAvatars()
                return
            }
            clearResults(mode)
            performSearch()
        }
    }

    private fun isExactSearchVisible(): Boolean = _searchMode.value == SearchMode.FILE_SEARCH && _fileSearchByName.value
    private fun isSearchPageActive(): Boolean = isDownloaderVisible && isPageActive()

    internal fun isKeywordFileSearchActive(): Boolean =
        isSearchPageActive() && _searchMode.value == SearchMode.FILE_SEARCH && !_fileSearchByName.value

    internal fun setFileSearchByName(byName: Boolean) {
        if (!isSearchPageActive() || _searchMode.value != SearchMode.FILE_SEARCH || _fileSearchByName.value == byName) return
        _fileSearchByName.value = byName
        if (byName) {
            cancelSearch()
            renewSearchFailure()
        } else exactFiles.invalidate()
    }

    internal fun findExactFiles(expected: ExactFileSearchUiState, forceRefresh: Boolean) {
        exactFiles.find(expected, forceRefresh)
    }

    internal fun selectedExactFiles(expected: ExactFileSearchUiState): DownloadTask.ExactFiles? = exactFiles.selectedTask(expected)

    internal fun canRetrySearch(failure: ResourceSearchFailure): Boolean =
        isSearchPageActive() && !isExactSearchVisible() && !_isSearching.value &&
            _searchFailure.value === failure && _searchMode.value == failure.mode && _searchKeyword.value.trim() == failure.keyword

    internal fun retrySearch(failure: ResourceSearchFailure) {
        if (canRetrySearch(failure)) performSearch(forceRefresh = true)
    }

    /** Preserve the inline failure on return without authorizing an older queued action. */
    private fun renewSearchFailure() {
        _searchFailure.value?.let { _searchFailure.value = ResourceSearchFailure(it.mode, it.keyword, it.message) }
    }

    fun performSearch(forceRefresh: Boolean = false) {
        if (!isSearchPageActive() || isExactSearchVisible()) return
        val keyword = _searchKeyword.value.trim()
        if (keyword.isBlank()) return
        val mode = _searchMode.value
        if (searchJob?.isActive == true && activeSearchMode == mode && activeSearchKeyword == keyword) {
            return
        }

        recordSearchHistory(keyword)
        hasResultsCache.remove(mode)
        cancelSearch()
        cancelCategoryScan()
        val requestVersion = ++searchRequestVersion
        activeSearchMode = mode
        activeSearchKeyword = keyword
        _isSearching.value = true
        _hasSearched.value = false
        _searchFailure.value = null
        clearResults(mode)

        searchJob = viewModelScope.launch {
            var succeeded = false
            try {
                when (mode) {
                    SearchMode.VOICE_ONLY, SearchMode.ALL_CATEGORIES -> {
                        val groups = WikiEngine.searchAndGroupCharacters(
                            gameTerms.agentQuery(keyword), voiceOnly = mode == SearchMode.VOICE_ONLY, forceRefresh = forceRefresh
                        )
                        currentCoroutineContext().ensureActive()
                        if (!ownsSearch(requestVersion)) return@launch
                        _characterGroups.value = groups
                    }
                    SearchMode.PORTRAIT -> {
                        onLog?.invoke("搜索立绘角色: $keyword")
                        val characters = WikiEngine.searchPortraitCharacters(gameTerms.agentQuery(keyword), forceRefresh)
                        currentCoroutineContext().ensureActive()
                        if (!ownsSearch(requestVersion)) return@launch
                        _portraitCharacters.value = characters
                        onLog?.invoke("找到 ${characters.size} 个角色")
                    }
                    SearchMode.FILE_SEARCH -> {
                        onLog?.invoke("开始搜索文件: $keyword")
                        val results = searchForFiles(keyword, forceRefresh)
                        currentCoroutineContext().ensureActive()
                        if (!ownsSearch(requestVersion)) return@launch
                        _fileSearchResults.value = results
                        onLog?.invoke("搜索完成，共找到 ${results.size} 个文件")
                    }
                }
                succeeded = true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                currentCoroutineContext().ensureActive()
                if (!ownsSearch(requestVersion)) return@launch
                val msg = "搜索失败: ${e.message}"
                _searchFailure.value = ResourceSearchFailure(mode, keyword, msg)
                onLog?.invoke("[错误] 搜索失败: ${e.message}")
            } finally {
                if (ownsSearch(requestVersion)) {
                    val failure = _searchFailure.value
                    _isSearching.value = false
                    _hasSearched.value = succeeded || failure != null
                    if (succeeded) {
                        hasResultsCache.add(mode)
                        cachedKeywords[mode] = keyword
                    } else {
                        hasResultsCache.remove(mode)
                    }
                    searchJob = null
                    activeSearchMode = null
                    activeSearchKeyword = null
                    if (succeeded) hydrateAvatars(forceRefresh)
                    if (failure != null) _errorEvent.tryEmit(failure)
                }
            }
        }
    }

    private fun ownsSearch(version: Long): Boolean = version == searchRequestVersion && isSearchPageActive() && !isExactSearchVisible()

    private fun hydrateAvatars(forceRefresh: Boolean = false) {
        val mode = _searchMode.value
        if (!isSearchPageActive() || mode !in hasResultsCache || mode in hydratedAvatarModes || avatarJob?.isActive == true) return
        val names = when (mode) {
            SearchMode.VOICE_ONLY, SearchMode.ALL_CATEGORIES -> _characterGroups.value.map { it.characterName }
            SearchMode.PORTRAIT -> _portraitCharacters.value
            SearchMode.FILE_SEARCH -> return
        }
        if (names.isEmpty()) return

        // One batch after the result is available. This job has no influence on search status or errors.
        val searchVersion = searchRequestVersion
        val avatarVersion = ++avatarRequestVersion
        avatarJob = viewModelScope.launch {
            try {
                val avatars = WikiEngine.readCharacterAvatars(names, forceRefresh)
                currentCoroutineContext().ensureActive()
                if (ownsSearch(searchVersion) && avatarVersion == avatarRequestVersion) {
                    _characterAvatars.value = if (avatars.complete) avatars.urls else _characterAvatars.value + avatars.urls
                    if (avatars.complete) hydratedAvatarModes.add(mode)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // The names are usable with placeholders even when the decoration request fails.
            }
        }
    }

    private fun cancelAvatarHydration() {
        avatarRequestVersion++
        avatarJob?.cancel()
        avatarJob = null
    }

    private fun cancelSearch() {
        searchRequestVersion++
        autoSearchJob?.cancel()
        autoSearchJob = null
        val previous = searchJob
        searchJob = null
        activeSearchMode = null
        activeSearchKeyword = null
        _isSearching.value = false
        cancelAvatarHydration()
        previous?.cancel()
    }

    private fun clearResults(mode: SearchMode) {
        hydratedAvatarModes.remove(mode)
        when (mode) {
            SearchMode.VOICE_ONLY, SearchMode.ALL_CATEGORIES -> {
                _characterGroups.value = emptyList()
                _characterAvatars.value = emptyMap()
                _selectedGroup.value = null
                _subCategories.value = emptyList()
                _checkedCategories.value = emptyList()
            }
            SearchMode.PORTRAIT -> {
                _portraitCharacters.value = emptyList()
                _characterAvatars.value = emptyMap()
            }
            SearchMode.FILE_SEARCH -> {
                _fileSearchResults.value = emptyList()
                _fileSearchSelectedUrls.value = emptySet()
            }
        }
    }

    fun onSelectGroup(group: CharacterGroup) {
        val mode = _searchMode.value
        if (!isPageActive() || (mode != SearchMode.VOICE_ONLY && mode != SearchMode.ALL_CATEGORIES)) return
        _selectedGroup.value = group
        scanGroup(group)
    }

    internal fun retryCategoryScan(failure: CategoryScanFailure) {
        if (isPageActive() && _categoryScanFailure.value === failure && _selectedGroup.value == failure.group) {
            scanGroup(failure.group, forceRefresh = true)
        }
    }

    private fun scanGroup(group: CharacterGroup, forceRefresh: Boolean = false) {
        cancelCategoryScan()
        val scanVersion = categoryScanVersion
        _subCategories.value = emptyList()
        _checkedCategories.value = emptyList()
        categoryScanForceRefresh = forceRefresh
        _isScanningTree.value = true
        categoryScanJob = viewModelScope.launch {
            try {
                val cats = scanCategoryTrees(listOf(group.rootCategory) + group.subCategories, forceRefresh)
                currentCoroutineContext().ensureActive()
                if (!ownsCategoryScan(scanVersion, group)) return@launch
                _subCategories.value = cats
                _checkedCategories.value = cats.toList()
            } catch (e: CancellationException) {
                currentCoroutineContext().ensureActive()
                if (ownsCategoryScan(scanVersion, group)) {
                    _categoryScanFailure.value = CategoryScanFailure(group, "读取已中断，请重试")
                }
            } catch (e: Exception) {
                currentCoroutineContext().ensureActive()
                if (ownsCategoryScan(scanVersion, group)) {
                    val message = e.message?.takeIf { it.isNotBlank() }?.let { "分类扫描失败：$it" } ?: "分类扫描失败"
                    _categoryScanFailure.value = CategoryScanFailure(group, message)
                    onLog?.invoke("[错误] $message")
                }
            } finally {
                if (ownsCategoryScan(scanVersion, group)) {
                    _isScanningTree.value = false
                    categoryScanJob = null
                }
            }
        }
    }

    private fun ownsCategoryScan(version: Long, group: CharacterGroup): Boolean =
        version == categoryScanVersion && _selectedGroup.value == group && isPageActive()

    fun clearSelectedGroup() {
        cancelCategoryScan()
        _selectedGroup.value = null
        _subCategories.value = emptyList()
        _checkedCategories.value = emptyList()
    }

    private fun cancelCategoryScan() {
        categoryScanVersion++
        interruptedCategoryForceRefresh = null
        fileSelection.close()
        categoryScanJob?.cancel()
        categoryScanJob = null
        _categoryScanFailure.value = null
        _isScanningTree.value = false
    }

    fun setCategoryChecked(cat: String, checked: Boolean) {
        if (!isPageActive() || cat !in _subCategories.value) return
        val current = _checkedCategories.value.toMutableList()
        if (checked) { if (cat !in current) current.add(cat) } else current.remove(cat)
        _checkedCategories.value = current
    }

    fun checkAllCategories() { if (isPageActive()) _checkedCategories.value = _subCategories.value.toList() }
    fun uncheckAllCategories() { if (isPageActive()) _checkedCategories.value = emptyList() }

    fun toggleFileSearchSelection(url: String) {
        if (!isKeywordFileSearchActive() || _fileSearchResults.value.none { it.second == url }) return
        val current = _fileSearchSelectedUrls.value.toMutableSet()
        if (url in current) current.remove(url) else current.add(url)
        _fileSearchSelectedUrls.value = current
    }

    fun selectAllFileSearchResults() {
        if (!isKeywordFileSearchActive()) return
        _fileSearchSelectedUrls.value = _fileSearchResults.value.map { it.second }.toSet()
    }

    fun clearFileSearchSelection() { if (isKeywordFileSearchActive()) _fileSearchSelectedUrls.value = emptySet() }

    fun invertFileSearchSelection() {
        if (!isKeywordFileSearchActive()) return
        val current = _fileSearchSelectedUrls.value
        _fileSearchSelectedUrls.value = _fileSearchResults.value
            .map { it.second }
            .filterNot { it in current }
            .toSet()
    }

    // ── 分类文件选择对话框 ──

    fun openFileDialog(cat: String) {
        val selectionMode = _searchMode.value
        if (!isPageActive() || cat !in _subCategories.value) return
        fileSelection.open(cat, selectionMode, manualSelectionsByMode[selectionMode]?.get(cat))
    }

    internal fun retryFileDialog(failure: CategoryFileSelectionFailure) = fileSelection.retry(failure)
    fun closeFileDialog() = fileSelection.close()

    fun toggleDialogFileSelection(url: String) {
        fileSelection.toggle(url)
    }

    fun selectAllDialogFiles() {
        fileSelection.selectAll()
    }

    fun clearDialogSelection() = fileSelection.clear()

    fun invertDialogSelection() {
        fileSelection.invert()
    }

    fun confirmFileDialog() {
        val selectionMode = _searchMode.value
        val [cat, selectedFiles] = fileSelection.confirm(selectionMode) ?: return

        val selections = manualSelectionsByMode.getOrPut(selectionMode) { mutableMapOf() }
        selections[cat] = selectedFiles
        _manualSelectionMap.value = selections.toMap()

        val checked = _checkedCategories.value.toMutableList()
        if (selectedFiles.isNotEmpty() && cat !in checked) {
            checked.add(cat)
            _checkedCategories.value = checked
        }
    }

    private fun persistManualSelections(mode: SearchMode) {
        if (mode != SearchMode.VOICE_ONLY && mode != SearchMode.ALL_CATEGORIES) return
        manualSelectionsByMode[mode] = _manualSelectionMap.value.toMutableMap()
    }

    private fun restoreManualSelections(mode: SearchMode) {
        _manualSelectionMap.value = manualSelectionsByMode[mode]?.toMap().orEmpty()
    }
}
