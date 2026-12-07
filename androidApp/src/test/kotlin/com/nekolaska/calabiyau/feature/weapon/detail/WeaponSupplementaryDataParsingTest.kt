package com.nekolaska.calabiyau.feature.weapon.detail

import com.nekolaska.calabiyau.feature.weapon.detail.parser.WeaponSupplementaryDataParser
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WeaponSupplementaryDataParsingTest {
    @Test fun unpublishedTemplatesDoNotSelectAWeaponKindOrSupplyDetailFallbacks() {
        val source = """
            <!-- {{武器-战术道具|类型=战术道具|效果=旧稿}} -->
            {{武器|类型=狙击步枪|基础伤害=1<!-- 编辑备注：|错误=}} -->20}}
            <!--
            {{武器详细数据|单发间隔=0.153846 秒/发|基础伤害=旧值}}
            {{页顶导航|旧稿=未发布}}
            -->
        """.trimIndent()
        val detail = assertNotNull(WeaponDetailApi.parseWeaponWikitext("伏闪", source))
        assertEquals("狙击步枪", detail.type)
        assertEquals("120", detail.baseDamage)
        assertTrue(detail.performanceData.isEmpty() && detail.subPages.isEmpty() && detail.itemEffect.isEmpty())
        val published = assertNotNull(WeaponDetailApi.parseWeaponWikitext("伏闪", source + "\n{{武器详细数据|快速换弹=已公开}}"))
        assertEquals("已公开", published.performanceData.single().values.single().value)
        assertNull(WeaponDetailApi.parseWeaponWikitext("伏闪", "<!-- {{武器|类型=主武器}} -->"))
    }

    @Test fun publicNestedFiringStagesKeepTheirOrderWithoutSwallowingTheNextMechanic() {
        val sections = WeaponSupplementaryDataParser.mechanics("""
            <h2>武器</h2><ul><li>完整单发开火流程（按住左键）：
            <ul><li>阶段1：充能</li><li>阶段2：爆炸</li><li>阶段3：冷却</li></ul></li>
            <li>另一机制：独立说明</li></ul><h2>历史</h2><ul><li>旧稿：不收录</li></ul>
        """.trimIndent())
        assertEquals(listOf("完整单发开火流程（按住左键）", "武器机制"), sections.map { it.title })
        assertEquals(listOf("阶段1" to "充能", "阶段2" to "爆炸", "阶段3" to "冷却"), sections.first().values.map { it.label to it.value })
        assertEquals("独立说明", sections.last().values.single().value)
    }

    @Test fun normalModeKeepsItsDiagramsMechanicsAndUpgradesWithSameNamedExtractionSections() {
        val source = """
            == 弦溯战线模式 ==
            === 武器数据 ===
            {{弦溯战线武器|射速=999}}
            === 弦能增幅网络 ===
            {{弦能增幅网络3/武器|模式=爆破模式|Parts1组1属性变化=另一模式}}
            == 常规模式 ==
            === 武器数据 ===
            {{武器|类型=狙击步枪|射速=39}}
            === 弦能增幅网络 ===
            {{弦能增幅网络3/武器|模式=爆破模式|Parts1组1属性变化=射速：39→42}}
        """.trimIndent()
        fun mode(title: String, timeline: String, fireRate: String, change: String): String {
            val id = "mc_collapse-爆破模式Parts1Group1Change"
            return """
                <h2><span class="mw-headline">$title</span></h2>
                <h3><span class="mw-headline">武器数据</span></h3>
                <p><a class="image" href="/klbq/文件:$timeline.svg"><img alt="$timeline.svg" width="200" height="100"
                    src="https://patchwiki.biligame.com/images/klbq/thumb/a/a1/cycle.svg/200px-cycle.svg.png"></a></p>
                <ul><li>单发射速：$fireRate</li></ul>
                <h3><span class="mw-headline">弦能增幅网络</span></h3>
                <div class="growth3"><div class="upgrade-group"><div class="upgrade-top"><span class="upgrade-name">核心</span></div>
                <div class="upgrade-options"><div class="upgrade-row-weapon" data-target="#$id"><span class="upgrade-text">提升射速</span></div>
                <div class="panel-collapse" id="$id">$change</div></div></div></div>
            """.trimIndent()
        }
        val html = mode("弦溯战线模式", "另一模式时间轴", "999", "另一模式") + mode("常规模式", "单发开火时间轴", "39", "射速：39→42")
        val detail = assertNotNull(WeaponDetailApi.parseWeaponWikitext("测试武器", source, renderedHtml = html))
        assertEquals("39", detail.fireRate)
        assertEquals("单发开火时间轴", detail.diagrams.single().title)
        assertEquals("39", detail.mechanics.single().values.single().value)
        assertEquals("射速：39→42", detail.augmentations.single().groups.single().options.single().changes)
    }

    @Test fun sameNamedDetailedSectionsCannotSupplyValuesFromExtractionMode() {
        val source = """
            == 弦溯战线模式 ==
            === 武器详细数据 ===
            {{武器详细数据|快速换弹=9}}
            == 常规模式 ==
            === 武器数据 ===
            {{武器-副武器|获得方式=自动获得}}
            === 武器详细数据 ===
            {{武器详细数据|快速换弹=1}}
        """.trimIndent()
        fun detailSection(title: String, suffix: String, damage: Int, reload: Int) = """
            <h2>$title</h2>
            <h3><span class="mw-headline" id="武器详细数据$suffix">武器详细数据</span></h3>
            <table class="klbqtable"><tr><th>10米</th><td>$damage</td><td>$damage</td><td>$damage</td></tr></table>
            <table class="klbqtable"><tr><th>空仓换弹</th><td>$reload 秒</td></tr></table>
            <table class="klbqtable"><tr><th>武器部位伤害系数</th></tr><tr><th>基础伤害</th><td>$damage</td></tr></table>
        """.trimIndent()
        val html = detailSection("弦溯战线模式", "", 99, 9) + detailSection("常规模式", "_2", 20, 2)
        val detail = assertNotNull(WeaponDetailApi.parseWeaponWikitext("测试副武器", source, renderedHtml = html))
        assertEquals("20", detail.damageTable.single().head)
        assertEquals("20", detail.baseDamage)
        assertEquals(listOf("空仓换弹" to "2 秒", "快速换弹" to "1"),
            detail.performanceData.flatMap { it.values }.map { it.label to it.value })
    }

    @Test fun renderedStatAliasesAndBlankDamageOverridesDoNotDuplicateOrEraseData() {
        val sections = WeaponSupplementaryDataParser.performance("""
            <h2><span class="mw-headline">武器详细数据</span></h2><table class="klbqtable">
            <tr><th>移动时散布增量</th><td>4.0</td></tr><tr><th>静止时散布衰减</th><td>20</td></tr></table>
        """.trimIndent(), mapOf("移动散布增量" to "4.0", "静止散布衰减" to "20"))
        assertEquals(2, sections.sumOf { it.values.size })
        val detail = WeaponDetailApi.parseWeaponWikitext("测试步枪", """
            {{武器|类型=自动步枪|基础伤害=25|10米头部=37|10米上肢=25|10米下肢=17}}
            {{武器详细数据|基础伤害=|10米头部=}}
        """.trimIndent())
        assertNotNull(detail)
        assertEquals("25", detail.baseDamage)
        assertEquals("37", detail.damageTable.single().head)
    }
    @Test fun flamethrowerDamageExplanationIsNotMistakenForAMissingDamageTable() {
        val detail = WeaponDetailApi.parseWeaponWikitext("焚焰者", """
            {{武器-副武器|获得方式=账号等级8级解锁|弹匣容量=30|弦化伤害=135|射速=300
            |伤害说明=对 3D 状态造成 15 点，对弦化状态造成 20 点。开火启动延迟为 0.3 秒；射程为 7.5 米，对范围内同一个面的敌人同时造成 15 点伤害。{{#info:伤害计算方式与普通枪械相同，但能对处于同一平面（而非同一直线）上的所有敌人同时造成伤害——即不具有穿透效果的“伪AOE”伤害。|note}}}}
        """.trimIndent())
        assertNotNull(detail)
        assertEquals("对 3D 状态造成 15 点，对弦化状态造成 20 点。开火启动延迟为 0.3 秒；射程为 7.5 米，对范围内同一个面的敌人同时造成 15 点伤害。", detail.damageDescription)
        assertTrue(detail.damageTable.isEmpty()) // No invented distance/body rows.
        assertEquals("300", detail.fireRate)
    }

    @Test fun mobileCoefficientTemplateParametersNeverReusePcValues() {
        val detail = WeaponDetailApi.parseWeaponWikitext("北极星", """
            {{武器|类型=自动步枪|基础伤害=25.0|头部倍率=1.5|基础伤害移动端=26.0
            |头部倍率移动端=1.4|上肢倍率移动端=1.0|下肢倍率移动端=0.7}}
        """.trimIndent())
        assertNotNull(detail)
        assertEquals("25.0", detail.baseDamage)
        assertEquals("1.5", detail.headMultiplier)
        val mobile = assertNotNull(detail.mobileDamageCoefficients)
        assertEquals("26.0", mobile.baseDamage)
        assertEquals("1.4", mobile.head)
    }

    @Test fun mobileCoefficientTableIsIsolatedAndMissingMobileIsNotInvented() {
        val detail = WeaponDetailApi.parseWeaponWikitext("副武器", "{{武器-副武器|获得方式=自动获得}}", renderedHtml = """
            <table class="klbqtable"><tr><th colspan="6">武器部位伤害系数</th></tr>
            <tr><th>基础伤害</th><td>8.5</td></tr><tr><th>头部</th><td>1.0</td><th>上肢</th><td>1.0</td><th>下肢</th><td>1.0</td></tr></table>
            <table class="klbqtable"><tr><th colspan="6">武器部位伤害系数（移动端）</th></tr>
            <tr><th>基础伤害</th><td>7.0</td></tr><tr><th>头部</th><td>1.25</td><th>上肢</th><td>1.0</td><th>下肢</th><td>0.7</td></tr></table>
        """.trimIndent())
        assertNotNull(detail)
        assertEquals("8.5", detail.baseDamage)
        assertEquals("7.0", detail.mobileDamageCoefficients?.baseDamage)
        assertEquals("1.25", detail.mobileDamageCoefficients?.head)
        val pcOnly = WeaponDetailApi.parseWeaponWikitext("步枪", "{{武器|类型=自动步枪|基础伤害=30}}")
        assertNotNull(pcOnly)
        assertNull(pcOnly.mobileDamageCoefficients)
    }
    @Test fun snowballChargeLevelsStayUnderItemDataNotTheEffectOrHistory() {
        val detail = WeaponDetailApi.parseWeaponWikitext("雪球", "{{武器-战术道具|效果=冰冻时间为5秒}}", renderedHtml = """
            <h2><span class="mw-headline">道具数据</span></h2>
            <dl><dt>伤害：</dt></dl><ul><li>不蓄力：10</li><li>蓄力1段：20</li><li>蓄力2段：30</li><li>蓄力3段：40</li></ul>
            <h2><span class="mw-headline">更新改动历史</span></h2><ul><li>蓄力3段：999</li></ul>
        """.trimIndent())
        assertNotNull(detail)
        assertEquals("冰冻时间为5秒", detail.itemEffect)
        assertEquals(listOf("10", "20", "30", "40"), detail.mechanics.single().values.map { it.value })
    }
    @Test fun detailedTemplateFallbackKeepsPerformanceButNotDamageRows() {
        val detail = WeaponDetailApi.parseWeaponWikitext("北极星", """
            {{武器|类型=自动步枪|基础伤害=25}}
            {{武器详细数据|单发间隔=0.09|快速换弹=2.25|空仓换弹=2.45|最小散布=0.3|最大散布=1.95
            |水平后坐力上限=8.5|静止散布衰减=|10米头部=37}}
        """.trimIndent())
        assertNotNull(detail)
        val stats = detail.performanceData.flatMap { it.values }.associate { it.label to it.value }
        assertEquals("0.09", stats["单发间隔"])
        assertEquals("2.45", stats["空仓换弹"])
        assertEquals("8.5", stats["水平后坐力上限"])
        assertTrue("静止散布衰减" !in stats && "10米头部" !in stats)
    }

    @Test fun renderedUnitsWinAndTablesDoNotLeakFromPrototypeOrHistory() {
        val sections = WeaponSupplementaryDataParser.performance("""
            <h2><span class="mw-headline">武器详细数据</span></h2>
            <div><table class="klbqtable"><caption>换弹</caption>
            <tr><th>快速换弹时间</th><td>2.25 秒</td></tr>
            <tr><th>空仓换弹时间</th><td>2.45 秒</td></tr></table></div>
            <h2><span class="mw-headline">武器原型</span></h2>
            <table class="klbqtable"><tr><th>射速</th><td>9999</td></tr></table>
            <h2><span class="mw-headline">更新改动历史</span></h2>
            <table class="klbqtable"><tr><th>快速换弹</th><td>旧数据</td></tr></table>
        """.trimIndent(), mapOf("快速换弹" to "2.25", "空仓换弹" to "2.45"))
        assertEquals(1, sections.size)
        assertEquals(listOf("2.25 秒", "2.45 秒"), sections.single().values.map { it.value })
    }

    @Test fun publishedPerformanceCardsRetainGroupsUnitsAndReferenceNotice() {
        val source = """
            == 常规模式 ==
            === 武器数据 ===
            {{武器|类型=突击步枪|基础伤害=24}}
            === 武器详细数据 ===
            {{武器详细数据|快速换弹=2.25|空仓换弹=0|移动散布增量=4
            |垂直后坐力随机值下限=0.27|垂直后坐力上限=1.8|水平后坐力随机值下限=0.027}}
        """.trimIndent()
        val overview = """
            <div class="klbq-detail-overview"><div class="klbq-detail-grid">
              <div class="klbq-detail-panel">
                <div class="klbq-detail-section-title">射击散布与装填</div>
                <div class="klbq-detail-stats">
                  <div class="klbq-detail-stat"><span class="klbq-detail-stat&#95;_label">快速换弹</span>
                    <code class="klbq-detail-mono klbq-detail-stat&#95;_val">2.25 秒</code></div>
                  <div class="klbq-detail-stat"><span class="klbq-detail-stat__label">空仓换弹</span>
                    <code class="klbq-detail-stat__val">0 秒</code></div>
                </div>
                <div class="klbq-detail-section-title">散布模型</div>
                <div class="klbq-detail-stats"><div class="klbq-detail-stat">
                  <span class="klbq-detail-stat__label">移动时散布增量<span class="smwttcontent">移动时散布增加速度</span></span>
                  <code class="klbq-detail-stat__val">4</code>
                </div></div>
              </div>
              <div class="klbq-detail-panel">
                <div class="klbq-detail-section-title">垂直后坐力</div>
                <div class="klbq-detail-stats">
                  <div class="klbq-detail-stat"><span class="klbq-detail-stat__label">随机值下限</span><code class="klbq-detail-stat__val">0.27</code></div>
                  <div class="klbq-detail-stat"><span class="klbq-detail-stat__label">垂直上限</span><code class="klbq-detail-stat__val">1.8</code></div>
                </div>
                <div class="klbq-detail-section-title">水平后坐力</div>
                <div class="klbq-detail-stats"><div class="klbq-detail-stat">
                  <span class="klbq-detail-stat__label">随机值下限</span><code class="klbq-detail-stat__val">0.027</code>
                </div></div>
              </div>
            </div><div class="klbq-detail-note"><span class="klbq-detail-note__symbol">ƒ</span> 实际散布公式（推测）：<code>最终散布 = 测算值</code></div></div>
        """.trimIndent()
        val notice = "本章节内容使用Deepseek分析游戏数据获得，仅供参考。"
        val html = """
            <div class="mw-parser-output">
              <h2>常规模式</h2><h3>武器详细数据</h3>
              $overview<div class="klbq-detail-empty">$notice</div>
              <h2>弦溯战线模式</h2><h3>武器详细数据</h3>
              ${overview.replace("2.25 秒", "999 秒")}
            </div>
        """.trimIndent()

        val detail = assertNotNull(WeaponDetailApi.parseWeaponWikitext("警探", source, renderedHtml = html))
        assertEquals("24", detail.baseDamage)
        val sections = detail.performanceData
        assertEquals(listOf("射击散布与装填", "散布模型", "垂直后坐力", "水平后坐力", "参考公式"), sections.map { it.title })
        assertEquals(notice, sections.first().notice)
        assertEquals(listOf("2.25 秒", "0 秒"), sections[0].values.map { it.value })
        assertEquals("移动时散布增量", sections[1].values.single().label)
        assertEquals(listOf("随机值下限" to "0.27", "垂直上限" to "1.8"), sections[2].values.map { it.label to it.value })
        assertEquals("0.027", sections[3].values.single().value)
        assertEquals("实际散布公式（推测）" to "最终散布 = 测算值", sections.last().values.single().let { it.label to it.value })
    }

    @Test fun performanceCardsSkipUnitOnlyFieldsAndOnlyUseLegacySourcesForGaps() {
        val html = """
            <h2>武器详细数据</h2>
            <div class="klbq-detail-overview"><div class="klbq-detail-grid"><div class="klbq-detail-panel">
              <div class="klbq-detail-section-title">射击散布与装填</div>
              <div class="klbq-detail-stats">
                <div class="klbq-detail-stat"><span class="klbq-detail-stat__label">快速换弹</span><code class="klbq-detail-stat__val">2.25 秒</code></div>
                <div class="klbq-detail-stat"><span class="klbq-detail-stat__label">空仓换弹</span><code class="klbq-detail-stat__val"> 秒</code></div>
                <div class="klbq-detail-stat"><span class="klbq-detail-stat__label">拉栓时间</span><code class="klbq-detail-stat__val">{{{拉栓时间}}} 秒</code></div>
              </div>
            </div></div></div>
            <div class="klbq-detail-empty">以下数据由 AI 分析，仅供参考。</div>
            <table class="klbqtable"><tr><th>快速换弹时间</th><td>9 秒</td></tr>
              <tr><th>空仓换弹时间</th><td> 秒</td></tr>
              <tr><th>最小散布</th><td>0.3</td></tr></table>
        """.trimIndent()
        val sections = WeaponSupplementaryDataParser.performance(html,
            mapOf("快速换弹" to "2.25", "空仓换弹" to "0", "后坐力恢复时间" to "1.5"))
        assertEquals(listOf("快速换弹" to "2.25 秒", "最小散布" to "0.3", "空仓换弹" to "0", "后坐力恢复时间" to "1.5"),
            sections.flatMap { it.values }.map { it.label to it.value })
        assertTrue(sections.all { "仅供参考" in it.notice })
    }

    @Test fun mechanicsPreserveSeparateModeContextAndAvoidAugmentationHistory() {
        val sections = WeaponSupplementaryDataParser.mechanics("""
            <h2><span class="mw-headline">武器</span></h2>
            <div class="hero"><ul><li>武器菜单：不应收录</li></ul></div>
            <ul><li>弹速：510米/秒</li><li>爆炸箭冷却时间：35秒/发</li></ul>
            <dl><dt>晶源感染模式：</dt></dl>
            <ul><li>爆炸箭冷却时间：10秒/发</li><li>爆炸箭伤害：105+450~225</li></ul>
            <h2><span class="mw-headline">弦能增幅网络</span></h2>
            <ul><li>爆炸箭冷却时间：升级值</li></ul>
            <h2><span class="mw-headline">更新改动历史</span></h2>
            <ul><li>爆炸箭冷却时间：12秒/发</li></ul>
        """.trimIndent())
        assertEquals(listOf("武器机制", "晶源感染模式"), sections.map { it.title })
        assertEquals("35秒/发", sections[0].values[1].value)
        assertEquals("10秒/发", sections[1].values[0].value)
        assertTrue(sections.flatMap { it.values }.none { it.value.contains("不应") || it.value.contains("升级值") || it.value == "12秒/发" })
    }

    @Test fun keepsAiDerivedDetailExplicitlyMarkedEvenInTemplateFallback() {
        val sections = WeaponSupplementaryDataParser.performance("""
            <h2><span class="mw-headline">武器详细数据</span></h2>
            <div class="alert">以下内容使用 AI 分析游戏数据获得，仅供参考</div>
            <table class="klbqtable"><tr><th>单发间隔</th><td>不可靠值</td></tr></table>
        """.trimIndent(), mapOf("最大散布" to "2.0"))
        assertEquals(2, sections.size)
        assertTrue(sections.all { it.notice.contains("AI") && it.notice.contains("仅供参考") })
    }

    @Test fun chargeAndMobileScoresRemainIndependent() {
        val detail = WeaponDetailApi.parseWeaponWikitext("谢幕曲", """
            {{武器|类型=狙击步枪|蓄力速度=48|蓄力速度移动端=60|瞄准速度=42|瞄准速度移动端=38
            |弦化伤害=67|弦化伤害移动端=60}}
        """.trimIndent())
        assertNotNull(detail)
        assertEquals("48", detail.extraStats["蓄力速度"])
        assertEquals("60", detail.extraStats["蓄力速度移动端"])
        assertEquals("38", detail.extraStats["瞄准速度移动端"])
        assertEquals("60", detail.extraStats["弦化伤害移动端"])
        assertEquals("67", detail.stringDamage)
        assertEquals(
            listOf("弦化伤害" to "67", "弦化伤害移动端" to "60"),
            weaponStats(detail).filter { "弦化伤害" in it.first }
        )
    }

    @Test fun mobileOnlyStringDamageDoesNotBecomeASecondBaseRow() {
        val detail = assertNotNull(WeaponDetailApi.parseWeaponWikitext(
            "谢幕曲", "{{武器|类型=狙击步枪|弦化伤害移动端=60}}"
        ))
        assertEquals("", detail.stringDamage)
        assertEquals(listOf("弦化伤害移动端" to "60"), weaponStats(detail))
    }

    @Test fun mobileSpreadControlHasItsOwnDataRowOnlyWhenPublished() {
        val variants = listOf(
            "|散射控制移动端=6" to listOf("散射控制" to "11", "移动端散射控制" to "6"),
            "|散射控制移动端=0" to listOf("散射控制" to "11", "移动端散射控制" to "0"),
            "|散射控制移动端=" to listOf("散射控制" to "11"),
            "" to listOf("散射控制" to "11")
        )
        variants.forEach { (mobileField, expected) ->
            val detail = assertNotNull(WeaponDetailApi.parseWeaponWikitext(
                "潮音", "{{武器|类型=霰弹枪|散射控制=11$mobileField}}"
            ))
            assertEquals(expected, weaponStats(detail), mobileField)
        }
    }

    @Test fun mobileRecoilReloadAndMovementHaveIndependentOptionalDataRows() {
        val detail = assertNotNull(WeaponDetailApi.parseWeaponWikitext("测试武器", """
            {{武器|散射控制=11|后坐力控制=70|后坐力控制移动端=60
            |装填速度=24|装填速度移动端=21|移速变化=53|移速变化移动端=54|弦化伤害=67}}
        """.trimIndent()))
        assertEquals(listOf(
            "散射控制" to "11",
            "后坐力控制" to "70",
            "移动端后坐力控制" to "60",
            "装填速度" to "24",
            "移动端装填速度" to "21",
            "移速变化" to "53",
            "移动端移速变化" to "54",
            "弦化伤害" to "67"
        ), weaponStats(detail))

        val sparse = assertNotNull(WeaponDetailApi.parseWeaponWikitext(
            "测试武器", "{{武器|后坐力控制=70|后坐力控制移动端=   |装填速度=24|移速变化移动端=0}}"
        ))
        assertEquals(listOf(
            "后坐力控制" to "70",
            "装填速度" to "24",
            "移动端移速变化" to "0"
        ), weaponStats(sparse))
    }
}
