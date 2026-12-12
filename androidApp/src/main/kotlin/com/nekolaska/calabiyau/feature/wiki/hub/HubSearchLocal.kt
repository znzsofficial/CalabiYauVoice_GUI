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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal fun skillSearchEntries(name: String, portrait: String?, skills: List<CharacterDetailApi.SkillInfo>) =
    skills.filter { it.name.isNotBlank() }.map { skill ->
        val route = WikiRoute.CharDetail(name, portrait)
        HubSearchEntry(
            "skill:$name:${skill.slot}:${skill.name}", skill.name, "技能 · $name · ${skill.slot}",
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
        listOf("活动", activity.startTime).filter(String::isNotBlank).joinToString(" · "),
        emptyList(), Icons.Outlined.Event, WikiRoute.Activities, SearchEntryKind.Local,
        selection = HubSearchSelection(WikiRoute.Activities, key, activity)
    )
}

internal fun lootSearchEntries(entries: List<ExtractionEntry>): List<HubSearchEntry> {
    val route = WikiRoute.ExtractionCatalog(ExtractionCatalogKind.LOOT)
    return entries.filter { it.name.isNotBlank() && it.id.isNotBlank() }.map { item ->
        HubSearchEntry(
            "loot:${item.id}", item.name, "弦溯物资 · ${item.category}", emptyList(), Icons.Outlined.Inventory2,
            route, SearchEntryKind.Local, selection = HubSearchSelection(route, item.id)
        )
    }
}

internal fun decorationSearchEntries(page: String, sections: List<DecorationSection>): List<HubSearchEntry> {
    val route = nativeWikiRoute(page) ?: return emptyList()
    return decorationGroups(sections).flatMap { group ->
        group.entries.filter { it.item.name.isNotBlank() }.map { entry ->
            HubSearchEntry(
                "decoration:$page:${entry.key}", entry.item.name,
                listOf("装饰", page, group.title).filter(String::isNotBlank).distinct().joinToString(" · "),
                emptyList(), Icons.Outlined.Palette, route, SearchEntryKind.Local,
                selection = HubSearchSelection(route, entry.key)
            )
        }
    }
}

internal data class LocalSearchIndex(val entries: List<HubSearchEntry> = emptyList(), val loading: Boolean = false)

/** Build only for this open search. Each cache-only API validates its own old payloads independently. */
@Composable
internal fun rememberLocalSearchEntries(factions: List<FactionData>, generation: Long): LocalSearchIndex {
    val characters = remember(factions) { factions.flatMap { it.characters }.distinctBy { it.name } }
    var skills by remember(generation, characters) { mutableStateOf<List<HubSearchEntry>?>(null) }
    var catalogs by remember(generation) { mutableStateOf<List<HubSearchEntry>?>(null) }
    var decorations by remember(generation) { mutableStateOf<List<HubSearchEntry>?>(null) }
    LaunchedEffect(generation, characters) {
        skills = withContext(Dispatchers.IO) {
            characters.flatMap { character ->
                val loader = CharacterDetailApi.loader
                val detail = loader.cachedArticle(character.name)?.detail ?: when (val result = loader.article(character.name, cacheOnly = true)) {
                    is ApiResult.Success -> result.value.detail
                    is ApiResult.Error -> null
                }
                skillSearchEntries(character.name, character.portraitUrl ?: character.imageUrl, detail?.skills.orEmpty())
            }
        }
    }
    LaunchedEffect(generation) {
        catalogs = withContext(Dispatchers.IO) {
            buildList {
                val activities = ActivityApi.fetch(cacheOnly = true)
                if (activities is ApiResult.Success) addAll(activitySearchEntries(activities.value))
                val loot = ExtractionCatalogApi.fetch(ExtractionCatalogKind.LOOT, cacheOnly = true)
                if (loot is ApiResult.Success) addAll(lootSearchEntries(loot.value))
            }
        }
        decorations = withContext(Dispatchers.IO) {
            buildList {
                for ((page) in DecorationCatalogs.policies) {
                    if (nativeWikiRoute(page) == null) continue
                    val result = PlayerDecorationApi.fetchDecoration(page, cacheOnly = true)
                    if (result is ApiResult.Success) addAll(decorationSearchEntries(page, result.value))
                }
            }
        }
    }
    return remember(skills, catalogs, decorations) {
        LocalSearchIndex(skills.orEmpty() + catalogs.orEmpty() + decorations.orEmpty(),
            loading = skills == null || catalogs == null || decorations == null)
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
