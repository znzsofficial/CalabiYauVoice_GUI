package com.nekolaska.calabiyau.feature.weapon.list

import com.nekolaska.calabiyau.core.cache.KeyedCachedWikiApi
import com.nekolaska.calabiyau.core.cache.OfflineCache
import com.nekolaska.calabiyau.core.network.NetworkMonitor.Route
import com.nekolaska.calabiyau.core.wiki.ImageUrlBatch
import com.nekolaska.calabiyau.core.wiki.WikiEngine
import com.nekolaska.calabiyau.core.wiki.collapseWikiWhitespace
import com.nekolaska.calabiyau.core.wiki.retainFailedWikiListGroups
import data.ApiResult
import data.ErrorKind
import data.SharedJson
import data.WikiMetadataApiFailure
import data.WikiMetadataCooldown
import data.WikiQueryFailure
import data.toErrorKind
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.jsoup.Jsoup
import util.HttpStatusFailure
import util.buildWikiUrl
import util.wikiPathEncode

/**
 * 武器列表 API（Android）。
 *
 * 通过 Semantic MediaWiki ask API 获取各分类武器列表，
 * 主武器图片通常使用 `文件:武器名-weapon.png`，旧页面也可能使用使用者名。
 */
object WeaponListApi : KeyedCachedWikiApi<WeaponListApi.WeaponListKey, List<WeaponListApi.WeaponCategoryData>>("WeaponListApi") {

    override fun shouldCache(value: List<WeaponCategoryData>): Boolean = value.all { it.isComplete }
    override fun shouldEvictUncacheableSuccess(value: List<WeaponCategoryData>): Boolean =
        value.any { it.weapons.isNotEmpty() && it.offlineAgeMs == null }

    private const val API = "https://wiki.biligame.com/klbq/api.php"
    private const val WIKI_BASE = "https://wiki.biligame.com/klbq/"
    private const val INCOMPLETE_IMAGES = "部分武器图片索引未完成查询"

    /** 武器分类 */
    enum class WeaponCategory(val displayName: String, val smwCategory: String) {
        PRIMARY("主武器", "主武器"),
        MELEE("近战武器", "近战武器"),
        SECONDARY("副武器", "副武器"),
        TACTICAL("战术道具", "战术道具")
    }

    /** 武器信息 */
    data class WeaponInfo(
        val name: String,
        val users: List<String>,    // 使用者（通用武器有多名角色）
        val type: String,           // 武器类型（自动步枪、狙击步枪等）
        val description: String,    // 武器介绍
        val wikiUrl: String,
        val imageUrl: String?       // 武器图片 URL
    ) {
        /** 列表卡片上的使用者文案：1 人显名字，多人截断为"甲 等 N 名角色"。 */
        val displayUsers: String
            get() = when (users.size) {
                0 -> ""
                1 -> users[0]
                2 -> users.joinToString("、")
                else -> "${users.first()} 等 ${users.size} 名角色"
            }
    }

    /** 分类武器数据 */
    data class WeaponCategoryData(
        val category: WeaponCategory,
        val weapons: List<WeaponInfo>,
        val loadError: String? = null,
        val imageLoadError: String? = null,
        val offlineAgeMs: Long? = null
    ) {
        internal val isComplete: Boolean get() = loadError == null && imageLoadError == null
    }

    internal fun retainFailedCategories(
        previous: List<WeaponCategoryData>,
        incoming: List<WeaponCategoryData>
    ): List<WeaponCategoryData> =
        retainFailedWikiListGroups(previous, incoming, WeaponCategoryData::category, { !it.isComplete }) { fresh, old ->
            if (fresh.weapons.isEmpty()) {
                if (fresh.loadError == null || old.weapons.isEmpty()) fresh
                else fresh.copy(weapons = old.weapons, offlineAgeMs = old.offlineAgeMs)
            } else {
                val useOldRoster = fresh.loadError != null && old.weapons.isNotEmpty()
                val roster = if (useOldRoster) old.weapons else fresh.weapons
                val freshWeapons = fresh.weapons.associateBy(WeaponInfo::name)
                val oldImages = old.weapons.associate { it.name to it.imageUrl }
                fresh.copy(
                    weapons = roster.map { weapon ->
                        val updated = freshWeapons[weapon.name] ?: return@map weapon
                        // A completed lookup can confirm that a weapon has no image.
                        val retainedImage = oldImages[weapon.name].takeIf { fresh.imageLoadError != null }
                        weapon.copy(imageUrl = updated.imageUrl ?: retainedImage)
                    },
                    offlineAgeMs = if (useOldRoster) old.offlineAgeMs else fresh.offlineAgeMs
                )
            }
        }

    data class WeaponListKey(val includeImages: Boolean)

    /**
     * 获取所有分类的武器列表（带内存缓存）。
     */
    suspend fun fetchAllCategories(
        forceRefresh: Boolean = false,
        includeImages: Boolean = true,
        cacheOnly: Boolean = false,
        allowMemoryCache: Boolean = true
    ): ApiResult<List<WeaponCategoryData>> {
        if (!forceRefresh && !cacheOnly && allowMemoryCache && !includeImages) {
            getCachedValue(WeaponListKey(false))?.let { return ApiResult.Success(it) }
            getCachedValue(WeaponListKey(true))?.let { return ApiResult.Success(it) }
        }
        if (!forceRefresh && !cacheOnly && allowMemoryCache && includeImages) {
            getCachedValue(WeaponListKey(true))?.let { return ApiResult.Success(it) }
        }
        return fetch(
            WeaponListKey(includeImages),
            forceRefresh = forceRefresh,
            cacheOnly = cacheOnly,
            allowMemoryCache = allowMemoryCache
        )
    }

    /** 内部：带缓存元数据的分类结果 */
    private data class CategoryResult(
        val data: WeaponCategoryData,
        val isFromCache: Boolean = false,
        val ageMs: Long = 0L,
        val error: ApiResult.Error? = null
    )

    override suspend fun fetchFromCache(key: WeaponListKey): ApiResult<List<WeaponCategoryData>> =
        withContext(Dispatchers.IO) {
            try {
                val results = WeaponCategory.entries.map { category ->
                    async { loadCachedCategory(category, key.includeImages) }
                }.awaitAll()

                val data = results.filterNotNull()
                if (data.isEmpty()) {
                    ApiResult.Error("没有武器列表缓存", kind = ErrorKind.NETWORK)
                } else {
                    ApiResult.Success(
                        WeaponCategory.entries.mapIndexed { index, category ->
                            results[index]?.data ?: WeaponCategoryData(category, emptyList(), "该分类暂无可用缓存")
                        },
                        isOffline = true,
                        cacheAgeMs = data.maxOfOrNull { it.ageMs } ?: 0L
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ApiResult.Error("读取武器列表缓存失败: ${e.message}", kind = e.toErrorKind())
            }
        }

    override suspend fun fetchFromNetwork(
        key: WeaponListKey,
        forceRefresh: Boolean
    ): ApiResult<List<WeaponCategoryData>> =
        withContext(Dispatchers.IO) {
            try {
                val includeImages = key.includeImages
                val results = WeaponCategory.entries.map { category ->
                    async { fetchCategory(category, forceRefresh, includeImages) }
                }.awaitAll()

                if (results.none { it.data.weapons.isNotEmpty() }) {
                    val diagnostic = results.joinToString("\n") { "${it.data.category.displayName}：${it.data.loadError}" }
                    val kind = results.mapNotNull { it.error?.kind }.distinct().singleOrNull() ?: ErrorKind.UNKNOWN
                    ApiResult.Error(diagnostic, kind)
                } else {
                    ApiResult.Success(
                        results.map { it.data },
                        isOffline = results.any { it.isFromCache },
                        cacheAgeMs = results.maxOf { it.ageMs }
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ApiResult.Error("获取武器列表失败: ${e.message}", kind = e.toErrorKind())
            }
        }

    /**
     * 获取单个分类的武器列表。
     */
    private suspend fun fetchCategory(
        category: WeaponCategory,
        forceRefresh: Boolean,
        includeImages: Boolean
    ): CategoryResult {
        return try {
            var readError: ApiResult.Error? = null
            val cacheResult = OfflineCache.fetchWithCache(
                type = OfflineCache.Type.WEAPON_LIST,
                key = "category_${category.name}",
                forceRefresh = forceRefresh,
                validatePayload = WeaponListSource::isValidPayload
            ) {
                try {
                    val payload = WeaponListSource.fetchAll { offset ->
                        val query = "[[分类:${category.smwCategory}]]|?使用者|?类型|?武器介绍|limit=100|offset=$offset"
                        val url = buildWikiUrl(API, "action" to "ask", "query" to query, "format" to "json")
                        try {
                            WikiEngine.readPublicWiki(url, forceRefresh)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            readError = weaponRosterReadError(e, offset)
                            null
                        }
                    }
                    if (payload != null && !WeaponListSource.isValidPayload(payload)) {
                        readError = ApiResult.Error("武器名单未通过完整性校验", ErrorKind.PARSE)
                        null
                    } else {
                        payload
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    readError = ApiResult.Error(e.message ?: "武器分页结构无法解析", ErrorKind.PARSE)
                    null
                }
            } ?: return failedCategory(
                category,
                readError ?: ApiResult.Error("没有可读取的武器名单或有效缓存", ErrorKind.NETWORK)
            )
            val body = cacheResult.payload

            val weapons = parseWeapons(body)
            if (weapons.isEmpty()) {
                return failedCategory(category, ApiResult.Error("查询未返回可识别的武器条目", ErrorKind.NOT_FOUND))
            }

            val imageCache = if (includeImages) {
                try { fetchWeaponImages(weapons, category, forceRefresh) }
                    catch (e: CancellationException) { throw e }
                    catch (_: Exception) { null }
            } else null
            val imageBatch = imageCache?.payload?.let(::decodeWeaponImageBatch)

            CategoryResult(
                data = WeaponCategoryData(
                    category = category,
                    weapons = imageBatch?.let { batch -> weapons.map { it.copy(imageUrl = batch.urls[it.name]) } } ?: weapons,
                    loadError = if (forceRefresh && cacheResult.isFromCache) {
                        readError?.message ?: "刷新未取得新的有效武器名单，已读取缓存"
                    } else null,
                    imageLoadError = INCOMPLETE_IMAGES.takeIf { includeImages && imageBatch?.complete != true },
                    offlineAgeMs = cacheResult.ageMs.takeIf { cacheResult.isFromCache }
                ),
                isFromCache = cacheResult.isFromCache || imageCache?.isFromCache == true,
                ageMs = maxOf(cacheResult.ageMs, imageCache?.ageMs ?: 0L)
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            failedCategory(category, ApiResult.Error("${e::class.java.simpleName}: ${e.message.orEmpty()}", e.toErrorKind()))
        }
    }

    private fun failedCategory(category: WeaponCategory, error: ApiResult.Error) =
        CategoryResult(WeaponCategoryData(category, emptyList(), loadError = error.message), error = error)

    internal fun weaponRosterReadError(error: Exception, offset: Int): ApiResult.Error {
        val status = (error as? HttpStatusFailure)?.status
        val code = (error as? WikiMetadataApiFailure)?.code
        val kind = when {
            error is WikiMetadataCooldown || status in setOf(403, 429, 503, 567) -> ErrorKind.CDN_BLOCKED
            status == 404 -> ErrorKind.NOT_FOUND
            status == 408 || status == 504 -> ErrorKind.TIMEOUT
            error is WikiQueryFailure || error is WikiMetadataApiFailure -> ErrorKind.PARSE
            else -> error.toErrorKind()
        }
        val reason = code ?: status?.let { "HTTP $it" } ?: error.message ?: error.javaClass.simpleName
        return ApiResult.Error("武器名单查询 offset=$offset：$reason", kind, httpStatus = status, apiCode = code)
    }

    private suspend fun loadCachedCategory(
        category: WeaponCategory,
        includeImages: Boolean
    ): CategoryResult? {
        return try {
            val entry = OfflineCache.getEntry(
                type = OfflineCache.Type.WEAPON_LIST,
                key = "category_${category.name}"
            ) ?: return null
            if (!WeaponListSource.isValidPayload(entry.content)) return null
            val weapons = parseWeapons(entry.content)
            if (weapons.isEmpty()) return null
            val imageCache = if (includeImages) {
                try { loadCachedWeaponImages(category) }
                    catch (e: CancellationException) { throw e }
                    catch (_: Exception) { null }
            } else null
            val images = imageCache?.payload?.let(::decodeWeaponImageBatch)

            CategoryResult(
                data = WeaponCategoryData(
                    category = category,
                    weapons = images?.let { batch -> weapons.map { it.copy(imageUrl = batch.urls[it.name]) } } ?: weapons,
                    imageLoadError = INCOMPLETE_IMAGES.takeIf { includeImages && images?.complete != true },
                    offlineAgeMs = entry.ageMs
                ),
                isFromCache = true,
                ageMs = maxOf(entry.ageMs, imageCache?.ageMs ?: 0L)
            )
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    internal fun parseWeapons(body: String): List<WeaponInfo> {
        val json = SharedJson.parseToJsonElement(body).jsonObject
        val results = json["query"]?.jsonObject?.get("results")?.jsonObject ?: return emptyList()

        return results.entries.map { (weaponName, value) ->
            val obj = value.jsonObject
            val printouts = obj["printouts"]?.jsonObject

            // 使用者是多值属性：专属武器 1 人，通用武器（如静风）多名角色
            val users = printouts?.get("使用者")?.jsonArray
                ?.mapNotNull { element ->
                    when (element) {
                        is JsonPrimitive -> element.contentOrNull
                        is JsonObject -> element["fulltext"]?.jsonPrimitive?.contentOrNull
                        else -> null
                    }?.trim()
                }
                ?.filter { it.isNotBlank() }
                ?.distinct()
                .orEmpty()
            fun valueText(key: String): String = (printouts?.get(key) as? JsonArray)?.firstOrNull()?.let {
                (it as? JsonPrimitive)?.contentOrNull ?: (it as? JsonObject)?.get("fulltext")?.jsonPrimitive?.contentOrNull
            }.orEmpty()
            val type = valueText("类型")
            val desc = cleanDescription(valueText("武器介绍"))
            val fullUrl = obj["fullurl"]?.jsonPrimitive?.content
                ?: "$WIKI_BASE${weaponName.wikiPathEncode()}"

            WeaponInfo(
                name = weaponName,
                users = users,
                type = type,
                description = desc,
                wikiUrl = fullUrl,
                imageUrl = null
            )
        }.sortedBy { it.name }
    }

    private fun cleanDescription(raw: String): String {
        if (raw.isBlank()) return ""
        val document = Jsoup.parseBodyFragment(raw)
        document.select(".smwttcontent, .smwtticon").remove()
        return document.body().text()
            .collapseWikiWhitespace()
            .trim()
    }

    private suspend fun loadCachedWeaponImages(category: WeaponCategory): OfflineCache.CacheResult? {
        val type = OfflineCache.Type.WEAPON_LIST
        val entry = OfflineCache.getEntry(type, imageCacheKey(category))
        if (entry != null && isCompleteWeaponImagePayload(entry.content)) {
            return OfflineCache.CacheResult(entry.content, true, entry.ageMs)
        }
        // v3 did not record completeness, so it can only supply offline fallback images.
        val legacy = OfflineCache.getEntry(type, "category_images_v3_${category.name}") ?: return null
        val json = runCatching { SharedJson.parseToJsonElement(legacy.content) as? JsonObject }.getOrNull() ?: return null
        val urls = json.mapNotNull { (name, value) -> weaponImageUrl(value)?.let { name to it } }.toMap()
        if (urls.isEmpty()) return null
        return OfflineCache.CacheResult(encodeWeaponImageBatch(ImageUrlBatch(urls, false)), true, legacy.ageMs)
    }

    /**
     * 批量获取武器图片 URL。
     * - 主武器命名规则：`文件:武器名-weapon.png`，兼容旧的使用者名命名
     * - 非主武器命名规则：`文件:武器-武器名.png`
     */
    private suspend fun fetchWeaponImages(
        weapons: List<WeaponInfo>,
        category: WeaponCategory,
        forceRefresh: Boolean
    ): OfflineCache.CacheResult? {
        val candidates = weapons.associate { it.name to weaponImageFileNames(it, category) }
        return OfflineCache.fetchWithPolicy(
            type = OfflineCache.Type.WEAPON_LIST,
            key = imageCacheKey(category),
            forceRefresh = forceRefresh,
            validatePayload = ::isCompleteWeaponImagePayload
        ) { ticket ->
            val route = OfflineCache.defaultRoute()
            loadWeaponImagePayload(
                online = route == Route.VALIDATED || (forceRefresh && route == Route.UNVALIDATED),
                tryNetworkOnMiss = route == Route.UNVALIDATED,
                read = { loadCachedWeaponImages(category) },
                publish = { OfflineCache.put(ticket, it) }
            ) {
                val batch = WikiEngine.readImageUrls(candidates.values.flatten(), forceRefresh)
                batch.copy(urls = candidates.mapNotNull { (weapon, names) ->
                    names.firstNotNullOfOrNull(batch.urls::get)?.let { weapon to it }
                }.toMap())
            }
        }
    }

    private fun imageCacheKey(category: WeaponCategory): String =
        "category_images_v4_${category.name}"

}

internal fun weaponImageFileNames(
    weapon: WeaponListApi.WeaponInfo,
    category: WeaponListApi.WeaponCategory
): List<String> = if (category == WeaponListApi.WeaponCategory.PRIMARY) {
    buildList {
        add("${weapon.name}-weapon.png")
        // 仅单使用者武器兼容旧命名，避免通用武器误用某位角色的专属武器图。
        val firstUser = weapon.users.singleOrNull()
        if (!firstUser.isNullOrBlank() && firstUser != weapon.name) {
            add("$firstUser-weapon.png")
        }
    }
} else {
    listOf("武器-${weapon.name}.png", "${weapon.name}-weapon.png")
}

internal suspend fun loadWeaponImagePayload(
    online: Boolean,
    tryNetworkOnMiss: Boolean,
    read: suspend () -> OfflineCache.CacheResult?,
    publish: suspend (String) -> Unit,
    network: suspend () -> ImageUrlBatch
): OfflineCache.CacheResult? {
    if (!online) {
        val cached = read()
        if (cached != null || !tryNetworkOnMiss) return cached
    }
    val fresh = network()
    if (fresh.complete && fresh.urls.isNotEmpty()) {
        val payload = encodeWeaponImageBatch(fresh)
        publish(payload)
        return OfflineCache.CacheResult(payload, false, 0L)
    }
    val cached = if (online) read() else null
    val retained = cached?.payload?.let(::decodeWeaponImageBatch)?.urls.orEmpty().filterKeys { it !in fresh.urls }
    // A completed lookup may confirm no filenames. Keep old artwork without reporting a failed lookup.
    val payload = encodeWeaponImageBatch(ImageUrlBatch(retained + fresh.urls, fresh.complete))
    return OfflineCache.CacheResult(payload, retained.isNotEmpty(), if (retained.isNotEmpty()) cached?.ageMs ?: 0L else 0L)
}

private fun isCompleteWeaponImagePayload(payload: String): Boolean =
    decodeWeaponImageBatch(payload)?.let { it.complete && it.urls.isNotEmpty() } == true

private fun encodeWeaponImageBatch(batch: ImageUrlBatch): String = buildJsonObject {
    put("complete", batch.complete)
    put("urls", buildJsonObject { batch.urls.forEach { (name, url) -> put(name, url) } })
}.toString()

internal fun decodeWeaponImageBatch(payload: String): ImageUrlBatch? {
    val root = runCatching { SharedJson.parseToJsonElement(payload) as? JsonObject }.getOrNull() ?: return null
    val complete = when (root["complete"]) {
        JsonPrimitive(true) -> true
        JsonPrimitive(false) -> false
        else -> return null
    }
    val images = root["urls"] as? JsonObject ?: return null
    val urls = images.mapValues { (_, value) -> weaponImageUrl(value) ?: return null }
    return ImageUrlBatch(urls, complete)
}

private fun weaponImageUrl(value: JsonElement): String? =
    (value as? JsonPrimitive)?.takeIf { it.isString }?.content?.takeIf { it.toHttpUrlOrNull() != null }
