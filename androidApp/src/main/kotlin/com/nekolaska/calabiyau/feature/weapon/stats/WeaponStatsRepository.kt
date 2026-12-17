package com.nekolaska.calabiyau.feature.weapon.stats

import android.content.Context
import com.nekolaska.calabiyau.core.cache.fetchValidatedCachePayload
import com.nekolaska.calabiyau.core.network.NetworkMonitor
import java.io.IOException
import com.nekolaska.calabiyau.core.cache.OfflineCache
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
        disk()?.let { decode(it.payload, bundled.revision) } ?: bundled
    }

    suspend fun updated(current: WeaponStats): WeaponStats? = withContext(Dispatchers.IO) {
        val result = OfflineCache.fetchWithPolicy(type, FILE, false, { decode(it, current.revision) != null }) { ticket ->
            // Read under the key lock: another requester may have published since local() returned.
            select(current.revision, OfflineCache.defaultRoute(), disk(), ::download) {
                OfflineCache.put(ticket, it)
            }
        }
        result?.let { decode(it.payload, current.revision) }
    }

    private fun decode(body: String, minimum: Int): WeaponStats? = try {
        WeaponStats.parse(body).takeIf { it.revision >= minimum }
    } catch (_: IllegalArgumentException) {
        null
    }

    internal suspend fun select(
        minimum: Int, route: NetworkMonitor.Route, cached: OfflineCache.CacheResult?,
        network: suspend () -> String?, publish: suspend (String) -> Unit
    ): OfflineCache.CacheResult? {
        val diskVersion = cached?.let { decode(it.payload, minimum)?.revision }
        val floor = diskVersion ?: minimum
        return fetchValidatedCachePayload(
            online = route.networkFirst(false),
            tryNetworkOnMiss = route == NetworkMonitor.Route.UNVALIDATED,
            preferRecentList = true,
            read = { cached?.takeIf { diskVersion != null } },
            network = { try { network() } catch (_: IOException) { null } },
            validate = { body -> (body === cached?.payload && diskVersion != null) || decode(body, floor) != null },
            publish = publish
        )
    }

    private suspend fun download(): String? {
        val request = Request.Builder().url("https://wiki.nekolaska.vip/data/weapons/$FILE").build()
        val response = client.newCall(request).awaitResponseText(maxBodyBytes = 512 * 1024)
        return response.body.takeIf { response.isSuccessful }
    }
}
