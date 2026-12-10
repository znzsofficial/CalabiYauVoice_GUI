package com.nekolaska.calabiyau.feature.weapon.detail

import com.nekolaska.calabiyau.core.wiki.ArticlePublicationFixture
import com.nekolaska.calabiyau.core.wiki.UnusableWikiHtml
import com.nekolaska.calabiyau.core.wiki.articlePayload
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WeaponDetailCompletenessTest {
    @Test
    fun unreadPerformanceWithTheHeadingStillPresentKeepsOneWholeSnapshot() = runBlocking {
        val old = articlePayload(name, source(), basicHtml + oldTables)
        val store = ArticlePublicationFixture(old)
        val full = assertNotNull(store.read())
        assertNull(full.value.detail.detailWarning)
        assertEquals("2.25 秒", full.value.detail.performanceData.first().values.single().value)
        assertTrue(full.value.detail.performanceData.any { it.title == "参考公式" && "推测" in it.values.single().label })
        assertTrue(full.value.detail.performanceData.any { "仅供参考" in it.notice })

        val changed = source(rate = 700, reload = "3.1")
        val brokenBodies = listOf(
            (reloadCard + spreadCard).replace("klbq-detail-overview", "new-overview"),
            reloadCard, // Still one readable group; the published zero in a separate group was dropped.
        )
        for (body in brokenBodies) {
            store.response = articlePayload(name, changed, basicHtml + detailHeading + body)
            val fallback = assertNotNull(store.read())
            assertTrue(fallback.isFromCache && fallback.value.detail.showingPreviousDetail)
            assertEquals(123L, fallback.ageMs)
            assertTrue("最小散布" in assertNotNull(fallback.value.detail.detailWarning))
            assertEquals(full.value.detail.performanceData, fallback.value.detail.performanceData)
            assertEquals("695", fallback.value.detail.fireRate)
            assertEquals(old, store.disk)

            val emptyStore = ArticlePublicationFixture(store.response)
            val partial = assertNotNull(emptyStore.read())
            assertFalse(partial.isFromCache || partial.value.detail.showingPreviousDetail)
            assertNotNull(partial.value.detail.detailWarning)
            assertEquals("700", partial.value.detail.fireRate)
            val raw = partial.value.detail.performanceData.single()
            assertEquals("详细参数（Wiki 原值）", raw.title)
            assertEquals(mapOf("快速换弹" to "3.1", "最小散布" to "0"), raw.values.associate { it.label to it.value })
            assertNull(emptyStore.disk)
        }
    }

    @Test
    fun aNewValueAndAnExplicitWithdrawalCanReplaceTheOldFullSnapshot() = runBlocking {
        val old = articlePayload(name, source(), basicHtml + oldTables)
        val store = ArticlePublicationFixture(null).also { it.disk = old }

        val reduced = articlePayload(name, source(reload = "3.1", spread = ""), basicHtml + detailHeading + reloadCard)
        store.response = reduced
        val updated = assertNotNull(store.read())
        assertFalse(updated.isFromCache)
        assertNull(updated.value.detail.detailWarning)
        assertEquals("3.1 秒", updated.value.detail.performanceData.single().values.single().value)
        assertEquals(reduced, store.disk)

        val withheld = articlePayload(name, source(), basicHtml + detailHeading + "<p>武器详细数据暂未公布。</p>")
        store.response = withheld
        val withdrawn = assertNotNull(store.read())
        assertNull(withdrawn.value.detail.detailWarning)
        assertTrue(withdrawn.value.detail.performanceData.isEmpty())
        assertEquals(withheld, store.disk)

        val removed = articlePayload(name, source().substringBefore("=== 武器详细数据 ==="), basicHtml)
        store.response = removed
        assertNull(assertNotNull(store.read()).value.detail.detailWarning)
        assertEquals(removed, store.disk)
    }

    @Test
    fun aLiteralPublishedTableIsEvidenceEvenWithoutTemplateValues() = runBlocking {
        val tableSource = source().substringBefore("{{武器详细数据") + """
            {| class="klbqtable"
            |-
            ! 快速换弹
            | 2.25 秒
            |}
        """.trimIndent()
        val store = ArticlePublicationFixture(articlePayload(name, tableSource, basicHtml + detailHeading + "<p><br></p>"))
        val partial = assertNotNull(store.read())
        assertTrue("详细性能表格" in assertNotNull(partial.value.detail.detailWarning))
        assertNull(store.disk)
    }

    @Test
    fun firstOpenRejectsAnArticleWithoutBasicWeaponData() = runBlocking {
        val store = ArticlePublicationFixture(articlePayload(name, "{{武器|类型= }}", basicHtml))
        assertFailsWith<UnusableWikiHtml> { store.read() }
        assertNull(store.disk)
    }

    private suspend fun ArticlePublicationFixture.read() = WeaponDetailApi.readDetailArticle(name, forceRefresh = true, load = load)

    private fun source(rate: Int = 695, reload: String = "2.25", spread: String = "0") = """
        == 常规模式 ==
        === 武器数据 ===
        {{武器|类型=自动步枪|射速=$rate|基础伤害=24}}
        === 武器详细数据 ===
        {{武器详细数据|快速换弹=$reload|最小散布=$spread|空仓换弹=|拉栓时间=未公布}}
    """.trimIndent()

    private val oldTables = """
        $detailHeading
        <div class="alert">以下内容使用 AI 分析，仅供参考。</div>
        <table class="klbqtable"><tr><th>快速换弹时间</th><td>2.25 秒</td></tr></table>
        <table class="klbqtable"><tr><th>最小散布</th><td>0</td></tr></table>
        <ul><li>实际散布公式（推测）：<code>最终散布 = 测算值</code></li></ul>
    """.trimIndent()

    private fun card(title: String, label: String, value: String) = """
        <div class="klbq-detail-overview"><div class="klbq-detail-grid"><div class="klbq-detail-panel">
          <div class="klbq-detail-section-title">$title</div><div class="klbq-detail-stats">
            <div class="klbq-detail-stat"><span class="klbq-detail-stat__label">$label</span>
              <code class="klbq-detail-stat__val">$value</code></div>
          </div>
        </div></div></div>
    """.trimIndent()

    private val reloadCard = card("射击散布与装填", "快速换弹", "3.1 秒")
    private val spreadCard = card("散布模型", "最小散布", "0")

    private companion object {
        const val name = "警探"
        const val basicHtml = "<h2>常规模式</h2><h3>武器数据</h3><p>基础伤害 24</p>"
        const val detailHeading = "<h3>武器详细数据</h3>"
    }
}
