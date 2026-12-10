package com.nekolaska.calabiyau.feature.weapon.detail

import util.wikiPathEncode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class WeaponArtworkGalleryParsingTest {
    @Test
    fun meleeArtworkStaysInItsArticleSectionAndDeduplicatesByFileTitle() {
        // The official cards from revisions 122221, 122215 and 122210, with neighboring decoys.
        val pages = listOf(
            Triple("忍锋", "虹曜之刃", "b/b9/gdhik4gg8nktypcv0z4nsgctaqp3fdv.jpg"),
            Triple("战镰", "殁星视界", "c/c1/ddciixykebo5mil2ppesf7tmh2imko4.jpg"),
            Triple("大剑", "镇魂歌", "0/0b/isvo9eq64hrwkempekwp8i4qjowhuif.jpg")
        )
        for ((name, skin, path) in pages) {
            val caption = "${skin}官宣图"
            val file = "${name}外观$caption.jpg"
            val original = "$cdn$path"
            val thumbnail = "${cdn}thumb/$path/640px-art.jpg"
            val decoy = gallery(card("另一武器.jpg", "无关卡片", original))
            val html = """
                <div class="mw-parser-output">
                <h2>常规模式</h2><h3>外观官宣图</h3>$decoy
                <h2><span class="mw-headline" id="外观官宣图">外观官宣图</span></h2>
                ${gallery(card(file, caption, thumbnail) + card("另一张.jpg", caption, thumbnail) +
                    card(file, "重复图注", original, namespace = "File") +
                    card("未上传.jpg", "缺图", original, linkClass = "image new"))}
                <h2>更新历史</h2>$decoy
                </div>
            """.trimIndent()
            val detail = assertNotNull(WeaponDetailApi.parseWeaponWikitext(name, meleeSource, renderedHtml = html))
            val artwork = assertNotNull(detail.artworkGallery)
            assertEquals("https://wiki.biligame.com/klbq/${name.wikiPathEncode()}#${"外观官宣图".wikiPathEncode()}", artwork.wikiUrl)
            assertEquals(listOf(file, "另一张.jpg"), artwork.artworks.map { it.fileName })
            assertEquals(caption, artwork.artworks[0].caption)
            assertEquals(original, artwork.artworks[0].originalUrl)
            assertEquals(thumbnail, artwork.artworks[0].previewUrl)
            assertNull(artwork.artworks[1].originalUrl)
            assertNull(detail.imageUrl)
        }
    }

    @Test
    fun onlyVerifiedRenderedSectionGetsAWikiFallback() {
        fun parse(html: String = "") = assertNotNull(
            WeaponDetailApi.parseWeaponWikitext("忍锋", meleeSource, renderedHtml = html)
        ).artworkGallery

        assertNull(parse())
        assertNull(parse("<h2>武器机制</h2>" + gallery(card("机制.jpg", "机制", "${cdn}diagram.jpg"))))
        val fallback = assertNotNull(parse("<h2 id=\"artwork\">外观官宣图</h2><div class=\"widget\"></div>"))
        assertEquals(emptyList(), fallback.artworks)
        assertEquals("https://wiki.biligame.com/klbq/${"忍锋".wikiPathEncode()}#artwork", fallback.wikiUrl)
    }

    private fun gallery(cards: String) = "<ul class=\"official-artwork-gallery collapsed\">$cards</ul>"

    private fun card(file: String, caption: String, url: String, namespace: String = "文件", linkClass: String = "image") = """
        <li class="static-card"><div class="static-image">
        <a href="/klbq/${namespace.wikiPathEncode()}:${file.wikiPathEncode()}" class="$linkClass"><img alt="$file" src="$url"></a>
        </div><div class="static-title">$caption</div></li>
    """.trimIndent()

    private val meleeSource = "{{武器-近战武器|武器种类=近战武器|轻击=35}}"
    private val cdn = "https://patchwiki.biligame.com/images/klbq/"
}
