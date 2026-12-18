package com.nekolaska.calabiyau.feature.wiki.gallery.api

import com.nekolaska.calabiyau.core.cache.KeyedCachedWikiApi
import com.nekolaska.calabiyau.core.wiki.UnusableWikiHtml
import com.nekolaska.calabiyau.feature.wiki.gallery.model.GalleryImage
import com.nekolaska.calabiyau.feature.wiki.gallery.model.GallerySection
import com.nekolaska.calabiyau.feature.wiki.gallery.parser.RawGalleryImage
import com.nekolaska.calabiyau.feature.wiki.gallery.source.GalleryRemoteSource
import data.ApiResult
import data.ErrorKind
import data.toErrorKind
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal class GalleryPage(
    val sections: List<GallerySection>,
    val refreshImages: (suspend () -> List<GallerySection>)? = null
)

/**
 * 画廊 API（Android）。
 *
 * 解析 Wiki 页面的渲染 HTML，提取分 section 的图片列表，
 * 然后批量获取图片 URL。支持壁纸、表情包、四格漫画等页面。
 */
object GalleryApi : KeyedCachedWikiApi<String, List<GallerySection>>("GalleryApi") {

    override fun shouldCache(value: List<GallerySection>) = value.all { section ->
        section.images.all { it.imageUrl.isNotBlank() }
    }

    /**
     * 获取画廊数据（带缓存）。
     * @param pageName Wiki 页面名（如 "壁纸"、"表情包"、"官方四格漫画"）
     */
    suspend fun fetchGallery(
        pageName: String,
        forceRefresh: Boolean = false,
        cacheOnly: Boolean = false,
        allowMemoryCache: Boolean = true
    ): ApiResult<List<GallerySection>> = fetch(pageName, forceRefresh, cacheOnly, allowMemoryCache)

    override suspend fun fetchFromCache(key: String): ApiResult<List<GallerySection>> = fetchFromSource(
        pageName = key,
        forceRefresh = false,
        cacheOnly = true
    )

    override suspend fun fetchFromNetwork(
        key: String,
        forceRefresh: Boolean
    ): ApiResult<List<GallerySection>> = fetchFromSource(
        pageName = key,
        forceRefresh = forceRefresh,
        cacheOnly = false
    )

    private suspend fun fetchFromSource(
        pageName: String,
        forceRefresh: Boolean,
        cacheOnly: Boolean
    ): ApiResult<List<GallerySection>> = when (val result = readPage(pageName, forceRefresh, cacheOnly)) {
        is ApiResult.Error -> result
        is ApiResult.Success -> ApiResult.Success(result.value.refreshImages?.invoke() ?: result.value.sections,
            result.isOffline, result.cacheAgeMs)
    }

    internal suspend fun readPage(
        pageName: String,
        forceRefresh: Boolean = false,
        cacheOnly: Boolean = false
    ): ApiResult<GalleryPage> =
        withContext(Dispatchers.IO) {
            try {
                val result = GalleryRemoteSource.readGallery(pageName, forceRefresh, cacheOnly)
                    ?: return@withContext ApiResult.Error(
                        if (cacheOnly) "无离线缓存" else "获取页面失败，且无离线缓存",
                        kind = ErrorKind.NETWORK
                    )
                val offline = cacheOnly || result.isFromCache
                val page = prepareGallery(result.value, offline) { files, disk ->
                    GalleryRemoteSource.fetchImageUrls(files, forceRefresh && !disk, cacheOnly = disk)
                }
                ApiResult.Success(page, isOffline = offline, cacheAgeMs = result.ageMs)
            } catch (e: CancellationException) {
                throw e
            } catch (_: UnusableWikiHtml) {
                ApiResult.Error("未找到图片内容", kind = ErrorKind.PARSE)
            } catch (e: Exception) {
                ApiResult.Error("网络异常: ${e.message}", kind = e.toErrorKind())
            }
        }
}

/** Keep the original batch order for existing disk keys, even when only some files are missing. */
internal suspend fun prepareGallery(
    raw: List<Pair<String, List<RawGalleryImage>>>,
    offline: Boolean,
    readUrls: suspend (List<String>, Boolean) -> Map<String, String>
): GalleryPage {
    val files = raw.flatMap { [_, images] -> images.filter { it.directImageUrl.isNullOrBlank() }.map { it.fileName } }.distinct()
    suspend fun urls(disk: Boolean): Map<String, String> = try {
        readUrls(files, disk)
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        emptyMap()
    }
    fun assemble(urls: Map<String, String>) = raw.map { [title, images] ->
        GallerySection(title, images.map { image ->
            val url = image.directImageUrl?.takeIf(String::isNotBlank) ?: urls[image.fileName] ?: urls[image.fileName.replace('_', ' ')]
            GalleryImage(image.fileName, image.caption, url.orEmpty(), image.description, image.obtainMethod)
        })
    }
    if (files.isEmpty()) return GalleryPage(assemble(emptyMap()))
    val cached = urls(disk = true)
    val initial = assemble(cached)
    if (offline) return GalleryPage(initial)
    return GalleryPage(initial) {
        withContext(Dispatchers.IO) { assemble(cached + urls(disk = false)) }
    }
}
