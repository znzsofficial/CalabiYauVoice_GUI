package com.nekolaska.calabiyau.feature.wiki.tips

import com.nekolaska.calabiyau.core.cache.OfflineCache
import com.nekolaska.calabiyau.core.wiki.ArticlePublicationFixture
import com.nekolaska.calabiyau.core.wiki.articlePayload
import com.nekolaska.calabiyau.feature.wiki.ReadableWikiArticle
import com.nekolaska.calabiyau.feature.wiki.bgm.source.BgmRemoteSource
import com.nekolaska.calabiyau.feature.wiki.collaboration.source.CollaborationRemoteSource
import com.nekolaska.calabiyau.feature.wiki.meow.source.MeowLanguageRemoteSource
import com.nekolaska.calabiyau.feature.wiki.tips.source.GameTipsRemoteSource
import data.ApiResult
import data.ErrorKind
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

class ReadableWikiArticleTest {
    @Test
    fun tipsRequireReadableLines() = runBlocking {
        verify(GameTipsRemoteSource.article, "游戏Tips", OfflineCache.Type.GAME_TIPS, "game_tips",
            "<h2>入门</h2><p>这里是一条游戏提示。</p>",
            """<h2>入门</h2><p class="alert">页面正在维护中。</p><ul><li>文件:教学.png</li></ul>""")
    }

    @Test
    fun meowKeepsIntroOnlyAlongsideQuoteGroups() = runBlocking {
        val intro = "<h2>说明</h2><p>引言</p><h2>官方</h2>"
        verify(MeowLanguageRemoteSource.article, "喵言喵语", OfflineCache.Type.MEOW_LANGUAGE, "meow_language",
            intro + """<div class="CatLanguage"><dl><dt>问候</dt></dl><ul><li>喵呜</li></ul></div>""",
            intro + """<div class="CatLanguage"><dl><dt>问候</dt></dl><ul><li> </li></ul></div>""")
    }

    @Test
    fun bgmRequiresAudioBeyondAlbumRowsAndQueryStrings() = runBlocking {
        verify(BgmRemoteSource.article, "BGM", OfflineCache.Type.BGM, "bgm_page",
            """<div class="playerBox" data-music="https://example.org/music.mp3?rev=1"></div>""",
            """<h2>音乐专辑</h2><h3>专辑</h3><table class="klbqtable table-hover">
                <tr><th>曲名</th></tr><tr><td>音乐</td></tr></table>
                <p><a href="https://example.org/error?title=music.mp3">音频</a></p>""")
    }

    @Test
    fun collaborationAcceptsNamedTimelineOrEventButNotDatesAndNoticesAlone() = runBlocking {
        val timeline = """<h2>时间轴</h2><ul><li class="year">2024</li><li class="date"><span class="time">01.01</span>"""
        val notice = """<h2>联动具体信息</h2><h3>主题</h3><div class="alert"><img src="https://example.org/icon.png">本内容在官网发布<span class="close">×</span></div>"""
        val invalid = timeline + "</li></ul>" + notice + """<div class="alert">维护中</div>"""
        for (valid in listOf(timeline + """<span class="content">活动</span></li></ul>""", notice + "<p>活动介绍</p>")) {
            verify(CollaborationRemoteSource.article, "联动", OfflineCache.Type.COLLABORATIONS, "collaboration_page",
                valid, invalid)
        }
    }

    private suspend fun verify(
        article: ReadableWikiArticle<*>, page: String, type: OfflineCache.Type, key: String,
        content: String, incomplete: String
    ) {
        fun html(body: String) = """<div class="mw-parser-output">$body</div>"""
        val good = articlePayload(page, null, html(content))
        val wrong = articlePayload("${page}旧版", null, html(content))
        val bad = articlePayload(page, null, html(incomplete))
        val fixture = ArticlePublicationFixture(good).also { it.disk = good }
        suspend fun read(cacheOnly: Boolean) = article.read(!cacheOnly, cacheOnly) { request, validate ->
            assertEquals(page, request.page)
            assertEquals(type, request.type)
            assertEquals(key, request.key)
            assertEquals("text", request.prop)
            assertEquals(cacheOnly, request.cacheOnly)
            assertEquals(!cacheOnly, request.force)
            fixture.load(request, validate)
        }

        val cached = assertIs<ApiResult.Success<*>>(read(true))
        assertEquals(0, fixture.requests)
        assertEquals(true, cached.isOffline)
        assertEquals(123L, cached.cacheAgeMs)
        for (rejected in listOf(wrong, bad)) {
            fixture.response = rejected
            val fallback = assertIs<ApiResult.Success<*>>(read(false))
            assertEquals(cached.value, fallback.value)
            assertEquals(true, fallback.isOffline)
            assertEquals(123L, fallback.cacheAgeMs)
            assertEquals(ErrorKind.PARSE, fallback.fallbackKind)
            assertEquals(good, fixture.disk)
        }
        fixture.disk = wrong
        assertEquals(ErrorKind.PARSE, assertIs<ApiResult.Error>(read(true)).kind)
        assertEquals(2, fixture.requests)
        fixture.disk = null
        assertEquals(ErrorKind.PARSE, assertIs<ApiResult.Error>(read(false)).kind)
        assertNull(fixture.disk)
        fixture.response = null
        assertEquals(ErrorKind.NETWORK, assertIs<ApiResult.Error>(read(false)).kind)
        fixture.response = good
        val recovered = assertIs<ApiResult.Success<*>>(read(false))
        assertEquals(false, recovered.isOffline)
        assertEquals(cached.value, recovered.value)
        assertEquals(good, fixture.disk)
        assertEquals<ApiResult<*>>(cached, read(true))
    }
}
