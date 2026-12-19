package com.nekolaska.calabiyau.feature.wiki

import com.nekolaska.calabiyau.core.cache.CachedWikiApi
import com.nekolaska.calabiyau.core.wiki.ArticlePublicationFixture
import com.nekolaska.calabiyau.core.wiki.articlePayload
import com.nekolaska.calabiyau.feature.weapon.detail.source.WeaponDetailSource
import com.nekolaska.calabiyau.feature.wiki.achievement.source.AchievementRemoteSource
import com.nekolaska.calabiyau.feature.wiki.imprint.source.ImprintRemoteSource
import com.nekolaska.calabiyau.feature.wiki.interactionitem.source.InteractionItemRemoteSource
import com.nekolaska.calabiyau.feature.wiki.meme.source.MemeRemoteSource
import com.nekolaska.calabiyau.feature.wiki.oath.source.OathRemoteSource
import com.nekolaska.calabiyau.feature.wiki.playerlevel.source.PlayerLevelRemoteSource
import com.nekolaska.calabiyau.feature.wiki.submission.source.SubmissionRemoteSource
import data.ApiResult
import data.ErrorKind
import java.io.File
import kotlinx.coroutines.runBlocking
import kotlin.test.*

class CatalogPublicationTest {
    private val heading = "<h2><span class='mw-headline'>战斗</span></h2>"
    private fun gallery(vararg names: String) = heading + names.joinToString("", "<ul class='gallery'>", "</ul>") {
        "<li class='gallerybox'><div class='gallerytext'><big>$it</big></div></li>"
    }

    @Test fun templateDriftKeepsLastGoodRevisionWhileLegitimateRemovalCanPublish() = runBlocking {
        val original = gallery("甲", "乙", "丙")
        val good = articlePayload("成就", null, original)
        val source = AchievementRemoteSource.article
        val fixture = ArticlePublicationFixture(good)
        val first = assertIs<ApiResult.Success<*>>(source.read(false, false, fixture.load))
        assertFalse(first.isPartial)
        assertEquals(good, fixture.disk)
        for (invalid in listOf(
            articlePayload("成就", null, original.replaceFirst("gallerybox", "gallery-card")),
            articlePayload("成就", null, original.replace("gallerybox", "gallery-card")),
            articlePayload("成就", null, gallery("甲", "")),
            articlePayload("成就", null, ""),
            articlePayload("其他页面", null, original)
        )) {
            fixture.response = invalid
            val restored = assertIs<ApiResult.Success<*>>(source.read(true, false, fixture.load))
            assertEquals(ErrorKind.PARSE, restored.fallbackKind)
            assertFalse(restored.isPartial)
            assertTrue(restored.isOffline)
            assertEquals(123L, restored.cacheAgeMs)
            assertEquals(first.value, restored.value)
            assertEquals(good, fixture.disk)
            val cached = assertIs<ApiResult.Success<*>>(source.read(false, true, fixture.load))
            assertEquals(first.value, cached.value)
            assertNull(cached.fallbackKind)
        }
        val shorter = articlePayload("成就", null, gallery("甲"))
        fixture.response = shorter
        val fresh = assertIs<ApiResult.Success<*>>(source.read(true, false, fixture.load))
        assertFalse(fresh.isOffline)
        assertFalse(fresh.isPartial)
        assertEquals(shorter, fixture.disk)
    }

    @Test fun firstOpenShowsOnlyReadableRowsAndDoesNotPinThemInMemoryOrOnDisk() = runBlocking {
        val fixture = ArticlePublicationFixture(articlePayload("成就", null, gallery("保留", "")))
        val source = AchievementRemoteSource.article
        val api = object : CachedWikiApi<Any>("test.catalog.partial") {
            override suspend fun fetchFromNetwork(forceRefresh: Boolean) = source.read(forceRefresh, false, fixture.load)
        }
        val partial = assertIs<ApiResult.Success<*>>(api.fetch())
        assertTrue(partial.isPartial)
        assertFalse(partial.isOffline)
        assertNull(fixture.disk)
        fixture.response = articlePayload("成就", null, gallery("保留", "恢复"))
        assertFalse(assertIs<ApiResult.Success<*>>(api.fetch()).isPartial)
        assertNotNull(fixture.disk)
        api.fetch()
        assertEquals(2, fixture.requests)
    }

    @Test fun otherCatalogsRejectMissingIdentitiesBeforePublication() = runBlocking {
        val imprint = gallery("甲", "乙").replace("big>", "b>")
        val item = "<table class='klbqtable'><tr><th>名称</th><th>品质</th><th>介绍</th><th>获得方式</th></tr>" +
            "<tr><th>信标</th><td>完美</td><td>侦察</td><td>活动</td></tr></table>"
        val work = "<table><tr><th>标题</th><th>时间</th><th>作者</th><th>类型</th><th>作品题材</th></tr>" +
            "<tr><td><a href='/klbq/A'>A</a></td><td>今天</td><td>作者</td><td>视频</td><td>混剪</td></tr></table>"
        val meme = "<h2>官方编写</h2><div><img src='https://example.org/a.png'></div>" +
            "<h2>编辑编写</h2><dl><dt>词条</dt></dl><p>释义</p>"
        val rows = listOf(
            Triple(ImprintRemoteSource.article, "印迹", imprint to imprint.replaceFirst("gallerybox", "changed")),
            Triple(InteractionItemRemoteSource.article, "好友", item to item.replace("</table>", "<tr><td>残行</td></tr></table>")),
            Triple(SubmissionRemoteSource.article, "投稿作品", work to work.replace("</table>", "<tr><td>丢失链接</td></tr></table>")),
            Triple(MemeRemoteSource.article, "梗百科", meme to meme.replace("<p>释义</p>", ""))
        )
        for ((article, name, bodies) in rows) {
            val good = articlePayload(name, null, bodies.first)
            val fixture = ArticlePublicationFixture(good)
            val first = assertIs<ApiResult.Success<*>>(article.read(false, false, fixture.load), name)
            assertEquals(good, fixture.disk, name)
            fixture.response = articlePayload(name, null, bodies.second)
            val fallback = assertIs<ApiResult.Success<*>>(article.read(true, false, fixture.load), name)
            assertEquals(ErrorKind.PARSE, fallback.fallbackKind, name)
            assertEquals(first.value, fallback.value, name)
            assertEquals(good, fixture.disk, name)
        }
    }

    @Test fun sharedCooldownTableValidatesAllWeaponsEvenWhenOneRowWasRequested() = runBlocking {
        val rows = "<table class='klbqtable'><caption>爆破</caption><tr><th>武器</th><th>冷却</th></tr>" +
            "<tr><td>雪球</td><td>0</td></tr><tr><td>烟雾弹</td><td>30</td></tr></table>"
        fun payload(html: String) = articlePayload("战术道具冷却时间表", null, html)
        val fixture = ArticlePublicationFixture(payload(rows))
        suspend fun read(name: String) = assertNotNull(WeaponDetailSource.readCooldowns(name, true, fixture.load))
        assertEquals(emptyMap(), read("未收录").value)
        assertEquals(payload(rows), fixture.disk)
        fixture.response = payload(rows.replace("30", "未公布"))
        assertTrue(read("雪球").isOffline)
        assertEquals(mapOf("爆破" to 30), read("烟雾弹").value)
        assertEquals(payload(rows), fixture.disk)
    }

    @Test fun savedFullPagesCanStillBePublished() = runBlocking {
        val pages = listOf(
            Triple(AchievementRemoteSource.article, "成就", "achievements"),
            Triple(ImprintRemoteSource.article, "印迹", "imprints"),
            Triple(InteractionItemRemoteSource.article, "好友", "friends"),
            Triple(SubmissionRemoteSource.article, "投稿作品", "submission"),
            Triple(MemeRemoteSource.article, "梗百科", "meme"),
            Triple(OathRemoteSource.article, "誓约", "oath"),
            Triple(PlayerLevelRemoteSource.article, "玩家等级", "playerlevel")
        )
        var samples = 0
        for ((article, name, file) in pages) for (root in listOf("src/test/resources/fixtures/pages", "build/live-wiki")) {
            val input = File(root, "$file.html")
            if (!input.isFile) continue
            // Only the rendered views of these historic snapshots were saved.
            val raw = articlePayload(name, if (file == "playerlevel") "{{玩家等级}}" else null, input.readText())
            val fixture = ArticlePublicationFixture(raw)
            val read = assertIs<ApiResult.Success<*>>(article.read(false, false, fixture.load), input.path)
            assertFalse(read.isPartial, input.path)
            assertTrue(fixture.disk == raw, input.path)
            samples++
        }
        org.junit.Assume.assumeTrue("No saved catalog pages", samples > 0)
    }
}
