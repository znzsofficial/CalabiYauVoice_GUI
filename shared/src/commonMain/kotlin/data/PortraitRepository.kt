package data

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import portrait.*

/**
 * 立绘仓库 —— 共享业务逻辑。
 *
 * 通过函数参数注入 Wiki API 调用，避免直接依赖平台特定的 WikiEngine。
 * 各平台的 WikiEngine 或 PortraitRepository 代理负责提供具体实现。
 */
object PortraitRepositoryCore {
    private val indexLock = Mutex()
    private var portraitFilesByCharacterCache: Map<String, List<Pair<String, String>>>? = null

    suspend fun searchCharacters(
        keyword: String,
        fetchFilesInCategory: suspend (String, Boolean) -> List<Pair<String, String>>,
        searchFilesFn: suspend (String, Boolean) -> List<Pair<String, String>>,
        getAllCharacterNames: suspend () -> List<String>,
        forceRefresh: Boolean = false
    ): List<String> {
        return searchCharacterNames(
            ensurePortraitFilesByCharacter(fetchFilesInCategory, getAllCharacterNames, forceRefresh).keys,
            keyword
        )
    }

    suspend fun loadCharacterPortraitCatalog(
        characterName: String,
        fetchFilesInCategory: suspend (String, Boolean) -> List<Pair<String, String>>,
        searchFilesFn: suspend (String, Boolean) -> List<Pair<String, String>>,
        getAllCharacterNames: suspend () -> List<String>,
        forceRefresh: Boolean = false
    ): CharacterPortraitCatalog {
        val characterIndex = ensurePortraitFilesByCharacter(fetchFilesInCategory, getAllCharacterNames, forceRefresh)
        val indexedFiles = findArchivedFilesForCharacter(characterIndex, characterName)
        val files = indexedFiles.ifEmpty { searchFilesFn(characterName, false) }
        return buildPortraitCatalog(characterName, files)
    }

    private suspend fun ensurePortraitFilesByCharacter(
        fetchFilesInCategory: suspend (String, Boolean) -> List<Pair<String, String>>,
        getAllCharacterNames: suspend () -> List<String>,
        forceRefresh: Boolean
    ): Map<String, List<Pair<String, String>>> = indexLock.withLock {
        if (!forceRefresh) portraitFilesByCharacterCache?.let { return@withLock it }

        val illustrationFiles = PORTRAIT_SOURCE_CATEGORIES.flatMap { category ->
            fetchFilesInCategory(category, false)
        }
        val previewFiles = PREVIEW_SOURCE_CATEGORIES.flatMap { category ->
            fetchFilesInCategory(category, false)
        }
        val rawGrouped = groupRawPortraitFiles(illustrationFiles + previewFiles)

        val officialNames = getAllCharacterNames()
        val remapped = remapPortraitFilesToOfficialNames(rawGrouped, officialNames)
            .filterKeys { officialNames.contains(it) }
        currentCoroutineContext().ensureActive()
        portraitFilesByCharacterCache = remapped
        remapped
    }
}

/**
 * 立绘仓库统一门面 —— 双端共用。
 *
 * 各平台在启动时通过 [init] 注入 WikiEngine 的函数引用，
 * 之后即可在任何地方直接调用 [searchCharacters] / [loadCharacterPortraitCatalog]。
 */
object PortraitRepository {

    private data class Sources(
        val fetchFilesInCategory: suspend (String, Boolean, Boolean) -> List<Pair<String, String>>,
        val searchFiles: suspend (String, Boolean, Boolean) -> List<Pair<String, String>>,
        val getAllCharacterNames: suspend (Boolean) -> List<String>
    )

    private lateinit var sources: Sources

    /**
     * 初始化立绘仓库，注入平台特定的 WikiEngine 函数。
     * 须在首次使用前调用一次（推荐在 Application / main 中调用）。
     */
    fun init(
        fetchFilesInCategory: suspend (String, Boolean) -> List<Pair<String, String>>,
        searchFilesFn: suspend (String, Boolean) -> List<Pair<String, String>>,
        getAllCharacterNames: suspend () -> List<String>
    ) = initWithRefresh(
        { category, audioOnly, _ -> fetchFilesInCategory(category, audioOnly) },
        { keyword, audioOnly, _ -> searchFilesFn(keyword, audioOnly) },
        { getAllCharacterNames() }
    )

    /** The last callback parameter requests fresh Wiki metadata for that read. */
    fun initWithRefresh(
        fetchFilesInCategory: suspend (String, Boolean, Boolean) -> List<Pair<String, String>>,
        searchFilesFn: suspend (String, Boolean, Boolean) -> List<Pair<String, String>>,
        getAllCharacterNames: suspend (Boolean) -> List<String>
    ) {
        sources = Sources(fetchFilesInCategory, searchFilesFn, getAllCharacterNames)
    }

    suspend fun searchCharacters(keyword: String): List<String> = searchCharacters(keyword, forceRefresh = false)

    suspend fun searchCharacters(keyword: String, forceRefresh: Boolean): List<String> {
        val read = sources
        return PortraitRepositoryCore.searchCharacters(
            keyword, { category, audioOnly -> read.fetchFilesInCategory(category, audioOnly, forceRefresh) },
            { query, audioOnly -> read.searchFiles(query, audioOnly, forceRefresh) },
            { read.getAllCharacterNames(forceRefresh) }, forceRefresh
        )
    }

    suspend fun loadCharacterPortraitCatalog(characterName: String): CharacterPortraitCatalog =
        loadCharacterPortraitCatalog(characterName, forceRefresh = false)

    suspend fun loadCharacterPortraitCatalog(characterName: String, forceRefresh: Boolean): CharacterPortraitCatalog {
        val read = sources
        return PortraitRepositoryCore.loadCharacterPortraitCatalog(
            characterName, { category, audioOnly -> read.fetchFilesInCategory(category, audioOnly, forceRefresh) },
            { query, audioOnly -> read.searchFiles(query, audioOnly, forceRefresh) },
            { read.getAllCharacterNames(forceRefresh) }, forceRefresh
        )
    }
}
