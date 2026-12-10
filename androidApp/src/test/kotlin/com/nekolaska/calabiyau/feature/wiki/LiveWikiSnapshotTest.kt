package com.nekolaska.calabiyau.feature.wiki

import com.nekolaska.calabiyau.feature.wiki.achievement.parser.AchievementParsers
import com.nekolaska.calabiyau.feature.wiki.activity.parser.ActivityParsers
import com.nekolaska.calabiyau.feature.wiki.activity.model.ActivityDetailBlock
import com.nekolaska.calabiyau.feature.wiki.activity.parser.ActivityDetailParser
import com.nekolaska.calabiyau.feature.wiki.announcement.parser.AnnouncementParsers
import com.nekolaska.calabiyau.feature.wiki.bgm.parser.BgmParsers
import com.nekolaska.calabiyau.feature.wiki.collaboration.parser.CollaborationParsers
import com.nekolaska.calabiyau.feature.wiki.extraction.equipment.EquipmentKind
import com.nekolaska.calabiyau.feature.wiki.extraction.equipment.source.EquipmentRemoteSource
import com.nekolaska.calabiyau.feature.wiki.game.model.ModeEntry
import com.nekolaska.calabiyau.feature.wiki.game.parser.GameModeParsers
import com.nekolaska.calabiyau.feature.wiki.history.parser.GameHistoryParsers
import com.nekolaska.calabiyau.feature.wiki.imprint.parser.ImprintParsers
import com.nekolaska.calabiyau.feature.wiki.item.parser.ItemCatalogParsers
import com.nekolaska.calabiyau.feature.wiki.item.model.ItemCatalogPlatform
import com.nekolaska.calabiyau.feature.wiki.map.parser.MapListParsers
import com.nekolaska.calabiyau.feature.wiki.meme.parser.MemeParsers
import com.nekolaska.calabiyau.feature.wiki.meow.parser.MeowLanguageParsers
import com.nekolaska.calabiyau.feature.wiki.oath.parser.OathParsers
import com.nekolaska.calabiyau.feature.wiki.oath.source.OathRemoteSource
import com.nekolaska.calabiyau.feature.wiki.playerlevel.parser.PlayerLevelParsers
import com.nekolaska.calabiyau.feature.wiki.story.parser.StoryParsers
import com.nekolaska.calabiyau.feature.wiki.stringer.parser.StringerPushCardParsers
import com.nekolaska.calabiyau.feature.wiki.stringer.parser.StringerTalentParsers
import com.nekolaska.calabiyau.feature.wiki.tips.parser.GameTipsParsers
import com.nekolaska.calabiyau.feature.weapon.skin.WeaponSkinFilterApi
import com.nekolaska.calabiyau.feature.weapon.detail.WeaponDetailApi
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.net.HttpURLConnection
import java.net.URI
import util.buildParseUrl
import kotlin.test.assertEquals

class LiveWikiSnapshotTest {

    private companion object {
        var blockedStatus: Int? = null
    }

    /** Run with LIVE_WIKI_TEST=1 to validate current production HTML, not fixtures. */
    @Test
    fun fetchesAndParsesCurrentWikiHtmlWhenEnabled() {
        org.junit.Assume.assumeTrue("Enable LIVE_WIKI_TEST=1 to fetch production HTML", System.getenv("LIVE_WIKI_TEST") == "1")
        val pages = listOf(
            "tips.html" to "游戏Tips",
            "history.html" to "游戏历史",
            "achievements.html" to "成就",
            "bgm.html" to "BGM",
            "collab.html" to "联动",
            "imprints.html" to "印迹",
            "meow.html" to "喵言喵语",
            "meme.html" to "梗百科",
            "playerlevel.html" to "玩家等级",
            "story.html" to "剧情故事",
            "submission.html" to "投稿作品",
            "friends.html" to "好友",
            "modes.html" to "战斗模式"
        ).map { (file, page) -> file to "/${encoded(page)}" }
        Files.createDirectories(Paths.get("build/live-wiki"))
        pages.forEach { (name, path) ->
            val html = fetchHtml("https://wiki.biligame.com/klbq$path")
            assertTrue(html.contains("<html", ignoreCase = true), "$name did not return HTML")
            assertTrue(html.contains("mw-content-text") || html.contains("mw-parser-output"), "$name has no MediaWiki content")
            Files.writeString(Path.of("build/live-wiki", name), html)
        }
        val tips = Files.readString(Path.of("build/live-wiki/tips.html")).let(GameTipsParsers::parseSections)
        assertTrue(tips.isNotEmpty(), "live tips parser returned no sections")
        val history = Files.readString(Path.of("build/live-wiki/history.html")).let(GameHistoryParsers::parseSections)
        assertTrue(history.isNotEmpty(), "live history parser returned no sections")

        val oathTitle = OathRemoteSource.PAGE_NAME
        val oathBody = fetchBody(buildParseUrl("https://wiki.biligame.com/klbq/api.php", oathTitle, "text"), json = true)
        val oathArticle = kotlinx.serialization.json.Json.parseToJsonElement(oathBody).jsonObject.getValue("parse").jsonObject
        assertEquals(oathTitle, oathArticle.getValue("title").jsonPrimitive.content)
        val oathHtml = oathArticle.getValue("text").jsonObject.getValue("*").jsonPrimitive.content
        Files.writeString(Path.of("build/live-wiki/oath.html"), oathHtml)
        val oath = OathParsers.parseHtml(oathHtml)
        assertTrue(oath.levels.isNotEmpty() && oath.favorGifts.isNotEmpty(), "誓约：缺少等级或好感礼物")
    }

    /** Use the same page names as the production source; never read the retired combined catalog. */
    @Test
    fun fetchesAndParsesPcItemCatalogWhenEnabled() {
        fetchItemCatalogWhenEnabled(ItemCatalogPlatform.PC)
    }

    @Test
    fun fetchesAndParsesMobileItemCatalogWhenEnabled() {
        fetchItemCatalogWhenEnabled(ItemCatalogPlatform.MOBILE)
    }

    private fun fetchItemCatalogWhenEnabled(platform: ItemCatalogPlatform) {
        org.junit.Assume.assumeTrue("Enable LIVE_WIKI_TEST=1 to fetch production HTML", System.getenv("LIVE_WIKI_TEST") == "1")
        Files.createDirectories(Paths.get("build/live-wiki"))
        val body = fetchBody(
            "https://wiki.biligame.com/klbq/api.php?action=parse&page=${encoded(platform.pageName)}&prop=text&format=json",
            json = true
        )
        val parse = kotlinx.serialization.json.Json.parseToJsonElement(body).jsonObject["parse"]?.jsonObject
            ?: error("${platform.pageName}: missing parse response")
        assertEquals(
            parse["title"]?.jsonPrimitive?.content,
            platform.pageName,
            "unexpected catalog redirect: $platform"
        )
        val html = parse["text"]?.jsonObject?.get("*")?.jsonPrimitive?.content
            ?: error("${platform.pageName}: missing rendered HTML")
        Files.writeString(Path.of("build/live-wiki", platform.snapshotName), html)
        assertItemCatalog(platform, html)
    }

    private fun assertItemCatalog(platform: ItemCatalogPlatform, html: String) {
        val items = assertNotNull(ItemCatalogParsers.parseCompleteItems(html), "${platform.pageName}: catalog rejected before cache publication")
        val anchor = if (platform == ItemCatalogPlatform.PC) "理想币" else "排位币"
        assertTrue(items.size >= if (platform == ItemCatalogPlatform.PC) 300 else 20,
            "${platform.pageName}: too few cards (${items.size})")
        assertTrue(items.all { it.name.isNotBlank() }, "${platform.pageName}: blank name")
        val currency = items.firstOrNull { it.name == anchor }
        assertNotNull(currency, "${platform.pageName}: lost $anchor")
        assertEquals(currency.category, "货币", "${platform.pageName}: currency category drifted")
        assertTrue(currency.description.isNotBlank(), "${platform.pageName}: description missing")
        val iconUrl = currency.iconUrl
        assertNotNull(iconUrl, "${platform.pageName}: icon missing")
        assertTrue(iconUrl.startsWith("https://") && !iconUrl.contains("/thumb/"),
            "${platform.pageName}: original icon missing")
    }

    /** Weapon skins are rendered from a Lua module through action=parse, not a normal page. */
    @Test
    fun fetchesAndParsesWeaponSkinModuleWhenEnabled() {
        org.junit.Assume.assumeTrue("Enable LIVE_WIKI_TEST=1 to fetch production HTML", System.getenv("LIVE_WIKI_TEST") == "1")
        Files.createDirectories(Paths.get("build/live-wiki"))
        val url = "https://wiki.biligame.com/klbq/api.php?action=parse" +
            "&text=${encoded("{{#invoke:武器|武器外观筛选}}")}&prop=text&format=json"
        val body = fetchBody(url, json = true)
        Files.writeString(Path.of("build/live-wiki/weapon_skins.json"), body)
        val json = kotlinx.serialization.json.Json.parseToJsonElement(body).jsonObject
        val html = json["parse"]?.jsonObject?.get("text")?.jsonObject?.get("*")
            ?.jsonPrimitive?.content
            ?: error("parse response missing text")
        assertTrue(WeaponSkinFilterApi.parseWeaponSkinHtml(html).isNotEmpty(), "weapon skin parser returned no rows")
    }

    @Test
    fun fetchesAndParsesListedActivityDetailWhenEnabled() {
        org.junit.Assume.assumeTrue(System.getenv("LIVE_WIKI_TEST") == "1")
        val api = "https://wiki.biligame.com/klbq/api.php"
        val listing = fetchBody(buildParseUrl(api, "活动", "text"), json = true)
        val index = kotlinx.serialization.json.Json.parseToJsonElement(listing).jsonObject.getValue("parse").jsonObject
        assertEquals("活动", index.getValue("title").jsonPrimitive.content)
        val html = index.getValue("text").jsonObject.getValue("*").jsonPrimitive.content
        val dir = Files.createDirectories(Path.of("build/live-wiki"))
        Files.writeString(dir.resolve("activity.html"), html)
        val entries = ActivityParsers.parseActivities(html)
        assertTrue(entries.any { it.title.isNotBlank() && it.startTime.isNotBlank() }, "live activity rows missing title/time")
        val title = assertNotNull(entries.firstNotNullOfOrNull { it.detailPageTitle }, "活动列表没有可打开的原生详情")
        val body = fetchBody(buildParseUrl(api, title, "wikitext|text"), json = true)
        Files.writeString(dir.resolve("activity-detail.json"), body)
        val page = kotlinx.serialization.json.Json.parseToJsonElement(body).jsonObject.getValue("parse").jsonObject
        assertEquals(title, page.getValue("title").jsonPrimitive.content, "活动列表与详情标题不符")
        val blocks = ActivityDetailParser.parse(page.getValue("text").jsonObject.getValue("*").jsonPrimitive.content,
            title, page.getValue("wikitext").jsonObject.getValue("*").jsonPrimitive.content)
        assertTrue(blocks.any { it !is ActivityDetailBlock.Heading }, "活动「$title」无可读正文或章节，或奖励表与同修订源码不符")
    }

    @Test
    fun fetchesAndParsesExtractionArmorWhenEnabled() {
        org.junit.Assume.assumeTrue(System.getenv("LIVE_WIKI_TEST") == "1")
        val kind = EquipmentKind.ARMOR // Smaller than the firearm catalog; exercises the same value/quality checks.
        val raw = fetchBody(buildParseUrl("https://wiki.biligame.com/klbq/api.php", kind.pageName, "text"), json = true)
        Files.writeString(Files.createDirectories(Path.of("build/live-wiki")).resolve("extraction-armor.json"), raw)
        val armor = EquipmentRemoteSource.decode(kind, raw)
        assertTrue(armor.series.any { it.variants.size > 1 }, "${kind.pageName} 没有可按品质对比的防具")
    }

    /** Live end-to-end: announcements ask API and weapon details with renamed templates. */
    @Test
    fun fetchesAndParsesAnnouncementsAndWeaponsWhenEnabled() {
        org.junit.Assume.assumeTrue("Enable LIVE_WIKI_TEST=1 to fetch production HTML", System.getenv("LIVE_WIKI_TEST") == "1")
        Files.createDirectories(Paths.get("build/live-wiki"))

        val askBody = fetchBody(
            "https://wiki.biligame.com/klbq/api.php?action=ask" +
                "&query=${encoded("[[分类:公告资讯]]|?公告发布时间|?公告B站发布链接|?公告官网发布链接|sort=公告发布时间|order=desc|limit=20")}" +
                "&format=json",
            json = true
        )
        val results = kotlinx.serialization.json.Json.parseToJsonElement(askBody)
            .jsonObject["query"]?.jsonObject?.get("results")
            ?: kotlinx.serialization.json.buildJsonObject { }
        val announcements = AnnouncementParsers.parseAnnouncements(results)
        assertTrue(announcements.isNotEmpty(), "live announcements returned no rows")
        assertTrue(announcements.first().date.isNotBlank(), "live announcement date blank")

        val weaponBody = fetchBody(
            "https://wiki.biligame.com/klbq/api.php?action=parse" +
                "&page=${encoded("静风")}&prop=wikitext%7Ctext&format=json",
            json = true
        )
        val wjson = kotlinx.serialization.json.Json.parseToJsonElement(weaponBody).jsonObject["parse"]?.jsonObject
            ?: error("weapon parse missing")
        val wikitext = wjson["wikitext"]?.jsonObject?.get("*")?.jsonPrimitive?.content ?: error("missing wikitext")
        val renderedHtml = wjson["text"]?.jsonObject?.get("*")?.jsonPrimitive?.content ?: error("missing html")
        val detail = WeaponDetailApi.parseWeaponWikitext("静风", wikitext, renderedHtml = renderedHtml)
        assertNotNull(detail, "weapon detail parse failed")
        assertTrue(detail.damageTable.isNotEmpty(), "live weapon damage table empty")
        assertTrue(detail.baseDamage.isNotBlank(), "live weapon baseDamage blank")
        // 静风有 4 名使用者；若 parser 只取到单个名字（缺少顿号）说明多使用者解析回归
        assertTrue(detail.user.contains("、"), "live weapon user lost multi-user split: ${detail.user}")

        // 其余三类模板的代表武器：新代主武器 / 近战 / 副武器（战术道具冷却依赖登录态外接口，不在此覆盖）
        // 按武器分别锁定关键结构，任一解析路径回归都能定位
        for (weapon in listOf("北极星", "大剑", "小蜜蜂")) {
            val body = fetchBody(
                "https://wiki.biligame.com/klbq/api.php?action=parse" +
                    "&page=${encoded(weapon)}&prop=wikitext%7Ctext&format=json",
                json = true
            )
            val p = kotlinx.serialization.json.Json.parseToJsonElement(body).jsonObject["parse"]?.jsonObject
                ?: error("$weapon parse missing")
            val wt = p["wikitext"]?.jsonObject?.get("*")?.jsonPrimitive?.content ?: error("$weapon wikitext missing")
            val html2 = p["text"]?.jsonObject?.get("*")?.jsonPrimitive?.content ?: ""
            val d = WeaponDetailApi.parseWeaponWikitext(weapon, wt, renderedHtml = html2)
            assertNotNull(d, "$weapon detail parse failed")
            when (weapon) {
                // 新代主武器：移动端距离行（对齐 beijixing golden 的关键结构）
                "北极星" -> {
                    assertTrue(d.damageTable.any { it.distance.startsWith("移动端·") }, "北极星 mobile distance rows empty")
                    val performance = d.performanceData
                    assertTrue(performance.any { it.title == "散布模型" && it.values.isNotEmpty() }, "北极星散布分组未读到")
                    assertTrue(performance.flatMap { it.values }.any {
                        it.label.startsWith("快速换弹") && it.value.endsWith("秒") && it.value.any(Char::isDigit)
                    }, "北极星快速换弹未保留数值和单位")
                    assertTrue(performance.any { "仅供参考" in it.notice }, "北极星详细性能未保留来源提示")
                    assertTrue(performance.any { section ->
                        section.title == "参考公式" && section.values.any { "推测" in it.label && it.value.isNotBlank() }
                    }, "北极星未保留散布公式及推测标记")
                }
                // 近战：3D 与弦化伤害都要可读，无论 Wiki 使用新版模板还是旧表格。
                "大剑" -> assertTrue(
                    d.damageTable.any { "3D状态" in it.distance && "轻击" in it.distance && it.head.isNotBlank() } &&
                        d.damageTable.any { "弦化状态" in it.distance && "重击" in it.distance && it.head.isNotBlank() },
                    "大剑 missing 3D light attack or stringified heavy attack: ${d.damageTable}"
                )
                // 副武器：距离表行且上肢列非空（对齐 xiaomifeng golden）
                "小蜜蜂" -> assertTrue(
                    d.damageTable.any { it.distance.contains("米") && it.upper.isNotBlank() },
                    "小蜜蜂 distance rows lost upper column: ${d.damageTable}"
                )
            }
        }
    }

    /** Costume filter is rendered from the {{#invoke:角色|角色时装筛选}} Lua module, same family as weapon skins. */
    @Test
    fun fetchesAndParsesCostumeFilterWhenEnabled() {
        org.junit.Assume.assumeTrue("Enable LIVE_WIKI_TEST=1 to fetch production HTML", System.getenv("LIVE_WIKI_TEST") == "1")
        val url = "https://wiki.biligame.com/klbq/api.php?action=parse" +
            "&text=${encoded("{{#invoke:角色|角色时装筛选}}")}&prop=text&format=json"
        val body = fetchBody(url, json = true)
        val json = kotlinx.serialization.json.Json.parseToJsonElement(body).jsonObject
        val html = json["parse"]?.jsonObject?.get("text")?.jsonObject?.get("*")
            ?.jsonPrimitive?.content
            ?: error("costume filter parse response missing text")
        val costumes = com.nekolaska.calabiyau.feature.character.costume.CostumeFilterApi.parseCostumeHtml(html)
        assertTrue(costumes.isNotEmpty(), "live costume filter parser returned no rows")
        assertTrue(costumes.all { it.name.isNotBlank() }, "live costume rows missing name")
    }

    /** Map list is rendered from the {{游戏地图}} template via action=parse (2026-09 klbq-map-card restructure). */
    @Test
    fun fetchesAndParsesMapListWhenEnabled() {
        org.junit.Assume.assumeTrue("Enable LIVE_WIKI_TEST=1 to fetch production HTML", System.getenv("LIVE_WIKI_TEST") == "1")
        val url = "https://wiki.biligame.com/klbq/api.php?action=parse" +
            "&text=${encoded("{{游戏地图|一般爆破}}")}&prop=text&format=json"
        val body = fetchBody(url, json = true)
        val json = kotlinx.serialization.json.Json.parseToJsonElement(body).jsonObject
        val html = json["parse"]?.jsonObject?.get("text")?.jsonObject?.get("*")
            ?.jsonPrimitive?.content
            ?: error("map list parse response missing text")
        val maps = MapListParsers.parseMapsFromHtml(html)
        assertTrue(maps.isNotEmpty(), "live map list parser returned no cards")
        assertTrue(
            maps.all { it.name.isNotBlank() && it.imageUrl.isNotBlank() },
            "live map cards missing name/image: $maps"
        )
    }

    @Test
    fun parsesLocalLiveSnapshotsWhenPresent() {
        for (platform in ItemCatalogPlatform.entries) {
            snapshot(platform.snapshotName)?.let { assertItemCatalog(platform, it) }
        }

        val achievements = snapshot("achievements.html")?.let(AchievementParsers::parseHtml)
        if (achievements != null) {
            val count = achievements.sections.sumOf { it.achievements.size }
            assertTrue(count > 20, "achievements=$count")
            assertTrue(achievements.sections.none { it.category == "目录" })
        }

        val imprints = snapshot("imprints.html")?.let(ImprintParsers::parseHtml)
        if (imprints != null) {
            val count = imprints.sections.sumOf { it.imprints.size }
            assertTrue(count > 10, "imprints=$count")
            assertTrue(imprints.sections.none { it.character == "目录" })
        }

        val tips = snapshot("tips.html")?.let(GameTipsParsers::parseSections)
        if (tips != null) {
            assertTrue(tips.isNotEmpty())
            assertTrue(tips.all { it.tips.isNotEmpty() })
        }

        val meow = snapshot("meow.html")?.let(MeowLanguageParsers::parseSections)
        if (meow != null) {
            assertTrue(meow.isNotEmpty())
            assertTrue(meow.any { it.groups.isNotEmpty() })
        }

        val meme = snapshot("meme.html")?.let(MemeParsers::parsePage)
        if (meme != null) {
            assertTrue(meme.officialIssues.isNotEmpty(), "meme official issues empty")
            assertTrue(meme.editorEntries.isNotEmpty(), "meme editor entries empty")
        }

        val story = snapshot("story.html")?.let(StoryParsers::parseSections)
        if (story != null) {
            assertTrue(story.any { it.entries.isNotEmpty() })
        }

        val history = snapshot("history.html")?.let(GameHistoryParsers::parseSections)
        if (history != null) {
            assertTrue(history.any { it.entries.isNotEmpty() }, "history entries empty")
            assertTrue(history.any { it.description != null }, "history descriptions empty")
        }

        val collab = snapshot("collab.html")?.let(CollaborationParsers::parsePage)
        if (collab != null) {
            assertTrue(collab.timelineYears.isNotEmpty(), "collab timeline empty")
            assertTrue(collab.events.isNotEmpty(), "collab events empty")
        }

        val bgm = snapshot("bgm.html")?.let(BgmParsers::parsePage)
        if (bgm != null) {
            assertTrue(bgm.tracks.isNotEmpty())
        }

        val oath = snapshot("oath.html")?.let(OathParsers::parseHtml)
        if (oath != null) {
            assertTrue(oath.levels.isNotEmpty())
        }

        val playerLevel = snapshot("playerlevel.html")?.let { PlayerLevelParsers.parseHtml(it) }
        if (playerLevel != null) {
            assertTrue(playerLevel.levels.isNotEmpty(), "player levels empty")
            assertTrue(playerLevel.rewards.isNotEmpty(), "player rewards empty")
        }

        val talents = snapshot("stringer_talent.html")?.let(StringerTalentParsers::parseHtml)
        if (talents != null) {
            assertTrue(talents.sections.isNotEmpty())
            assertTrue(talents.sections.all { it.title in setOf("机能", "生存", "续航", "输出") })
        }

        val cards = snapshot("stringer_cards.html")?.let(StringerPushCardParsers::parseHtml)
        if (cards != null) {
            assertTrue(cards.cards.isNotEmpty())
        }

        val skins = snapshot("weapon_skins.html")?.let { WeaponSkinFilterApi.parseWeaponSkinHtml(it) }
        if (skins != null) {
            assertTrue(skins.size > 20, "skins=${skins.size}")
            assertTrue(skins.none { it.name.endsWith("：未知") })
        }

        val maps = snapshot("maps.html")?.let(MapListParsers::parseMapsFromHtml)
        if (maps != null) {
            assertTrue(maps.isNotEmpty())
            assertTrue(maps.all { it.name.isNotBlank() })
        }

        snapshot("modes_ffa.html")?.let { wikitext ->
            val detail = GameModeParsers.parseModeWikitext(ModeEntry("个人乱斗", "战斗模式/个人乱斗"), wikitext, emptyList())
            assertTrue("分类" !in detail.settings)
            assertTrue(detail.summary.isBlank() || !detail.summary.startsWith("|"))
        }
        snapshot("modes_infection.html")?.let { wikitext ->
            val detail = GameModeParsers.parseModeWikitext(ModeEntry("晶源感染", "战斗模式/晶源感染"), wikitext, emptyList())
            assertTrue(detail.summary.isNotBlank())
            assertTrue("|" !in detail.summary)
            assertTrue("分类" !in detail.settings)
        }
        snapshot("modes_hyper.html")?.let { wikitext ->
            val detail = GameModeParsers.parseModeWikitext(ModeEntry("超弦推进", "战斗模式/超弦推进"), wikitext, emptyList())
            assertTrue(detail.summary.isNotBlank())
            assertTrue("class=info" !in detail.summary)
        }
    }

    private fun snapshot(name: String): String? {
        // 与本类抓取路径（build/live-wiki，见 fetchesAndParsesCurrentWikiHtmlWhenEnabled）一致：
        // LIVE_WIKI_TEST=1 跑完抓取后，本用例即可直接复用刚写入的快照
        val path = Path.of("build/live-wiki", name)
        if (!Files.exists(path)) return null
        val text = Files.readString(path)
        return text.takeIf { it.isNotBlank() }
    }

    private fun encoded(value: String) = java.net.URLEncoder.encode(value, Charsets.UTF_8)

    private fun fetchBody(url: String, json: Boolean = false): String {
        // JUnit can already have queued the next method when Gradle receives the first failure.
        blockedStatus?.let { org.junit.Assume.assumeTrue("Stopped live requests after HTTP $it", false) }
        val connection = URI(url).toURL().openConnection() as HttpURLConnection
        connection.connectTimeout = 15_000
        connection.readTimeout = 30_000
        connection.requestMethod = "GET"
        connection.setRequestProperty("User-Agent", "CalabiYauVoice-live-test/1.0")
        connection.setRequestProperty(
            "Accept",
            if (json) "application/json" else "text/html,application/xhtml+xml"
        )
        connection.setRequestProperty("Referer", "https://wiki.biligame.com/klbq/")
        val result: String = try {
            val status = connection.responseCode
            if (status == 403 || status == 429 || status == 567) {
                blockedStatus = status
                throw WikiAccessLimited("HTTP $status for $url")
            }
            assertTrue(status in 200..299, "HTTP $status for $url")
            val expected = if (json) "application/json" else "text/html"
            assertEquals(
                connection.contentType?.contains(expected, ignoreCase = true),
                true,
                "Unexpected content type ${connection.contentType} for $url"
            )
            connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            connection.disconnect()
            // 节流：成功/失败路径都等待，避免被封锁后连发加重惩罚
            Thread.sleep(6_500)
        }

        return result
    }

    private fun fetchHtml(url: String): String = fetchBody(url)
}

/** Machine-readable in Gradle's JUnit XML (not a skipped or successful probe). */
private class WikiAccessLimited(message: String) : AssertionError(message)
