package com.nekolaska.calabiyau.feature.wiki.bio

import androidx.compose.runtime.saveable.SaverScope
import com.nekolaska.calabiyau.feature.wiki.bio.model.*
import kotlin.test.*

class BioCatalogTest {
    private val pc = PcCard("护盾", "超弦体", 3, "防御", "", "", "", "1", "抵挡伤害",
        listOf("白墨"), null, null, "123")
    private val mobile = MobileCard("护盾", "晶源体", "进攻", 2, "1", "HP 提升", null)
    private val deck = SharedDeck("晶源体", "推荐", "作者", "code", "说明", listOf("盗取"))
    private val page = CardPageData(listOf(pc), listOf(mobile), listOf(deck), "pc", "mobile", "deck")

    @Test fun duplicateKeysAreAssignedBeforeFiltering() {
        val variant = pc.copy(effect = "反击")
        val catalog = BioCatalog(BioCatalogTab.PC, page.copy(pcCards = listOf(pc, pc, variant)))
        val rows = catalog.results(BioQuery())
        assertEquals(2, rows.size)
        assertNotEquals(rows.first().key, rows.last().key)
        assertEquals(rows.last(), catalog.results(BioQuery(keyword = "反击")).single())
    }

    @Test fun tabRulesKeepSearchAndChoicesLocal() {
        val pcCatalog = BioCatalog(BioCatalogTab.PC, page)
        val mobileCatalog = BioCatalog(BioCatalogTab.MOBILE, page)
        val deckCatalog = BioCatalog(BioCatalogTab.DECK, page)
        assertEquals(pc, pcCatalog.results(BioQuery(" 白墨 ", "超弦体", "防御", 3)).single().item)
        assertTrue(pcCatalog.results(BioQuery(rarity = 2)).isEmpty())
        assertEquals(mobile, mobileCatalog.results(BioQuery(" hp ")).single().item)
        assertTrue(mobileCatalog.results(BioQuery("白墨")).isEmpty())
        assertEquals(listOf("全部分类", "进攻"), mobileCatalog.categories)
        assertEquals(listOf("全部卡组", "晶源体"), deckCatalog.factions)
        for (term in listOf("作者", "盗取", "推荐", "说明")) {
            assertEquals(deck, deckCatalog.results(BioQuery(term)).single().item)
        }
    }

    @Test fun emptyDeckListStillAllowsComposingWhenSourceLoaded() {
        val loaded = page.copy(decks = emptyList(), loadedTab = BioCatalogTab.DECK)
        assertFalse(loaded.isUnavailable(BioCatalogTab.DECK))
        assertTrue(loaded.isUnavailable(BioCatalogTab.PC))
        assertTrue(loaded.copy(deckWikiUrl = "").isUnavailable(BioCatalogTab.DECK))
        assertFalse(BioCatalog(BioCatalogTab.DECK, loaded).canFilter)
    }

    @Test fun queryRestoresWithAndWithoutFilters() {
        val full = BioQuery("护盾", "晶源体", "进攻", 2)
        assertEquals(BioQuery(keyword = "护盾"), full.resetFilters())
        assertTrue(full.resetFilters().active)
        assertFalse(full.resetFilters().filtered)
        with(BioQuery.Saver) {
            for (query in listOf(full, full.resetFilters(), BioQuery(), BioQuery(faction = "超弦体"))) {
                assertEquals(query, restore(assertNotNull(SaverScope { true }.save(query))))
            }
        }
    }
}
