package com.nekolaska.calabiyau.feature.weapon.detail

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Uses structure captured from the live 静风 page (2026-09-19):
 * {{武器伤害}} 模板与章节已改名 {{武器详细数据}} / ==武器详细数据==，
 * 距离伤害与基础伤害参数移入主 {{武器}} 模板。
 */
class WeaponDetailParsingTest {

    /**
     * Uses structure captured from the live 重焰 page (2026-09-22, editor-provided raw wikitext):
     * 副武器霰弹枪的伤害表是转置结构（列为距离、行为部位，部位名用"上身/下身"），
     * 另有移动端单值表；"武器部位伤害系数"表是倍率说明，必须整体排除。
     */
    @Test
    fun parsesTransposedSecondaryShotgunDamageTable() {
        // 2026-09-23 线上抓取的真实渲染 HTML（action=parse&prop=text），节选武器伤害章节：
        // 转置表（列为距离、行为部位，部位名用"上身/下身"）、移动端单值表、
        // 补充段落、两张"武器部位伤害系数"表（含移动端变体，必须整体排除）
        val renderedHtml = """
            <h2><span class="mw-headline" id="武器伤害">武器伤害</span></h2>
            <ul><li>以下数据为靶场人形靶测得</li></ul>
            <table class="klbqtable" style="width:100%">
            <tbody><tr>
            <td style="width:15%"></td>
            <td>10米</td>
            <td>15米</td>
            <td>20米
            </td></tr>
            <tr>
            <td>头部</td>
            <td>85</td>
            <td>49</td>
            <td>36
            </td></tr>
            <tr>
            <td>上身</td>
            <td>84</td>
            <td>48</td>
            <td>35
            </td></tr>
            <tr>
            <td>下身</td>
            <td>83</td>
            <td>47</td>
            <td>34
            </td></tr></tbody></table>
            <table class="klbqtable" style="width:100%">
            <caption>移动端，射击目标为靶场环形靶
            </caption>
            <tbody><tr>
            <th style="width: 10%">10米
            </th>
            <td>85
            </td></tr>
            <tr>
            <th>15米
            </th>
            <td>61
            </td></tr>
            <tr>
            <th>20米
            </th>
            <td>45
            </td></tr></tbody></table>
            <p>补充：射速为200发/分钟。
            </p>
            <table class="klbqtable" style="width: 100%">
            <tbody><tr>
            <th class="text-center" colspan="6">武器部位伤害系数
            </th></tr>
            <tr>
            <th colspan="3">基础伤害
            </th>
            <td colspan="3">8.5
            </td></tr>
            <tr>
            <th>头部
            </th>
            <td>1.0
            </td>
            <th>上肢
            </th>
            <td>1.0
            </td>
            <th>下肢
            </th>
            <td>1.0
            </td></tr></tbody></table>
            <table class="klbqtable" style="width: 100%">
            <tbody><tr>
            <th class="text-center" colspan="6">武器部位伤害系数（移动端）
            </th></tr>
            <tr>
            <th colspan="3">基础伤害
            </th>
            <td colspan="3">7.0
            </td></tr>
            <tr>
            <th>头部
            </th>
            <td>1.25
            </td>
            <th>上肢
            </th>
            <td>1.0
            </td>
            <th>下肢
            </th>
            <td>0.7
            </td></tr></tbody></table>
        """.trimIndent()

        val detail = WeaponDetailApi.parseWeaponWikitext(
            "重焰",
            "{{武器-副武器\n|获得方式=账号等级16级解锁\n|弹丸数=10\n}}",
            renderedHtml = renderedHtml
        )
        assertNotNull(detail)

        val d10 = detail.damageTable.firstOrNull { it.distance == "10米" }
        assertNotNull(d10, "10米 row missing: ${detail.damageTable.map { it.distance }}")
        assertEquals("85", d10.head)
        assertEquals("84", d10.upper) // 上身行归一为上肢
        assertEquals("83", d10.lower) // 下身行归一为下肢

        val d15 = detail.damageTable.firstOrNull { it.distance == "15米" }
        assertNotNull(d15)
        assertEquals("49", d15.head)
        assertEquals("47", d15.lower)

        val d20 = detail.damageTable.firstOrNull { it.distance == "20米" }
        assertNotNull(d20)
        assertEquals("36", d20.head)

        val m10 = detail.damageTable.firstOrNull { it.distance == "移动端·10米" }
        assertNotNull(m10, "mobile row missing")
        assertEquals("85", m10.head)
        assertEquals("", m10.upper)

        // 补充说明段落提取进补充行
        val note = detail.damageTable.firstOrNull { it.distance == "补充" }
        assertNotNull(note, "supplementary note missing")
        assertEquals("射速为200发/分钟。", note.head)

        // 系数表（倍率说明）不得污染伤害表
        assertTrue(
            detail.damageTable.none { it.distance.contains("系数") || it.distance == "基础伤害" || it.distance == "头部" },
            "coefficient table leaked: ${detail.damageTable.map { it.distance }}"
        )

        // 模板无基础伤害/倍率参数时，从系数表回填（取非移动端的那张）
        assertEquals("8.5", detail.baseDamage)
        assertEquals("1.0", detail.headMultiplier)
        assertEquals("1.0", detail.upperMultiplier)
        assertEquals("1.0", detail.lowerMultiplier)
    }

    /**
     * Uses structure captured from the live 潮音 page (2026-09-23):
     * 霰弹枪主模板带 10米=120..30米=60 的常规全弹丸衰减，且末尾附带独头弹增幅数据
     * （10米头部=132..50米下肢=51）；必须优先提取常规全弹丸单值衰减，避免把独头弹当成常规伤害。
     */
    @Test
    fun parsesShotgunPelletOnlyEvenWhenSlugParametersPresent() {
        val wikitext = """
            {{武器
            |使用者=汐
            |类型=霰弹枪
            |10米=120
            |15米=116
            |20米=88
            |25米=60
            |30米=60
            |基础伤害=5.75
            |头部倍率=1.0
            |上肢倍率=1.0
            |下肢倍率=1.0
            |10米头部=132
            |10米上肢=88
            |10米下肢=61
            |20米头部=131
            |20米上肢=87
            |20米下肢=61
            |30米头部=127
            |30米上肢=85
            |30米下肢=59
            |40米头部=120
            |40米上肢=80
            |40米下肢=56
            |50米头部=109
            |50米上肢=73
            |50米下肢=51
            }}
        """.trimIndent()
        val detail = WeaponDetailApi.parseWeaponWikitext("潮音", wikitext)
        assertNotNull(detail)

        val rows = detail.damageTable
        assertEquals(listOf("10米", "15米", "20米", "25米", "30米"), rows.map { it.distance })
        assertEquals("120", rows[0].head)
        assertEquals("", rows[0].upper)
        assertEquals("", rows[0].lower)
        assertEquals("116", rows[1].head)
        assertEquals("88", rows[2].head)
        assertEquals("60", rows[3].head)
        assertEquals("60", rows[4].head)
    }

    /**
     * Uses structure captured from the live 自由意志 page (2026-09-23):
     * 霰弹枪的移动端全弹丸衰减参数采用「10米移动端」后缀命名，且有「射速移动端」等参数；
     * 需正确解析 PC 全弹丸单值与移动端全弹丸单值。
     */
    @Test
    fun parsesShotgunMobilePelletRowsWithSuffixNaming() {
        val wikitext = """
            {{武器
            |使用者=香奈美
            |类型=霰弹枪
            |10米=91
            |15米=73
            |20米=45
            |25米=45
            |30米=45
            |10米移动端=72
            |15米移动端=52
            |20米移动端=38
            |25米移动端=38
            |30米移动端=38
            |射速移动端=230
            }}
        """.trimIndent()
        val detail = WeaponDetailApi.parseWeaponWikitext("自由意志", wikitext)
        assertNotNull(detail)
        assertEquals("230", detail.mobileFireRate)

        val pcRows = detail.damageTable.filter { !it.distance.startsWith("移动端") }
        assertEquals(listOf("10米", "15米", "20米", "25米", "30米"), pcRows.map { it.distance })
        assertEquals("91", pcRows[0].head)

        val mobileRows = detail.damageTable.filter { it.distance.startsWith("移动端") }
        assertEquals(listOf("移动端·10米", "移动端·15米", "移动端·20米", "移动端·25米", "移动端·30米"), mobileRows.map { it.distance })
        assertEquals("72", mobileRows[0].head)
        assertEquals("", mobileRows[0].upper)
    }

    /**
     * Uses structure captured from the live 谢幕曲 page (2026-09-23):
     * 狙击步枪（巴雷特M82）带部位参数与开镜蓄力变体（X米头部蓄力=487 等）；
     * 渲染 HTML 的"武器伤害"章节是性能参数键值表（单发间隔/散布等），
     * 不得被兜底解析污染成伤害行。
     */
    @Test
    fun parsesChargedSniperVariantsAndIgnoresPerfTable() {
        val wikitext = """
            {{武器
            |使用者=名流
            |类型=狙击步枪
            |弦化伤害=67
            |弦化伤害移动端=60
            |基础伤害=105.0
            |头部倍率=2.5
            |上肢倍率=1.0
            |下肢倍率=0.7
            |10米头部=262
            |10米头部蓄力=487
            |10米上肢=105
            |10米上肢蓄力=195
            |10米下肢=73
            |10米下肢蓄力=136
            |20米头部=260
            |20米上肢=104
            |20米下肢=73
            }}
            ==武器伤害==
            <table class="klbqtable">
              <tr><th>单发间隔</th><td>0.5</td></tr>
              <tr><th>快速换弹时间</th><td>3.33 秒</td></tr>
            </table>
        """.trimIndent()
        val renderedHtml = """
            <span class="mw-headline" id="武器伤害">武器伤害</span>
            <table class="klbqtable">
              <tr><th>单发间隔</th><td>0.5</td></tr>
              <tr><th>快速换弹时间</th><td>3.33 秒</td></tr>
            </table>
        """.trimIndent()

        val detail = WeaponDetailApi.parseWeaponWikitext("谢幕曲", wikitext, renderedHtml = renderedHtml)
        assertNotNull(detail)

        val d10 = detail.damageTable.firstOrNull { it.distance == "10米" }
        assertNotNull(d10, "10米 row missing: ${detail.damageTable.map { it.distance }}")
        assertEquals("262", d10.head)
        assertEquals("105", d10.upper)
        assertEquals("73", d10.lower)

        val c10 = detail.damageTable.firstOrNull { it.distance == "10米·蓄力" }
        assertNotNull(c10, "charge row missing: ${detail.damageTable.map { it.distance }}")
        assertEquals("487", c10.head)
        assertEquals("195", c10.upper)
        assertEquals("136", c10.lower)

        val d20 = detail.damageTable.firstOrNull { it.distance == "20米" }
        assertNotNull(d20)
        assertEquals("260", d20.head)

        assertTrue(
            detail.damageTable.none { it.distance.contains("单发间隔") || it.distance.contains("换弹") },
            "perf table leaked into damage table: ${detail.damageTable.map { it.distance }}"
        )
    }

    private val wikitext = """
        {{武器
        |使用者=米雪儿·李、信、心夏、芙拉薇娅
        |类型=精确射手步枪
        |10米头部=53
        |10米上肢=38
        |10米下肢=26
        |20米头部=50
        |20米上肢=35
        |20米下肢=25
        |基础伤害=38.0
        |头部倍率=1.4
        |上肢倍率=1.0
        |下肢倍率=0.7
        }}
        {{武器详细数据
        |单发间隔=0.153846 秒/发
        |最小散布=0.3
        }}
        ==武器详细数据==
        <table class="klbqtable">
          <caption>未开启弦化时的移速</caption>
          <tr><th>移动状态</th><td>6米/秒</td></tr>
        </table>
    """.trimIndent()

    @Test
    fun parsesRenamedDetailTemplateAndMainTemplateDistances() {
        val detail = WeaponDetailApi.parseWeaponWikitext(
            "静风",
            wikitext,
            renderedHtml = wikitext.substringAfter("==武器详细数据==")
        )

        assertNotNull(detail)
        assertEquals("精确射手步枪", detail.type)
        // 多名使用者原样保留
        assertTrue(detail.user.contains("米雪儿·李") && detail.user.contains("芙拉薇娅"))
        // 距离伤害回退到主模板参数
        val d10 = detail.damageTable.first { it.distance == "10米" }
        assertEquals("53", d10.head)
        assertEquals("38", d10.upper)
        assertEquals("26", d10.lower)
        assertEquals("50", detail.damageTable.first { it.distance == "20米" }.head)
        // 基础伤害回退到主模板参数
        assertEquals("38.0", detail.baseDamage)
        assertEquals("1.4", detail.headMultiplier)
    }

    @Test
    fun parsesRenamedDamageSectionFromHtml() {
        val detail = WeaponDetailApi.parseWeaponWikitext(
            "静风",
            wikitext,
            renderedHtml = """
                <h2><span class="mw-headline" id="武器详细数据">武器详细数据</span></h2>
                <table class="klbqtable">
                  <caption>未开启弦化时的移速</caption>
                  <tr><th>移动状态</th><td>6米/秒</td></tr>
                  <tr><th>弦化状态</th><td>5米/秒</td></tr>
                </table>
            """.trimIndent()
        )

        assertNotNull(detail)
        // 章节改名后 key-value 表仍会进入伤害/数据表（distance 带 caption 前缀是既有行为）
        assertTrue(
            detail.damageTable.any { it.head == "6米/秒" },
            "damageTable=${detail.damageTable}"
        )
    }

    @Test
    fun legacyDamageTemplateStillWinsWhenPresent() {
        val legacy = """
            {{武器
            |使用者=星绘
            |类型=自动步枪
            |基础伤害=30
            }}
            {{武器伤害
            |10米头部=40
            |10米上肢=30
            |10米下肢=25
            |基础伤害=31.0
            |头部倍率=1.5
            }}
        """.trimIndent()

        val detail = WeaponDetailApi.parseWeaponWikitext("某武器", legacy)
        assertNotNull(detail)
        // 旧 {{武器伤害}} 存在时其参数优先
        assertEquals("40", detail.damageTable.first { it.distance == "10米" }.head)
        assertEquals("31.0", detail.baseDamage)
    }

    @Test
    fun parsesMeleeNestedDamageTable() {
        // 大剑（近战）：{{武器-近战武器}} + 武器伤害 章节的 dl/ul 嵌套列表
        val wikitext = """
            {{武器-近战武器
            |获得方式=26SP3赛季活动商城100活动凭录兑换
            |弦化伤害=135%
            }}
        """.trimIndent()
        val renderedHtml = """
            <h2><span class="mw-headline" id="武器数据">武器数据</span></h2>
            <h2><span class="mw-headline" id="武器伤害">武器伤害</span></h2>
            <table class="klbqtable" style="width:100%">
              <caption>以下数据为靶场假人测得</caption>
              <tr><th style="width:25%">伤害</th>
                <td>
                  <dl><dt>3D状态的敌方角色：</dt></dl>
                  <ul><li>轻击：56</li><li>冲刺攻击：60</li><li>重击：91</li></ul>
                  <dl><dt>弦化状态的敌方角色：</dt></dl>
                  <ul><li>轻击：75</li><li>重击：122</li></ul>
                </td></tr>
              <tr><th>攻击距离</th><td>3米</td></tr>
              <tr><th>部位伤害倍率</th><td>1.0</td></tr>
            </table>
        """.trimIndent()

        val detail = WeaponDetailApi.parseWeaponWikitext("大剑", wikitext, isTactical = false, renderedHtml = renderedHtml)
        assertNotNull(detail)
        assertEquals("26SP3赛季活动商城100活动凭录兑换", detail.obtainMethod)
        // 嵌套列表展开为 组名·动作 行
        assertTrue(
            detail.damageTable.any { it.distance.contains("3D状态") && it.distance.contains("轻击") && it.head == "56" },
            "damageTable=${detail.damageTable}"
        )
        assertTrue(detail.damageTable.any { it.distance.contains("弦化状态") && it.distance.contains("重击") && it.head == "122" })
        assertTrue(detail.damageTable.any { it.distance.contains("攻击距离") && it.head == "3米" })
    }

    @Test
    fun parsesMeleeTemplateDamageAndKeepsPlatformsSeparate() {
        // 忍锋 121344 moved these values from a rendered table to template parameters.
        val source = """
            == 武器数据 ==
            {{武器-近战武器
            |伤害说明=以下数据为靶场假人测得
            |轻击=45
            |冲刺攻击=45
            |重击=80
            |弦化轻击=60
            |弦化冲刺攻击=60
            |弦化重击=108
            |移动端轻击=45
            |移动端冲刺攻击=45
            |移动端重击=90
            |移动端弦化轻击=60
            |移动端弦化冲刺攻击=60
            |移动端弦化重击=121
            |攻击距离=2.5米
            |攻击判定=180°
            |冲刺判定=2.1米~3米
            |部位倍率=1.0
            }}
        """.trimIndent()
        val detail = assertNotNull(WeaponDetailApi.parseWeaponWikitext("忍锋", source))
        val rows = detail.damageTable.associate { it.distance to it.head }
        assertEquals(16, detail.damageTable.size)
        assertEquals("80", rows["伤害·3D状态的敌方角色·重击"])
        assertEquals("108", rows["伤害·弦化状态的敌方角色·重击"])
        assertEquals("90", rows["伤害（移动端）·3D状态的敌方角色·重击"])
        assertEquals("121", rows["伤害（移动端）·弦化状态的敌方角色·重击"])
        assertEquals("2.5米", rows["攻击距离"])
        assertEquals("2.1米~3米", rows["冲刺攻击触发判定范围"])
        assertEquals("以下数据为靶场假人测得", detail.damageDescription)

        val pcOnly = assertNotNull(WeaponDetailApi.parseWeaponWikitext("忍锋", source.lineSequence()
            .filterNot { it.startsWith("|移动端") }.joinToString("\n")))
        assertEquals(10, pcOnly.damageTable.size)
        assertTrue(pcOnly.damageTable.none { "移动端" in it.distance })
    }

    @Test
    fun meleeSourceFillsRenderedGapsWithReadableValues() {
        val source = """
            {{武器-近战武器
            |轻击=<span>45</span>
            |重击={{color|red|[https://example.test/?a=b|c <b>80</b>]}}
            |移动端轻击=<b>47</b>
            |攻击距离=<b>2.5米</b>
            |攻击判定=横向 <b>180°</b><br>纵向 [[判定|90°]] &lt; 上限
            |冲刺判定=<span></span>
            }}
        """.trimIndent()
        val rendered = """
            <h2><span id="武器详细数据">武器详细数据</span></h2>
            <table class="klbqtable"><caption>以下数据为靶场假人测得</caption>
              <tr><th>伤害</th><td><dl><dt>3D状态的敌方角色：</dt></dl><ul><li>轻击：46（近端）</li></ul></td></tr>
              <tr><th>攻击距离</th><td>2.6米</td></tr>
            </table>
        """.trimIndent()
        val detail = assertNotNull(WeaponDetailApi.parseWeaponWikitext("忍锋", source, renderedHtml = rendered))
        val rows = detail.damageTable.associate { it.distance to it.head }
        assertEquals(5, detail.damageTable.size)
        assertEquals("46（近端）", rows["伤害·3D状态的敌方角色·轻击"])
        assertEquals("80", rows["伤害·3D状态的敌方角色·重击"])
        assertEquals("47", rows["伤害（移动端）·3D状态的敌方角色·轻击"])
        assertEquals("2.6米", rows["以下数据为靶场假人测得·攻击距离"])
        assertEquals("横向 180°\n纵向 90° < 上限", rows["攻击判定范围"])
    }

    @Test
    fun meleeSourceFillsExplicitlyEmptyDamageButKeepsUndelimitedLegacyValues() {
        val source = "{{武器-近战武器|轻击=45|重击=80}}"
        val rendered = """
            <h2><span id="武器伤害">武器伤害</span></h2>
            <table class="klbqtable">
              <tr><th>伤害</th><td>
                <dl><dt>3D状态的敌方角色：</dt></dl>
                <ul><li>轻击：</li><li>冲刺攻击: <span></span></li><li>重击: </li><li>90</li></ul>
              </td></tr>
            </table>
        """.trimIndent()

        val detail = assertNotNull(WeaponDetailApi.parseWeaponWikitext("忍锋", source, renderedHtml = rendered))
        assertEquals(3, detail.damageTable.size)
        assertEquals(mapOf(
            "伤害·3D状态的敌方角色·轻击" to "45",
            "伤害·3D状态的敌方角色·重击" to "80",
            "伤害·3D状态的敌方角色·90" to "90"
        ), detail.damageTable.associate { it.distance to it.head })
    }

    @Test
    fun parsesSecondaryDistanceTableFromHtml() {
        // 小蜜蜂（副武器）：{{武器-副武器}} + 武器伤害 章节的距离表
        val wikitext = """
            {{武器-副武器
            |获得方式=自动获得
            }}
        """.trimIndent()
        val renderedHtml = """
            <h2><span class="mw-headline" id="武器伤害">武器伤害</span></h2>
            <table class="klbqtable">
              <caption>射击目标为靶场人形靶</caption>
              <tr><th>距离</th><th>头部</th><th>上肢</th><th>下肢</th></tr>
              <tr><th>10米</th><td>38</td><td>26</td><td>18</td></tr>
              <tr><th>20米</th><td>31</td><td>21</td><td>14</td></tr>
            </table>
        """.trimIndent()

        val detail = WeaponDetailApi.parseWeaponWikitext("小蜜蜂", wikitext, renderedHtml = renderedHtml)
        assertNotNull(detail)
        val d10 = detail.damageTable.first { it.distance.contains("10米") }
        assertEquals("38", d10.head)
        assertEquals("26", d10.upper)
        assertEquals("18", d10.lower)
    }

    @Test
    fun parsesNewGenMobileDistanceParams() {
        // 北极星（新一代主武器）：距离参数带 移动端 后缀
        val wikitext = """
            {{武器
            |使用者=星绘
            |类型=自动步枪
            |10米头部=37
            |10米上肢=25
            |10米下肢=17
            |10米头部移动端=39
            |10米上肢移动端=27
            |10米下肢移动端=19
            |基础伤害=25.0
            |头部倍率=1.45
            }}
        """.trimIndent()

        val detail = WeaponDetailApi.parseWeaponWikitext("北极星", wikitext)
        assertNotNull(detail)
        val pc = detail.damageTable.first { it.distance == "10米" }
        assertEquals("37", pc.head)
        val mobile = detail.damageTable.first { it.distance == "移动端·10米" }
        assertEquals("39", mobile.head)
        assertEquals("27", mobile.upper)
        assertEquals("19", mobile.lower)
    }
}
