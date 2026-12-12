package com.nekolaska.calabiyau.feature.wiki

import com.nekolaska.calabiyau.core.cache.OfflineCache
import com.nekolaska.calabiyau.core.wiki.UnusableWikiHtml
import com.nekolaska.calabiyau.core.wiki.WikiArticleLoader
import com.nekolaska.calabiyau.core.wiki.WikiArticleRequest
import com.nekolaska.calabiyau.core.wiki.WikiParseSource
import data.ApiResult
import data.ErrorKind
import data.ioApiCall

/** The legacy HTML methods and the native reader must accept exactly the same payloads. */
internal class ReadableWikiArticle<T : Any>(
    private val page: String,
    private val type: OfflineCache.Type,
    private val key: String,
    private val parse: (String) -> T?
) {
    private data class Parsed<T>(val html: String, val model: T)

    private suspend fun snapshot(forceRefresh: Boolean, cacheOnly: Boolean, load: WikiArticleLoader) =
        WikiParseSource.readArticle(
            WikiArticleRequest(page, type, key, forceRefresh, cacheOnly, prop = "text"), load
        ) { _, html ->
            if (html == null) null else parse(html)?.let { Parsed(html, it) }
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
            ApiResult.Success(result.value.model, result.isFromCache, result.ageMs, result.fallbackKind)
        }
}
