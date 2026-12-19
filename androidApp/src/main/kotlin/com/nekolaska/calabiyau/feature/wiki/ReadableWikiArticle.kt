package com.nekolaska.calabiyau.feature.wiki

import com.nekolaska.calabiyau.core.cache.CachedWikiApi
import com.nekolaska.calabiyau.core.cache.OfflineCache
import com.nekolaska.calabiyau.core.wiki.UnusableWikiHtml
import com.nekolaska.calabiyau.core.wiki.WikiArticleLoader
import com.nekolaska.calabiyau.core.wiki.WikiArticleRequest
import com.nekolaska.calabiyau.core.wiki.WikiParseSource
import data.ApiResult
import data.ErrorKind
import data.ioApiCall

/** Coverage is measured against the declarations in this response, never an older row count. */
internal data class ParsedWikiPage<T : Any>(val value: T, val readable: Boolean, val complete: Boolean)

/** The legacy HTML methods and the native reader must accept exactly the same payloads. */
internal class ReadableWikiArticle<T : Any>(
    private val page: String,
    private val type: OfflineCache.Type,
    private val key: String,
    private val prop: String,
    private val parse: (html: String, wikitext: String?) -> ParsedWikiPage<T>?
) {
    constructor(page: String, type: OfflineCache.Type, key: String, parse: (String) -> T?) :
        this(page, type, key, "text", { html, _ -> parse(html)?.let { ParsedWikiPage(it, true, true) } })

    private data class Parsed<T : Any>(val html: String, val content: ParsedWikiPage<T>)

    private suspend fun snapshot(forceRefresh: Boolean, cacheOnly: Boolean, load: WikiArticleLoader) =
        WikiParseSource.readArticleWithCompleteness<Parsed<T>>(
            WikiArticleRequest(page, type, key, forceRefresh, cacheOnly, prop), load,
            incompleteReason = { if (it.content.complete) null else "${page}部分条目无法读取" }
        ) { wikitext, html ->
            if (html == null) null else parse(html, wikitext)?.takeIf { it.readable }?.let { Parsed(html, it) }
        }

    suspend fun <R> readHtml(forceRefresh: Boolean, cacheOnly: Boolean, result: (String, Boolean, Long) -> R): R? =
        try {
            snapshot(forceRefresh, cacheOnly, WikiParseSource::loadArticle)?.let {
                result(it.value.html, it.isFromCache, it.ageMs)
            }
        } catch (_: UnusableWikiHtml) {
            null
        }

    suspend fun read(forceRefresh: Boolean, cacheOnly: Boolean, load: WikiArticleLoader): ApiResult<T> =
        ioApiCall(if (cacheOnly) "读取${page}缓存失败" else "获取${page}失败") {
            val result = try {
                snapshot(forceRefresh, cacheOnly, load)
            } catch (_: UnusableWikiHtml) {
                val message = if (cacheOnly) "未找到${page}缓存数据" else "未找到${page}数据"
                return@ioApiCall ApiResult.Error(message, kind = ErrorKind.PARSE)
            } ?: return@ioApiCall ApiResult.Error(
                if (cacheOnly) "没有${page}缓存" else "请求失败，且无离线缓存", kind = ErrorKind.NETWORK
            )
            val content = result.value.content
            ApiResult.Success(content.value, result.isFromCache, result.ageMs, result.fallbackKind, isPartial = !content.complete)
        }
}

internal abstract class WikiArticleApi<T : Any>(name: String, private val article: ReadableWikiArticle<T>) :
    CachedWikiApi<T>(name) {
    final override suspend fun fetchFromCache() = article.read(false, true, WikiParseSource::loadArticle)
    final override suspend fun fetchFromNetwork(forceRefresh: Boolean) =
        article.read(forceRefresh, false, WikiParseSource::loadArticle)
}
