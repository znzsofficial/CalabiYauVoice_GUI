package com.nekolaska.calabiyau.feature.wiki.item.api

import com.nekolaska.calabiyau.core.cache.OfflineCache
import com.nekolaska.calabiyau.core.wiki.ArticlePublicationFixture
import com.nekolaska.calabiyau.core.wiki.articlePayload
import com.nekolaska.calabiyau.feature.wiki.hub.WikiRoute
import com.nekolaska.calabiyau.feature.wiki.hub.decodeRoute
import com.nekolaska.calabiyau.feature.wiki.hub.encode
import com.nekolaska.calabiyau.feature.wiki.item.model.ItemCatalogPlatform
import com.nekolaska.calabiyau.feature.wiki.item.model.ItemInfo
import data.ApiResult
import data.ErrorKind
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ItemCatalogApiTest {
    @Test
    fun pagesCachesSnapshotsAndRestorableRoutesAreSeparated() {
        assertEquals("功能道具图鉴PC端", ItemCatalogPlatform.PC.pageName)
        assertEquals("功能道具图鉴移动端", ItemCatalogPlatform.MOBILE.pageName)
        assertNotEquals(ItemCatalogPlatform.PC.cacheKey, ItemCatalogPlatform.MOBILE.cacheKey)
        assertNotEquals(ItemCatalogPlatform.PC.snapshotName, ItemCatalogPlatform.MOBILE.snapshotName)
        assertEquals(WikiRoute.Items, decodeRoute("items")) // Released shortcut/state remains PC.
        assertEquals(WikiRoute.MobileItems, decodeRoute(WikiRoute.MobileItems.encode()))
        assertNotEquals(WikiRoute.Items.encode(), WikiRoute.MobileItems.encode())
    }

    @Test
    fun memoryAndOfflineResultsCannotCrossCatalogsAndValidationBypassesMemo() = runBlocking {
        val calls = mutableListOf<Pair<ItemCatalogPlatform, Boolean>>()
        fun api(platform: ItemCatalogPlatform): PlatformCatalogApi {
            val store = ArticlePublicationFixture(articlePayload(platform.pageName, null, fixture(platform)))
            return PlatformCatalogApi(platform) { request, validate ->
                assertEquals(platform.pageName, request.page)
                assertEquals(platform.cacheKey, request.key)
                assertEquals(OfflineCache.Type.ITEMS, request.type)
                assertEquals("text", request.prop)
                if (!request.cacheOnly) calls.add(platform to request.force)
                store.load(request, validate)
            }
        }
        val pc = api(ItemCatalogPlatform.PC)
        val mobile = api(ItemCatalogPlatform.MOBILE)
        val pcResult = pc.fetch() as ApiResult.Success
        val mobileResult = mobile.fetch() as ApiResult.Success
        assertEquals("理想币", pcResult.value.single().name)
        assertEquals("排位币", mobileResult.value.single().name)
        pc.fetch(); mobile.fetch()
        assertEquals(listOf(ItemCatalogPlatform.PC to false, ItemCatalogPlatform.MOBILE to false), calls)
        val cached = mobile.fetch(cacheOnly = true, forceRefresh = true) as ApiResult.Success
        assertTrue(cached.isOffline)
        assertEquals(123L, cached.cacheAgeMs)
        assertEquals("排位币", cached.value.single().name)
        pc.fetch(allowMemoryCache = false)
        mobile.fetch(forceRefresh = true)
        assertEquals(listOf(ItemCatalogPlatform.PC to false, ItemCatalogPlatform.MOBILE to true), calls.takeLast(2))
    }

    @Test
    fun rejectedArticleDoesNotReplaceCompleteCatalogAndIsDistinctFromAMiss() = runBlocking {
        val platform = ItemCatalogPlatform.MOBILE
        val namedCard = "<div class='klbq-item-card'><span class='klbq-item-card__name'>测试道具</span></div>"
        val good = articlePayload(platform.pageName, null, namedCard + namedCard)
        val store = ArticlePublicationFixture(good)
        val api = PlatformCatalogApi(platform, store.load)
        val item = assertIs<ApiResult.Success<List<ItemInfo>>>(api.fetch()).value.single()
        assertEquals("测试道具", item.name)
        assertEquals("其他", item.category)
        assertEquals("", item.description)
        assertNull(item.quality)
        assertNull(item.iconUrl)

        val rejected = listOf(
            articlePayload(ItemCatalogPlatform.PC.pageName, null, namedCard),
            articlePayload(platform.pageName, null, "<div class='mw-parser-output'></div>"),
            articlePayload(platform.pageName, null, namedCard +
                "<div class='klbq-item-card'><span class='filename'>broken.png</span></div>"),
            articlePayload(platform.pageName, null, namedCard + "<div class='scribunto-error'>模块错误</div>")
        )
        for (bad in rejected) {
            store.response = bad
            val fallback = assertIs<ApiResult.Success<List<ItemInfo>>>(api.fetch(forceRefresh = true))
            assertEquals(listOf(item), fallback.value)
            assertTrue(fallback.isOffline)
            assertEquals(123L, fallback.cacheAgeMs)
            assertEquals(good, store.disk)
        }
        store.disk = null
        val refused = assertIs<ApiResult.Error>(api.fetch(forceRefresh = true))
        assertEquals(ErrorKind.PARSE, refused.kind)
        assertTrue(refused.message.contains(platform.pageName))
        assertNull(store.disk)
        store.response = null
        assertEquals(ErrorKind.NETWORK, assertIs<ApiResult.Error>(api.fetch(forceRefresh = true)).kind)

        store.disk = rejected.first()
        store.response = good
        val requests = store.requests
        assertEquals(ErrorKind.PARSE, assertIs<ApiResult.Error>(api.fetch(cacheOnly = true, forceRefresh = true)).kind)
        assertEquals(requests, store.requests)
    }

    private fun fixture(platform: ItemCatalogPlatform) = checkNotNull(javaClass.getResource(
        "/fixtures/items/${if (platform == ItemCatalogPlatform.PC) "items_pc_card" else "items_mobile_card"}.html"
    )).readText(Charsets.UTF_8)
}
