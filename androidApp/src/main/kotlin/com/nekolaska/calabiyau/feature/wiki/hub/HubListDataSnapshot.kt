package com.nekolaska.calabiyau.feature.wiki.hub

import com.nekolaska.calabiyau.feature.character.list.CharacterListApi
import com.nekolaska.calabiyau.feature.weapon.list.WeaponListApi
import com.nekolaska.calabiyau.feature.wiki.map.model.GameModeData
import com.nekolaska.calabiyau.core.cache.MemoryCacheRegistry
import com.nekolaska.calabiyau.core.cache.OfflineCache
import com.nekolaska.calabiyau.core.cache.TimedValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import data.ApiResult
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/**
 * Hub 列表数据的进程级快照：
 * 主级页面切换会销毁 Hub 分支，重建时同步恢复数据避免重新转圈；
 * 搜索索引等其他消费者也可直接复用（命中时零请求）。
 * 按原始校验时间到期，重入不续期。
 */
internal object HubListDataSnapshot {
    private val lock = Any()
    private val requests = mutableMapOf<String, Long>()
    private var requestId = 0L
    private val epoch = mutableLongStateOf(0L)
    val generation: Long get() = epoch.longValue
    init { MemoryCacheRegistry.register("HubListDataSnapshot", ::clear) }

    private fun clear() = synchronized(lock) {
        epoch.longValue++
        requests.clear()
        factions = null; gameModes = null; weaponCategories = null
    }

    /** Only complete online successes can suppress reload on a later Hub entry. */
    suspend fun <T> capture(key: String, fetch: suspend () -> ApiResult<List<T>>, complete: (List<T>) -> Boolean,
                            publish: (List<T>?) -> Unit): ApiResult<List<T>> {
        val context = currentCoroutineContext()
        context.ensureActive()
        val (ticket, request) = synchronized(lock) { generation to (++requestId).also { requests[key] = it } }
        val result = fetch()
        synchronized(lock) {
            context.ensureActive()
            if (generation == ticket && requests[key] == request) {
                // A recent list read from disk is usable online but must keep its original expiry.
                publish(if (result is ApiResult.Success && !result.isOffline && result.cacheAgeMs == 0L &&
                    complete(result.value)) result.value else null)
            }
        }
        return result
    }
    private var roster by mutableStateOf<TimedValue<List<CharacterListApi.FactionData>>?>(null)
    var factions: List<CharacterListApi.FactionData>?
        get() = roster?.fresh(System.currentTimeMillis())
        set(value) {
            roster = value?.let {
                // Re-enter via the still-fresh disk lists to retry only missing or expired artwork.
                val lifetime = if (it.any { row -> row.portraitsPending }) 300_000L else OfflineCache.LIST_FRESH_MS
                TimedValue(it, System.currentTimeMillis(), lifetime)
            }
        }

    private var maps by mutableStateOf<TimedValue<List<GameModeData>>?>(null)
    val mapsCheckedAt get() = maps?.savedAt
    var gameModes: List<GameModeData>?
        get() = maps?.fresh(System.currentTimeMillis())
        set(value) = publishMaps(value, System.currentTimeMillis())

    fun publishMaps(value: List<GameModeData>?, oldestCheck: Long) {
        maps = value?.let { TimedValue(it, oldestCheck, OfflineCache.LIST_FRESH_MS) }
    }

    private var weapons by mutableStateOf<TimedValue<List<WeaponListApi.WeaponCategoryData>>?>(null)
    var weaponCategories: List<WeaponListApi.WeaponCategoryData>?
        get() = weapons?.fresh(System.currentTimeMillis())
        set(value) {
            weapons = value?.let { TimedValue(it, System.currentTimeMillis(), OfflineCache.LIST_FRESH_MS) }
        }
}
