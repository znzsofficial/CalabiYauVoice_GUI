package com.nekolaska.calabiyau.feature.wiki.extraction.source

import com.nekolaska.calabiyau.core.cache.OfflineCache
import com.nekolaska.calabiyau.core.network.NetworkMonitor
import com.nekolaska.calabiyau.core.wiki.WikiArticleLoader
import com.nekolaska.calabiyau.core.wiki.WikiArticleValidation
import com.nekolaska.calabiyau.core.wiki.WikiArticleRequest
import com.nekolaska.calabiyau.core.wiki.WikiEngine
import com.nekolaska.calabiyau.core.wiki.WikiHtmlPageSourceResult
import com.nekolaska.calabiyau.core.wiki.WikiParseLogger
import com.nekolaska.calabiyau.core.wiki.WikiParseSource
import com.nekolaska.calabiyau.core.wiki.loadCachedWikiHtmlPage
import com.nekolaska.calabiyau.feature.wiki.extraction.model.DropDifficulty
import com.nekolaska.calabiyau.feature.wiki.extraction.model.ExtractionCatalogKind
import com.nekolaska.calabiyau.feature.wiki.extraction.parser.ExtractionCatalogParsers
import com.nekolaska.calabiyau.feature.wiki.extraction.parser.ExtractionContainerParser
import com.nekolaska.calabiyau.feature.wiki.extraction.model.EXTRACTION_MODE_PAGE
import data.SharedJson
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import util.buildParseUrl
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import android.os.SystemClock
import kotlin.time.Duration.Companion.milliseconds

internal enum class ExtractionDropPage(val title: String) {
    CATALOG("掉落图鉴"), TABLE("掉落表格");

    fun article(difficulty: DropDifficulty) = when (this) {
        CATALOG -> difficulty.catalogPage
        TABLE -> difficulty.containersPage
    }
}

object ExtractionCatalogRemoteSource {
    const val CONTAINERS_PAGE = "$EXTRACTION_MODE_PAGE/掉落表格"
    internal const val CONTAINERS_CACHE_KEY = "extraction_drop_containers_v1"
    private const val WIKI_API = "https://wiki.biligame.com/klbq/api.php"
    private val requestMutex = Mutex()
    private var nextRequestAt = 0L

    // Serialize this feature's secondary requests and respect EdgeOne's cooling interval on failures too.
    internal suspend fun get(url: String): String? = requestMutex.withLock {
        delay((nextRequestAt - SystemClock.elapsedRealtime()).coerceAtLeast(0L).milliseconds)
        try { WikiEngine.safeGet(url) }
        finally { nextRequestAt = SystemClock.elapsedRealtime() + 6_500L }
    }

    suspend fun fetch(kind: ExtractionCatalogKind, forceRefresh: Boolean): WikiHtmlPageSourceResult? {
        val url = buildParseUrl("https://wiki.biligame.com/klbq/api.php", kind.pageName, "text")
        val result = OfflineCache.fetchWithCache(
            type = OfflineCache.Type.ITEMS, key = kind.cacheKey, forceRefresh = forceRefresh,
            validatePayload = { isValidPayload(it, kind) }
        ) { get(url) } ?: return null
        val html = htmlFromPayload(result.payload) ?: return null
        return WikiHtmlPageSourceResult(html, result.isFromCache, result.ageMs)
    }

    suspend fun readCache(kind: ExtractionCatalogKind) = loadCachedWikiHtmlPage(OfflineCache.Type.ITEMS, kind.cacheKey)

    suspend fun fetchContainers(forceRefresh: Boolean): WikiHtmlPageSourceResult? {
        val result = OfflineCache.fetchWithCache(
            type = OfflineCache.Type.ITEMS, key = CONTAINERS_CACHE_KEY, forceRefresh = forceRefresh,
            validatePayload = ::isValidContainersPayload
        ) { get(buildParseUrl("https://wiki.biligame.com/klbq/api.php", CONTAINERS_PAGE, "text")) } ?: return null
        return htmlFromPayload(result.payload)?.let { WikiHtmlPageSourceResult(it, result.isFromCache, result.ageMs) }
    }

    suspend fun readContainersCache() = loadCachedWikiHtmlPage(OfflineCache.Type.ITEMS, CONTAINERS_CACHE_KEY)

    internal suspend fun hasLegacyDropCache() =
        OfflineCache.getEntry(OfflineCache.Type.ITEMS, CONTAINERS_CACHE_KEY) != null ||
            OfflineCache.getEntry(OfflineCache.Type.ITEMS, ExtractionCatalogKind.DROPS.cacheKey) != null

    internal suspend fun readDropPage(
        difficulty: DropDifficulty,
        page: ExtractionDropPage,
        force: Boolean,
        cacheOnly: Boolean,
        load: WikiArticleLoader = ::loadSplitDropPage
    ) = WikiParseSource.readArticle(
        WikiArticleRequest(
            page.article(difficulty), OfflineCache.Type.ITEMS,
            "extraction_drop_${page.name.lowercase()}_${difficulty.key}_v1", force, cacheOnly, prop = "text"
        ), load
    ) { _, html ->
        html ?: return@readArticle null
        val parsed = when (page) {
            ExtractionDropPage.CATALOG -> ExtractionCatalogParsers.parseSplitArticle(html, difficulty)
            ExtractionDropPage.TABLE -> ExtractionContainerParser.parseResult(html, difficulty)
        }
        if (page == ExtractionDropPage.TABLE && parsed.issues.isNotEmpty()) {
            WikiParseLogger.warnMalformed("ExtractionContainers.${difficulty.name}", parsed.issues.take(8).joinToString("; "), html)
        }
        parsed.entries.takeIf { parsed.canCache }
    }

    private suspend fun loadSplitDropPage(request: WikiArticleRequest, valid: (String, Boolean) -> WikiArticleValidation): OfflineCache.CacheResult? {
        if (request.cacheOnly) return WikiParseSource.loadArticle(request, valid)
        return OfflineCache.fetchWithPolicy(request.type, request.key, request.force, { valid(it, true).canCache }) { ticket ->
            val route = OfflineCache.defaultRoute()
            WikiParseSource.fetchArticleWithCompleteness(
                request.page, valid, route == NetworkMonitor.Route.VALIDATED, route == NetworkMonitor.Route.UNVALIDATED,
                network = { get(buildParseUrl(WIKI_API, request.page, request.prop)) },
                read = { OfflineCache.getEntry(request.type, request.key)?.let { OfflineCache.CacheResult(it.content, true, it.ageMs) } },
                publish = { OfflineCache.put(ticket, it) }
            )
        }
    }

    internal fun isValidContainersPayload(payload: String): Boolean = runCatching {
        htmlFromPayload(payload)?.let { ExtractionContainerParser.parseResult(it).canCache } == true
    }.getOrDefault(false)

    internal fun isValidPayload(payload: String, kind: ExtractionCatalogKind): Boolean = runCatching {
        val html = htmlFromPayload(payload) ?: return@runCatching false
        ExtractionCatalogParsers.parseResult(html, kind).canCache
    }.getOrDefault(false)

    private fun htmlFromPayload(payload: String): String? {
        val root = runCatching { SharedJson.parseToJsonElement(payload) as? JsonObject }.getOrNull() ?: return null
        if (root["error"] != null) return null
        val parse = root["parse"] as? JsonObject ?: return null
        val html = (parse["text"] as? JsonObject)?.get("*") as? JsonPrimitive
        return html?.takeIf { it.isString }?.content
    }
}
