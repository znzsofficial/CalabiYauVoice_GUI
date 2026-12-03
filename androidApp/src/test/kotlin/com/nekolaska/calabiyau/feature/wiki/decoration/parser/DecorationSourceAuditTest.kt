package com.nekolaska.calabiyau.feature.wiki.decoration.parser

import com.nekolaska.calabiyau.feature.wiki.decoration.api.DecorationAssembler
import com.nekolaska.calabiyau.feature.wiki.decoration.model.DecorationCatalogSource
import com.nekolaska.calabiyau.feature.wiki.decoration.model.DecorationCatalogs
import com.nekolaska.calabiyau.feature.wiki.gallery.parser.GalleryParsers
import java.io.File
import java.net.URLDecoder
import org.jsoup.Jsoup
import org.junit.Assume.assumeTrue
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** All existing captures, offline only. Fresh clones skip; explicitly configured incomplete directories fail. */
class DecorationSourceAuditTest {
    private fun directory(): File {
        val path = System.getenv("DECORATION_SOURCE_AUDIT_DIR")
        assumeTrue("Set DECORATION_SOURCE_AUDIT_DIR to the November source captures", !path.isNullOrBlank())
        return File(requireNotNull(path)).also { assertTrue(it.isDirectory) }
    }
    private fun read(dir: File, title: String): String = File(dir, title.replace(":", "__").replace("/", "__") + ".txt")
        .also { assertTrue(it.isFile, "Missing source: $it") }.readText(Charsets.UTF_8)
    private fun html(dir: File, title: String): String {
        val local = File(dir, "$title.html")
        val file = if (local.isFile) local else File(dir.parentFile, "player-decoration-audit/$title.html")
        assertTrue(file.isFile, "Missing HTML: $file")
        return file.readText(Charsets.UTF_8)
    }
    private fun normalized(text: String) = text.replace(Regex("\\s+"), "")
    private fun fileIdentity(text: String) = text.replace('_', ' ')

    @Test fun allNineLuaDirectoriesMatchTheirRenderedHtmlIncludingWaysAndPreviews() {
        val dir = directory()
        var total = 0
        DecorationCatalogs.policies.forEach { policy ->
            // This capture predates the addition of the mobile chat gallery to the Android catalog.
            if (policy.pageName == "聊天气泡移动端") return@forEach
            val lua = policy.source as? DecorationCatalogSource.Lua ?: return@forEach
            val result = DecorationLuaCatalogParser.parse(lua, read(dir,lua.modulePage), read(dir,lua.waysPage))
            assertTrue(result.isComplete, "${policy.pageName}: ${result.issues}")
            val expected = DecorationHtmlParser.parse(html(dir,policy.pageName)).flatMap { it.items }
            val actual = result.sections.flatMap { it.items }
            assertEquals(lua.minimumItems, actual.size, policy.pageName)
            assertEquals(expected.map { it.id }, actual.map { it.id }, "${policy.pageName}: source ordering")
            expected.zip(actual).forEach { (h,l) ->
                val label="${policy.pageName}/${l.id}"
                assertEquals(h.name,l.name,"$label name")
                assertEquals(h.quality,l.quality,"$label quality")
                assertEquals(normalized(h.description),normalized(l.description),"$label description")
                assertEquals(normalized(h.source),normalized(l.source),"$label acquisition")
                assertEquals(normalized(h.specialDescription),normalized(l.specialDescription),"$label effect")
                assertEquals(fileIdentity(h.icon.fileName),fileIdentity(l.icon.fileName),"$label image identity")
                assertEquals(h.extraPreviews.map { it.label to fileIdentity(it.image.fileName) },
                    l.extraPreviews.map { it.label to fileIdentity(it.image.fileName) },"$label previews")
            }
            total += actual.size
            println("${policy.pageName}: ${actual.size} Lua/HTML identities, text, ways and previews matched")
        }
        assertEquals(226,total)
    }

    @Test fun november30MobileCatalogsMatchCapturedUpstreamData() {
        val path = System.getenv("DECORATION_NOV30_AUDIT_DIR")
        assumeTrue("Set DECORATION_NOV30_AUDIT_DIR to the November 30 captures", !path.isNullOrBlank())
        val dir = File(requireNotNull(path))
        fun capture(name: String) = File(dir, name).readText(Charsets.UTF_8)
        fun paired(page: String, dataRevision: Int, waysRevision: Int) = DecorationLuaCatalogParser.parse(
            DecorationCatalogs.forPage(page).source as DecorationCatalogSource.Lua,
            capture("deco-$dataRevision.txt"),
            capture("deco-$waysRevision.txt")
        ).also { assertTrue(it.isComplete, "$page: ${it.issues}") }.sections.single().items

        val chat = paired("聊天气泡移动端", 121389, 121390)
        val renderedChat = DecorationHtmlParser.parseResult(capture("decoration-nov30-mobile-chat.html"))
        assertTrue(renderedChat.isComplete, renderedChat.issues.toString())
        assertEquals(70, chat.size)
        assertEquals(chat.map { it.id }, renderedChat.sections.flatMap { it.items }.map { it.id })
        chat.zip(renderedChat.sections.flatMap { it.items }).forEach { (lua, html) ->
            assertEquals(listOf(lua.name, lua.quality, lua.description, lua.source, lua.platform, fileIdentity(lua.icon.fileName)),
                listOf(html.name, html.quality, html.description, html.source, html.platform, fileIdentity(html.icon.fileName)), "chat ${lua.id}")
        }

        val frames = paired("头像框", 121399, 121400)
        assertEquals(84, frames.size)
        assertTrue(frames.none { it.id == 3020005 }) // This entry is commented out in 121399.
        assertEquals("远梦遥歌" to "锦襟旗梦", frames.single { it.id == 3020090 }.let { it.name to it.source })

        val renderedSprays = DecorationHtmlParser.parseResult(capture("decoration-nov30-sprays.html"))
        assertTrue(renderedSprays.isComplete, renderedSprays.issues.toString())
        val mobileSprays = renderedSprays.sections.single { it.title == "移动端喷漆" }.items
        assertEquals(33, mobileSprays.size)
        assertEquals(listOf("一番赏", "一番赏", "国韵风雅"),
            (30100013..30100015).map { id -> mobileSprays.single { it.id == id && it.platform == "移动端" }.source })

        val medals = DecorationHtmlParser.parseResult(capture("decoration-nov30-mobile-badges.html"))
        assertTrue(medals.isComplete, medals.issues.toString())
        val medalItems = medals.sections.flatMap { it.items }
        assertEquals("美好纪念", medalItems.single { it.id == 33011096 && it.platform == "移动端" }.name)
        assertEquals("绛梅腰佩", medalItems.single { it.id == 33011098 && it.platform == "移动端" }.name)

        val stickers = GalleryParsers.parseHtml("表情包", capture("decoration-nov30-stickers.html")).flatMap { it.second }
        for (id in 60001078..60001081) {
            assertEquals("【移动端】双弦协奏", stickers.single { it.fileName == "表情移动端_$id.png" }.obtainMethod)
        }
    }

    @Test fun december2SeasonMedalsLoadThroughTheExistingMobileCatalogOnly() {
        val path = System.getenv("WIKI_DEC02_AUDIT_DIR")
        assumeTrue("Set WIKI_DEC02_AUDIT_DIR to the December 2 captures", !path.isNullOrBlank())
        val dir = File(requireNotNull(path))
        fun items(file: String, page: String) = File(dir, file).readText(Charsets.UTF_8).let { html ->
            val parsed = DecorationHtmlParser.parseResult(html)
            assertTrue(parsed.isComplete, "$page: ${parsed.issues}")
            DecorationAssembler.assemble(parsed.sections, DecorationCatalogs.forPage(page)).flatMap { it.items }
        }

        val ids = 33004045..33004053
        val mobile = items("mobile-badges.html", "勋章移动端").filter { it.id in ids }.sortedBy { it.id }
        assertEquals(ids.toList(), mobile.map { it.id })
        assertEquals("至纯物质-S4", mobile.first().name)
        assertEquals("奇点-S4", mobile.last().name)
        mobile.forEach { medal ->
            assertEquals("移动端", medal.platform)
            assertEquals("${medal.name.removeSuffix("-S4")}段位奖励", medal.source)
            assertTrue(medal.name.endsWith("-S4") && medal.description.isNotBlank())
            assertTrue(medal.imageUrl.startsWith("https://patchwiki.biligame.com/"), medal.name)
        }
        assertTrue(items("pc-badges.html", "勋章").none { it.id in ids })
    }

    @Test fun complexDirectoriesKeepAllSourceCardsWithoutEnumeratingUnmatchedLuaRows() {
        val dir = directory()
        for (page in listOf("基板","喷漆","勋章")) {
            val sourceHtml=html(dir,page)
            val document=Jsoup.parse(sourceHtml)
            val cards=document.select(".mw-parser-output .gallerygrid-item, .mw-parser-output li.gallerybox")
            assertEquals(mapOf("基板" to 492,"喷漆" to 673,"勋章" to 398).getValue(page),cards.size,"$page source baseline")
            val expectedFiles=cards.map { card ->
                val image=requireNotNull(card.selectFirst("img"))
                image.attr("alt").takeIf { it.contains('.') } ?: URLDecoder.decode(
                    requireNotNull(image.parents().firstOrNull { it.tagName()=="a" }).attr("href"),"UTF-8"
                ).substringAfter("文件:")
            }.map(::fileIdentity).toSet()
            val raw=DecorationHtmlParser.parse(sourceHtml)
            val items=DecorationAssembler.assemble(raw,DecorationCatalogs.forPage(page)).flatMap { it.items }
            assertEquals(expectedFiles,items.map { fileIdentity(it.fileName) }.toSet(),"$page missing source artwork identities")
            assertEquals(items.size,items.map { it.stableKey }.distinct().size,"$page duplicate display keys")
            assertTrue(items.none { it.name=="未知" })
            if(page=="基板") assertTrue(items.none { it.id==31000002 || it.id==31001279 })
            if(page=="喷漆") {
                assertEquals(setOf("默契考验","马踏飞弦"),items.filter { it.id==30002237 }.map { it.name }.toSet())
                assertEquals(setOf("赏春荧","甜蜜心愿"),items.filter { it.id==30002250 }.map { it.name }.toSet())
            }
            if(page=="勋章") {
                assertTrue(items.any { it.name=="荣誉之王" && it.quality==-1 })
                assertTrue(items.any { it.name=="八面玲珑" })
            }
            println("$page: ${cards.size} source cards -> ${items.size} group-preserving, uniquely keyed entries")
        }
    }

    @Test fun capturedTablesParseSafelyAndConflictingBaseplateWaysAreDiagnosed() {
        val dir=directory()
        val files=dir.listFiles().orEmpty().filter { it.name.endsWith("Data.txt") && it.name.startsWith("模块__玩家装饰") }
        assertEquals(13,files.size)
        files.forEach { file ->
            val parsed=DecorationModuleParser.parse(file.readText(Charsets.UTF_8))
            assertTrue(parsed.issues.isEmpty(),"${file.name}: ${parsed.issues}")
            assertTrue(parsed.items.isNotEmpty())
        }
        val ways=dir.listFiles().orEmpty().filter { it.name.startsWith("模块__获得方式__") && it.name.endsWith(".txt") }
        assertEquals(13,ways.size)
        ways.forEach { file ->
            val parsed=DecorationWaysParser.parse(file.readText(Charsets.UTF_8))
            if (file.name == "模块__获得方式__IDCard.txt") {
                // The real source repeats 31001242/31001243 as both 未实装 and 特别行动26SP3.
                // Baseplates stay HTML-owned; do not weaken the primary-source validator to hide this conflict.
                assertTrue(parsed.issues.any { "Conflicting Lua key: 31001242" in it }, parsed.issues.toString())
                assertTrue(parsed.ways.isEmpty())
            } else {
                assertTrue(parsed.issues.isEmpty(),"${file.name}: ${parsed.issues}")
                assertTrue(parsed.ways.isNotEmpty())
            }
        }
    }
}
