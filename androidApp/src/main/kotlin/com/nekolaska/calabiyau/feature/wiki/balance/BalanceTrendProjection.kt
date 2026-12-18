package com.nekolaska.calabiyau.feature.wiki.balance

import com.nekolaska.calabiyau.feature.wiki.balance.model.*
import data.BalanceSeasons

/** One immutable view of the applied scope, shared by chart, picker and export. */
internal class BalanceTrendProjection(
    val seasons: List<FilterOption>,
    val results: Map<String, BalanceTrendSeason>,
    val showAttackers: Boolean,
    characters: Map<Int, CharacterMeta>,
    metric: BalanceMetric,
    savedSelection: BalanceTrendSelection,
    initialHeroId: Int? = null,
    unmatchedName: String? = null
) {
    val scoreAvailable = seasons.any { BalanceSeasons.supportsScore(it.code) }
    val chartMetric = if (metric == BalanceMetric.SCORE && !scoreAvailable) BalanceMetric.WIN_RATE else metric

    private val bySeason = seasons.map { season ->
        val data = results[season.code]?.data
        (if (showAttackers) data?.attackers else data?.defenders).orEmpty().associateBy { it.id }
    }
    private fun valuesFor(id: Int) = seasons.mapIndexed { index, season ->
        bySeason[index][id]?.valueFor(chartMetric, season.code)
    }

    val selection: BalanceTrendSelection
    val candidateNames: Map<Int, String>
    val unmatched = unmatchedName.takeIf { savedSelection.slots.isEmpty() }
    init {
        val names = buildMap {
            characters.forEach { [id, hero] ->
                if (id != 0 && hero.name.isNotBlank()) put(id, hero.name.trim())
            }
            bySeason.forEach { heroes ->
                heroes.values.forEach { hero ->
                    if (hero.id != 0 && !hero.isPlaceholder && hero.heroName.isNotBlank()) {
                        putIfAbsent(hero.id, hero.heroName.trim())
                    }
                }
            }
        }
        val available = buildMap {
            seasons.indices.reversed().forEach { index ->
                bySeason[index].values.forEach { hero ->
                    if (hero.valueFor(chartMetric, seasons[index].code) != null) {
                        names[hero.id]?.let { put(hero.id, it) }
                    }
                }
            }
        }
        val defaultId = if (unmatchedName != null) null else initialHeroId ?: available.keys.firstOrNull()
        selection = savedSelection.withDefault(defaultId?.let { id -> names[id]?.let { BalanceTrendHero(id, it) } })
        candidateNames = selection.candidateNames(available + names)
    }
    val heroes = selection.slots.filterNotNull()
    val selectionCleared = selection.slots.isNotEmpty() && heroes.isEmpty()
    val awaitingResults = seasons.any { it.code !in results }
    val readings = heroes.associate { it.id to valuesFor(it.id) }
    val scale = readings.values.flatten().filterNotNull().takeIf { it.isNotEmpty() }
        ?.let { BalanceTrendScale.fromValues(it, chartMetric.displayStep) }

    fun export(scope: BalanceCsvScope): BalanceExport? {
        if (scope.attack != showAttackers || awaitingResults || scale == null) return null
        return scope.trendExport(seasons, results, heroes)
    }
}
