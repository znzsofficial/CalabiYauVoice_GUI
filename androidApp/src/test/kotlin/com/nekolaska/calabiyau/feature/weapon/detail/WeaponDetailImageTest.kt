package com.nekolaska.calabiyau.feature.weapon.detail

import com.nekolaska.calabiyau.core.cache.OfflineCache
import com.nekolaska.calabiyau.core.wiki.ArticlePublicationFixture
import com.nekolaska.calabiyau.core.wiki.WikiArticleSnapshot
import com.nekolaska.calabiyau.core.wiki.articlePayload
import data.ApiResult
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WeaponDetailImageTest {
    @Test
    fun articleHeroProvidesOriginalWithoutAnotherLookupAndKeepsItsThumbnail() = runBlocking {
        // Rendered 焚焰者 121339: the article link wraps the hero, while the skin has its own gallery.
        val name = "焚焰者"
        val source = "{{武器-副武器|获得方式=自动获得}}"
        val thumbnail = "$cdn/thumb/d/d2/5ad3qpkvo6u6g68agg4agecqecmd7yu.png/240px-%E6%AD%A6%E5%99%A8-%E7%84%9A%E7%84%B0%E8%80%85.png"
        val original = "$cdn/d/d2/5ad3qpkvo6u6g68agg4agecqecmd7yu.png"
        val html = """
            <div class="mw-parser-output">
              $skinGallery
              <div class="klbq-sub-hero&#95;_image"><div class="center"><div class="floatnone">
                <a href="/klbq/焚焰者"><img src="$thumbnail" alt="武器-焚焰者.png"></a>
              </div></div></div>
            </div>
        """.trimIndent()
        val payload = articlePayload(name, source, html)
        val store = ArticlePublicationFixture(payload)
        val result = assertIs<ApiResult.Success<WikiArticleSnapshot<WeaponDetailApi.WeaponDetail>>>(
            WeaponDetailApi.load(name, forceRefresh = true, loadArticle = store.load) { _, _ ->
                error("The article already identifies the original file")
            }
        )
        assertFalse(result.isOffline)
        assertEquals(payload, store.disk)
        val detail = result.value.value
        assertEquals(original, detail.imageUrl)
        assertEquals(thumbnail, detail.imageThumbnailUrl)
        val articleImages = listOf(WeaponDisplayImage(original, true), WeaponDisplayImage(thumbnail, false))
        assertEquals(articleImages, weaponDisplayImages(detail, original))
        val oldListUrl = "$cdn/0/00/older.png"
        assertEquals(articleImages + WeaponDisplayImage(oldListUrl, true), weaponDisplayImages(detail, oldListUrl))
    }

    @Test
    fun readsPrimaryTacticalAndBothMeleeImageSlots() {
        val slots = listOf(
            "武器" to "<div class='klbq-weapon-hero&#95;_image'>%s</div>",
            "武器-战术道具" to "<div class='klbq-tac-hero&#95;_image'>%s</div>",
            "武器-近战武器" to "<div class='klbq-melee-hero&#95;_image'>%s</div>",
            "武器-近战武器" to "<table class='klbqtable weapon-table'><tr><td itemprop='image'>%s</td></tr></table>"
        )
        for ((template, slot) in slots) {
            // BWiki can serve an unscaled icon directly, or publish its real URL on a lazy image.
            val img = "<img data-src='//patchwiki.biligame.com/images/klbq/7/71/pf84azwrp3ffang71cs5xrmue9lshfn.png' src='data:,'>"
            val detail = assertNotNull(WeaponDetailApi.parseWeaponWikitext("示例", "{{$template|类型=测试}}",
                renderedHtml = skinGallery + slot.format(img)))
            assertEquals("$cdn/7/71/pf84azwrp3ffang71cs5xrmue9lshfn.png", detail.imageUrl, slot)
            assertNull(detail.imageThumbnailUrl, slot)
        }
    }

    @Test
    fun sourceOnlyCacheCarriesExplicitAndCatalogAliasesToForcedLookup() = runBlocking {
        val name = "警探"
        val store = ArticlePublicationFixture(null)
        store.disk = articlePayload(name, "{{武器|使用者=米雪儿·李|武器图片=File:旧警探.png}}", null)
        val image = "$cdn/4/46/3c7tneeq5bw61nxbtrlcvvr391e81ra.png"
        val result = assertIs<ApiResult.Success<WikiArticleSnapshot<WeaponDetailApi.WeaponDetail>>>(
            WeaponDetailApi.load(name, forceRefresh = true, loadArticle = store.load) { files, force ->
                assertTrue(force)
                assertEquals(listOf("旧警探.png", "警探-weapon.png", "武器-警探.png", "米雪儿·李-weapon.png"), files)
                OfflineCache.CacheResult(image, isFromCache = true, ageMs = 400L)
            }
        )
        assertEquals(image, result.value.value.imageUrl)
        assertTrue(result.isOffline)
        assertEquals(400L, result.cacheAgeMs)
    }

    @Test
    fun missingHeroAllowsListFallbackAndCanRecoverOnNextEntry() = runBlocking {
        val name = "静风"
        val source = "{{武器|使用者=令、心夏}}"
        val store = ArticlePublicationFixture(articlePayload(name, source, skinGallery))
        val recoveredUrl = "$cdn/2/25/51mw803eeebgmwgm7zvi3gwfgoa3mfp.png"
        var imageAvailable = false
        val reader = WeaponDetailReader({ weapon, force ->
            WeaponDetailApi.load(weapon, force, store.load) { files, _ ->
                assertEquals(listOf("静风-weapon.png", "武器-静风.png"), files)
                if (imageAvailable) OfflineCache.CacheResult(recoveredUrl, false, 0L) else null
            }
        }, "weaponImageRetryFixture")

        val missing = assertIs<ApiResult.Success<WeaponDetailApi.WeaponDetail>>(reader.read(name)).value
        val listThumbnail = "$cdn/thumb/a/ab/static.png/240px-static.png"
        assertNull(missing.imageUrl)
        assertNull(missing.imageThumbnailUrl)
        assertTrue(weaponDisplayImages(missing, " ").isEmpty())
        assertEquals(listOf(WeaponDisplayImage(listThumbnail, false)), weaponDisplayImages(missing, listThumbnail))
        assertEquals(listOf(WeaponDisplayImage(recoveredUrl, true)), weaponDisplayImages(missing, recoveredUrl))

        imageAvailable = true
        val recovered = assertIs<ApiResult.Success<WeaponDetailApi.WeaponDetail>>(reader.read(name)).value
        assertEquals(recoveredUrl, recovered.imageUrl)
    }

    private companion object {
        const val cdn = "https://patchwiki.biligame.com/images/klbq"
        const val skinGallery = """<div class="klbq-weapon-skin-group"><img alt="焚焰者外观-初始.jpg"
            src="$cdn/thumb/b/b3/dsd322j2fzny2hf268mm2gm76x0g97g.jpg/1000px-skin.jpg"></div>"""
    }
}
