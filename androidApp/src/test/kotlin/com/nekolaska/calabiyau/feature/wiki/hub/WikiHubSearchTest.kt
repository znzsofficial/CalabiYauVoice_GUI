package com.nekolaska.calabiyau.feature.wiki.hub

import com.nekolaska.calabiyau.feature.weapon.list.WeaponListApi.WeaponCategory
import com.nekolaska.calabiyau.feature.weapon.list.WeaponListApi.WeaponCategoryData
import com.nekolaska.calabiyau.feature.weapon.list.WeaponListApi.WeaponInfo
import kotlin.test.Test
import kotlin.test.assertEquals

class WikiHubSearchTest {
    @Test fun relatedWeaponsUseTheirCategoryWithAnyNumberOfAliasesAndAreLimitedToFive() {
        val user = "共同使用者"
        val categories = listOf(
            WeaponCategoryData(WeaponCategory.TACTICAL, listOf(weapon("道具甲", listOf(user)), weapon("道具乙", listOf(user)))),
            WeaponCategoryData(WeaponCategory.MELEE, listOf(weapon("刀具", listOf(user), type = "长剑"))),
            WeaponCategoryData(WeaponCategory.SECONDARY, listOf(weapon("手枪", listOf(user)))),
            WeaponCategoryData(WeaponCategory.PRIMARY, listOf(
                weapon("步枪", listOf(user, "甲", "乙"), type = "自动步枪"),
                weapon("卡宾枪", listOf(user))
            )),
        )
        val entries = buildDynamicSearchEntries(emptyList(), categories, emptyList())
        assertEquals(listOf("步枪", "卡宾枪", "手枪", "刀具", "道具甲"),
            buildGroupedSearchResults(user, entries).relatedWeapons.map { it.title })
    }

    @Test fun directWeaponMatchesFillRemainingSlotsWithoutRepeatingRelatedWeapons() {
        val weapons = listOf(weapon("共同使用者配枪", listOf("共同使用者")), weapon("共同使用者代号", emptyList()))
        val categories = listOf(WeaponCategoryData(WeaponCategory.PRIMARY, weapons))
        val entries = buildDynamicSearchEntries(emptyList(), categories, emptyList())
        assertEquals(weapons.map { WikiRoute.WeaponDetail(it.name) },
            buildGroupedSearchResults("共同使用者", entries).relatedWeapons.map { it.targetRoute })
    }

    private fun weapon(name: String, users: List<String>, type: String = "") =
        WeaponInfo(name, users, type, description = "", wikiUrl = "", imageUrl = null)
}
