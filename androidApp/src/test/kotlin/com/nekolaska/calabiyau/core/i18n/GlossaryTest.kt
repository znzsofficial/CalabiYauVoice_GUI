package com.nekolaska.calabiyau.core.i18n

import data.SharedJson
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import data.WeaponStats
import data.WeaponMetric
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

class GlossaryTest {
    @Test fun selectorsMatchLocalizedLabelsWithoutChangingStoredNames() {
        val labels = File("../downloadPage/src/i18n/data/labels.json").readText()
        val glossary = Glossary(emptyList(), descriptors = SharedJson.decodeFromString(labels))
        assertEquals(true, glossary.matches("战术道具", "tactical"))
        assertEquals(true, glossary.matches("近战武器", "Melee"))
        assertEquals(true, glossary.matches("先锋", "vanguard"))
        assertEquals(true, glossary.matches("剪刀手", "Scissors"))
        assertEquals(true, glossary.matches("战术道具", "道具"))
        assertEquals(false, glossary.matches("主武器", "secondary"))
    }

    private val source = File("../downloadPage/public/data/weapons/weapons-v1.json").readText()
    private val table = WeaponStats.parse(source)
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
            assertEquals("米雪儿", glossary.rankingQuery(table, name))
            assertEquals(true, glossary.isRankedWeapon(table, name))
        }
        assertEquals(true, glossary.isRankedWeapon(table, "静风"))
        for (name in listOf("空境", "Quasar", "谢幕曲", "Finale", "心夏", "Kokona")) {
            assertEquals(false, glossary.isRankedWeapon(table, name))
            assertEquals(true, glossary.isUnlistedWeapon(table, name))
        }
        for (name in listOf("米雪儿", "Michele", "警探.mp3", "未知武器", "M4A1")) {
            assertEquals(false, glossary.isRankedWeapon(table, name))
            assertEquals(false, glossary.isUnlistedWeapon(table, name))
        }
        assertEquals(true, glossary.matches("白墨", "BAI-mo"))
        assertEquals(false, glossary.matches("白墨", "-"))
        assertEquals("白墨", glossary.rankingQuery(table, " BAI-mo "))
        assertEquals("静风", glossary.rankingQuery(table, "Whisperwind"))
        assertEquals("珐格兰斯", glossary.rankingQuery(table, "Fragrans"))
        assertEquals(null, glossary.rankingQuery(table, "射速"))
    }

    @Test fun onlyVerifiedBindingsOpenDetailsEvenAfterNewRowsArrive() {
        val glossary = Glossary(SharedJson.decodeFromString<List<GameTerm>>(
            File("../downloadPage/src/i18n/data/glossary.json").readText()))
        val legacy = WeaponStats.parse(JsonObject(SharedJson.parseToJsonElement(source).jsonObject - "ranking").toString())
        assertEquals(true, glossary.isRankedWeapon(legacy, "Inspector"))
        assertEquals(false, glossary.isRankedWeapon(legacy, "Quasar"))
        val removed = table.copy(ranking = table.ranking.copy(weapons = table.ranking.weapons.map {
            if (it.zh == "警探") it.copy(target = null) else it
        }))
        assertEquals(false, glossary.isRankedWeapon(removed, "Inspector"))
        assertEquals(true, glossary.isUnlistedWeapon(removed, "警探"))
        val base = table.rows.first { it.isBase }.copy(name = "心夏")
        val added = table.copy(revision = table.revision + 1, rows = table.rows + base,
            stateCount = table.stateCount + 1, sampleCount = table.sampleCount + base.meters.size)
        assertEquals(false, glossary.isRankedWeapon(added, "空境"))
        assertEquals(true, glossary.isUnlistedWeapon(added, "Quasar"))
        val bindings = added.ranking.weapons.map { if (it.zh == "空境") it.copy(target = "心夏") else it } +
            WeaponStats.Binding("测试武器", "New Weapon", "千代")
        val updated = added.copy(ranking = added.ranking.copy(weaponCount = bindings.size, weapons = bindings,
            ranges = added.ranking.ranges + ("15" to WeaponStats.Coverage.STANDARD)))
        val parsed = WeaponStats.parse(SharedJson.encodeToString(WeaponStats.serializer(), updated))
        glossary.validateRanking(parsed)
        for (q in listOf("心夏", "Kokona", "空境", " Quasar ", "测试武器", "new_weapon")) {
            val name = if (q == "测试武器" || q == "new_weapon") "千代" else "心夏"
            val matcher = glossary.weaponMatcher(parsed, q)
            assertEquals(name, parsed.ranking(WeaponMetric.DPS, 10, true, matcher).single().row.name)
            assertEquals(false, glossary.isUnlistedWeapon(parsed, q))
            assertEquals(q !in listOf("心夏", "Kokona"), glossary.isRankedWeapon(parsed, q))
        }
        assertEquals(null, parsed.distanceNotice(15, true))
        assertFailsWith<IllegalArgumentException> {
            glossary.validateRanking(parsed.copy(ranking = parsed.ranking.copy(
                weapons = bindings.dropLast(1) + bindings.last().copy(en = "Kokona"))))
        }
    }

    @Test fun bundledRankingMatchesOriginalAndDisplayedTerms() {
        val dataDir = File("../downloadPage/src/i18n/data")
        val glossary = Glossary(
            SharedJson.decodeFromString<List<GameTerm>>(dataDir.resolve("glossary.json").readText()),
            SharedJson.decodeFromString<Map<String, String>>(dataDir.resolve("builds.json").readText()),
            SharedJson.decodeFromString<Map<String, String>>(dataDir.resolve("labels.json").readText()),
        )
        glossary.validateRanking(table)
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
            val actual = table.ranking(data.WeaponMetric.DPS, 10, false, glossary.weaponMatcher(table, input))
            assertEquals(expected, actual, input)
        }
        assertEquals("P.U.S.", glossary.english("欧泊"))
        assertEquals("The Scissors", glossary.english("剪刀手"))
        assertEquals("Urbino", glossary.english("乌尔比诺"))
        assertEquals("Crystalline", glossary.english("晶源体"))
        assertEquals(true, glossary.matches("团队竞技", "team arena"))
        val matches = glossary.weaponMatcher(table, "Mich")
        assertEquals(table.ranking(data.WeaponMetric.DPS, 10, false, "米雪儿"),
            table.ranking(data.WeaponMetric.DPS, 10, false, matches))
        assertEquals(table.alternative(17, false, "米雪儿"), table.alternative(17, false, matches))
    }
}
