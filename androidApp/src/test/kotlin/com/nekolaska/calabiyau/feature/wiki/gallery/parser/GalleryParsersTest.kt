package com.nekolaska.calabiyau.feature.wiki.gallery.parser

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class GalleryParsersTest {

    @Test
    fun parsesHeadingGalleryBoxAndObtainMethod() {
        val sections = GalleryParsers.parseHtml(
            pageName = "图鉴",
            html = """
                <div class="mw-parser-output">
                  <h2><span class="mw-headline">立绘</span></h2>
                  <ul class="gallery">
                    <li class="gallerybox">
                      <a class="image" href="/klbq/%E6%96%87%E4%BB%B6:%E7%B1%B3%E9%9B%AA%E5%84%BF%E7%AB%8B%E7%BB%98.png">
                        <img alt="米雪儿立绘.png"
                             src="https://patchwiki.biligame.com/images/klbq/thumb/a/ab/x.png/300px-x.png"
                             srcset="https://patchwiki.biligame.com/images/klbq/a/ab/x.png 2x" />
                      </a>
                      <div class="gallerytext"><p><big>默认</big><br/><small>描述</small>获取方式：商城</p></div>
                    </li>
                  </ul>
                </div>
            """.trimIndent()
        )

        assertEquals(1, sections.size)
        assertEquals("立绘", sections.single().first)
        val image = sections.single().second.single()
        assertEquals("米雪儿立绘.png", image.fileName)
        assertEquals("默认", image.caption)
        assertEquals("描述", image.description)
        assertEquals("商城", image.obtainMethod)
        assertEquals("https://patchwiki.biligame.com/images/klbq/a/ab/x.png", image.directImageUrl)
    }

    @Test
    fun parsesMobileEmoteAcquisitionFromTheRenderedGallery() {
        // Reduced from 表情包 revision 115979 as rendered with 121393/121394.
        val sections = GalleryParsers.parseHtml("表情包", """
            <div class="mw-parser-output">
              <h3><span class="mw-headline">角色表情</span></h3>
              <ul class="gallery"><li class="gallerybox">
                <div class="thumb"><a class="image" href="/klbq/文件:表情移动端_60001078.png">
                  <img alt="" src="https://patchwiki.biligame.com/images/klbq/thumb/2/2e/rcebr4s00qbvrrnizcq09hb4hlmzjbt.png/180px-表情移动端_60001078.png">
                </a></div>
                <div class="gallerytext">
                  <b><big>冲浪预备</big></b><br><small>“护目镜扣好，笑容比浪花更早起航。” 获得方式：完成教学</small><br><b>获得方式：</b><br><ul><li>【移动端】双弦协奏</li></ul>
                </div>
              </li></ul>
            </div>
        """.trimIndent())
        val image = sections.single().second.single()
        assertEquals("表情移动端_60001078.png", image.fileName)
        assertEquals("冲浪预备", image.caption)
        assertEquals("“护目镜扣好，笑容比浪花更早起航。” 获得方式：完成教学", image.description)
        assertEquals("【移动端】双弦协奏", image.obtainMethod)
    }

    @Test
    fun labelMentionInUnmarkedProseIsNotAnAcquisitionField() {
        val images = GalleryParsers.parseHtml("表情包", """
            <div class="mw-parser-output"><ul class="gallery">
              <li class="gallerybox"><a class="image" href="/klbq/文件:旧稿.png"></a>
                <div class="gallerytext"><p>旧稿中写着获取方式：待定。</p></div></li>
              <li class="gallerybox"><a class="image" href="/klbq/文件:正式.png"></a>
                <div class="gallerytext"><big>正式</big><small>说明</small>旧稿中写着获得方式：待定。<br>
                  <b>获得方式：</b><br><ul><li>活动兑换</li><li>商城购买</li></ul></div></li>
            </ul></div>
        """.trimIndent()).single().second

        assertEquals("旧稿中写着获取方式：待定。", images[0].caption)
        assertEquals("", images[0].obtainMethod)
        assertEquals("活动兑换\n商城购买", images[1].obtainMethod)
    }

    @Test
    fun acquisitionValueKeepsItsSmallAndBigFormattingText() {
        val image = GalleryParsers.parseHtml("表情包", """
            <div class="mw-parser-output"><ul class="gallery"><li class="gallerybox">
              <a class="image" href="/klbq/文件:正式.png"><img alt="默认标题"></a>
              <div class="gallerytext"><b>获取方式：</b><br><ul><li><small>活动兑换</small></li>
                <li><big>商城</big>购买</li></ul></div>
            </li></ul></div>
        """.trimIndent()).single().second.single()

        assertEquals("默认标题", image.caption)
        assertEquals("", image.description)
        assertEquals("活动兑换\n商城购买", image.obtainMethod)
    }

    @Test
    fun usesPageNameWhenThereIsNoHeading() {
        val sections = GalleryParsers.parseHtml(
            pageName = "表情",
            html = """
                <div class="mw-parser-output">
                  <a class="image" href="/klbq/文件:笑.png">
                    <img alt="笑.png" src="https://patchwiki.biligame.com/images/klbq/1/11/smile.png" />
                  </a>
                </div>
            """.trimIndent()
        )

        assertEquals("表情", sections.single().first)
        assertEquals("笑.png", sections.single().second.single().fileName)
        assertEquals("https://patchwiki.biligame.com/images/klbq/1/11/smile.png", sections.single().second.single().directImageUrl)
    }

    @Test
    fun skipsNestedGalleryboxLinksAndDeduplicatesFileNames() {
        val sections = GalleryParsers.parseHtml(
            pageName = "图鉴",
            html = """
                <div class="mw-parser-output">
                  <h3>立绘</h3>
                  <ul class="gallery">
                    <li class="gallerybox">
                      <a class="image" href="/klbq/文件:重复.png"><img alt="重复.png" src="https://x/a.png" /></a>
                    </li>
                  </ul>
                  <a class="image" href="/klbq/文件:重复.png"><img alt="重复.png" src="https://x/b.png" /></a>
                </div>
            """.trimIndent()
        )

        assertEquals(listOf("重复.png"), sections.single().second.map { it.fileName })
    }

    @Test
    fun lazyPlaceholderAndMalformedDensityDoNotSuppressOriginalLookup() {
        val images = GalleryParsers.parseHtml("表情包", """
            <div class="mw-parser-output">
              <a class="image" href="/klbq/文件:表情_1.png"><img src="data:image/gif;base64,AAAA"
                data-src="//example.com/thumb/a/ab/s.png/180px-s.png" srcset="//example.com/bad.png NaNx"></a>
              <a class="image" href="/klbq/文件:表情_2.png"><img src="data:image/gif;base64,AAAA"
                data-src="//example.com/original.png"></a>
            </div>
        """.trimIndent()).single().second
        assertEquals(listOf(null, "https://example.com/original.png"), images.map { it.directImageUrl })
    }

    @Test
    fun emptyHtmlReturnsEmptyList() {
        assertTrue(GalleryParsers.parseHtml("图鉴", "<div></div>").isEmpty())
    }
}
