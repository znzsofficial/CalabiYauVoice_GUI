package com.nekolaska.calabiyau.feature.weapon.list

import com.nekolaska.calabiyau.R
import androidx.compose.runtime.mutableStateOf
import com.nekolaska.calabiyau.core.ui.LoadState
import com.nekolaska.calabiyau.core.ui.isWikiListPending
import com.nekolaska.calabiyau.feature.weapon.list.WeaponListApi.WeaponCategory
import com.nekolaska.calabiyau.feature.weapon.list.WeaponListApi.WeaponCategoryData
import com.nekolaska.calabiyau.feature.weapon.list.WeaponListApi.WeaponInfo
import data.ApiResult
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WeaponListLoadingTest {
    private val primary = WeaponCategoryData(
        WeaponCategory.PRIMARY,
        listOf(WeaponInfo("静风", emptyList(), "自动步枪", "", "", null))
    )
    private val melee = WeaponCategoryData(
        WeaponCategory.MELEE,
        listOf(WeaponInfo("大剑", emptyList(), "", "", "", null))
    )
    private val secondary = WeaponCategoryData(
        WeaponCategory.SECONDARY,
        listOf(WeaponInfo("小蜜蜂", emptyList(), "", "", "", null))
    )
    private val imagesPending = primary.copy(imageLoadError = "部分武器图片索引未完成查询")

    @Test
    fun partialCacheShowsAvailableWeaponsAndWaitsForNetworkBeforeShowingErrors() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val disk = listOf(imagesPending, melee.copy(weapons = emptyList(), loadError = "该分类暂无可用缓存"))
            val fresh = listOf(primary, melee)
            val network = CompletableDeferred<ApiResult<List<WeaponCategoryData>>>()
            val state = LoadState(
                initial = emptyList<WeaponCategoryData>(),
                scope = scope,
                fetchRef = mutableStateOf<suspend (Boolean) -> ApiResult<List<WeaponCategoryData>>>({ network.await() }),
                cachedFetchRef = mutableStateOf<suspend () -> ApiResult<List<WeaponCategoryData>>>(
                    { ApiResult.Success(disk, isOffline = true) }
                )
            )

            state.reload()
            assertFalse(state.isLoading)
            assertTrue(state.isShowingCachedPrefetch)
            assertTrue(state.isWikiListPending)
            assertNull(state.issue(WeaponCategory.PRIMARY))
            assertNull(state.issue(WeaponCategory.MELEE))
            assertEquals(primary.weapons, state.data.first().weapons)
            assertTrue(state.data[1].weapons.isEmpty())

            network.complete(ApiResult.Success(fresh))
            assertFalse(state.isWikiListPending)
            assertEquals(fresh, state.data)
            assertNull(state.issue(WeaponCategory.PRIMARY))
            assertNull(state.issue(WeaponCategory.MELEE))
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun settledFailuresStayLocalAndRetryRetainsTheReadableGroup() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val partial = listOf(
                imagesPending,
                melee.copy(weapons = emptyList(), loadError = "该分类加载失败，请重试"),
                secondary
            )
            val retry = CompletableDeferred<ApiResult<List<WeaponCategoryData>>>()
            val state = LoadState(
                initial = emptyList<WeaponCategoryData>(),
                scope = scope,
                fetchRef = mutableStateOf<suspend (Boolean) -> ApiResult<List<WeaponCategoryData>>>(
                    { force -> if (force) retry.await() else ApiResult.Success(partial) }
                )
            )

            state.reload()
            assertEquals(R.string.wiki_weapon_image_failed, assertNotNull(state.issue(WeaponCategory.PRIMARY)).titleId)
            assertEquals(R.string.wiki_group_failed, assertNotNull(state.issue(WeaponCategory.MELEE)).titleId)
            assertNull(state.issue(WeaponCategory.SECONDARY))

            state.reload(forceRefresh = true)
            assertTrue(state.isWikiListPending)
            assertNull(state.issue(WeaponCategory.PRIMARY))
            assertNull(state.issue(WeaponCategory.MELEE))
            assertNull(state.issue(WeaponCategory.SECONDARY))
            assertEquals(primary.weapons, state.data.first().weapons)

            val error = ApiResult.Error("获取武器列表失败")
            retry.complete(error)
            assertEquals(error, state.error)
            assertEquals(partial, state.data)
            assertEquals(error.message, assertNotNull(state.issue(WeaponCategory.PRIMARY)).diagnostic)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun partialRefreshKeepsTheDisplayedRosterAndOnlyBackfillsImagesWhenTheirLookupFailed() {
        val oldImage = "https://example.test/old.png"
        val namedPrimary = primary.copy(weapons = primary.weapons.map { it.copy(imageUrl = oldImage) })
        val missingMelee = melee.copy(weapons = emptyList(), loadError = "网络未返回完整名单")
        val newWeapon = primary.weapons.single().copy(name = "另一个武器")
        val fresh = imagesPending.copy(weapons = primary.weapons + newWeapon)
        val result = WeaponListApi.retainFailedCategories(listOf(namedPrimary, melee), listOf(missingMelee, fresh))

        assertEquals(listOf(WeaponCategory.MELEE, WeaponCategory.PRIMARY), result.map { it.category })
        assertEquals(melee.weapons, result[0].weapons)
        assertEquals(missingMelee.loadError, result[0].loadError)
        assertEquals(listOf(oldImage, null), result[1].weapons.map { it.imageUrl })
        assertEquals(fresh.imageLoadError, result[1].imageLoadError)
        assertEquals(listOf(primary), WeaponListApi.retainFailedCategories(result, listOf(primary)))
        assertNull(weaponListIssue(WeaponCategory.PRIMARY, primary, isPending = false))
    }

    @Test
    fun retainingAFailedRosterRespectsKnownMissingImagesAndKeepsUnqueriedItems() {
        val oldImage = "https://example.test/old.png"
        val oldOnly = primary.weapons.single().copy(name = "旧名单独有武器", imageUrl = oldImage)
        val oldRoster = primary.copy(weapons = listOf(primary.weapons.single().copy(imageUrl = oldImage), oldOnly))
        val fresh = primary.copy(loadError = "名单刷新失败，使用磁盘名单")

        val retained = WeaponListApi.retainFailedCategories(listOf(oldRoster), listOf(fresh)).single()

        assertEquals(listOf(primary.weapons.single(), oldOnly), retained.weapons)
        assertEquals(fresh.loadError, retained.loadError)
        assertNull(retained.imageLoadError)
    }

    @Test
    fun anImageIssueCannotBringBackWeaponsFromAnAuthoritativelyEmptyRoster() {
        val emptyRoster = imagesPending.copy(weapons = emptyList())

        assertEquals(listOf(emptyRoster), WeaponListApi.retainFailedCategories(listOf(primary), listOf(emptyRoster)))
        assertNull(weaponListIssue(WeaponCategory.PRIMARY, emptyRoster, isPending = false))
    }

    private fun LoadState<List<WeaponCategoryData>>.issue(category: WeaponCategory) =
        weaponListIssue(category, data.firstOrNull { it.category == category }, isWikiListPending, error)
}
