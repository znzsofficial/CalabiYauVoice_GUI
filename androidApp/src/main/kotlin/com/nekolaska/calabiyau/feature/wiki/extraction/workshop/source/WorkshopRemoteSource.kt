package com.nekolaska.calabiyau.feature.wiki.extraction.workshop.source

import com.nekolaska.calabiyau.core.cache.OfflineCache
import com.nekolaska.calabiyau.core.network.NetworkMonitor
import com.nekolaska.calabiyau.core.wiki.UnusableWikiHtml
import com.nekolaska.calabiyau.core.wiki.WikiParseSource
import com.nekolaska.calabiyau.feature.wiki.extraction.source.ExtractionCatalogRemoteSource
import com.nekolaska.calabiyau.feature.wiki.extraction.workshop.model.WORKSHOP_PAGE
import com.nekolaska.calabiyau.feature.wiki.extraction.workshop.model.WorkshopPage
import com.nekolaska.calabiyau.feature.wiki.extraction.workshop.parser.*
import data.SharedJson
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.*
import util.buildParseUrl

internal data class WorkshopSnapshot(val page: WorkshopPage, val offline: Boolean, val ageMs: Long)

internal object WorkshopRemoteSource {
    const val CACHE_KEY = "extraction_workshop_v1"
    private val cacheType = OfflineCache.Type.ITEMS
    private data class ValidatedPayload(val raw: String, val fromDisk: Boolean, val page: WorkshopPage)

    fun parsePayload(payload: String, fromDisk: Boolean = false): WorkshopPage {
        val root = try { SharedJson.parseToJsonElement(payload) as? JsonObject } catch (_: SerializationException) { null }
        if (root == null || "error" in root) broken("工坊响应格式异常")
        val parse = root["parse"] as? JsonObject ?: broken("缺少工坊页面")
        if ((parse["title"] as? JsonPrimitive)?.content != WORKSHOP_PAGE) broken("页面不是弦溯战线工坊")
        fun text(field: String): String {
            val node = parse[field]
            return ((node as? JsonPrimitive) ?: (node as? JsonObject)?.get("*") as? JsonPrimitive)
                ?.takeIf { it.isString }?.content?.takeIf(String::isNotBlank) ?: broken("工坊响应缺少$field")
        }
        return WorkshopParser.parse(text("text"), text("wikitext"), allowLegacyTierDeclarations = fromDisk)
    }

    private suspend fun readRawCache(): OfflineCache.CacheResult? = OfflineCache.getEntry(cacheType, CACHE_KEY)?.let {
        OfflineCache.CacheResult(it.content, true, it.ageMs)
    }

    suspend fun readCache(): WorkshopSnapshot? = readRawCache()?.let {
        WorkshopSnapshot(parsePayload(it.payload, fromDisk = true), true, it.ageMs)
    }

    suspend fun fetch(forceRefresh: Boolean) = fetchValidated { validate ->
        OfflineCache.fetchWithPolicy(cacheType, CACHE_KEY, forceRefresh, { validate(it, true) }) { ticket ->
            val route = OfflineCache.defaultRoute()
            WikiParseSource.fetchArticlePayload(WORKSHOP_PAGE, validate,
                online = route == NetworkMonitor.Route.VALIDATED,
                tryNetworkOnMiss = route == NetworkMonitor.Route.UNVALIDATED,
                network = {
                    ExtractionCatalogRemoteSource.get(buildParseUrl("https://wiki.biligame.com/klbq/api.php", WORKSHOP_PAGE, "text|wikitext"))
                },
                read = ::readRawCache,
                publish = { OfflineCache.put(ticket, it) }
            )
        }
    }

    /** Validation happens before publication, including force refresh. Reuse that parse only for
     * the actual winning payload; a single-flight follower may receive another reader's result. */
    internal suspend fun fetchValidated(load: suspend ((String, Boolean) -> Boolean) -> OfflineCache.CacheResult?): WorkshopSnapshot? {
        var validated: ValidatedPayload? = null
        var rejected: WorkshopFormat? = null
        val result = try {
            load { payload, fromDisk ->
                try {
                    validated = ValidatedPayload(payload, fromDisk, parsePayload(payload, fromDisk))
                    true
                } catch (e: WorkshopFormat) {
                    rejected = e
                    false
                }
            }
        } catch (e: UnusableWikiHtml) {
            // The source policy throws inside the shared flight, including for its followers.
            throw rejected ?: WorkshopFormat(e.message.orEmpty())
        } ?: return null
        val page = validated?.takeIf { it.raw == result.payload && it.fromDisk == result.isFromCache }?.page
            ?: parsePayload(result.payload, result.isFromCache)
        return WorkshopSnapshot(page, result.isFromCache, result.ageMs)
    }
}
