package com.nekolaska.calabiyau.feature.character.detail

import com.nekolaska.calabiyau.core.cache.OfflineCache
import com.nekolaska.calabiyau.core.wiki.ArticlePublicationFixture
import com.nekolaska.calabiyau.core.wiki.articlePayload
import data.ApiResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CharacterDetailLoadingTest {
    private val name = "米雪儿·李"
    private fun page(summary: String) = articlePayload(name, """
        {{超弦体|简介=$summary}}
        {{角色技能|技能1解析=技能说明|技能3解析=终极技能}}
        ===角色故事===
        {{NavChara|封面.png|故事页|故事标题}}
        ===相关剧情===
        {{NavChara|封面.png|剧情页|剧情标题}}
    """.trimIndent(), "<p>角色</p>")

    private fun settings(offline: Boolean = false, age: Long = 0): OfflineCache.CacheResult {
        val html = checkNotNull(javaClass.getResource("/fixtures/character/settings.html")).readText(Charsets.UTF_8)
        return OfflineCache.CacheResult(articlePayload("超弦体设定", null, html), offline, age)
    }

    @Test fun slowValidationDoesNotBlockDiskAndNeitherArticleReadStartsExtras() = runBlocking {
        val store = ArticlePublicationFixture(page("新正文")).apply { disk = page("旧正文") }
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val loader = CharacterDetailLoader(
            settings = CharacterSettingsApi(disk = { error("unexpected disk read") }, network = { error("unexpected settings") }),
            load = { request, validate ->
                if (!request.cacheOnly) {
                    started.complete(Unit)
                    release.await()
                }
                store.load(request, validate)
            },
            images = { _, _ -> throw AssertionError("image on article path") }
        )
        withTimeout(10_000) {
            val fresh = async { loader.article(name) }
            started.await()
            val disk = loader.article(name, cacheOnly = true) as ApiResult.Success
            assertTrue(disk.isOffline)
            assertEquals(123L, disk.cacheAgeMs)
            assertEquals("旧正文", disk.value.detail.summary)
            assertEquals("技能说明", disk.value.detail.skills.first().description)
            assertEquals(0, store.requests)
            assertFalse(fresh.isCompleted)
            release.complete(Unit)
            assertEquals("新正文", (fresh.await() as ApiResult.Success).value.detail.summary)
        }
    }

    @Test fun iconsCanFinishBeforeSettingsAndStoryCoversAreASeparateDemand() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val batches = mutableListOf<Pair<List<String>, Boolean>>()
        val loader = CharacterDetailLoader(
            settings = CharacterSettingsApi(network = { started.complete(Unit); release.await(); null }),
            load = ArticlePublicationFixture(page("正文")).load,
            images = { files, force ->
                batches.add(files to force)
                if (!force) throw java.io.IOException("offline")
                files.associateWith { "https://example.org/$it" }
            }
        )
        withTimeout(10_000) {
            val base = (loader.article(name) as ApiResult.Success).value.detail
            val delayed = async { loader.supplement() }
            started.await()
            assertTrue(batches.isEmpty())
            val icons = base.iconFiles(hasPortrait = true)
            assertEquals(listOf("${name}头像.png", "${name}技能1.png", "${name}技能3.png"), icons)
            assertEquals(base, base.withImages(loader.imageUrls(icons, false)))
            val illustrated = base.withImages(loader.imageUrls(icons, true))
            assertEquals("正文", illustrated.summary)
            assertEquals("https://example.org/${name}技能3.png", illustrated.skills.last().iconUrl)
            assertEquals(listOf(icons to false, icons to true), batches)
            assertTrue(illustrated.stories.all { it.imageUrl == null })
            val stories = illustrated.storyFiles()
            assertEquals(listOf("封面.png"), stories)
            val shown = illustrated.withImages(loader.imageUrls(stories, true))
            assertEquals(2, shown.stories.count { it.imageUrl != null })
            assertFalse(delayed.isCompleted)
            release.complete(Unit)
            val failed = shown.withSettings(null, delayed.await() as ApiResult.Error)
            assertEquals(shown.skills, failed.skills)
            assertNotNull(failed.settingLoadError)
            Unit
        }
    }

    @Test fun cachePublicationRequiresCurrentArticleTicketAndExactSettingsSnapshot() = runBlocking {
        val store = ArticlePublicationFixture(page("旧正文"))
        val loader = CharacterDetailLoader(CharacterSettingsApi(network = { settings() }), store.load)
        val old = (loader.article(name) as ApiResult.Success).value
        store.response = page("新正文")
        val recent = (loader.article(name, forceRefresh = true) as ApiResult.Success).value
        val snapshot = (loader.supplement() as ApiResult.Success).value
        loader.publish(recent, snapshot)
        loader.publish(old, snapshot)
        assertEquals("新正文", loader.cachedArticle(name)?.detail?.summary)
        val updated = (loader.supplement(forceRefresh = true) as ApiResult.Success).value
        assertEquals(snapshot.entries, updated.entries)
        assertNull(loader.cachedArticle(name))
        loader.publish(recent, snapshot)
        assertNull(loader.cachedArticle(name))
        loader.clear()
        loader.publish(recent, updated)
        assertNull(loader.cachedArticle(name))
    }

    @Test fun completeResponseKeepsOldestAgeAndCannotPromoteOfflineOrFailedSettings() = runBlocking {
        val store = ArticlePublicationFixture(null).apply { disk = page("离线正文") }
        var extra: OfflineCache.CacheResult? = settings(true, 456)
        val loader = CharacterDetailLoader(CharacterSettingsApi(network = { extra }), store.load) { _, _ -> emptyMap() }
        val offline = loader.fetchComplete(name, false) as ApiResult.Success
        assertTrue(offline.isOffline)
        assertEquals(456L, offline.cacheAgeMs)
        assertTrue(offline.value.lifeInfo.isNotEmpty())
        assertNull(loader.cachedArticle(name))
        store.response = page("更新")
        extra = settings()
        val online = loader.fetchComplete(name, true) as ApiResult.Success
        assertNotNull(loader.cachedArticle(name))
        extra = null
        store.response = page("再次更新")
        val partial = loader.fetchComplete(name, true) as ApiResult.Success
        assertEquals("再次更新", partial.value.summary)
        assertEquals(online.value.lifeInfo, partial.value.lifeInfo)
        assertNotNull(partial.value.settingLoadError)
        assertNull(loader.cachedArticle(name))
    }

    @Test fun imageCancellationIsNotAnEmptySuccess() = runBlocking {
        val loader = CharacterDetailLoader(images = { _, _ -> throw CancellationException() })
        assertFailsWith<CancellationException> { loader.imageUrls(listOf("图片.png"), false) }
        Unit
    }
}
