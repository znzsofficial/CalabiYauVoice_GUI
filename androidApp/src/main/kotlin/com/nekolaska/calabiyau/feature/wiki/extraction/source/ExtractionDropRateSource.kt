package com.nekolaska.calabiyau.feature.wiki.extraction.source

import com.nekolaska.calabiyau.core.cache.OfflineCache
import com.nekolaska.calabiyau.feature.wiki.extraction.model.DropDifficulty
import com.nekolaska.calabiyau.feature.wiki.extraction.model.DropRateShard
import java.security.MessageDigest
import util.buildWikiUrl

internal data class DropRatePage(val title: String, val cacheKey: String)

internal fun dropRateIndexPage(difficulty: DropDifficulty): DropRatePage {
    val title = "MediaWiki:弦溯战线${difficulty.ratePrefix}反向索引.json"
    return DropRatePage(title, difficulty.pageCacheKey(title))
}

internal fun dropRateShardTitle(number: Int, difficulty: DropDifficulty) =
    "MediaWiki:弦溯战线${difficulty.ratePrefix}反向-$number.json"

/** Different index assignments must not overwrite the file referenced by the last verified binding. */
internal fun DropRateShard.page(difficulty: DropDifficulty): DropRatePage {
    val identity = names.sorted().joinToString("") { "${it.length}:$it" }
    val hash = MessageDigest.getInstance("SHA-256").digest(identity.toByteArray()).joinToString("") { "%02x".format(it) }
    return DropRatePage(dropRateShardTitle(number, difficulty), difficulty.pageCacheKey("shard:$number:$hash"))
}

// The 基点 titles were reused upstream. Its pages and verified bindings need new disk keys.
private fun DropDifficulty.pageCacheKey(page: String) =
    if (isLegacy) "extraction_drop_rate_v1:$page" else "extraction_drop_rate_v2:$key:$page"

internal fun dropRateBindingKey(difficulty: DropDifficulty) =
    if (difficulty.isLegacy) "extraction_drop_rate_verified_v1" else "extraction_drop_rate_verified_v2:${difficulty.key}"

internal interface DropRateDirectory {
    suspend fun readBindings(key: String): String?
    /** Reserve before fetching either dependency, so clearing the cache revokes a pending publication. */
    suspend fun reserveBindings(key: String): suspend (String) -> Unit
}

/** Keep the raw, title-checked revisions responses separate from the container HTML. */
internal object ExtractionDropRateSource : DropRateDirectory {
    private val type = OfflineCache.Type.ITEMS

    override suspend fun readBindings(key: String) = OfflineCache.getEntry(type, key)?.content
    override suspend fun reserveBindings(key: String): suspend (String) -> Unit {
        val ticket = OfflineCache.captureWrite(type, key)
        return { OfflineCache.put(ticket, it) }
    }

    suspend fun read(
        page: DropRatePage, cacheOnly: Boolean, force: Boolean, valid: (String) -> Boolean
    ): OfflineCache.CacheResult? {
        val key = page.cacheKey
        if (cacheOnly) return OfflineCache.getEntry(type, key)?.let { OfflineCache.CacheResult(it.content, true, it.ageMs) }
        return OfflineCache.fetchWithCache(type, key, force, validatePayload = valid) {
            ExtractionCatalogRemoteSource.get(buildWikiUrl("https://wiki.biligame.com/klbq/api.php",
                "action" to "query", "format" to "json", "formatversion" to "2", "prop" to "revisions",
                "rvslots" to "main", "rvprop" to "content", "titles" to page.title))
        }
    }
}
