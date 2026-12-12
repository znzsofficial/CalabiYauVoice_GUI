package com.nekolaska.calabiyau.feature.settings

import com.nekolaska.calabiyau.core.cache.CachedWikiApi
import com.nekolaska.calabiyau.core.cache.OfflineCache
import com.nekolaska.calabiyau.feature.wiki.beginner.api.BeginnerGuideApi
import com.nekolaska.calabiyau.feature.wiki.beginner.model.BEGINNER_GUIDE_PAGE
import com.nekolaska.calabiyau.feature.wiki.beginner.source.BeginnerGuideRemoteSource
import com.nekolaska.calabiyau.feature.wiki.bgm.api.BgmApi
import com.nekolaska.calabiyau.feature.wiki.history.api.GameHistoryApi
import com.nekolaska.calabiyau.feature.wiki.mechanics.api.MechanicsApi
import com.nekolaska.calabiyau.feature.wiki.mechanics.model.MechanicsKind
import com.nekolaska.calabiyau.feature.wiki.story.api.StoryApi
import com.nekolaska.calabiyau.feature.wiki.tips.api.GameTipsApi
import data.ApiResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

// The story indexes share a directory; several other readers also use GAME_TIPS.
internal enum class OfflineMaterial(
    val title: String,
    val type: OfflineCache.Type,
    val key: String,
    val read: suspend (cacheOnly: Boolean) -> ApiResult<*>
) {
    TIPS("游戏 Tips", OfflineCache.Type.GAME_TIPS, "game_tips", GameTipsApi),
    STORY("剧情故事目录", OfflineCache.Type.GAME_HISTORY, "story_page", StoryApi),
    HISTORY("游戏历史目录", OfflineCache.Type.GAME_HISTORY, "game_history", GameHistoryApi),
    BGM("BGM 曲目表", OfflineCache.Type.BGM, "bgm_page", BgmApi),
    GUIDE(BEGINNER_GUIDE_PAGE, OfflineCache.Type.GAME_TIPS, BeginnerGuideRemoteSource.CACHE_KEY, BeginnerGuideApi),
    STRINGIFY(MechanicsKind.STRINGIFY),
    ROLES(MechanicsKind.ROLES),
    AUGMENTATION(MechanicsKind.AUGMENTATION);

    constructor(title: String, type: OfflineCache.Type, key: String, api: CachedWikiApi<*>) :
        this(title, type, key, { disk -> api.fetch(forceRefresh = !disk, cacheOnly = disk) })

    constructor(kind: MechanicsKind) : this(kind.pageName, OfflineCache.Type.GAME_TIPS, kind.cacheKey,
        { disk -> MechanicsApi.fetch(kind, forceRefresh = !disk, cacheOnly = disk) })
}

internal data class OfflineMaterialState(val file: OfflineCache.EntryInfo?, val readable: Boolean)

internal class OfflineMaterials(
    private val info: suspend (OfflineMaterial) -> OfflineCache.EntryInfo? = { OfflineCache.entryInfo(it.type, it.key) },
    private val fetch: suspend (OfflineMaterial, Boolean) -> ApiResult<*> = { item, cacheOnly ->
        item.read(cacheOnly)
    }
) {
    suspend fun inspect(): Map<OfflineMaterial, OfflineMaterialState> = OfflineMaterial.entries.associateWith { item ->
        currentCoroutineContext().ensureActive()
        val file = info(item)
        val readable = file != null && (fetch(item, true) as? ApiResult.Success<*>)?.isOffline == true
        OfflineMaterialState(file, readable)
    }

    /** A network success alone does not guarantee that the atomic replacement reached disk. */
    private suspend fun refresh(item: OfflineMaterial): Boolean {
        val before = info(item)
        val fresh = fetch(item, false) as? ApiResult.Success<*> ?: return false
        if (fresh.isOffline) return false
        val after = info(item) ?: return false
        if (after.publishedRefresh == null || after.publishedRefresh == before?.publishedRefresh) return false
        val disk = fetch(item, true) as? ApiResult.Success<*> ?: return false
        return disk.isOffline && disk.value == fresh.value
    }

    suspend fun update(items: List<OfflineMaterial>, onStart: (OfflineMaterial) -> Unit): List<OfflineMaterial> {
        val failed = mutableListOf<OfflineMaterial>()
        for (item in items) {
            currentCoroutineContext().ensureActive()
            onStart(item)
            val success = try {
                refresh(item)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                false
            }
            if (!success) failed += item
        }
        currentCoroutineContext().ensureActive()
        return failed
    }
}
