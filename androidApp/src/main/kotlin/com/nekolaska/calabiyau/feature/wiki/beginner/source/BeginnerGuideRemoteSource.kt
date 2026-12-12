package com.nekolaska.calabiyau.feature.wiki.beginner.source

import com.nekolaska.calabiyau.core.cache.OfflineCache
import com.nekolaska.calabiyau.core.wiki.WikiArticleLoader
import com.nekolaska.calabiyau.core.wiki.WikiArticleRequest
import com.nekolaska.calabiyau.core.wiki.WikiArticleValidation
import com.nekolaska.calabiyau.core.wiki.WikiParseSource
import com.nekolaska.calabiyau.feature.wiki.beginner.model.BEGINNER_GUIDE_PAGE
import com.nekolaska.calabiyau.feature.wiki.beginner.parser.BeginnerGuideParser
import data.SharedJson
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.longOrNull

internal object BeginnerGuideRemoteSource {
    const val CACHE_KEY = "beginner_guide_v1"
    private val cacheType = OfflineCache.Type.GAME_TIPS

    suspend fun fetch(forceRefresh: Boolean, load: WikiArticleLoader = WikiParseSource::loadArticle): OfflineCache.CacheResult? {
        val request = WikiArticleRequest(BEGINNER_GUIDE_PAGE, cacheType, CACHE_KEY, forceRefresh, cacheOnly = false, prop = "text|revid")
        return load(request) { raw, disk ->
            // Older clients persisted text without a revision. Only disk may use that format.
            val issue = validationIssue(raw, requireRevision = !disk)
            WikiArticleValidation(readable = issue == null, incompleteReason = issue)
        }
    }

    suspend fun readCache(): OfflineCache.CacheResult? {
        val entry = OfflineCache.getEntry(cacheType, CACHE_KEY) ?: return null
        // API repeats structural validation on reads; old/broken snapshots never become successful pages.
        return OfflineCache.CacheResult(entry.content, true, entry.ageMs)
    }

    internal fun validationIssue(payload: String, requireRevision: Boolean = false): String? = try {
        val source = envelope(payload)
        when {
            source == null -> "新人指南响应格式异常"
            requireRevision && source.revision == null -> "新人指南响应缺少修订信息"
            else -> BeginnerGuideParser.parse(source.html, source.revision).let { result ->
                if (result.canCache) null else "新人指南资料不完整：${result.issues.take(2).joinToString("；")}"
            }
        }
    } catch (e: CancellationException) { throw e }
    catch (_: Exception) { "新人指南解析失败" }

    internal fun parsePayload(payload: String) = envelope(payload)?.let { BeginnerGuideParser.parse(it.html, it.revision) }

    private data class Envelope(val html: String, val revision: Long?)

    private fun envelope(payload: String): Envelope? {
        val root = runCatching { SharedJson.parseToJsonElement(payload) as? JsonObject }.getOrNull() ?: return null
        if (root["error"] != null) return null
        val parse = root["parse"] as? JsonObject ?: return null
        if ((parse["title"] as? JsonPrimitive)?.content != BEGINNER_GUIDE_PAGE) return null
        val text = parse["text"]
        val html = ((text as? JsonPrimitive) ?: (text as? JsonObject)?.get("*") as? JsonPrimitive)
            ?.takeIf { it.isString }?.content ?: return null
        val revision = parse["revid"]?.let { (it as? JsonPrimitive)?.longOrNull?.takeIf { id -> id > 0 } ?: return null }
        return Envelope(html, revision)
    }
}
