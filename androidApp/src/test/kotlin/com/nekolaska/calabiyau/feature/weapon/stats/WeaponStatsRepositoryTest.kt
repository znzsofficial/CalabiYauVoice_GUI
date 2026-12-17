package com.nekolaska.calabiyau.feature.weapon.stats

import com.nekolaska.calabiyau.core.cache.OfflineCache
import com.nekolaska.calabiyau.core.network.NetworkMonitor.Route
import data.WeaponStats
import java.io.File
import java.io.IOException
import kotlin.test.*
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*

class WeaponStatsRepositoryTest {
    private val source = Json.parseToJsonElement(File("../downloadPage/public/data/weapons/weapons-v1.json").readText()).jsonObject
    private val revision = source.getValue("revision").jsonPrimitive.int
    private val stale = OfflineCache.LIST_FRESH_MS
    private fun version(number: Int) = JsonObject(source + ("revision" to JsonPrimitive(number))).toString()
    private fun disk(number: Int, age: Long = stale) = OfflineCache.CacheResult(version(number), true, age)

    @Test fun rollbackAndIncompleteUpdatesCannotReplaceTheDiskCopy() = runBlocking<Unit> {
        val newest = disk(revision + 3)
        val missingRow = JsonArray(source.getValue("rows").jsonArray.dropLast(1))
        val truncated = JsonObject(source + mapOf("revision" to JsonPrimitive(revision+4), "rows" to missingRow)).toString()
        for (body in listOf(version(revision + 2), truncated, "{}", "not json", null)) {
            val selected = WeaponStatsRepository.select(revision, Route.VALIDATED, newest, { body }) { fail("invalid publication") }
            assertEquals(newest, selected)
        }
        assertFailsWith<IllegalArgumentException> { WeaponStats.parse(truncated) }
    }

    @Test fun freshnessAndOfflineReadsDoNotRequestUpdates() = runBlocking<Unit> {
        for ((route, age) in listOf(Route.VALIDATED to stale-1, Route.NONE to stale, Route.UNVALIDATED to stale)) {
            val cached = disk(revision, age)
            val result = WeaponStatsRepository.select(revision, route, cached, { fail("unexpected request") }) { fail() }
            assertEquals(cached.payload, result?.payload)
        }
        assertNull(WeaponStatsRepository.select(revision, Route.NONE, disk(revision-1), { fail() }) { fail() })
        assertNotEquals(OfflineCache.Type.WEAPON_STATS.dir, OfflineCache.Type.WEAPON_LIST.dir)
    }

    @Test fun onlyValidUpdatesArePublishedAndIoFailureKeepsCurrentData() = runBlocking<Unit> {
        val published = mutableListOf<String>()
        val remote = version(revision + 1)
        val current = disk(revision)
        val selected = WeaponStatsRepository.select(revision, Route.VALIDATED, current, { remote }) { published.add(it) }
        assertEquals(remote, selected?.payload)
        assertEquals(current, WeaponStatsRepository.select(revision, Route.VALIDATED, current,
            { throw IOException("offline") }) { published.add(it) })
        assertEquals(listOf(remote), published)
    }
}
