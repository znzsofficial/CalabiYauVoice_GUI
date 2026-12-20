package com.nekolaska.calabiyau.feature.wiki.hub

import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.nekolaska.calabiyau.core.ui.LoadState
import com.nekolaska.calabiyau.core.ui.rememberGroupedWikiListState
import com.nekolaska.calabiyau.feature.weapon.list.WeaponListApi

/** Keep loaded groups and preferred tabs warm while the Hub is alive, including detail transitions. */
internal data class HubBrowseState(
    val characters: HubCharacterState,
    val maps: HubMapState,
    val weapons: LoadState<List<WeaponListApi.WeaponCategoryData>>,
    val tabs: HubTabs,
    val characterGrid: LazyGridState,
    val weaponGrid: LazyGridState
)

/** Keep the usual reopen position, without binding the same grid to two live visits. */
@Composable
internal fun HubBrowseState.forVisit(navigation: HubNavigation, page: HubVisit): HubBrowseState {
    val route = page.route
    if (route != WikiRoute.Characters && route != WikiRoute.Weapons &&
        route != WikiRoute.Maps && route != WikiRoute.Home) return this
    if (!remember(page) { navigation.repeats(page) }) return this
    val ownTabs = rememberSaveable(saver = HubTabs.Saver) { HubTabs() }
    val ownGrid = rememberSaveable(saver = LazyGridState.Saver) { LazyGridState() }
    return when (route) {
        WikiRoute.Weapons -> copy(tabs = ownTabs, weaponGrid = ownGrid)
        WikiRoute.Characters -> copy(tabs = ownTabs, characterGrid = ownGrid)
        else -> copy(tabs = ownTabs)
    }
}

internal class HubTabs {
    var homeFaction by mutableIntStateOf(0)
    var homeMode by mutableIntStateOf(0)
    var characters by mutableIntStateOf(0)
    var weapons by mutableIntStateOf(0)
    var maps by mutableIntStateOf(0)

    companion object {
        val Saver = listSaver<HubTabs, Int>(
            save = { listOf(it.homeFaction, it.homeMode, it.characters, it.weapons, it.maps) },
            restore = { saved ->
                HubTabs().apply {
                    homeFaction = saved[0]
                    homeMode = saved[1]
                    characters = saved[2]
                    weapons = saved[3]
                    maps = saved[4]
                }
            }
        )
    }
}

@Composable
internal fun rememberHubBrowseState(backStack: List<WikiRoute>, resetKey: Int): HubBrowseState {
    val tabs = rememberSaveable(resetKey, saver = HubTabs.Saver) { HubTabs() }
    val characterGrid = rememberSaveable(resetKey, saver = LazyGridState.Saver) { LazyGridState() }
    val weaponGrid = rememberSaveable(resetKey, saver = LazyGridState.Saver) { LazyGridState() }
    // ── 数据缓存（提升到此层级，子页面切换不丢失） ──
    // 快照单例：主级页面切换（留言板等）会销毁整个 Hub 分支，重建时从这里同步恢复
    // 已加载数据——首帧直接渲染内容，不再转圈
    val restoredWeapons = HubListDataSnapshot.weaponCategories
    val snapshotGeneration = HubListDataSnapshot.generation
    // 角色列表 state 提升到 Hub：从角色详情返回时数据仍非空，
    // 列表直接渲染真实卡片，共享元素动画不被骨架屏抢占
    val shouldLoadCharacterList = backStack.any {
        it is WikiRoute.Characters || it is WikiRoute.Home || it is WikiRoute.WeaponDetail
    }
    val characterState = rememberHubCharacters(
        snapshotGeneration, shouldLoadCharacterList,
        { if (backStack.last() is WikiRoute.Characters) tabs.characters else tabs.homeFaction }
    )
    val mapState = rememberHubMaps(snapshotGeneration)
    val shouldLoadWeaponList = backStack.any { it is WikiRoute.Weapons }
    val weaponState = rememberGroupedWikiListState(
        initial = restoredWeapons ?: emptyList<WeaponListApi.WeaponCategoryData>(),
        key = snapshotGeneration,
        enabled = shouldLoadWeaponList,
        isGroupIncomplete = { !it.isComplete },
        mergeData = WeaponListApi::retainFailedCategories,
        cachedFetch = { WeaponListApi.fetchAllCategories(cacheOnly = true) },
        fetch = { force -> HubListDataSnapshot.capture("weapons",
            { WeaponListApi.fetchAllCategories(forceRefresh = force, allowMemoryCache = false) },
            { it.isNotEmpty() && it.all { group -> group.isComplete } },
            { HubListDataSnapshot.weaponCategories = it }) },
        initiallyLoaded = restoredWeapons != null,
        reloadOnEnter = restoredWeapons == null
    )
    return remember(characterState, mapState, weaponState, tabs, characterGrid, weaponGrid) {
        HubBrowseState(characterState, mapState, weaponState, tabs, characterGrid, weaponGrid)
    }
}
