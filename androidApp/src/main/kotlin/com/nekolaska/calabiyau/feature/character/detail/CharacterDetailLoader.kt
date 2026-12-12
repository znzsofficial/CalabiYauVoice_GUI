package com.nekolaska.calabiyau.feature.character.detail

import com.nekolaska.calabiyau.core.cache.VersionedMemoryCache
import com.nekolaska.calabiyau.core.wiki.UnusableWikiHtml
import com.nekolaska.calabiyau.core.wiki.WikiArticleLoader
import com.nekolaska.calabiyau.core.wiki.WikiEngine
import com.nekolaska.calabiyau.core.wiki.WikiParseSource
import com.nekolaska.calabiyau.feature.character.detail.CharacterDetailApi.CharacterDetail
import com.nekolaska.calabiyau.feature.character.detail.CharacterDetailApi.SkillInfo
import data.ApiResult
import data.ErrorKind
import data.toErrorKind
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** Identical text from a later refresh still owns a different publication ticket. */
internal class CharacterArticle(val detail: CharacterDetail, val ticket: Long? = null)

// Preserve reference identity when two successive snapshots contain equal fields.
internal class CharacterSettingsSnapshot(val entries: Map<String, CharacterSettingInfo>)

internal class CharacterDetailLoader(
    private val settings: CharacterSettingsApi = CharacterSettingsApi(),
    private val load: WikiArticleLoader = WikiParseSource::loadArticle,
    private val images: suspend (List<String>, Boolean) -> Map<String, String> = { names, force ->
        WikiEngine.readImageUrls(names, force).urls
    }
) {
    private class CachedDetail(val article: CharacterArticle, val settings: CharacterSettingsSnapshot)
    private val cache = VersionedMemoryCache<String, CachedDetail>()

    fun clear() = cache.clear()

    fun cachedArticle(name: String): CharacterArticle? = cache.get(name)
        ?.takeIf { it.settings.entries === settings.currentSnapshot() }?.article

    fun knownSettings() = settings.currentSnapshot()?.let(::CharacterSettingsSnapshot)

    suspend fun article(name: String, forceRefresh: Boolean = false, cacheOnly: Boolean = false): ApiResult<CharacterArticle> {
        val ticket = if (cacheOnly) null else cache.begin(name)
        return withContext(Dispatchers.IO) {
            try {
                val result = CharacterDetailApi.readDetailArticle(name, forceRefresh, cacheOnly, load)
                    ?: return@withContext ApiResult.Error("请求失败，且无离线缓存", ErrorKind.NETWORK)
                currentCoroutineContext().ensureActive()
                // Invalidate the previous merged hit even if we leave before settings finish.
                if (ticket != null && !result.isFromCache) cache.publish(name, ticket, null)
                val article = CharacterArticle(result.value, ticket?.takeUnless { result.isFromCache })
                ApiResult.Success(article, result.isFromCache, result.ageMs, result.fallbackKind)
            } catch (e: CancellationException) {
                throw e
            } catch (e: UnusableWikiHtml) {
                ApiResult.Error(e.message.orEmpty(), kind = ErrorKind.PARSE)
            } catch (e: Exception) {
                ApiResult.Error("获取角色详情失败: ${e.message}", kind = e.toErrorKind())
            }
        }
    }

    suspend fun supplement(forceRefresh: Boolean = false, cacheOnly: Boolean = false): ApiResult<CharacterSettingsSnapshot> =
        withContext(Dispatchers.IO) {
            when (val result = settings.fetch(forceRefresh, cacheOnly)) {
                is ApiResult.Error -> result
                is ApiResult.Success -> ApiResult.Success(CharacterSettingsSnapshot(result.value), result.isOffline, result.cacheAgeMs)
            }
        }

    fun publish(article: CharacterArticle, snapshot: CharacterSettingsSnapshot) {
        val ticket = article.ticket ?: return
        if (snapshot.entries !== settings.currentSnapshot()) return
        cache.publish(article.detail.name, ticket, CachedDetail(CharacterArticle(article.detail), snapshot))
    }

    suspend fun imageUrls(files: List<String>, forceRefresh: Boolean): Map<String, String> {
        if (files.isEmpty()) return emptyMap()
        val urls = try {
            images(files, forceRefresh)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyMap()
        }
        currentCoroutineContext().ensureActive()
        return urls
    }

    /** Compatibility entry point for consumers that need a single fully assembled response. */
    suspend fun fetchComplete(name: String, forceRefresh: Boolean): ApiResult<CharacterDetail> = coroutineScope {
        val cached = if (forceRefresh) null else cachedArticle(name)
        val body = when (val result = cached?.let { ApiResult.Success(it) } ?: article(name, forceRefresh)) {
            is ApiResult.Error -> return@coroutineScope result
            is ApiResult.Success -> result
        }
        val base = body.value.detail
        val urls = async { imageUrls((base.iconFiles() + base.storyFiles()).distinct(), forceRefresh) }
        val extra = supplement(forceRefresh)
        val snapshot = extra as? ApiResult.Success
        val detail = base.withSettings(snapshot?.value ?: knownSettings(), extra as? ApiResult.Error)
            .withImages(urls.await())
        currentCoroutineContext().ensureActive()
        if (snapshot != null && !snapshot.isOffline) publish(body.value, snapshot.value)
        ApiResult.Success(detail, body.isOffline || snapshot?.isOffline == true,
            maxOf(body.cacheAgeMs, snapshot?.cacheAgeMs ?: 0L))
    }
}

internal fun CharacterDetail.withSettings(snapshot: CharacterSettingsSnapshot?, error: ApiResult.Error?): CharacterDetail {
    val result = error ?: snapshot?.let { ApiResult.Success(it.entries) } ?: return this
    return CharacterDetailApi.mergeSettingsResult(this, result, snapshot?.entries)
}

private fun SkillInfo.file(name: String): String {
    val number = when (slot) { "P" -> 2; "X" -> 3; "E" -> 4; else -> 1 }
    return "${name}技能$number.png"
}

internal fun CharacterDetail.iconFiles(hasPortrait: Boolean = false): List<String> = buildList {
    if (avatarUrl == null && (!hasPortrait || description.isNotBlank() || summary.isNotBlank())) add("${name}头像.png")
    for (skill in skills) if (skill.iconUrl == null) add(skill.file(name))
}.distinct()

internal fun CharacterDetail.storyFiles() = stories.filter { it.imageUrl == null }.map { it.imageFileName }.distinct()

internal fun CharacterDetail.withImages(urls: Map<String, String>): CharacterDetail = if (urls.isEmpty()) this else copy(
    avatarUrl = avatarUrl ?: urls["${name}头像.png"],
    skills = skills.map { it.copy(iconUrl = it.iconUrl ?: urls[it.file(name)]) },
    stories = stories.map { it.copy(imageUrl = it.imageUrl ?: urls[it.imageFileName]) }
)
