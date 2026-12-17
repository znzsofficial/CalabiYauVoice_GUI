package com.nekolaska.calabiyau.feature.weapon.detail

import com.nekolaska.calabiyau.feature.weapon.detail.WeaponDetailApi.DamageRow
import com.nekolaska.calabiyau.feature.weapon.detail.model.WeaponDamageCoefficients
import com.nekolaska.calabiyau.feature.weapon.detail.parser.WeaponArticleSections
import com.nekolaska.calabiyau.feature.weapon.detail.parser.WeaponDamageParser
import com.nekolaska.calabiyau.feature.weapon.detail.parser.parseCooldownTable
import kotlin.test.Test
import kotlin.test.assertEquals
import org.jsoup.Jsoup

class WeaponDamageParserTest {
    @Test fun isolatedPlatformFallbackAndChargedRowsKeepExplicitZero() {
        val parser = WeaponDamageParser(
            mapOf("基础伤害" to "25", "10米头部" to "31", "10米头部蓄力伤害" to "63",
                "移动端头部倍率" to "1.2", "10米头部移动端" to "30"),
            mapOf("10米头部" to "0", "基础伤害" to "", "头部倍率" to "1.5")
        )
        val profile = parser.parse(WeaponArticleSections(Jsoup.parse("""
            <table class="klbqtable">
              <tr><th>移动端武器部位伤害系数</th></tr>
              <tr><td>基础伤害</td><td>24</td><td>头部</td><td>1.8</td></tr>
            </table>
        """)), melee = false)
        assertEquals(WeaponDamageCoefficients("25", "1.5", "", ""), profile.pc)
        assertEquals(WeaponDamageCoefficients("24", "1.2", "", ""), profile.mobile)
        assertEquals(listOf(
            DamageRow("10米", "0", "-", "-"),
            DamageRow("10米·蓄力", "63", "-", "-"),
            DamageRow("移动端·10米", "30", "-", "-")
        ), profile.rows)
    }

    @Test fun shotgunTotalsExcludeEnhancedHeadshotsAndKeepBothMobileSpellings() {
        val parser = WeaponDamageParser(
            mapOf("类型" to "霰弹枪", "10米" to "100", "10米头部" to "132", "20米头部" to "115"),
            mapOf("移动端10米" to "88", "20米移动端" to "67", "30米头部移动端" to "96")
        )
        assertEquals(listOf(
            DamageRow("10米", "100", "", ""), DamageRow("移动端·10米", "88", "", ""),
            DamageRow("移动端·20米", "67", "", "")
        ), parser.parse(WeaponArticleSections(Jsoup.parse("")), melee = false).rows)
    }

    @Test fun cooldownsRequireExactItemAndNumericValue() {
        val html = Jsoup.parse("""
            <table class="klbqtable"><caption>爆破</caption><tr><th>武器</th><th>冷却</th></tr>
              <tr><td>雪球</td><td>0</td></tr><tr><td>雪球弹</td><td>30</td></tr>
              <tr><td>雪球</td><td>未公布</td></tr>
            </table>
        """)
        assertEquals(mapOf("爆破" to 0), parseCooldownTable(html, "雪球"))
    }
}
