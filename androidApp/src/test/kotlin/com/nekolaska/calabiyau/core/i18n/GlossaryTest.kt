package com.nekolaska.calabiyau.core.i18n

import data.SharedJson
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

class GlossaryTest {
    @Test fun bilingualNamesResolveWithoutChangingUnknownQueries() {
        val json = File("../downloadPage/src/i18n/data/glossary.json").readText()
        val glossary = Glossary(SharedJson.decodeFromString<List<GameTerm>>(json))
        assertEquals("米雪儿", glossary.agentQuery("michele"))
        assertEquals("白墨", glossary.agentQuery(" Bai Mo "))
        assertEquals("Inspector", glossary.agentQuery("Inspector"))
        assertEquals("Michele.mp3", glossary.agentQuery("Michele.mp3"))
        assertEquals(" Mich ", glossary.agentQuery(" Mich "))
        assertEquals(true, glossary.matches("米雪儿", " 米雪儿·李 "))
        assertEquals(true, glossary.matches("珐格兰丝", "珐格兰斯"))
        assertEquals(false, glossary.matches("米雪儿", "米雪儿·李.mp3"))
        assertEquals("Michele", glossary.english("米雪儿·李"))
        assertEquals("Inspector", glossary.english("警探"))
        assertEquals("Michele", glossary.english("米雪儿"))
        assertEquals("Fragrans", glossary.english("珐格兰斯"))
        for (name in listOf("警探", " InSpector ")) {
            assertEquals("米雪儿", glossary.rankingQuery(name))
            assertEquals(true, glossary.isRankedWeapon(name))
        }
        assertEquals(true, glossary.isRankedWeapon("静风"))
        for (name in listOf("空境", "Quasar", "谢幕曲", "Finale")) {
            assertEquals(false, glossary.isRankedWeapon(name))
            assertEquals(true, data.isUnlistedWeapon(glossary.rankingQuery(name)))
        }
        for (name in listOf("米雪儿", "Michele", "警探.mp3", "未知武器", "M4A1")) {
            assertEquals(false, glossary.isRankedWeapon(name))
        }
        assertEquals(true, glossary.matches("白墨", "BAI-mo"))
        assertEquals(false, glossary.matches("白墨", "-"))
        assertEquals("白墨", glossary.rankingQuery(" BAI-mo "))
        assertEquals("静风", glossary.rankingQuery("Whisperwind"))
        assertEquals("珐格兰斯", glossary.rankingQuery("Fragrans"))
        assertEquals("射速", glossary.rankingQuery("射速"))
    }

    @Test fun bundledRankingMatchesOriginalAndDisplayedTerms() {
        val dataDir = File("../downloadPage/src/i18n/data")
        val glossary = Glossary(
            SharedJson.decodeFromString<List<GameTerm>>(dataDir.resolve("glossary.json").readText()),
            SharedJson.decodeFromString<Map<String, String>>(dataDir.resolve("builds.json").readText()),
            SharedJson.decodeFromString<Map<String, String>>(dataDir.resolve("labels.json").readText()),
        )
        val table = data.WeaponStats.parse(File("../downloadPage/public/data/weapons/weapons-v1.json").readText())
        val samples = SharedJson.decodeFromString<List<List<String?>>>(
            File("../downloadPage/tests/weapon-queries.json").readText()
        )
        val rowNames = table.rows.map { it.name }.toSet()
        for (sample in samples) {
            val input = requireNotNull(sample[0])
            // Entity fixtures specify a row identity. Substring search for 拉薇 also finds 芙拉薇娅.
            val expected = sample[1]?.let { source ->
                table.ranking(data.WeaponMetric.DPS, 10, false) { row ->
                    if (source in rowNames) row.name == source else row.matches(source)
                }
            }.orEmpty()
            assertEquals(sample[1] != null, expected.isNotEmpty(), input)
            val actual = table.ranking(data.WeaponMetric.DPS, 10, false, glossary.weaponMatcher(input))
            assertEquals(expected, actual, input)
        }
        assertEquals("P.U.S.", glossary.english("欧泊"))
        assertEquals("The Scissors", glossary.english("剪刀手"))
        assertEquals("Urbino", glossary.english("乌尔比诺"))
        assertEquals("Crystalline", glossary.english("晶源体"))
        assertEquals(true, glossary.matches("团队竞技", "team arena"))
        val matches = glossary.weaponMatcher("Mich")
        assertEquals(table.ranking(data.WeaponMetric.DPS, 10, false, "米雪儿"),
            table.ranking(data.WeaponMetric.DPS, 10, false, matches))
        assertEquals(table.alternative(17, false, "米雪儿"), table.alternative(17, false, matches))
    }
}
