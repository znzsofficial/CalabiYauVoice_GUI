package com.nekolaska.calabiyau.feature.character.list

import com.nekolaska.calabiyau.core.cache.OfflineCache
import com.nekolaska.calabiyau.core.wiki.ImageUrlBatch
import com.nekolaska.calabiyau.core.wiki.WikiEngine
import com.nekolaska.calabiyau.core.wiki.WikiImageUrls
import com.nekolaska.calabiyau.core.wiki.wikiListHtml
import com.nekolaska.calabiyau.feature.character.list.CharacterListApi.FactionData
import data.SharedJson
import data.WikiEngineCore
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.Serializable
import org.jsoup.Jsoup
import util.buildParseUrl

// Partial updates must not renew the age of every other portrait in the faction.
@Serializable
internal data class PortraitEntry(val url: String, val checkedAt: Long)

internal fun decodePortraits(entry: OfflineCache.CacheEntry?, now: Long = System.currentTimeMillis()): Map<String, PortraitEntry> {
    if (entry == null) return emptyMap()
    return runCatching { SharedJson.decodeFromString<Map<String, PortraitEntry>>(entry.content) }
        .recoverCatching {
            // Existing installations have a flat name → URL map with the file's timestamp.
            SharedJson.decodeFromString<Map<String, String>>(entry.content)
                .mapValues { PortraitEntry(it.value, now - entry.ageMs) }
        }.getOrDefault(emptyMap()).filterValues { it.url.startsWith("https://") || it.url.startsWith("http://") }
}

private const val SUFFIX = "-初始立绘.png"
private val portraitPattern = Regex("""^.+-[^|\]\n{}]+立绘\.(?:png|jpg|jpeg|webp)$""", RegexOption.IGNORE_CASE)

/** One supplemental imageinfo lookup across all loaded factions, chunked by WikiEngine at 50 names. */
internal suspend fun enrichPortraits(
    factions: List<FactionData>,
    forceRefresh: Boolean,
    read: suspend (String) -> Map<String, PortraitEntry>,
    publish: suspend (String, Map<String, PortraitEntry>) -> Unit,
    batch: suspend (List<String>) -> ImageUrlBatch = { WikiEngine.readImageUrls(it, forceRefresh = true) },
    page: suspend (String) -> String? = { WikiEngine.readImageMetadata(buildParseUrl(WikiEngineCore.API_BASE_URL, it, "text")) },
    now: () -> Long = System::currentTimeMillis
): List<FactionData> {
    val saved = factions.associate { it.faction to read(it.faction) }
    val started = now()
    val requests = factions.associate { group ->
        val previous = saved.getValue(group.faction)
        val names = if (group.offlineAgeMs != null || group.loadError != null) emptyList() else
            group.characters.map { it.name }.filter { name ->
                val old = previous[name]
                forceRefresh || old == null || started - old.checkedAt !in 0L until OfflineCache.LIST_FRESH_MS
            }
        group.faction to names
    }
    val names = requests.values.flatten().distinct()
    val updates = mutableMapOf<String, PortraitEntry>()
    if (names.isNotEmpty()) {
        try {
            val result = batch(names.map { it + SUFFIX })
            for (name in names) {
                result.urls[name + SUFFIX]?.let { updates[name] = PortraitEntry(it, now()) }
            }
            // Only a completed listing can identify exceptional file names. Stop on the first failed page.
            val missing = names.filterNot(updates::containsKey)
            if (result.complete && missing.size <= 8) {
                for (name in missing) {
                    val html = wikiListHtml(page(name) ?: break) ?: break
                    val src = Jsoup.parse(html).select("img[src][alt]")
                        .firstOrNull { portraitPattern.matches(it.attr("alt").trim()) }?.attr("src")
                    WikiImageUrls.originalFromThumbnail(src)?.takeIf { it.isNotBlank() }
                        ?.let { updates[name] = PortraitEntry(it, now()) }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // A failed supplement must not discard a usable roster or a previously confirmed URL.
        }
    }
    return factions.map { group ->
        val previous = saved.getValue(group.faction)
        val additions = requests.getValue(group.faction).mapNotNull { name -> updates[name]?.let { name to it } }
        val portraits = previous + additions
        if (additions.isNotEmpty()) publish(group.faction, portraits)
        group.copy(
            characters = group.characters.map { it.copy(portraitUrl = portraits[it.name]?.url) },
            portraitsPending = additions.size < requests.getValue(group.faction).size
        )
    }
}
