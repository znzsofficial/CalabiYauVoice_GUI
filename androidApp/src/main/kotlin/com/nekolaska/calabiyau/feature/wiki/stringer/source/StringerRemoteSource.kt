package com.nekolaska.calabiyau.feature.wiki.stringer.source

import com.nekolaska.calabiyau.core.cache.OfflineCache
import com.nekolaska.calabiyau.core.network.NetworkMonitor
import com.nekolaska.calabiyau.core.wiki.UnusableWikiHtml
import com.nekolaska.calabiyau.core.wiki.WikiEngine
import com.nekolaska.calabiyau.core.wiki.WikiParseSource
import com.nekolaska.calabiyau.core.wiki.WikiHtmlPageSourceResult
import com.nekolaska.calabiyau.core.wiki.loadCachedWikiHtmlPage
import com.nekolaska.calabiyau.feature.wiki.stringer.parser.StringerPushCardParsers
import com.nekolaska.calabiyau.feature.wiki.stringer.parser.StringerTalentParsers
import data.SharedJson
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import util.buildParseUrl
import util.buildWikiUrl

data class StringerPageSourceResult(
    val html: String,
    val isFromCache: Boolean,
    val ageMs: Long
)

object StringerRemoteSource {
    private const val API = "https://wiki.biligame.com/klbq/api.php"
    private const val PUSH_CARD_MODULE = "模块:超弦推进卡牌/Data"

    suspend fun fetchPageHtml(
        pageName: String,
        cacheKey: String,
        forceRefresh: Boolean
    ): StringerPageSourceResult? {
        if (cacheKey == "stringer_push_cards") return fetchPushCards(pageName, cacheKey, forceRefresh)
        val result = WikiParseSource.fetchHtml(
            pageName = pageName,
            cacheType = OfflineCache.Type.GAME_MODES,
            cacheKey = cacheKey,
            forceRefresh = forceRefresh,
            acceptHtml = when (cacheKey) {
                "stringer_talent_page" -> StringerTalentParsers::isComplete
                else -> null
            }
        ) ?: return null
        val html = result.html ?: return null

        return StringerPageSourceResult(
            html = html,
            isFromCache = result.isFromCache,
            ageMs = result.ageMs
        )
    }

    internal suspend fun fetchPushCards(
        pageName: String,
        cacheKey: String,
        forceRefresh: Boolean,
        fetch: suspend (String) -> String? = WikiEngine::safeGet,
        load: suspend ((String, Boolean) -> Boolean, suspend () -> String?) -> OfflineCache.CacheResult? =
            { validate, network -> loadPushCards(pageName, cacheKey, forceRefresh, validate, network) }
    ): StringerPageSourceResult? {
        var expected: Map<StringerPushCardParsers.CardIdentity, Int>? = null
        val result = load({ payload, fromDisk ->
            val html = pushCardHtml(payload, pageName, fromDisk)
            when {
                html == null -> false
                fromDisk -> StringerPushCardParsers.isComplete(html)
                else -> expected?.let { StringerPushCardParsers.matchesExpectedCards(html, it) } == true
            }
        }) {
            val payload = fetch(buildParseUrl(API, pageName, "text")) ?: return@load null
            if (pushCardHtml(payload, pageName, fromDisk = false) == null) return@load payload
            val module = fetch(buildWikiUrl(API, "action" to "query", "prop" to "revisions", "titles" to PUSH_CARD_MODULE,
                "rvprop" to "content", "rvslots" to "main", "format" to "json", "formatversion" to "2")) ?: return@load null
            // The renderer emits one card per Lua row. Verify this response before publishing the existing HTML-only cache format.
            expected = pushCardModuleText(module)?.let(StringerPushCardParsers::expectedCards)
            payload
        } ?: return null
        val html = pushCardHtml(result.payload, pageName, result.isFromCache) ?: throw UnusableWikiHtml(pageName)
        return StringerPageSourceResult(html, result.isFromCache, result.ageMs)
    }

    private suspend fun loadPushCards(
        pageName: String, cacheKey: String, forceRefresh: Boolean, validate: (String, Boolean) -> Boolean,
        network: suspend () -> String?
    ): OfflineCache.CacheResult? {
        val type = OfflineCache.Type.GAME_MODES
        return OfflineCache.fetchWithPolicy(type, cacheKey, forceRefresh, { validate(it, true) }) { ticket ->
            val route = OfflineCache.defaultRoute()
            WikiParseSource.fetchArticlePayload(pageName, validate, route == NetworkMonitor.Route.VALIDATED,
                route == NetworkMonitor.Route.UNVALIDATED, network,
                read = { OfflineCache.getEntry(type, cacheKey)?.let { OfflineCache.CacheResult(it.content, true, it.ageMs) } },
                publish = { OfflineCache.put(ticket, it) })
        }
    }

    private fun pushCardHtml(payload: String, pageName: String, fromDisk: Boolean): String? = runCatching {
        val root = SharedJson.parseToJsonElement(payload).jsonObject
        if ("error" in root) return null
        val parse = root["parse"]?.jsonObject ?: return null
        val title = parse.string("title")
        if (title != pageName && !(fromDisk && "title" !in parse)) return null
        parse["text"]?.jsonObject?.string("*")?.takeIf(String::isNotBlank)
    }.getOrNull()

    private fun pushCardModuleText(payload: String): String? = runCatching {
        val root = SharedJson.parseToJsonElement(payload).jsonObject
        if ("error" in root) return null
        val page = root["query"]?.jsonObject?.get("pages")?.jsonArray?.singleOrNull()?.jsonObject ?: return null
        if (page.string("title") != PUSH_CARD_MODULE || "missing" in page || "invalid" in page) return null
        val revision = page["revisions"]?.jsonArray?.singleOrNull()?.jsonObject ?: return null
        revision["slots"]?.jsonObject?.get("main")?.jsonObject?.string("content")
    }.getOrNull()

    private fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content

    suspend fun loadCachedPageHtml(pageName: String, cacheKey: String): StringerPageSourceResult? {
        if (cacheKey == "stringer_push_cards") return loadCachedPushCards(pageName, cacheKey)
        val result: WikiHtmlPageSourceResult = loadCachedWikiHtmlPage(
            cacheType = OfflineCache.Type.GAME_MODES,
            cacheKey = cacheKey
        ) ?: return null

        return StringerPageSourceResult(
            html = result.html,
            isFromCache = result.isFromCache,
            ageMs = result.ageMs
        )
    }

    internal suspend fun loadCachedPushCards(
        pageName: String,
        cacheKey: String,
        read: suspend () -> OfflineCache.CacheEntry? = { OfflineCache.getEntry(OfflineCache.Type.GAME_MODES, cacheKey) }
    ): StringerPageSourceResult? {
        val entry = read() ?: return null
        val html = pushCardHtml(entry.content, pageName, fromDisk = true) ?: throw UnusableWikiHtml(pageName)
        return StringerPageSourceResult(html, true, entry.ageMs)
    }
}
