package com.nekolaska.calabiyau.feature.wiki.game.parser

import com.nekolaska.calabiyau.core.wiki.ArticlePublicationFixture
import com.nekolaska.calabiyau.core.wiki.articlePayload
import com.nekolaska.calabiyau.feature.wiki.game.api.GameModeApi
import com.nekolaska.calabiyau.feature.wiki.game.api.MobileGameModesApi
import com.nekolaska.calabiyau.feature.wiki.game.model.FieldGuideBlock
import com.nekolaska.calabiyau.feature.wiki.game.model.FieldGuideBlock.Kind
import com.nekolaska.calabiyau.feature.wiki.game.model.FieldGuideChapter
import com.nekolaska.calabiyau.feature.wiki.game.model.GameModeDetail
import com.nekolaska.calabiyau.feature.wiki.game.model.MobileGameModes
import com.nekolaska.calabiyau.feature.wiki.game.model.MobileGameModesPage
import com.nekolaska.calabiyau.feature.wiki.game.model.mobileRankedSections
import com.nekolaska.calabiyau.feature.wiki.game.model.sections
import data.ApiResult
import data.ErrorKind
import data.SharedJson
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.jsoup.Jsoup
import org.junit.Assume.assumeNotNull
import java.io.File
import java.net.URI
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MobileModePublicationTest {
    @Test fun soloStillReadsTheLegacyWikitextKeyAndModeMaps() = runBlocking {
        val solo = GameModeApi.SOLO_MODE
        val article = articlePayload(solo.pageName, "== 获胜条件 ==\n* 率先完成20击杀目标即获胜。", null)
        val cachedArticle = ArticlePublicationFixture(null).apply { disk = article }
        val mapping = articlePayload("模板:卡拉彼丘", "{{Navbox|group1=[[战斗模式/个人乱斗]]|list1=[[88区]]}}", null)
        val cachedMapping = ArticlePublicationFixture(null).apply { disk = mapping }
        val result = GameModeApi.fetchFromSource(cacheOnly = true, focusedMode = solo) { request, valid ->
            assertTrue(request.cacheOnly)
            assertEquals("wikitext", request.prop)
            if (request.page == solo.pageName) {
                assertEquals("mode_战斗模式/个人乱斗", request.key)
                cachedArticle.load(request, valid)
            } else {
                assertEquals("模板:卡拉彼丘", request.page)
                cachedMapping.load(request, valid)
            }
        }
        val cached = assertIs<ApiResult.Success<List<GameModeDetail>>>(result)
        val mode = cached.value.single()
        assertTrue(cached.isOffline)
        assertEquals(123L, cached.cacheAgeMs)
        assertTrue(mode.mobileOnly)
        assertContains(mode.winCondition, "20击杀")
        assertEquals(listOf("88区"), mode.maps)
        assertEquals(0, cachedArticle.requests + cachedMapping.requests)
    }

    @Test fun soloRevision121612KeepsItsTutorialAndRules() {
        val text = SharedJson.parseToJsonElement(auditFile("revision-texts.json")).jsonObject
            .getValue("121612").jsonPrimitive.content
        val mode = GameModeParsers.parseModeWikitext(GameModeApi.SOLO_MODE, text, emptyList())
        assertTrue(mode.mobileOnly)
        assertEquals(4, mode.tutorial.lines().size)
        assertContains(mode.tutorial, "个人乱斗就等同于单兵作战")
        assertContains(mode.winCondition, "20击杀")
        assertContains(mode.settings, "每局15名玩家，限时15分钟")
        assertTrue(mode.maps.isEmpty())
    }

    @Test fun qiuqiuRevision121618KeepsAllCatalystsAndRejectsMissingRowsOrValues() = runBlocking {
        val mode = GameModeApi.QIUQIU_MODE
        val capture = capturedArticle("qiuqiu-battle.json", mode.pageName, "121618")
        val full = capture.payload()
        val store = ArticlePublicationFixture(full)
        suspend fun read(cacheOnly: Boolean = false) = GameModeApi.fetchFromSource(
            focusedMode = mode, forceRefresh = !cacheOnly, cacheOnly = cacheOnly
        ) { request, valid ->
            assertEquals(mode.pageName, request.page)
            assertEquals("mode_战斗模式/丘丘大作战", request.key)
            assertEquals("wikitext|text", request.prop)
            store.load(request, valid)
        }
        val fresh = assertIs<ApiResult.Success<List<GameModeDetail>>>(read())
        assertFalse(fresh.isOffline)
        assertEquals(1, store.requests)
        val qiuqiu = fresh.value.single()
        assertTrue(qiuqiu.mobileOnly)
        assertTrue(qiuqiu.maps.isEmpty())
        assertContains(qiuqiu.tutorial, "分裂或吐出质量")
        assertContains(qiuqiu.winCondition, "质量越大，排名越高")
        assertContains(qiuqiu.settings, "每局6分钟，共40名玩家")
        assertContains(qiuqiu.settings, "模式地图：晶源演算域")
        val catalysts = qiuqiu.chapters.single { it.title == "催化能力" }
        val rows = catalysts.blocks.filter { it.kind == Kind.RECORD }.map { it.content.text }
        val effects = listOf("疾风催化" to "+7%", "贪食催化" to "+9%", "稳质催化" to "-10%",
            "巨噬催化" to "+50%", "引力催化" to "+5%")
        assertEquals(effects.size, rows.size)
        rows.zip(effects).forEach { (row, effect) ->
            assertContains(row, "能力：${effect.first}")
            assertContains(row, effect.second)
        }
        assertTrue(catalysts.blocks.any { "1500 理想币" in it.content.text && "生效5局" in it.content.text })
        assertTrue(catalysts.blocks.any { "300 晶核" in it.content.text && "永久生效" in it.content.text })

        val cached = assertIs<ApiResult.Success<List<GameModeDetail>>>(read(cacheOnly = true))
        assertTrue(cached.isOffline)
        assertEquals(fresh.value, cached.value)
        assertEquals(1, store.requests)
        val missingRowsOrValues = listOf("table.klbqtable tr:has(td)", "table.klbqtable .klbq-num").map { selector ->
            Jsoup.parse(capture.html).also { it.selectFirst(selector)!!.remove() }.outerHtml()
        }
        val movedValue = Jsoup.parse(capture.html).also { doc ->
            val numbers = doc.select("table.klbqtable .klbq-num")
            numbers[1].before(numbers[0]) // Same flattened values; the first catalyst lost its number.
        }.outerHtml()
        val wrongValue = Jsoup.parse(capture.html).also { doc ->
            doc.selectFirst("table.klbqtable .klbq-num")!!.text("+8%")
        }.outerHtml()
        for (broken in missingRowsOrValues + listOf(movedValue, wrongValue)) {
            store.response = capture.payload(broken)
            val fallback = assertIs<ApiResult.Success<List<GameModeDetail>>>(read())
            assertTrue(fallback.isOffline)
            assertEquals(123L, fallback.cacheAgeMs)
            assertEquals(fresh.value, fallback.value)
            assertEquals(full, store.disk)
        }
        store.disk = null
        assertEquals(ErrorKind.PARSE, assertIs<ApiResult.Error>(read()).kind)
        assertNull(store.disk)
    }

    @Test fun qiuqiuValidatesOnlyNumericAnnotationsInTheCatalystTable() {
        val mode = GameModeApi.QIUQIU_MODE
        val capture = capturedArticle("qiuqiu-battle.json", mode.pageName, "121618")
        val wikitext = capture.wikitext.replace("== 催化能力 ==", "== 催化能力 ==\n说明{{标注数值|+99%}}。") + "\n" + """
            == 其他说明 ==
            {| class="klbqtable"
            ! 说明
            |-
            | <span class="klbq-num">+20%</span>
            |}
        """.trimIndent()
        val html = Jsoup.parse(capture.html).also { doc ->
            doc.getElementById("催化能力")!!.parent()!!.after("""<p>说明<span class="klbq-num">+99%</span>。</p>""")
            doc.selectFirst(".mw-parser-output")!!.append("""
                <h2><span class="mw-headline" id="其他说明">其他说明</span></h2>
                <table class="klbqtable"><tr><th>说明</th></tr><tr><td><span class="klbq-num">+20%</span></td></tr></table>
            """.trimIndent())
        }.outerHtml()
        val detail = requireNotNull(GameModeParsers.validatedQiuqiuMode(mode, wikitext, html))
        assertEquals(5, detail.chapters.single { it.title == "催化能力" }.blocks.count { it.kind == Kind.RECORD })
        assertContains(detail.chapters.single { it.title == "其他说明" }.blocks.single().content.text, "+20%")
    }

    @Test fun mobileRevision121610KeepsDatesAndExactRewardLinksAndRejectsIncompleteRankSections() = runBlocking {
        val pageName = GameModeApi.MOBILE_MODES_PAGE
        val capture = capturedArticle("mobile-modes.json", pageName, "121610")
        val full = capture.payload()
        val store = ArticlePublicationFixture(full)
        suspend fun read(cacheOnly: Boolean = false) = MobileGameModesApi.read(forceRefresh = !cacheOnly, cacheOnly = cacheOnly) { request, valid ->
            assertEquals(pageName, request.page)
            assertEquals("mobile_modes_v1", request.key)
            assertEquals("wikitext|text", request.prop)
            store.load(request, valid)
        }
        val fresh = assertIs<ApiResult.Success<MobileGameModesPage>>(read())
        assertFalse(fresh.isOffline)
        val chapters = fresh.value.chapters
        assertEquals(listOf("弦能匹配", "弦能排位", "晶源排位", "娱乐模式", "丘丘大作战"), chapters.map { it.title })
        fun FieldGuideChapter.modeLinks() = blocks.filter { it.isModeButton }
        assertEquals("/klbq/${GameModeApi.SOLO_MODE.pageName}", chapters.first().modeLinks().single { it.content.text == "个人乱斗" }.target().path)
        assertEquals("/klbq/${GameModeApi.QIUQIU_MODE.pageName}", chapters.last().modeLinks().single().target().path)
        assertEquals(listOf("大头乱斗", "极限刀战"), chapters[3].modeLinks().map { it.content.text })

        val rankChapters = chapters.subList(1, 3)
        assertTrue(chapters.filterNot { it in rankChapters }.all { it.mobileRankedSections() == null })
        for ((index, chapter) in rankChapters.withIndex()) {
            fun blocksIn(section: String) = chapter.blocks.slice(chapter.sections().single { it.label == section }.blocks)
            val dates = blocksIn("历史赛季时间")
            val suffix = if (index == 0) "" else "_2"
            val dateRows = dates.filter { it.kind == Kind.RECORD }
            assertEquals(listOf(7, 6)[index], dateRows.size)
            assertContains(dateRows.first().content.text, "26SP6 弦海星歌")
            assertContains(dateRows.first().content.text, "2026年11月19日06:00 ~ 2027年01月21日05:59")
            assertEquals("历史赛季时间$suffix", dates.single { it.kind == Kind.LINK }.target().fragment)
            val rewardLinks = blocksIn("赛季奖励").filter { it.kind == Kind.LINK }.map { it.target() }
            assertTrue(rewardLinks.all { it.path == "/klbq/$pageName" })
            assertEquals(listOf(8, 7)[index], rewardLinks.size)
            assertEquals("赛季奖励$suffix", rewardLinks[0].fragment)
            val rewardSuffix = if (index == 0) "" else "赛季段位奖励"
            assertEquals(listOf("弦海星歌$rewardSuffix", "错季花园$rewardSuffix"), rewardLinks.drop(1).take(2).map { it.fragment })

            val ranked = assertNotNull(chapter.mobileRankedSections())
            assertEquals(dateRows.size, ranked.seasons.size)
            assertEquals(listOf("26SP6 弦海星歌", "26SP5 错季花园"), ranked.seasons.take(2).map { it.title })
            assertEquals(listOf("2026年11月19日06:00 ~ 2027年01月21日05:59", "2026年09月17日06:00 ~ 2026年11月19日05:59"),
                ranked.seasons.take(2).map { it.period })
            assertEquals(dates.single { it.kind == Kind.LINK }.target().toString(), ranked.dateSource)
            assertEquals(rewardLinks.first().toString(), ranked.rewardsSource)
            assertEquals(rewardLinks.drop(1).map { it.toString() }, ranked.seasons.map { it.rewardUrl })
            assertTrue(ranked.unmatchedRewards.isEmpty())
            assertEquals(blocksIn("支持模式") + blocksIn("规则说明"), ranked.rules.blocks)
            assertEquals(blocksIn("赛季奖励").filter { it.kind == Kind.TEXT }, ranked.rewardNotes)
            if (index == 0) assertContains(ranked.rewardNotes.single().content.text, "需完成15场排位模式比赛")
        }

        val cached = assertIs<ApiResult.Success<MobileGameModesPage>>(read(cacheOnly = true))
        assertTrue(cached.isOffline)
        assertEquals(fresh.value, cached.value)
        assertEquals(1, store.requests)
        val brokenDate = Jsoup.parse(capture.html).also { doc ->
            val table = doc.getElementById("历史赛季时间_2")!!.parent()!!.nextElementSibling()!!
            table.selectFirst("tr:has(td)")!!.children().last()!!.empty()
        }.outerHtml()
        val missingRewardTable = Jsoup.parse(capture.html).also { doc ->
            doc.getElementById("弦海星歌")!!.parent()!!.nextElementSibling()!!.remove()
        }.outerHtml()
        val repeatedAnchor = capture.html.replace("id=\"赛季奖励_2\"", "id=\"赛季奖励\"")
        val swappedTargets = Jsoup.parse(capture.html).also { doc ->
            val links = doc.select(".playmode-btn > a")
            val solo = links.single { it.text() == "个人乱斗" }
            val qiuqiu = links.single { it.text() == "丘丘大作战" }
            val href = solo.attr("href")
            solo.attr("href", qiuqiu.attr("href"))
            qiuqiu.attr("href", href)
        }.outerHtml()
        val wrongChapter = Jsoup.parse(capture.html).also { doc ->
            val solo = doc.select(".playmode-btn").single { it.text() == "个人乱斗" }
            val rankedButtons = doc.getElementById("支持模式_2")!!.parent()!!.nextElementSibling()!!
            rankedButtons.prependChild(solo) // The flattened button order is unchanged.
        }.outerHtml()
        val anchoredTarget = Jsoup.parse(capture.html).also { doc ->
            val qiuqiu = doc.select(".playmode-btn > a").single { it.text() == "丘丘大作战" }
            qiuqiu.attr("href", "${qiuqiu.attr("href")}#催化能力")
        }.outerHtml()
        val brokenViews = listOf(brokenDate, missingRewardTable, repeatedAnchor, swappedTargets, wrongChapter, anchoredTarget, null)
        for (broken in brokenViews) {
            store.response = capture.payload(broken)
            val fallback = assertIs<ApiResult.Success<MobileGameModesPage>>(read())
            assertTrue(fallback.isOffline)
            assertEquals(fresh.value, fallback.value)
            assertEquals(123L, fallback.cacheAgeMs)
            assertEquals(full, store.disk)
        }
        store.disk = capture.payload(brokenDate)
        assertEquals(ErrorKind.PARSE, assertIs<ApiResult.Error>(read(cacheOnly = true)).kind)
    }

    @Test fun rankedProjectionMatchesReorderedRewardsByNameAndPreservesNotes() {
        val chapter = rankedChapter(
            dateRows = """
                <tr><th>起止时间</th><th>赛季名称</th></tr>
                <tr><td>2026年11月19日06:00 ~ 2027年01月21日05:59</td><td>26SP6 弦海星歌</td></tr>
                <tr><td>2026年07月30日06:00 ~ 2026年09月16日05:59</td><td>S4 源蚀禁区</td></tr>
            """.trimIndent(),
            rewards = rewardSection("源蚀禁区赛季段位奖励", "archive_2", "<p><strong>归档奖励</strong>说明</p>") +
                rewardSection("弦海星歌赛季段位奖励", "latest_2"),
        )
        val ranked = assertNotNull(chapter.mobileRankedSections())
        assertEquals(listOf("26SP6 弦海星歌", "S4 源蚀禁区"), ranked.seasons.map { it.title })
        assertEquals("2026年07月30日06:00 ~ 2026年09月16日05:59", ranked.seasons.last().period)
        assertEquals(listOf("latest_2", "archive_2"), ranked.seasons.map { URI(assertNotNull(it.rewardUrl)).fragment })
        assertEquals("dates_2", URI(assertNotNull(ranked.dateSource)).fragment)
        assertEquals("rewards_2", URI(assertNotNull(ranked.rewardsSource)).fragment)
        assertEquals(listOf("结算奖励见勋章。", "源蚀禁区赛季段位奖励", "归档奖励说明"), ranked.rewardNotes.map { it.content.text })
        val noteLink = ranked.rewardNotes.first().content.spans.single { it.text == "勋章" }
        assertEquals("/klbq/勋章移动端", URI(assertNotNull(noteLink.url)).path)
        assertTrue(ranked.rewardNotes.last().content.spans.first().bold)
        assertTrue(ranked.unmatchedRewards.isEmpty())
    }

    @Test fun rankedProjectionKeepsAmbiguousAndOrphanedRewardLinks() {
        val chapter = rankedChapter(
            dateRows = """
                <tr><th>赛季名称</th><th>起止时间</th></tr>
                <tr><td>26SP6 弦海星歌</td><td>2026年11月 ~ 2027年01月</td></tr>
                <tr><td>26SP5 弦海星歌</td><td>2026年09月 ~ 2026年11月</td></tr>
                <tr><td>S4 源蚀禁区</td><td>2026年07月 ~ 2026年09月</td></tr>
            """.trimIndent(),
            rewards = rewardSection("弦海星歌赛季段位奖励", "shared-name") +
                rewardSection("源蚀禁区", "archive-one") +
                rewardSection("源蚀禁区赛季段位奖励", "archive-two") +
                rewardSection("烬城弦影赛季段位奖励", "undated"),
        )
        val ranked = assertNotNull(chapter.mobileRankedSections())
        assertEquals(3, ranked.seasons.size)
        assertTrue(ranked.seasons.all { it.rewardUrl == null })
        assertEquals(listOf("弦海星歌赛季段位奖励", "源蚀禁区", "源蚀禁区赛季段位奖励", "烬城弦影赛季段位奖励"),
            ranked.unmatchedRewards.map { it.title })
        assertEquals(listOf("shared-name", "archive-one", "archive-two", "undated"),
            ranked.unmatchedRewards.map { URI(it.url).fragment })
    }

    @Test fun rankedProjectionLeavesAnUnrecognizedDateTableToTheFullReader() {
        val chapter = rankedChapter(
            dateRows = """
                <tr><th>赛季名称</th><th>开放时间</th></tr>
                <tr><td>26SP6 弦海星歌</td><td>2026年11月19日06:00</td></tr>
            """.trimIndent(),
            rewards = rewardSection("弦海星歌赛季段位奖励", "latest_2"),
        )
        assertTrue(chapter.blocks.any { it.kind == Kind.RECORD && "开放时间" in it.content.text })
        assertNull(chapter.mobileRankedSections())
    }

    private fun rankedChapter(dateRows: String, rewards: String): FieldGuideChapter = parseFieldGuide(
        Jsoup.parse("""
            <div class="mw-parser-output">
                <h2><span class="mw-headline" id="晶源排位">晶源排位</span></h2>
                <h3><span class="mw-headline" id="支持模式_3">支持模式</span></h3>
                <p><span class="playmode-btn"><a href="/klbq/战斗模式/晶源感染">晶源感染</a></span></p>
                <h3><span class="mw-headline" id="规则说明_2">规则说明</span></h3>
                <p>达到10级可参加。</p>
                <h3><span class="mw-headline" id="dates_2">历史赛季时间</span></h3>
                <table class="klbqtable">$dateRows</table>
                <h3><span class="mw-headline" id="rewards_2">赛季奖励</span></h3>
                <p>结算奖励见<a href="/klbq/勋章移动端">勋章</a>。</p>
                $rewards
            </div>
        """.trimIndent()), String::isNotBlank, MobileGameModes.overviewUrl,
        originalTableSection = "赛季奖励", sourceLinkHeadings = setOf("历史赛季时间", "赛季奖励"), requireFilledCells = true,
    ).single()

    private fun rewardSection(title: String, id: String, note: String = "") = """
        <h4><span class="mw-headline" id="$id">$title</span></h4>
        $note
        <table class="klbqtable"><tr><th>奖励</th></tr><tr><td>排位币</td></tr></table>
    """.trimIndent()

    private fun FieldGuideBlock.target() = URI(requireNotNull(content.spans.single().url))

    private data class Capture(val title: String, val wikitext: String, val html: String) {
        // The collected files use MediaWiki formatversion=2; the app requests the default wire format.
        fun payload(rendered: String? = html) = articlePayload(title, wikitext, rendered)
    }

    private fun capturedArticle(filename: String, title: String, revision: String): Capture {
        val parse = SharedJson.parseToJsonElement(auditFile(filename)).jsonObject.getValue("parse").jsonObject
        assertEquals(title, parse.getValue("title").jsonPrimitive.content)
        assertEquals(revision, parse.getValue("revid").jsonPrimitive.content)
        return Capture(title, parse.getValue("wikitext").jsonPrimitive.content, parse.getValue("text").jsonPrimitive.content)
    }

    private fun auditFile(filename: String): String {
        val path = System.getenv("WIKI_DEC02_AUDIT_DIR")
        assumeNotNull(path)
        return File(requireNotNull(path), filename).readText(Charsets.UTF_8)
    }
}
