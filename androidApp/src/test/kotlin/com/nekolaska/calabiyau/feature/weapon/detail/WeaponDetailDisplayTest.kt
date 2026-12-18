package com.nekolaska.calabiyau.feature.weapon.detail

import com.nekolaska.calabiyau.R
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class WeaponDetailDisplayTest {
    private fun english(id: Int) = when (id) {
        R.string.wd_meters -> "m"
        R.string.wd_rpm -> "RPM"
        R.string.wd_seconds -> "s"
        R.string.wd_per_shot -> "s/shot"
        R.string.wd_per_round -> "/rd"
        R.string.combat_charged -> "Charged"
        R.string.combat_unpublished -> "Unpublished"
        else -> error("Unexpected resource $id")
    }

    @Test fun platformKeysSurviveLocalizationAndOnlyPublishedTabsAreAvailable() {
        val detail = assertNotNull(WeaponDetailApi.parseWeaponWikitext(
            "警探", "{{武器|类型=自动步枪|基础伤害移动端=0|头部倍率移动端=1.50|使用者=米雪儿·李}}"
        ))
        val data = WeaponDetailData(detail)
        assertEquals(listOf("米雪儿·李"), detail.users)
        assertEquals(listOf("移动端"), data.platforms)
        assertEquals(listOf("基础伤害" to "0", "头部倍率" to "×1.50"), data.multipliers["移动端"])
        assertEquals(WeaponSection.DATA, data.current(WeaponSection.DATA))
        assertEquals(WeaponSection.OVERVIEW, data.current(WeaponSection.EXTRACTION))
    }

    @Test fun unitsOnlyApplyToCompleteMeasurementsAndKnownBaseFields() {
        assertEquals("0\u00a0RPM", weaponBaseValue("移动端射速", "0", ::english))
        assertEquals("1.20\u00a0s/shot", weaponValue("1.20 秒/发", ::english))
        assertEquals("0.1\u00a0/rd", weaponValue("0.1 / 发", ::english))
        assertEquals("Unpublished", weaponValue("—", ::english))
        assertEquals("0", weaponValue("0", ::english))
        assertEquals("25", weaponBaseValue("瞄准速度", "25", ::english))
        val prose = "射程为 7.5 米，持续 3 秒"
        assertEquals(prose, weaponValue(prose, ::english))
        assertNull(weaponLabelRes(prose))
        WeaponStat.entries.forEach { assertNotNull(weaponLabelRes(it.label), it.label) }
    }

    @Test fun chargeHeadingIsNotRepeatedInGroupedDamage() {
        val raw = "移动端·10米·蓄力"
        assertEquals("10\u00a0m", damageDistance(raw, true, ::english))
        assertEquals("10\u00a0m Charged", damageDistance(raw, false, ::english))
        assertEquals("10\u2060米", damageDistance("10米", false) { "米" })
    }
}
