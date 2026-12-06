package com.nekolaska.calabiyau.feature.weapon.list

import com.nekolaska.calabiyau.core.cache.OfflineCache
import com.nekolaska.calabiyau.core.wiki.ImageUrlBatch
import com.nekolaska.calabiyau.core.wiki.fetchBatchImageUrls
import com.nekolaska.calabiyau.core.wiki.readImageUrlBatch
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class WeaponListImageTest {
    @Test
    fun parsesAllUsersFromAskResponse() {
        val weapons = WeaponListApi.parseWeapons("""
            {"query":{"results":{"静风":{"printouts":{"使用者":[" 令 ","令",{"fulltext":"米雪儿·李"},null,""],"类型":["自动步枪"]}}}}}
        """)
        assertEquals(listOf("令", "米雪儿·李"), weapons.single().users)
    }

    @Test
    fun primaryWeaponUsesWeaponNameBeforeLegacyUserName() {
        val weapon = WeaponListApi.WeaponInfo(
            name = "北极星",
            users = listOf("星绘"),
            type = "自动步枪",
            description = "",
            wikiUrl = "",
            imageUrl = null
        )

        assertEquals(
            listOf("北极星-weapon.png", "星绘-weapon.png"),
            weaponImageFileNames(weapon, WeaponListApi.WeaponCategory.PRIMARY)
        )
    }

    @Test
    fun nonPrimaryWeaponUsesWeaponPrefix() {
        val weapon = WeaponListApi.WeaponInfo(
            name = "忍锋",
            users = emptyList(),
            type = "近战武器",
            description = "",
            wikiUrl = "",
            imageUrl = null
        )

        assertEquals(
            listOf("武器-忍锋.png", "忍锋-weapon.png"),
            weaponImageFileNames(weapon, WeaponListApi.WeaponCategory.MELEE)
        )
    }

    @Test
    fun universalWeaponDoesNotUseAnotherWeaponsImage() {
        val weapon = WeaponListApi.WeaponInfo(
            name = "静风",
            users = listOf("令", "芙拉薇娅", "米雪儿·李"),
            type = "自动步枪",
            description = "",
            wikiUrl = "",
            imageUrl = null
        )

        assertEquals(
            listOf("静风-weapon.png"),
            weaponImageFileNames(weapon, WeaponListApi.WeaponCategory.PRIMARY)
        )
        assertEquals("令 等 3 名角色", weapon.displayUsers)
    }

    @Test
    fun fetchBatchImageUrlsResolvesRedirectsToOriginalRequestedNames() = runBlocking {
        val mockApiResponse = """
            {
              "query": {
                "normalized": [{"from": "文件:武器_大剑.png", "to": "文件:武器 大剑.png"}],
                "redirects": [
                  {"from": "文件:武器 大剑.png", "to": "文件:武器外观图鉴 15701001.png"},
                  {"from": "文件:武器-战镰.png", "to": "文件:武器外观图鉴 15401001.png"}
                ],
                "pages": {
                  "101": {
                    "pageid": 101,
                    "title": "文件:武器外观图鉴 15701001.png",
                    "imageinfo": [{"url": "https://patchwiki.biligame.com/dajian.png"}]
                  },
                  "102": {
                    "pageid": 102,
                    "title": "文件:武器外观图鉴 15401001.png",
                    "imageinfo": [{"url": "https://patchwiki.biligame.com/zhanlian.png"}]
                  }
                }
              }
            }
        """.trimIndent()

        val result = fetchBatchImageUrls(listOf("武器_大剑.png", "武器-战镰.png")) { _ ->
            mockApiResponse
        }

        assertEquals("https://patchwiki.biligame.com/dajian.png", result["武器_大剑.png"])
        assertEquals("https://patchwiki.biligame.com/zhanlian.png", result["武器-战镰.png"])
        // 同时目标文件名也能取到
        assertEquals("https://patchwiki.biligame.com/dajian.png", result["武器外观图鉴 15701001.png"])
    }

    @Test
    fun aFailedImageBatchCanBeRetriedWithoutDroppingExistingUrls() = runBlocking {
        val names = List(51) { "Avatar-$it.png" }
        val incomplete = readImageUrlBatch(names) { url ->
            if ("Avatar-50.png" in url) null else
                """{"query":{"pages":{"1":{"title":"文件:Avatar-0.png","imageinfo":[{"url":"https://example.test/avatar"}]}}}}"""
        }
        assertEquals(mapOf("Avatar-0.png" to "https://example.test/avatar"), incomplete.urls)
        assertFalse(incomplete.complete)
        val empty = readImageUrlBatch(listOf("Missing.png")) {
            """{"query":{"pages":{"-1":{"title":"File:Missing.png","missing":""}}}}"""
        }
        assertTrue(empty.complete)
        assertTrue(empty.urls.isEmpty())
    }

    @Test
    fun followsImageContinuationAndOnlyStripsTheLeadingFileNamespace() = runBlocking {
        val requests = mutableListOf<String>()
        val batch = readImageUrlBatch(listOf("Alias.png", "备注:File:封面.png")) { url ->
            requests += url
            if (requests.size == 1) {
                """{
                  "continue":{"continue":"-||","iicontinue":"next|42"},
                  "query":{
                    "normalized":[{"from":"文件:Alias.png","to":"File:Normalized.png"}],
                    "pages":[
                      {"ns":6,"title":"File:备注:File:封面.png","imageinfo":[{"url":"https://example.test/cover.png"}]},
                      {"ns":0,"title":"Category:fake.png","imageinfo":[{"url":"https://example.test/fake.png"}]}
                    ]
                  }
                }"""
            } else {
                assertTrue("continue=-%7C%7C" in url)
                assertTrue("iicontinue=next%7C42" in url)
                """{
                  "query":{
                    "redirects":[{"from":"File:Normalized.png","to":"文件:Target.png"}],
                    "pages":[{"ns":6,"title":"文件:Target.png","imageinfo":[{"url":"//example.test/target.png"}]}]
                  }
                }"""
            }
        }
        assertTrue(batch.complete)
        assertEquals(2, requests.size)
        assertEquals(
            mapOf(
                "备注:File:封面.png" to "https://example.test/cover.png",
                "Alias.png" to "https://example.test/target.png",
                "Normalized.png" to "https://example.test/target.png",
                "Target.png" to "https://example.test/target.png"
            ),
            batch.urls
        )
    }

    @Test
    fun aBrokenTailKeepsValidatedImagesWithoutCompletingTheBatch() = runBlocking {
        var calls = 0
        val batch = readImageUrlBatch(listOf("A.png", "B.png")) {
            if (++calls == 1) {
                """{"continue":{"iicontinue":"next"},"query":{"pages":[
                    {"ns":6,"title":"File:A.png","imageinfo":[{"url":"https://example.test/a.png"}]}
                ]}}"""
            } else {
                """{"continue":{"iicontinue":"next"},"query":{"pages":[
                    {"ns":6,"title":"File:B.png","imageinfo":[{"url":"https://example.test/b.png"}]},
                    {"ns":6,"title":"File:C.png","imageinfo":[{"url":"javascript:void(0)"}]}
                ]}}"""
            }
        }
        assertFalse(batch.complete)
        assertEquals(2, calls)
        assertEquals(mapOf("A.png" to "https://example.test/a.png", "B.png" to "https://example.test/b.png"), batch.urls)
    }

    @Test
    fun partialWeaponImagesCanBeDisplayedButNeverReplaceTheDiskSnapshot() = runBlocking {
        val old = OfflineCache.CacheResult("""{"complete":true,"urls":{"A":"https://example.test/old-a.png","B":"https://example.test/b.png"}}""", true, 400L)
        val written = mutableListOf<String>()
        val fresh = mapOf("A" to "https://example.test/new-a.png")
        val partial = assertNotNull(loadWeaponImagePayload(true, false, { old }, { written.add(it) }) {
            ImageUrlBatch(fresh, complete = false)
        })
        assertEquals(ImageUrlBatch(fresh + ("B" to "https://example.test/b.png"), false), decodeWeaponImageBatch(partial.payload))
        assertTrue(partial.isFromCache)
        assertEquals(400L, partial.ageMs)
        assertTrue(written.isEmpty())

        val complete = assertNotNull(loadWeaponImagePayload(true, false, { old }, { written.add(it) }) {
            ImageUrlBatch(fresh, complete = true)
        })
        assertFalse(complete.isFromCache)
        assertEquals(ImageUrlBatch(fresh, true), decodeWeaponImageBatch(written.single()))
    }

    @Test
    fun successfulEmptyImageLookupKeepsOldArtworkWithoutReportingAnIncompleteBatch() = runBlocking {
        val urls = mapOf("A" to "https://example.test/a.png")
        val old = OfflineCache.CacheResult("""{"complete":true,"urls":{"A":"https://example.test/a.png"}}""", true, 400L)
        val written = mutableListOf<String>()

        val result = assertNotNull(loadWeaponImagePayload(true, false, { old }, { written.add(it) }) {
            ImageUrlBatch(emptyMap(), complete = true)
        })

        assertEquals(ImageUrlBatch(urls, true), decodeWeaponImageBatch(result.payload))
        assertTrue(result.isFromCache)
        assertEquals(old.ageMs, result.ageMs)
        assertTrue(written.isEmpty())
    }
}
