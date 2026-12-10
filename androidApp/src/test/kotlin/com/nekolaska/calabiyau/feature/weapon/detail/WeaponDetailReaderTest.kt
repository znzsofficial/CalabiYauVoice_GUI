package com.nekolaska.calabiyau.feature.weapon.detail

import com.nekolaska.calabiyau.core.wiki.ArticlePublicationFixture
import com.nekolaska.calabiyau.core.wiki.WikiArticleSnapshot
import com.nekolaska.calabiyau.core.wiki.articlePayload
import com.nekolaska.calabiyau.feature.weapon.detail.WeaponDetailApi.WeaponDetail
import data.ApiResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WeaponDetailReaderTest {
    @Test
    fun partialRegularRenderCannotReplaceTheCompleteCachedArticle() = runBlocking {
        val source = """
            == 常规模式 ==
            === 武器数据 ===
            {{武器|射速=39}}
            === 弦能增幅网络 ===
            {{弦能增幅网络3/武器|Parts1组1属性变化=射速：39→42}}
            == 弦溯战线模式 ==
            === 武器数据 ===
            {{弦溯战线武器|射速=45}}
        """.trimIndent()
        val regular = "<h2>常规模式</h2><h3>武器数据</h3><p>常规武器数据</p>"
        val id = "mc_collapse-爆破模式Parts1Group1Change"
        val upgrades = """
            <h3>弦能增幅网络</h3>
            <div class="growth3"><div class="upgrade-group"><div class="upgrade-top"><span class="upgrade-name">核心</span></div>
              <div class="upgrade-options"><div class="upgrade-row-weapon" data-target="#$id"><span class="upgrade-text">提升射速</span></div>
              <div class="panel-collapse" id="$id">射速：39→42</div></div></div></div>
        """.trimIndent()
        val extraction = "<h2>弦溯战线模式</h2><h3>武器数据</h3><p>弦溯武器数据</p>"
        val full = articlePayload(name, source, regular + upgrades + extraction)
        val store = ArticlePublicationFixture(full)
        suspend fun read() = assertNotNull(WeaponDetailApi.readDetailArticle(name, forceRefresh = true, load = store.load))

        val complete = read()
        assertEquals("射速：39→42", complete.value.detail.augmentations.single().groups.single().options.single().changes)
        assertEquals(full, store.disk)

        store.response = articlePayload(name, source, regular + extraction)
        val cached = read()
        assertTrue(cached.isFromCache)
        assertEquals(complete.value, cached.value.copy(detail = cached.value.detail.copy(
            detailWarning = null,
            showingPreviousDetail = false
        )))
        assertEquals(full, store.disk)

        val sourceOnly = articlePayload(name, source, null)
        store.disk = sourceOnly
        val oldCache = read()
        assertTrue(oldCache.isFromCache)
        assertEquals("39", oldCache.value.detail.fireRate)
        assertEquals("45 发/分", oldCache.value.detail.extraction?.attributes?.single()?.value)
        assertEquals(sourceOnly, store.disk)
    }

    @Test
    fun onlineRefreshWithoutImageReplacesOldStatsAndReusesBodyOnReentry() = runBlocking {
        val otherName = "北极星"
        val article = ArticlePublicationFixture(payload(name, "600"))
        val otherArticle = ArticlePublicationFixture(payload(otherName, "650"))
        val articles = mapOf(name to article, otherName to otherArticle)
        val reader = WeaponDetailReader({ weapon, force ->
            WeaponDetailApi.load(weapon, force, articles.getValue(weapon).load)
        }, "weaponDetailRefreshWithoutImage")
        suspend fun read(weapon: String, force: Boolean = false) =
            assertIs<ApiResult.Success<WeaponDetail>>(reader.read(weapon, forceRefresh = force))

        val warm = read(name)
        assertEquals("600", warm.value.fireRate)
        assertNull(warm.value.imageUrl)
        assertEquals(warm, read(name))
        val other = read(otherName)

        val updated = payload(name, "620")
        article.response = updated
        val refreshed = read(name, force = true)
        assertEquals("620", refreshed.value.fireRate)
        assertNull(refreshed.value.imageUrl)
        assertFalse(refreshed.isOffline)
        assertEquals(updated, article.disk)

        assertEquals(other, read(otherName))
        assertEquals(1, otherArticle.requests)
        val reopened = read(name)
        assertEquals(refreshed, reopened)
        assertEquals(2, article.requests)
    }

    @Test
    fun diskCooldownCannotKeepOlderBodyCachedAfterARefresh() = runBlocking {
        val tactical = "闪光弹"
        fun payload(effect: String) = articlePayload(tactical, "{{武器-战术道具|效果=$effect}}", "<p>道具效果</p>")
        val store = ArticlePublicationFixture(payload("原效果"))
        val reader = WeaponDetailReader({ weapon, force ->
            WeaponDetailApi.load(weapon, force, store.load, loadCooldowns = { _, refresh ->
                val cooldowns = mapOf("极限推进模式" to 40)
                if (refresh) ApiResult.Success(cooldowns, isOffline = true, cacheAgeMs = 90L)
                else ApiResult.Success(cooldowns)
            })
        }, "weaponDetailRefreshWithCachedCooldown")

        val warm = assertIs<ApiResult.Success<WeaponDetail>>(reader.read(tactical))
        assertEquals("原效果", warm.value.itemEffect)

        val updated = payload("新效果")
        store.response = updated
        val refreshed = assertIs<ApiResult.Success<WeaponDetail>>(reader.read(tactical, forceRefresh = true))
        assertEquals("新效果", refreshed.value.itemEffect)
        assertNull(refreshed.value.imageUrl)
        assertTrue(refreshed.isOffline)
        assertEquals(90L, refreshed.cacheAgeMs)
        assertEquals(updated, store.disk)

        val reopened = assertIs<ApiResult.Success<WeaponDetail>>(reader.read(tactical))
        assertEquals("新效果", reopened.value.itemEffect)
        assertFalse(reopened.isOffline)
        assertEquals(3, store.requests)
    }

    @Test
    fun lateBodyRefreshCannotReplaceNewerSuccess() = runBlocking {
        val warm = detail("600")
        val missingImage = warm.copy(fireRate = "610", imageUrl = null)
        val newer = warm.copy(fireRate = "620", imageUrl = null)
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        var calls = 0
        val reader = WeaponDetailReader({ _, _ ->
            snapshot(when (++calls) {
                1 -> warm
                2 -> {
                    started.complete(Unit)
                    release.await()
                    missingImage
                }
                3 -> newer
                else -> error("The newer result should still be cached")
            })
        }, "weaponDetailLateImageMiss")

        assertEquals(ApiResult.Success(warm), reader.read(name))
        val pending = async { reader.read(name, forceRefresh = true) }
        started.await()
        assertEquals(ApiResult.Success(newer), reader.read(name, forceRefresh = true))
        release.complete(Unit)
        assertEquals(ApiResult.Success(missingImage), pending.await())
        assertEquals(ApiResult.Success(newer), reader.read(name))
    }

    @Test
    fun failedOfflineAndCancelledRefreshesKeepWarmEntry() = runBlocking {
        val warm = ApiResult.Success(detail("600"))
        val missingImage = warm.value.copy(fireRate = "610", imageUrl = null)
        var response: ApiResult<WikiArticleSnapshot<WeaponDetail>> = snapshot(warm.value)
        var cancelFetch = false
        var calls = 0
        val reader = WeaponDetailReader({ _, _ ->
            calls++
            if (cancelFetch) currentCoroutineContext().cancel()
            response
        }, "weaponDetailUnsuccessfulRefresh")
        assertEquals(warm, reader.read(name))

        response = ApiResult.Error("请求失败")
        assertEquals(response, reader.read(name, forceRefresh = true))
        assertEquals(warm, reader.read(name))

        response = snapshot(missingImage, fromDisk = true)
        assertEquals(ApiResult.Success(missingImage, isOffline = true, cacheAgeMs = 123L), reader.read(name, forceRefresh = true))
        assertEquals(warm, reader.read(name))

        for (cancelledResult in listOf(missingImage, detail("630"))) {
            response = snapshot(cancelledResult)
            cancelFetch = true
            val cancelled = async { reader.read(name, forceRefresh = true) }
            assertFailsWith<CancellationException> { cancelled.await() }
            cancelFetch = false
            assertEquals(warm, reader.read(name))
        }
        assertEquals(5, calls)
    }

    @Test
    fun warnedBodyCanBeReturnedButCannotBecomeOrEvictAMemoryHit() = runBlocking {
        val partial = detail("610").copy(detailWarning = "部分武器资料暂未读全")
        val complete = detail("620").copy(imageUrl = null)
        var response = snapshot(partial)
        var calls = 0
        val reader = WeaponDetailReader({ _, _ ->
            calls++
            response
        }, "weaponDetailIncompletePublication")

        assertEquals(ApiResult.Success(partial), reader.read(name))
        response = snapshot(complete)
        assertEquals(ApiResult.Success(complete), reader.read(name))

        response = snapshot(partial)
        assertEquals(ApiResult.Success(partial), reader.read(name, forceRefresh = true))
        assertEquals(ApiResult.Success(complete), reader.read(name))
        assertEquals(3, calls)
    }

    private fun snapshot(detail: WeaponDetail, fromDisk: Boolean = false): ApiResult.Success<WikiArticleSnapshot<WeaponDetail>> {
        val ageMs = if (fromDisk) 123L else 0L
        return ApiResult.Success(WikiArticleSnapshot(detail, fromDisk, ageMs), fromDisk, ageMs)
    }

    private fun detail(fireRate: String): WeaponDetail =
        assertNotNull(WeaponDetailApi.parseWeaponWikitext(name, source(fireRate), resolvedImageUrl = imageUrl))

    private fun payload(weapon: String, fireRate: String) = articlePayload(weapon, source(fireRate), "<p>武器数据</p>")

    private fun source(fireRate: String) = "{{武器|类型=自动步枪|射速=$fireRate}}"

    private companion object {
        const val name = "警探"
        const val imageUrl = "https://example.test/weapon.png"
    }
}
