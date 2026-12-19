package com.nekolaska.calabiyau.feature.wiki.extraction.source

import com.nekolaska.calabiyau.core.cache.OfflineCache
import com.nekolaska.calabiyau.core.network.NetworkMonitor
import com.nekolaska.calabiyau.core.wiki.WikiArticleLoader
import com.nekolaska.calabiyau.core.wiki.WikiArticleValidation
import com.nekolaska.calabiyau.core.wiki.WikiArticleRequest
import com.nekolaska.calabiyau.core.wiki.WikiEngine
import com.nekolaska.calabiyau.core.wiki.WikiParseLogger
import com.nekolaska.calabiyau.core.wiki.WikiParseSource
import com.nekolaska.calabiyau.feature.wiki.extraction.model.DropDifficulty
import com.nekolaska.calabiyau.feature.wiki.extraction.model.ExtractionCatalogKind
import com.nekolaska.calabiyau.feature.wiki.extraction.parser.ExtractionCatalogParsers
import com.nekolaska.calabiyau.feature.wiki.extraction.parser.ExtractionContainerParser
import com.nekolaska.calabiyau.feature.wiki.extraction.model.EXTRACTION_MODE_PAGE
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

    suspend fun fetch(kind: ExtractionCatalogKind, forceRefresh: Boolean) = readCatalog(kind, forceRefresh, false)

    suspend fun readCache(kind: ExtractionCatalogKind) = readCatalog(kind, false, true)

    internal suspend fun readCatalog(
        kind: ExtractionCatalogKind, force: Boolean, cacheOnly: Boolean, load: WikiArticleLoader = ::loadCatalogPage
    ) = WikiParseSource.readHtml(
        WikiArticleRequest(kind.pageName, OfflineCache.Type.ITEMS, kind.cacheKey, force, cacheOnly,
            legacyDiskTitles = if (kind == ExtractionCatalogKind.LOOT) setOf(null, "$EXTRACTION_MODE_PAGE/物品图鉴") else setOf(null)),
        load
    ) { ExtractionCatalogParsers.parseResult(it, kind).canCache }

    suspend fun fetchContainers(forceRefresh: Boolean) = readContainers(forceRefresh, false)

    suspend fun readContainersCache() = readContainers(false, true)

    internal suspend fun readContainers(force: Boolean, cacheOnly: Boolean, load: WikiArticleLoader = ::loadCatalogPage) =
        WikiParseSource.readHtml(
            WikiArticleRequest(CONTAINERS_PAGE, OfflineCache.Type.ITEMS, CONTAINERS_CACHE_KEY, force, cacheOnly,
                legacyDiskTitles = setOf(null)), load
        ) { ExtractionContainerParser.parseResult(it).canCache }

    internal suspend fun hasLegacyDropCache() =
        OfflineCache.getEntry(OfflineCache.Type.ITEMS, CONTAINERS_CACHE_KEY) != null ||
            OfflineCache.getEntry(OfflineCache.Type.ITEMS, ExtractionCatalogKind.DROPS.cacheKey) != null

    internal suspend fun readDropPage(
        difficulty: DropDifficulty,
        page: ExtractionDropPage,
        force: Boolean,
        cacheOnly: Boolean,
        load: WikiArticleLoader = ::loadCatalogPage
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

    private suspend fun loadCatalogPage(request: WikiArticleRequest, valid: (String, Boolean) -> WikiArticleValidation): OfflineCache.CacheResult? {
        if (request.cacheOnly) return WikiParseSource.loadArticle(request, valid)
        return OfflineCache.fetchWithPolicy(request.type, request.key, request.force, { valid(it, true).canCache }) { ticket ->
            val route = OfflineCache.defaultRoute()
            WikiParseSource.fetchArticleWithCompleteness(
                request.page, valid, route.networkFirst(request.force), route == NetworkMonitor.Route.UNVALIDATED,
                network = { get(buildParseUrl(WIKI_API, request.page, request.prop)) },
                read = { OfflineCache.getEntry(request.type, request.key)?.let { OfflineCache.CacheResult(it.content, true, it.ageMs) } },
                publish = { OfflineCache.put(ticket, it) }
            )
        }
    }
}
