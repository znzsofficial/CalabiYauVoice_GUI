package com.nekolaska.calabiyau.feature.weapon.stats

import android.content.Context
import com.nekolaska.calabiyau.core.cache.fetchValidatedCachePayload
import com.nekolaska.calabiyau.core.network.NetworkMonitor
import java.io.IOException
import com.nekolaska.calabiyau.core.cache.OfflineCache
import com.nekolaska.calabiyau.core.i18n.gameTerms
import data.WeaponStats
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import util.awaitResponseText

internal object WeaponStatsRepository {
    private const val FILE = "weapons-v1.json"
    private val client by lazy { OkHttpClient.Builder().followRedirects(false).build() }

    private val type = OfflineCache.Type.WEAPON_STATS

    private suspend fun disk() = OfflineCache.getEntry(type, FILE)?.let {
        OfflineCache.CacheResult(it.content, true, it.ageMs)
    }

    suspend fun local(context: Context): WeaponStats = withContext(Dispatchers.IO) {
        val bundled = context.assets.open(FILE).bufferedReader().use { WeaponStats.parse(it.readText()) }
        disk()?.let { decode(it.payload, bundled) } ?: bundled
    }

    suspend fun updated(current: WeaponStats): WeaponStats? = withContext(Dispatchers.IO) {
        val result = OfflineCache.fetchWithPolicy(type, FILE, false, { decode(it, current) != null }) { ticket ->
            // Read under the key lock: another requester may have published since local() returned.
            select(current, OfflineCache.defaultRoute(), disk(), ::download) {
                OfflineCache.put(ticket, it)
            }
        }
        result?.let { decode(it.payload, current) }
    }

    private fun parse(body: String): WeaponStats? = try {
        WeaponStats.parse(body).also(gameTerms::validateRanking)
    } catch (_: IllegalArgumentException) {
        null
    }

    private fun WeaponStats.canReplace(minimum: WeaponStats): Boolean {
        if (revision < minimum.revision) return false
        if (!minimum.hasRanking) return true
        val names = ranking.weapons.map { it.zh }.toSet()
        return hasRanking && minimum.ranking.weapons.all { it.zh in names }
    }

    internal fun decode(body: String, minimum: WeaponStats) = parse(body)?.takeIf { it.canReplace(minimum) }

    internal suspend fun select(
        minimum: WeaponStats, route: NetworkMonitor.Route, cached: OfflineCache.CacheResult?,
        network: suspend () -> String?, publish: suspend (String) -> Unit
    ): OfflineCache.CacheResult? {
        val diskTable = cached?.let { parse(it.payload) }
        // Upgrading the app does not expire a recent check of the same Wiki revision.
        if (cached != null && diskTable != null && !diskTable.hasRanking && minimum.hasRanking && diskTable.revision == minimum.revision &&
            (cached.ageMs in 0L until OfflineCache.LIST_FRESH_MS || !route.networkFirst(false))) return null
        val diskVersion = diskTable?.takeIf { it.canReplace(minimum) }
        val floor = diskVersion ?: minimum
        return fetchValidatedCachePayload(
            online = route.networkFirst(false),
            tryNetworkOnMiss = route == NetworkMonitor.Route.UNVALIDATED,
            preferRecentList = true,
            read = { cached?.takeIf { diskVersion != null } },
            network = { try { network() } catch (_: IOException) { null } },
            validate = { body -> (body == cached?.payload && diskVersion != null) || decode(body, floor) != null },
            publish = publish
        )
    }

    private suspend fun download(): String? {
        val request = Request.Builder().url("https://wiki.nekolaska.vip/data/weapons/$FILE").build()
        val response = client.newCall(request).awaitResponseText(maxBodyBytes = 512 * 1024)
        return response.body.takeIf { response.isSuccessful }
    }
}
