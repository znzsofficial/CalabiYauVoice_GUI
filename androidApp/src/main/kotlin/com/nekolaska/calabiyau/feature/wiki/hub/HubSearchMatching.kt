package com.nekolaska.calabiyau.feature.wiki.hub

import com.nekolaska.calabiyau.feature.weapon.list.WeaponListApi.WeaponCategory

internal data class GroupedSearchResults(
    val characters: List<HubSearchEntry> = emptyList(),
    val relatedWeapons: List<HubSearchEntry> = emptyList(),
    val maps: List<HubSearchEntry> = emptyList(),
    val entries: List<HubSearchEntry> = emptyList(),
) {
    // A directory and a map-mode filter can share a title. Prefer the exact directory.
    fun entryBeforeMaps(query: String): Boolean = entries.firstOrNull()?.title == query &&
        maps.any { it.kind == SearchEntryKind.MapMode && it.title == query }

    val isEmpty: Boolean get() = characters.isEmpty() && relatedWeapons.isEmpty() && maps.isEmpty() && entries.isEmpty()
}

internal fun buildGroupedSearchResults(
    query: String,
    dynamicEntries: List<HubSearchEntry>,
): GroupedSearchResults {
    if (query.isBlank()) return GroupedSearchResults()

    val normalized = normalizeSearchText(query)
    if (normalized.isEmpty()) return GroupedSearchResults()
    val characters = dynamicEntries
        .filter { it.kind == SearchEntryKind.Character }
        .rankedMatches(normalized)
        .take(4)
    val matchedCharacterNames = characters.map { normalizeSearchText(it.title) }.toSet()
    val weapons = dynamicEntries.filter { it.kind == SearchEntryKind.Weapon }
    val exactWeapons = weapons.filter { normalizeSearchText(it.title) == normalized || normalized in it.searchAliases }
        .sortedBy { normalizeSearchText(it.title) != normalized }
    val relatedWeapons = weapons
        .mapNotNull { weapon ->
            val userMatch = weapon.aliases
                .map(::normalizeSearchText)
                .any { alias ->
                    alias.isNotBlank() && (alias in matchedCharacterNames || aliasMatchesQuery(alias, normalized))
                }
            if (userMatch) weapon.weaponRelationScore(normalized) to weapon else null
        }
        .sortedBy { it.first }
        .map { it.second }
    val directWeapons = weapons
        .rankedMatches(normalized)
    val maps = dynamicEntries
        .filter { it.kind == SearchEntryKind.Map || it.kind == SearchEntryKind.MapMode }
        .rankedMatches(normalized)
        .take(5)
    return GroupedSearchResults(
        characters = characters,
        relatedWeapons = (exactWeapons + relatedWeapons + directWeapons).distinctBy { it.id }.take(5),
        maps = maps,
        entries = rankedHubEntries(normalized),
    )
}

internal fun matchingHubEntries(query: String): List<HubSearchEntry> = rankedHubEntries(normalizeSearchText(query))

private fun rankedHubEntries(normalized: String): List<HubSearchEntry> = hubSearchEntries.rankedMatches(normalized).take(4)

private fun List<HubSearchEntry>.rankedMatches(query: String): List<HubSearchEntry> {
    return mapNotNull { entry ->
        entry.matchScore(query)?.let { score -> score to entry }
    }
        .sortedBy { it.first }
        .map { it.second }
}

private fun aliasMatchesQuery(alias: String, q: String): Boolean =
    alias.startsWith(q) || (!isShortSearchQuery(q) && alias.contains(q))

private fun HubSearchEntry.weaponRelationScore(query: String): Int {
    val categoryScore = when (weaponCategory) {
        WeaponCategory.PRIMARY -> 0
        WeaponCategory.SECONDARY -> 10
        WeaponCategory.MELEE -> 20
        WeaponCategory.TACTICAL -> 30
        null -> 40
    }
    return categoryScore + (matchScore(query) ?: 25)
}

private fun HubSearchEntry.matchScore(q: String): Int? {
    if (q.isBlank()) return null
    val titleText = normalizeSearchText(title)
    val subtitleText = normalizeSearchText(subtitle)
    val keywordTexts = keywords.map(::normalizeSearchText).filter { it.isNotBlank() }
    val aliasTexts = aliases.map(::normalizeSearchText).filter { it.isNotBlank() }
    val isShortQuery = isShortSearchQuery(q)

    val baseScore = when {
        titleText == q -> 0
        q in searchAliases -> 5
        titleText.startsWith(q) -> 10
        kind == SearchEntryKind.Weapon && aliasTexts.any { it == q } -> 18
        titleText.contains(q) && kind != SearchEntryKind.Static -> 20
        keywordTexts.any { it == q && it.length >= 2 } -> 35
        !isShortQuery && aliasTexts.any { it.contains(q) } -> 40
        !isShortQuery && keywordTexts.any { it.startsWith(q) && it.length >= 2 } -> 50
        !isShortQuery && subtitleText.contains(q) && kind != SearchEntryKind.Static -> 70
        !isShortQuery && keywordTexts.any { it.contains(q) && it.length >= 3 } -> 80
        else -> return null
    }
    return baseScore + kind.sortOffset()
}

private fun isShortSearchQuery(query: String): Boolean {
    return query.length <= 1 || query.all { it.isLetterOrDigit() } && query.length <= 2
}

private fun SearchEntryKind.sortOffset(): Int = when (this) {
    SearchEntryKind.Character -> 0
    SearchEntryKind.Weapon -> 2
    SearchEntryKind.Map -> 4
    SearchEntryKind.MapMode -> 8
    SearchEntryKind.Local -> 0
    SearchEntryKind.Static -> 20
}

internal fun normalizeSearchText(value: String): String {
    return value.lowercase().filterNot { it.isWhitespace() || it in "·•・-_" }
}
