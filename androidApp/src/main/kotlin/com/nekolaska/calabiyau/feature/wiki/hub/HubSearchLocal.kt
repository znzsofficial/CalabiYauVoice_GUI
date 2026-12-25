package com.nekolaska.calabiyau.feature.wiki.hub

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.nekolaska.calabiyau.core.cache.MemoryCacheRegistry
import com.nekolaska.calabiyau.core.cache.OfflineCache
import com.nekolaska.calabiyau.core.cache.OfflineCache.Type
import com.nekolaska.calabiyau.feature.character.detail.CharacterDetailApi
import com.nekolaska.calabiyau.feature.character.list.CharacterListApi.FactionData
import com.nekolaska.calabiyau.feature.wiki.activity.api.ActivityApi
import com.nekolaska.calabiyau.feature.wiki.activity.model.ACTIVITY_PAGE_URL
import com.nekolaska.calabiyau.feature.wiki.activity.model.ActivityEntry
import com.nekolaska.calabiyau.feature.wiki.decoration.api.PlayerDecorationApi
import com.nekolaska.calabiyau.feature.wiki.decoration.decorationGroups
import com.nekolaska.calabiyau.feature.wiki.decoration.model.DecorationCatalogs
import com.nekolaska.calabiyau.feature.wiki.decoration.model.DecorationSection
import com.nekolaska.calabiyau.feature.wiki.extraction.api.ExtractionCatalogApi
import com.nekolaska.calabiyau.feature.wiki.extraction.model.ExtractionCatalogKind
import com.nekolaska.calabiyau.feature.wiki.extraction.model.ExtractionEntry
import data.ApiResult
import data.ErrorKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext

internal fun skillSearchEntries(name: String, portrait: String?, skills: List<CharacterDetailApi.SkillInfo>) =
    skills.filter { it.name.isNotBlank() }.map { skill ->
        val route = WikiRoute.CharDetail(name, portrait)
        HubSearchEntry(
            "skill:$name:${skill.slot}:${skill.name}", skill.name, HubSubtitle.Skill(name, skill.slot),
            emptyList(), Icons.Outlined.AutoAwesome, route, SearchEntryKind.Local,
            selection = HubSearchSelection(route, "${skill.slot}:${skill.name}")
        )
    }

internal fun activitySearchEntries(entries: List<ActivityEntry>) = entries.mapNotNull { activity ->
    if (activity.title.isBlank() || (activity.detailPageTitle == null &&
            (activity.wikiUrl.isBlank() || activity.wikiUrl == ACTIVITY_PAGE_URL))) return@mapNotNull null
    val key = activity.detailPageTitle ?: activity.wikiUrl
    HubSearchEntry(
        "activity:$key:${activity.startTime}", activity.title,
        HubSubtitle.Activity(activity.startTime),
        emptyList(), Icons.Outlined.Event, WikiRoute.Activities, SearchEntryKind.Local,
        selection = HubSearchSelection(WikiRoute.Activities, key, activity)
    )
}

internal fun lootSearchEntries(entries: List<ExtractionEntry>): List<HubSearchEntry> {
    val route = WikiRoute.ExtractionCatalog(ExtractionCatalogKind.LOOT)
    return entries.filter { it.name.isNotBlank() && it.id.isNotBlank() }.map { item ->
        HubSearchEntry(
            "loot:${item.id}", item.name, HubSubtitle.Loot(item.category), emptyList(), Icons.Outlined.Inventory2,
            route, SearchEntryKind.Local,
            selection = HubSearchSelection(route, item.id)
        )
    }
}

internal fun decorationSearchEntries(page: String, sections: List<DecorationSection>): List<HubSearchEntry> {
    val route = nativeWikiRoute(page) ?: return emptyList()
    return decorationGroups(sections).flatMap { group ->
        group.entries.filter { it.item.name.isNotBlank() }.map { entry ->
            HubSearchEntry(
                "decoration:$page:${entry.key}", entry.item.name,
                HubSubtitle.Decoration(page, group.title),
                emptyList(), Icons.Outlined.Palette, route, SearchEntryKind.Local,
                selection = HubSearchSelection(route, entry.key)
            )
        }
    }
}

internal data class LocalSearchIndex(val entries: List<HubSearchEntry> = emptyList(), val loading: Boolean = false)

internal class LocalSearchRead {
    @Volatile var reusable = true
        private set

    suspend fun <T> read(load: suspend () -> ApiResult<T>): T? {
        val trace = OfflineCache.ReadTrace()
        val result = withContext(trace) { load() }
        return when (result) {
            is ApiResult.Success -> {
                if (trace.failed || result.isPartial || result.fallbackKind != null) reusable = false
                result.value
            }
            is ApiResult.Error -> {
                if (result.kind != ErrorKind.NETWORK || !trace.onlyMissing) reusable = false
                null
            }
        }
    }
}

private data class SliceKey(val generation: Long, val version: Long, val characters: List<Pair<String, String?>>)

private object HubLocalSearchCache {
    private val slices = mutableMapOf<Type, Pair<SliceKey, List<HubSearchEntry>>>()

    init {
        MemoryCacheRegistry.register("HubLocalSearchCache", ::clear)
    }

    @Synchronized private fun clear() = slices.clear()
    @Synchronized fun get(type: Type, key: SliceKey) = slices[type]?.takeIf { it.first == key }?.second
    @Synchronized fun put(type: Type, key: SliceKey, entries: List<HubSearchEntry>) {
        if (key.version == OfflineCache.diskContentVersion(type)) slices[type] = key to entries
    }
}

@Composable
private fun rememberSearchSlice(
    type: Type, generation: Long, characters: List<Pair<String, String?>> = emptyList(),
    load: suspend LocalSearchRead.() -> List<HubSearchEntry>
): List<HubSearchEntry>? {
    val key = SliceKey(generation, OfflineCache.diskContentVersion(type), characters)
    var entries by remember(type, key) { mutableStateOf(HubLocalSearchCache.get(type, key)) }
    LaunchedEffect(type, key) {
        if (entries != null) return@LaunchedEffect
        val read = LocalSearchRead()
        val loaded = withContext(Dispatchers.IO) { read.load() }
        if (read.reusable) HubLocalSearchCache.put(type, key, loaded)
        entries = loaded
    }
    return entries
}

@Composable
internal fun rememberLocalSearchEntries(factions: List<FactionData>, generation: Long): LocalSearchIndex {
    val characters = remember(factions) {
        factions.flatMap { it.characters }.distinctBy { it.name }.map { it.name to (it.portraitUrl ?: it.imageUrl) }
    }
    val skills = rememberSearchSlice(Type.CHARACTER_DETAIL, generation, characters) {
        val loader = CharacterDetailApi.loader
        characters.flatMap { (name, portrait) ->
            val article = loader.cachedArticle(name) ?: read { loader.article(name, cacheOnly = true) }
            skillSearchEntries(name, portrait, article?.detail?.skills.orEmpty())
        }
    }
    val activities = rememberSearchSlice(Type.ACTIVITIES, generation) {
        activitySearchEntries(read { ActivityApi.fetch(cacheOnly = true) }.orEmpty())
    }
    val loot = rememberSearchSlice(Type.ITEMS, generation) {
        lootSearchEntries(read { ExtractionCatalogApi.fetch(ExtractionCatalogKind.LOOT, cacheOnly = true) }.orEmpty())
    }
    val decorations = rememberSearchSlice(Type.DECORATIONS, generation) {
        coroutineScope {
            DecorationCatalogs.policies.mapNotNull { (page) ->
                if (nativeWikiRoute(page) == null) return@mapNotNull null
                async {
                    val sections = read { PlayerDecorationApi.fetchDecoration(page, cacheOnly = true) }
                    decorationSearchEntries(page, sections.orEmpty())
                }
            }.flatMap { it.await() }
        }
    }
    return remember(skills, activities, loot, decorations) {
        val slices = listOf(skills, activities, loot, decorations)
        LocalSearchIndex(slices.filterNotNull().flatten(), loading = null in slices)
    }
}

internal fun matchingLocalEntries(query: String, entries: List<HubSearchEntry>): List<HubSearchEntry> {
    val q = normalizeSearchText(query)
    if (q.isEmpty()) return emptyList()
    return entries.asSequence().filter { q in it.localTitle }
        .sortedBy { when {
            it.localTitle == q -> 0
            it.localTitle.startsWith(q) -> 1
            else -> 2
        } }
        .distinctBy { it.id }.take(6).toList()
}
