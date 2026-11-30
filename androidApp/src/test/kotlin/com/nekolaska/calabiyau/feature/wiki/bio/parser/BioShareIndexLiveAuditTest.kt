package com.nekolaska.calabiyau.feature.wiki.bio.parser

import com.nekolaska.calabiyau.core.cache.OfflineCache
import com.nekolaska.calabiyau.feature.wiki.bio.api.BioDeckShareApi
import com.nekolaska.calabiyau.feature.wiki.bio.model.DeckCardOption
import data.ApiResult
import data.ErrorKind
import data.SharedJson
import java.io.File
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assume.assumeTrue
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class BioShareIndexLiveAuditTest {
    @Test fun currentFullShareTableHasOneAuthoritativeStealIndex() = runBlocking {
        val path = System.getenv("WIKI_LIST_AUDIT_DIR")
        assumeTrue("Set WIKI_LIST_AUDIT_DIR for the November 14 full response", !path.isNullOrBlank())
        val file = File(requireNotNull(path), "deck-cards.json")
        assertTrue(file.isFile)
        val body = file.readText(Charsets.UTF_8)
        val response = SharedJson.parseToJsonElement(body).jsonObject
        val revision = response.getValue("query").jsonObject.getValue("pages").jsonObject.values.single()
            .jsonObject.getValue("revisions").jsonArray.single().jsonObject
        assertEquals("119471", revision.getValue("revid").jsonPrimitive.content)
        val factions = assertIs<ApiResult.Success<Map<String, List<DeckCardOption>>>>(
            BioDeckShareApi.loadIndex(true) { _, _, _, accept ->
                assertTrue(accept(body))
                OfflineCache.CacheResult(body, false, 0)
            }).value
        val all = factions.values.flatten()
        val card = factions.getValue("晶源体").single { it.cardId == "20351047" }
        assertEquals("盗取", card.name)
        assertEquals("卓越", card.quality)
        assertEquals(221, card.index)
        assertEquals(listOf(card), all.filter { it.index == 221 || it.cardId == card.cardId })
        val code = BioDeckShareParsers.publicationShareCode(listOf(card), "晶源体", false)
        assertEquals(listOf(card.cardId) to "晶源体", BioDeckShareCodecs.decodeShareCode(code,
            "晶源体", factions.getValue("晶源体").associate { it.index to it.cardId }))

        val content = revision.getValue("slots").jsonObject.getValue("main").jsonObject.getValue("*").jsonPrimitive
        val table = SharedJson.parseToJsonElement(content.content.trim()).jsonObject
        val crystal = table.getValue("晶源体").jsonArray
        val deleted = JsonObject(table + ("晶源体" to JsonArray(crystal.map { element ->
            val row = element.jsonObject
            if (row.getValue("cardid").jsonPrimitive.content == card.cardId) JsonObject(row - "index") else row
        })))
        val missingIndex = """{"query":{"pages":{"33014":{"title":"MediaWiki:ZombieCardList.json",
            "revisions":[{"slots":{"main":{"*":${JsonPrimitive(deleted.toString())}}}}]}}}}"""
        val error = assertIs<ApiResult.Error>(BioDeckShareApi.loadIndex(true) { _, _, _, accept ->
            missingIndex.takeIf(accept)?.let { OfflineCache.CacheResult(it, false, 0) }
        })
        assertEquals(ErrorKind.PARSE, error.kind)
    }
}
