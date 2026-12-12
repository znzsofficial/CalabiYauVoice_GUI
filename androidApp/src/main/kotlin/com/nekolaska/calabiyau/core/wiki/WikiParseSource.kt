package com.nekolaska.calabiyau.core.wiki

import com.nekolaska.calabiyau.core.cache.OfflineCache
import com.nekolaska.calabiyau.core.cache.fetchValidatedCachePayload
import com.nekolaska.calabiyau.core.network.NetworkMonitor
import data.ErrorKind
import data.SharedJson
import data.toErrorKind
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import util.buildParseUrl

data class WikiParseSourceResult(
    val html: String? = null,
    val wikitext: String? = null,
    val isFromCache: Boolean,
    val ageMs: Long
)

internal class UnusableWikiHtml(page: String, reason: String? = null) :
    IllegalStateException("${page}页面内容不完整" + (reason?.let { "：$it" } ?: ""))

internal data class WikiArticleRequest(
    val page: String,
    val type: OfflineCache.Type,
    val key: String,
    val force: Boolean,
    val cacheOnly: Boolean,
    val prop: String = "wikitext|text"
)
internal data class WikiArticleSnapshot<T>(
    val value: T, val isFromCache: Boolean, val ageMs: Long, val incompleteReason: String? = null,
    val fallbackKind: ErrorKind? = null
)
/** A readable response with an issue is for display only, after checking the complete disk copy. */
internal data class WikiArticleValidation(val readable: Boolean, val incompleteReason: String? = null) {
    val canCache: Boolean get() = readable && incompleteReason == null
}
internal typealias WikiArticleLoader = suspend (
    WikiArticleRequest,
    (raw: String, fromDisk: Boolean) -> WikiArticleValidation
) -> OfflineCache.CacheResult?

object WikiParseSource {
    private const val API = "https://wiki.biligame.com/klbq/api.php"

    /** Validate requested views of one revision before publishing. Dual-view readers may accept legacy disk formats. */
    internal suspend fun <T : Any> readArticle(
        request: WikiArticleRequest,
        load: WikiArticleLoader = ::loadArticle,
        parse: (wikitext: String?, html: String?) -> T?
    ): WikiArticleSnapshot<T>? = readArticleWithCompleteness(request, load, { null }, parse)

    internal suspend fun <T : Any> readArticleWithCompleteness(
        request: WikiArticleRequest,
        load: WikiArticleLoader,
        incompleteReason: (T) -> String?,
        parse: (wikitext: String?, html: String?) -> T?
    ): WikiArticleSnapshot<T>? {
        val props = request.prop.split('|')
        val memo = mutableMapOf<Boolean, Pair<String, T>>()
        fun decode(raw: String, disk: Boolean): T? {
            val source = parsePayload(raw, disk, 0, expectedTitle = request.page) ?: return null
            if (!disk || props.size == 1) {
                if ("text" in props && source.html.isNullOrBlank()) return null
                if ("wikitext" in props && source.wikitext.isNullOrBlank()) return null
            }
            return try { parse(source.wikitext, source.html) }
                catch (e: CancellationException) { throw e }
                catch (_: Exception) { null }
        }
        val result = load(request) { raw, disk ->
            val value = decode(raw, disk)?.also { memo[disk] = raw to it }
            WikiArticleValidation(value != null, value?.let(incompleteReason))
        } ?: return null
        // A single-flight follower has not necessarily seen the winning response.
        val value = memo[result.isFromCache]?.takeIf { it.first == result.payload }?.second
            ?: decode(result.payload, result.isFromCache)
            ?: throw UnusableWikiHtml(request.page)
        return WikiArticleSnapshot(value, result.isFromCache, result.ageMs, result.incompleteArticleReason, result.fallbackKind)
    }

    internal suspend fun loadArticle(
        request: WikiArticleRequest, validate: (String, Boolean) -> WikiArticleValidation
    ): OfflineCache.CacheResult? {
        val (page, type, key, force, cacheOnly) = request
        suspend fun disk() = OfflineCache.getEntry(type, key)?.let { OfflineCache.CacheResult(it.content, true, it.ageMs) }
        if (cacheOnly) return disk()?.also {
            val validation = validate(it.payload, true)
            if (!validation.canCache) throw UnusableWikiHtml(page, validation.incompleteReason)
        }
        return OfflineCache.fetchWithPolicy(type, key, force, { validate(it, true).canCache }) { ticket ->
            val route = OfflineCache.defaultRoute()
            fetchArticleWithCompleteness(page, validate, route.networkFirst(force), route == NetworkMonitor.Route.UNVALIDATED,
                // A short-lived metadata hit must not reset the age of a persistent article.
                network = { WikiEngine.readPublicWiki(buildParseUrl(API, page, request.prop), forceRefresh = true) }, read = ::disk,
                publish = { OfflineCache.put(ticket, it) })
        }
    }

    internal suspend fun fetchArticlePayload(
        page: String, valid: (String, Boolean) -> Boolean, online: Boolean, tryNetworkOnMiss: Boolean,
        network: suspend () -> String?, read: suspend () -> OfflineCache.CacheResult?, publish: suspend (String) -> Unit
    ): OfflineCache.CacheResult? = fetchArticleWithCompleteness(
        page, { raw, disk -> WikiArticleValidation(valid(raw, disk)) }, online, tryNetworkOnMiss, network, read, publish
    )

    internal suspend fun fetchArticleWithCompleteness(
        page: String, validate: (String, Boolean) -> WikiArticleValidation, online: Boolean, tryNetworkOnMiss: Boolean,
        network: suspend () -> String?, read: suspend () -> OfflineCache.CacheResult?, publish: suspend (String) -> Unit
    ): OfflineCache.CacheResult? {
        var rejected = false
        var freshIssue: String? = null
        var diskIssue: String? = null
        var partial: OfflineCache.CacheResult? = null
        var readFailure: IOException? = null
        val selected = fetchValidatedCachePayload(online,
            network = {
                val payload = try {
                    network()
                } catch (failure: IOException) {
                    currentCoroutineContext().ensureActive()
                    readFailure = failure
                    null
                }
                payload?.takeIf { raw ->
                    val result = validate(raw, false)
                    if (!result.canCache) {
                        rejected = true
                        freshIssue = result.incompleteReason
                        if (result.readable) partial = OfflineCache.CacheResult(raw, false, 0, freshIssue)
                    }
                    result.canCache
                }
            },
            read = {
                read()?.takeIf {
                    val result = validate(it.payload, true)
                    if (!result.canCache) {
                        rejected = true
                        diskIssue = result.incompleteReason
                    }
                    result.canCache
                }
            },
            publish = { currentCoroutineContext().ensureActive(); publish(it) }, validate = { true }, tryNetworkOnMiss = tryNetworkOnMiss
        )
        // Carry the refresh issue in the single-flight result, never in the raw disk payload.
        if (selected != null) {
            if (!selected.isFromCache) return selected
            val cause = readFailure?.toErrorKind() ?: if (rejected) ErrorKind.PARSE else null
            return selected.copy(incompleteArticleReason = freshIssue, fallbackKind = cause)
        }
        readFailure?.let { throw it }
        return partial ?: if (rejected) throw UnusableWikiHtml(page, freshIssue ?: diskIssue) else null
    }

    suspend fun fetchHtml(
        pageName: String,
        cacheType: OfflineCache.Type,
        cacheKey: String,
        forceRefresh: Boolean,
        acceptHtml: ((String) -> Boolean)? = null
    ): WikiParseSourceResult? = fetch(pageName, cacheType, cacheKey, "text", forceRefresh, acceptHtml)

    suspend fun fetchHtmlAndWikitext(
        pageName: String,
        cacheType: OfflineCache.Type,
        cacheKey: String,
        forceRefresh: Boolean
    ): WikiParseSourceResult? = fetch(pageName, cacheType, cacheKey, "wikitext|text", forceRefresh)

    suspend fun loadCachedHtml(
        cacheType: OfflineCache.Type,
        cacheKey: String
    ): WikiParseSourceResult? = loadCached(cacheType, cacheKey)?.takeIf { it.html != null }

    suspend fun loadCachedHtmlAndWikitext(
        cacheType: OfflineCache.Type,
        cacheKey: String
    ): WikiParseSourceResult? = loadCached(cacheType, cacheKey)?.takeIf { it.html != null && it.wikitext != null }

    private suspend fun fetch(
        pageName: String,
        cacheType: OfflineCache.Type,
        cacheKey: String,
        prop: String,
        forceRefresh: Boolean,
        acceptHtml: ((String) -> Boolean)? = null
    ): WikiParseSourceResult? {
        val url = buildParseUrl(API, pageName, prop)
        var rejected = false
        val result = OfflineCache.fetchWithCache(
            type = cacheType,
            key = cacheKey,
            forceRefresh = forceRefresh,
            validatePayload = { payload ->
                if (acceptHtml == null) isValidParsePayload(payload, prop)
                else (parsePayload(payload, false, 0)?.html?.let(acceptHtml) == true).also { if (!it) rejected = true }
            }
        ) { WikiEngine.safeGet(url) } ?: if (rejected) throw UnusableWikiHtml(pageName) else return null

        return parsePayload(result.payload, result.isFromCache, result.ageMs)
    }

    private suspend fun loadCached(
        cacheType: OfflineCache.Type,
        cacheKey: String
    ): WikiParseSourceResult? {
        val entry = OfflineCache.getEntry(cacheType, cacheKey) ?: return null
        return parsePayload(entry.content, isFromCache = true, ageMs = entry.ageMs)
    }

    internal fun isValidParsePayload(payload: String, prop: String): Boolean = runCatching {
        val result = parsePayload(payload, false, 0) ?: return@runCatching false
        ("text" !in prop.split('|') || result.html != null) &&
            ("wikitext" !in prop.split('|') || result.wikitext != null)
    }.getOrDefault(false)

    private fun parsePayload(
        payload: String,
        isFromCache: Boolean,
        ageMs: Long,
        expectedTitle: String? = null
    ): WikiParseSourceResult? {
        val root = runCatching { SharedJson.parseToJsonElement(payload) as? JsonObject }.getOrNull() ?: return null
        if (root["error"] != null) return null
        val parse = root["parse"] as? JsonObject ?: return null
        val title = (parse["title"] as? JsonPrimitive)?.takeIf { it.isString }?.content
        if (expectedTitle != null && title != expectedTitle) return null
        fun text(key: String): String? = ((parse[key] as? JsonObject)?.get("*") as? JsonPrimitive)
            ?.takeIf { it.isString }?.content
        val html = text("text")
        val wikitext = text("wikitext")
        // A present but malformed property is never a legacy single-view response.
        if (expectedTitle != null && (("text" in parse && html == null) || ("wikitext" in parse && wikitext == null))) return null
        if (html == null && wikitext == null) return null

        return WikiParseSourceResult(
            html = html,
            wikitext = wikitext,
            isFromCache = isFromCache,
            ageMs = ageMs
        )
    }
}
