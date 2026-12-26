package com.nekolaska.calabiyau.feature.character.components

import com.nekolaska.calabiyau.feature.character.list.BundledCharacters
import com.nekolaska.calabiyau.feature.character.list.CharacterIndex
import com.nekolaska.calabiyau.feature.character.list.CharacterListApi.CharacterInfo
import com.nekolaska.calabiyau.feature.character.list.CharacterListApi.FactionData
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CharacterSelectorDataTest {
    @Test
    fun onlyExactNormalizedOrUniqueShortNamesResolve() {
        val unknown = listOf("明日", "信标", "指令", "拉薇娅", "利里", "米雪", "·")
        assertEquals(unknown.map { CharacterSelectorOption(it) }, initialSelectorOptions(unknown))
        val aliases = listOf("米雪儿", "米雪儿　・ 李", "米雪儿李")
        assertTrue(initialSelectorOptions(aliases).all { it.positionName == "守护" })
        val ambiguous = CharacterIndex(listOf(FactionData("新阵营", listOf(CharacterInfo("米雪儿·王", "", "")))))
        assertEquals("米雪儿", ambiguous.selectorName("米雪儿"))
        assertEquals("米雪儿·王", ambiguous.selectorName("米雪儿王"))
        assertEquals("拉薇", CharacterIndex.bundled.selectorName("拉薇"))
    }

    @Test
    fun completeRosterSkipsRequestsAndRefreshDeduplicatesAliases() {
        val index = CharacterIndex.bundled
        val names = index.byName.keys.toList() + listOf("米雪儿", "奥黛丽", "玛德蕾娜", "加拉蒂亚")
        assertEquals(SelectorRequests(emptyList(), emptyList()), selectorRequests(names, index, false))
        val full = index.byName.keys.toList()
        assertEquals(SelectorRequests(full, full), selectorRequests(names, index, true))
    }

    @Test
    fun hubRosterSuppliesNewFactionAndCardWhileOnlyMissingFieldsLoad() {
        val index = CharacterIndex(listOf(
            FactionData("欧泊", listOf(CharacterInfo("明日·甲", "", "card"))),
            FactionData("晶源体", listOf(CharacterInfo("新魔怪", "", "monster")))
        ))
        val names = listOf("明日", "明日·甲", "新魔怪", "星绘")
        val options = initialSelectorOptions(names, index)
        assertEquals(CharacterSelectorOption("明日", "card", "欧泊"), options.first())
        assertEquals("晶源体", options[2].positionName)
        assertEquals("支援", options.last().positionName)
        assertEquals(SelectorRequests(listOf("明日·甲", "新魔怪"), listOf("明日·甲")), selectorRequests(names, index, false))
        val updated = options.withSelectorDetails(mapOf("明日·甲" to "avatar"), mapOf("明日·甲" to "先锋"), index)
        assertEquals(names, updated.map { it.name })
        assertEquals(CharacterSelectorOption("明日", "avatar", "欧泊", "先锋"), updated.first())
    }

    @Test
    fun groupedBeforeAnyNetworkResult() {
        val names = BundledCharacters.factions.flatMap { group -> group.characters.map { it.name } }
        val options = initialSelectorOptions(names)
        assertTrue(options.all { !it.avatarUrl.isNullOrBlank() })
        for (mode in CharacterSelectorGroupMode.entries) {
            val groups = groupCharacterOptions(options, mode)
            assertTrue(groups.size >= 4 && groups.none { it.first == "其他" })
        }
        assertEquals("先锋", options.single { it.name == "拉薇" }.positionName)
        assertEquals("晶源体", options.single { it.name == "莉莉丝" }.positionName)
    }

    @Test
    fun partialUpdatesPreserveNamesAndIndependentFields() {
        val initial = initialSelectorOptions(listOf("米雪儿", "星绘", "未知角色"))
        assertEquals("欧泊", initial.first().faction)
        assertEquals("守护", initial.first().positionName)
        val avatars = initial.withSelectorDetails(avatars = mapOf("米雪儿·李" to "updated"))
        val result = avatars.withSelectorDetails(positions = mapOf("星绘" to "新定位"))
        assertEquals(initial.first().copy(avatarUrl = "updated"), result.first())
        assertEquals(initial[1].copy(positionName = "新定位"), result[1])
        assertEquals(CharacterSelectorOption("未知角色"), result.last())
    }
}
