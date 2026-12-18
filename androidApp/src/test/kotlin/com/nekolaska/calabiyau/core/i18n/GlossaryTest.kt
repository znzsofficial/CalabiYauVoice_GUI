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
        assertEquals("Michele", glossary.english("米雪儿·李"))
        assertEquals("Inspector", glossary.english("警探"))
        assertEquals(true, glossary.matches("白墨", "BAI-mo"))
        assertEquals(false, glossary.matches("白墨", "-"))
        assertEquals("白墨", glossary.rankingQuery(" BAI-mo "))
        assertEquals("静风", glossary.rankingQuery("Whisperwind"))
        assertEquals("珐格兰斯", glossary.rankingQuery("Fragrans"))
        assertEquals("射速", glossary.rankingQuery("射速"))
    }
}
