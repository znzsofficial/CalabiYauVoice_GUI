package com.nekolaska.calabiyau.feature.wiki.hub

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.nekolaska.calabiyau.feature.character.list.CharacterListApi
import com.nekolaska.calabiyau.feature.weapon.list.WeaponListApi
import com.nekolaska.calabiyau.feature.wiki.map.model.GameModeData
import data.ApiResult
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private object HubWeaponSearchIndex {
    private val mutex = Mutex()

    suspend fun load(): List<WeaponListApi.WeaponCategoryData> = mutex.withLock {
        // 用户进过武器页时快照已是完整数据：直接复用，零请求
        HubListDataSnapshot.weaponCategories?.takeIf { it.isNotEmpty() }?.let {
            return@withLock it
        }
        val lightweight = when (val result =
            WeaponListApi.fetchAllCategories(forceRefresh = false, includeImages = false, allowMemoryCache = false)) {
            is ApiResult.Success -> result.value
            is ApiResult.Error -> emptyList()
        }
        val loaded = lightweight.ifEmpty {
            when (val result =
                WeaponListApi.fetchAllCategories(forceRefresh = false, includeImages = true)) {
                is ApiResult.Success -> result.value
                is ApiResult.Error -> emptyList()
            }
        }
        loaded
    }
}

internal data class HubSearchSession(
    val weaponCategories: List<WeaponListApi.WeaponCategoryData>,
    val localMatches: List<HubSearchEntry>,
    val loading: Boolean,
)

@Composable
internal fun rememberHubSearchSession(
    normalizedQuery: String,
    factions: List<CharacterListApi.FactionData>,
    snapshotGeneration: Long,
    searching: Boolean,
): HubSearchSession {

    val weaponSnapshot = HubListDataSnapshot.weaponCategories?.takeIf { it.isNotEmpty() }
    val readLocal = searching && normalizeSearchText(normalizedQuery).isNotEmpty()
    val needsWeaponIndex = readLocal && weaponSnapshot == null
    // Keep successful reads across searches, but let the next search retry an empty response.
    var lightweightWeapons by remember(snapshotGeneration) {
        mutableStateOf<List<WeaponListApi.WeaponCategoryData>?>(null)
    }
    var isLoadingWeapons by remember(snapshotGeneration, needsWeaponIndex) {
        mutableStateOf(needsWeaponIndex && lightweightWeapons.isNullOrEmpty())
    }
    LaunchedEffect(snapshotGeneration, needsWeaponIndex) {
        if (isLoadingWeapons) {
            lightweightWeapons = HubWeaponSearchIndex.load()
            isLoadingWeapons = false
        }
    }
    val weaponCategories = weaponSnapshot ?: lightweightWeapons.orEmpty()
    val localIndex = if (readLocal) rememberLocalSearchEntries(factions, snapshotGeneration) else LocalSearchIndex()
    val localMatches = remember(normalizedQuery, localIndex) {
        matchingLocalEntries(normalizedQuery, localIndex.entries)
    }
    return HubSearchSession(weaponCategories, localMatches, isLoadingWeapons || localIndex.loading)
}

@Composable
internal fun rememberHubSearchResults(
    query: String,
    factions: List<CharacterListApi.FactionData>,
    weaponCategories: List<WeaponListApi.WeaponCategoryData>,
    gameModes: List<GameModeData>,
    supplementalMapNames: List<String>,
): GroupedSearchResults? {
    // History is independent of the dynamic index. Only build it after typing.
    if (query.isEmpty()) return null
    val entries = remember(factions, weaponCategories, gameModes, supplementalMapNames) {
        buildDynamicSearchEntries(factions, weaponCategories, gameModes, supplementalMapNames)
    }
    return remember(query, entries) { buildGroupedSearchResults(query, entries) }
}
