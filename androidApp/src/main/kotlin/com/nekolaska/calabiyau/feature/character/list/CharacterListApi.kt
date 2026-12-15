package com.nekolaska.calabiyau.feature.character.list

import com.nekolaska.calabiyau.core.cache.CachedWikiApi
import com.nekolaska.calabiyau.core.cache.OfflineCache
import com.nekolaska.calabiyau.core.wiki.WikiEngine
import com.nekolaska.calabiyau.core.wiki.retainFailedWikiListGroups
import com.nekolaska.calabiyau.core.wiki.WikiListReader
import data.WikiReadPriority
import data.ApiResult
import data.ErrorKind
import data.SharedJson
import data.ioApiCall
import data.toErrorKind
import kotlinx.coroutines.CancellationException
import util.buildWikiUrl

/**
 * 角色列表 API（Android）。
 *
 * 通过 MediaWiki parse API 渲染 `{{阵营角色|阵营名}}` 模板，
 * 从返回的 HTML 中提取角色名、链接和图片 URL。
 */
object CharacterListApi : CachedWikiApi<List<CharacterListApi.FactionData>>("CharacterListApi", OfflineCache.LIST_FRESH_MS) {

    override fun shouldCache(value: List<FactionData>): Boolean = isComplete(value) && value.none { it.portraitsPending }

    internal fun isComplete(groups: List<FactionData>): Boolean =
        groups.map { it.faction } == FACTIONS && groups.all { it.loadError == null && !it.isBundled && it.characters.isNotEmpty() }

    private const val API = "https://wiki.biligame.com/klbq/api.php"

    private suspend fun cachedPortraits(faction: String) =
        decodePortraits(OfflineCache.getEntry(OfflineCache.Type.CHARACTER_LIST, "portraits_$faction"))

    /** 四个阵营（与 Wiki 首页"超弦体 & 晶源体"内容块一致） */
    val FACTIONS = listOf("欧泊", "剪刀手", "乌尔比诺", "晶源体")

    data class CharacterInfo(
        val name: String,
        val wikiUrl: String,
        val imageUrl: String,
        val portraitUrl: String? = null
    )

    data class FactionData(
        val faction: String,
        val characters: List<CharacterInfo>,
        val loadError: String? = null,
        val offlineAgeMs: Long? = null,
        val isBundled: Boolean = false,
        val portraitsPending: Boolean = false
    )

    internal fun retainFailedFactions(previous: List<FactionData>, incoming: List<FactionData>): List<FactionData> =
        retainFailedWikiListGroups(previous, incoming, FactionData::faction, { it.loadError != null }) { fresh, old ->
            if (old.characters.isEmpty() || (old.isBundled && fresh.characters.isNotEmpty())) fresh
            else old.copy(loadError = fresh.loadError)
        }

    /**
     * 获取所有阵营的角色列表。
     * 返回按 [FACTIONS] 顺序排列的结果。
     */
    suspend fun fetchAllFactions(
        forceRefresh: Boolean = false,
        cacheOnly: Boolean = false,
        allowMemoryCache: Boolean = true
    ): ApiResult<List<FactionData>> = fetch(
        forceRefresh = forceRefresh,
        cacheOnly = cacheOnly,
        allowMemoryCache = allowMemoryCache
    )

    override suspend fun fetchFromCache() = ioApiCall("读取角色列表缓存失败") {
        loadFactions("所有阵营缓存加载失败") {
            fetchFaction(it, forceRefresh = false, cacheOnly = true, saved = cachedPortraits(it))
        }
    }

    override suspend fun fetchFromNetwork(forceRefresh: Boolean) = readFactions(forceRefresh)

    internal suspend fun refreshFactions(
        forceRefresh: Boolean,
        preferred: () -> Int,
        onFaction: suspend (FactionData) -> Unit
    ) = fetchAndCache { readFactions(forceRefresh, preferred, onFaction) }

    private suspend fun readFactions(
        forceRefresh: Boolean,
        preferred: () -> Int = { 0 },
        onFaction: suspend (FactionData) -> Unit = {}
    ) = ioApiCall("获取角色列表失败") {
        val tickets = FACTIONS.associateWith { OfflineCache.captureWrite(OfflineCache.Type.CHARACTER_LIST, "portraits_$it") }
        val saved = mutableMapOf<String, Map<String, PortraitEntry>>()
        val result = loadFactions("所有阵营加载失败", preferred, onFaction) { faction ->
            val portraits = cachedPortraits(faction)
            saved[faction] = portraits
            fetchFaction(faction, forceRefresh, false, portraits, preferred, onFaction)
        }
        when (result) {
            is ApiResult.Error -> result
            is ApiResult.Success -> result.copy(value = enrichPortraits(
                result.value, forceRefresh, read = { saved.getValue(it) },
                publish = { faction, portraits ->
                    OfflineCache.put(tickets.getValue(faction), SharedJson.encodeToString(portraits))
                }
            ))
        }
    }

    // Keep the remaining templates out of the request queue so a tab change can promote the next read.
    internal suspend fun loadFactions(
        allFailed: String,
        preferred: () -> Int = { 0 },
        onFaction: suspend (FactionData) -> Unit = {},
        load: suspend (String) -> ApiResult<FactionData>
    ): ApiResult<List<FactionData>> {
        val remaining = FACTIONS.indices.toMutableSet()
        val byIndex = mutableMapOf<Int, ApiResult<FactionData>>()
        while (remaining.isNotEmpty()) {
            val index = preferred().takeIf { it in remaining } ?: remaining.first()
            remaining.remove(index)
            val result = load(FACTIONS[index])
            byIndex[index] = result
            if (result is ApiResult.Success) onFaction(result.value)
        }
        val results = FACTIONS.indices.map(byIndex::getValue)
        val successes = results.filterIsInstance<ApiResult.Success<FactionData>>()
        if (successes.isEmpty()) {
            val first = results.firstNotNullOf { it as? ApiResult.Error }
            return first.copy(message = "$allFailed: ${first.message}")
        }
        val factions = results.mapIndexed { index, result ->
            when (result) {
                is ApiResult.Success -> result.value
                is ApiResult.Error -> FactionData(FACTIONS[index], emptyList(), result.message)
            }
        }
        return ApiResult.Success(factions, isOffline = successes.any { it.isOffline }, cacheAgeMs = successes.maxOf { it.cacheAgeMs },
            fallbackKind = successes.firstNotNullOfOrNull { it.fallbackKind })
    }

    private suspend fun fetchFaction(
        faction: String,
        forceRefresh: Boolean,
        cacheOnly: Boolean,
        saved: Map<String, PortraitEntry>,
        preferred: () -> Int = { 0 },
        preview: suspend (FactionData) -> Unit = {}
    ): ApiResult<FactionData> {
        fun row(items: List<CharacterInfo>, age: Long?, error: String? = null) =
            FactionData(faction, items.map { it.copy(portraitUrl = saved[it.name]?.url) }, error, age)
        return try {
            val result = WikiListReader(CharacterListParser::decode).read(
                OfflineCache.Type.CHARACTER_LIST, "faction_$faction", cacheOnly, forceRefresh,
                preview = { items, age -> preview(row(items, age)) }
            ) {
                val url = buildWikiUrl(API, "action" to "parse", "text" to "{{阵营角色|$faction}}",
                    "prop" to "text", "contentmodel" to "wikitext", "format" to "json")
                val priority = if (faction == FACTIONS.getOrNull(preferred())) WikiReadPriority.INTERACTIVE else WikiReadPriority.PAGE
                WikiEngine.readPublicWiki(url, forceRefresh = true, priority)
            } ?: return ApiResult.Error("没有可用的 $faction 名单", kind = ErrorKind.NETWORK)
            val source = result.source
            ApiResult.Success(
                row(result.items, source.ageMs.takeIf { source.isFallback }, result.refreshError(forceRefresh, faction)),
                source.isFallback, source.listAgeMs, source.fallbackKind
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            ApiResult.Error("加载 $faction 失败: ${e.message}", kind = e.toErrorKind())
        }
    }
}
