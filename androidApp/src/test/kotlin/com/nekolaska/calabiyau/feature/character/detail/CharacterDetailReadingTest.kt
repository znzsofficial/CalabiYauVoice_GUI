package com.nekolaska.calabiyau.feature.character.detail

import com.nekolaska.calabiyau.feature.character.detail.CharacterDetailApi.SkillInfo
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CharacterDetailReadingTest {
    private val skills = listOf(
        SkillInfo("Q", "主动技能", "说明", null),
        SkillInfo("X", "终极技能", "说明", null)
    )

    @Test fun skillLinkAccountsForOptionalQuoteAndFallsBackForStaleNames() {
        val target = "X:终极技能"
        assertEquals(4, skillStart(skills, target, hasQuote = true).firstItem)
        assertEquals(3, skillStart(skills, target, hasQuote = false).firstItem)
        val stale = skillStart(skills, "X:旧名称", hasQuote = true)
        assertEquals(0, stale.firstItem)
        assertTrue(stale.expanded.isEmpty())
    }

    @Test fun openingAnotherSkillKeepsLinkedSkillExpandedAcrossIconRefresh() {
        val linked = skillStart(skills, "X:终极技能", hasQuote = true)
        val both = linked.expanded.toggleSkill(skills.first().readingKey)
        val refreshed = skills.map { it.copy(iconUrl = "https://example.org/${it.slot}.png") }
        assertTrue(refreshed.all { it.readingKey in both })
        assertEquals(listOf("Q:主动技能"), both.toggleSkill(refreshed.last().readingKey))
    }
}
