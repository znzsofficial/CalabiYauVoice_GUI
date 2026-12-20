package com.nekolaska.calabiyau.feature.wiki.hub

import com.nekolaska.calabiyau.feature.character.list.CharacterListApi.CharacterInfo
import com.nekolaska.calabiyau.feature.character.list.CharacterListApi.FactionData
import com.nekolaska.calabiyau.feature.weapon.list.WeaponListApi.WeaponCategory
import com.nekolaska.calabiyau.feature.weapon.list.WeaponListApi.WeaponCategoryData
import com.nekolaska.calabiyau.feature.weapon.list.WeaponListApi.WeaponInfo
import kotlin.test.Test
import kotlin.test.assertEquals

class WikiHubSearchTest {
    @Test fun bilingualWeaponTermsMatchWithoutChangingTheTargetOrDuplicatingHits() {
        val terms = mapOf("狙击步枪" to "Sniper rifle", "霰弹枪" to "Shotgun", "米雪儿" to "Michele")
        val weapons = listOf(weapon("空境", listOf("米雪儿"), "狙击步枪"), weapon("潮音", emptyList(), "霰弹枪"))
        val categories = listOf(WeaponCategoryData(WeaponCategory.PRIMARY, weapons))
        val entries = buildDynamicSearchEntries(emptyList(), categories, emptyList())
            .filter { it.kind == SearchEntryKind.Weapon }
            .zip(weapons) { entry, weapon -> entry.copy(keywords = weapon.searchTerms(terms::get)) }
        for ((query, name) in listOf("Sniper" to "空境", "Shotgun" to "潮音", "mi-chele" to "空境", "米雪儿" to "空境")) {
            val match = buildGroupedSearchResults(query, entries).relatedWeapons.single()
            assertEquals(WikiRoute.WeaponDetail(name), match.targetRoute)
        }
    }

    @Test fun bilingualTitlePrefixesKeepRoutesAndNicknamesStayExact() {
        val name = "米雪儿·李"
        val faction = FactionData("欧泊", listOf(CharacterInfo(name, "", "")))
        val entry = buildDynamicSearchEntries(listOf(faction), emptyList(), emptyList())
            .single { it.kind == SearchEntryKind.Character }.copy(englishTitle = "Michele")
        for (query in listOf("米雪", "M-i", "michele", "糖猫")) {
            assertEquals(entry.targetRoute, buildGroupedSearchResults(query, listOf(entry)).characters.single().targetRoute)
        }
        assertEquals(emptyList(), buildGroupedSearchResults("糖", listOf(entry)).characters)
    }

    @Test fun normalizedEnglishCollisionPromotesOnlyTheExactDirectory() {
        val directory = matchingHubEntries("弦溯战线").first().copy(englishTitle = "Extraction")
        val mode = directory.copy(kind = SearchEntryKind.MapMode, targetRoute = WikiRoute.ModeMaps("弦溯战线"))
        val results = GroupedSearchResults(maps = listOf(mode), entries = listOf(directory))
        assertEquals(true, results.entryBeforeMaps(" Ex-traction "))
        assertEquals(false, results.entryBeforeMaps("Ext"))
    }

    @Test fun directAndGroupedCatalogSearchAgreeAfterNormalization() {
        for (query in listOf(" T-t_K ", "D・P•S", " 武 器 排 行 ", " - · ")) {
            val direct = matchingHubEntries(query)
            assertEquals(direct, buildGroupedSearchResults(query, emptyList()).entries)
            if (normalizeSearchText(query).isEmpty()) assertEquals(emptyList(), direct)
            else assertEquals(WikiRoute.WeaponRanking, direct.first().targetRoute)
        }
    }

    @Test fun onlyAnExactModeCollisionPromotesTheStaticDirectory() {
        val entry = matchingHubEntries("武器排行").first()
        val results = GroupedSearchResults(
            maps = listOf(entry.copy(kind = SearchEntryKind.MapMode)),
            entries = listOf(entry)
        )
        assertEquals(true, results.entryBeforeMaps(entry.title))
        assertEquals(false, results.entryBeforeMaps(entry.title.take(2)))
        assertEquals(false, results.copy(maps = listOf(entry.copy(kind = SearchEntryKind.Map))).entryBeforeMaps(entry.title))
    }

    @Test fun weaponRankingIsRestorableAndFindable() {
        val route = WikiRoute.WeaponRanking
        assertEquals(route, decodeRoute(route.encode()))
        for (query in listOf("ttk", "DPS", "武器排行")) {
            assertEquals(route, buildGroupedSearchResults(query, emptyList()).entries.first().targetRoute)
        }
    }

    @Test fun ambiguousNicknameKeepsEachCharacterAndRealTitleWins() {
        val names = listOf("白墨", "艾卡", "喷子")
        val factions = listOf(FactionData("测试", names.map { CharacterInfo(it, "", "") }))
        val entries = buildDynamicSearchEntries(factions, emptyList(), emptyList())
        assertEquals(listOf("喷子", "白墨", "艾卡"), buildGroupedSearchResults("喷子", entries).characters.map { it.title })
    }

    @Test fun playerAliasesKeepCanonicalRoutesAndFindRelatedWeapons() {
        val name = "米雪儿·李"
        val factions = listOf(FactionData("欧泊", listOf(CharacterInfo(name, "", "", "portrait"))))
        val categories = listOf(WeaponCategoryData(WeaponCategory.PRIMARY, listOf(weapon("警探", listOf(name)))))
        val index = buildDynamicSearchEntries(factions, categories, emptyList())
        for (query in listOf("糖猫", "MXE", "m x e l", "米雪儿李")) {
            val results = buildGroupedSearchResults(query, index)
            assertEquals(WikiRoute.CharDetail(name, "portrait"), results.characters.single().targetRoute)
            assertEquals("警探", results.relatedWeapons.single().title)
        }
        assertEquals(emptyList(), buildGroupedSearchResults("糖猫", emptyList()).characters)
        assertEquals(emptyList(), buildGroupedSearchResults(" - · ", index).characters)
    }

    @Test fun exactAliasBeatsFiveIncidentalMatchesAndDoesNotDuplicateTheResult() {
        val other = (1..5).map { weapon("其他$it", listOf("m4a1测试")) }
        val categories = listOf(WeaponCategoryData(WeaponCategory.PRIMARY, other + weapon("警探", listOf("米雪儿"))))
        val index = buildDynamicSearchEntries(emptyList(), categories, emptyList())
        val matches = buildGroupedSearchResults("M4-A1", index).relatedWeapons
        assertEquals("警探", matches.first().title)
        assertEquals(5, matches.distinctBy { it.id }.size)
        assertEquals("警探", buildGroupedSearchResults("JT", index).relatedWeapons.single().title)
        assertEquals("空间实验室", buildGroupedSearchResults("KJSYS", index).maps.single().title)
    }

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
