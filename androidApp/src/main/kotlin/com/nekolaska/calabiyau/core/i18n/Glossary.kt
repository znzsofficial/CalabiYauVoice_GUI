package com.nekolaska.calabiyau.core.i18n

import data.WeaponStat
import data.WeaponStats
import data.formatWeaponState
import kotlinx.serialization.Serializable

@Serializable
internal data class GameTerm(
    val kind: String,
    val zh: String,
    val en: String,
    val aliases: List<String> = emptyList(),
    val rankingName: String = zh,
    // Frozen fallback for v1 snapshots without ranking metadata.
    val rankingTarget: String? = null,
)

internal class Glossary(
    terms: List<GameTerm>,
    private val builds: Map<String, String> = emptyMap(),
    private val descriptors: Map<String, String> = emptyMap(),
) {
    private val byName = buildMap {
        for (term in terms) {
            put(term.zh, term)
            put(term.rankingName, term)
            for (alias in term.aliases) put(alias, term)
        }
    }
    private val byEnglish = terms.associateBy { normalize(it.en) }

    // Translate only a complete agent name. Never rewrite file names or free-text searches.
    fun agentQuery(query: String): String = byEnglish[normalize(query)]?.takeIf { it.kind == "character" }?.zh ?: query

    private fun entity(input: String) = byName[input.trim()] ?: byEnglish[normalize(input)]
    private fun normalize(value: String) = value.lowercase().filterNot { it.isWhitespace() || it in "-_" }

    fun english(name: String) = byName[name]?.en ?: descriptors[name]
    fun matches(name: String, query: String): Boolean {
        val trimmed = query.trim()
        if (name.contains(trimmed, ignoreCase = true)) return true
        if (byName[trimmed]?.let { it == byName[name] } == true) return true
        val normalized = normalize(query)
        return normalized.isNotEmpty() && english(name)?.let { normalize(it).contains(normalized) } == true
    }
    fun buildName(state: String) = formatWeaponState(state).split(" + ").joinToString(" + ") { builds[it] ?: it }
    fun validateRanking(table: WeaponStats) {
        if (!table.hasRanking) return
        for (binding in table.ranking.weapons) {
            for (name in listOf(binding.zh, binding.en)) {
                entity(name)?.let { require(it.kind == "weapon" && it.zh == binding.zh) }
            }
        }
        require(byName.values.all { it.kind != "weapon" || table.weapon(it.zh)?.zh == it.zh })
    }

    private fun binding(table: WeaponStats, input: String): WeaponStats.Binding? {
        table.weapon(input)?.let { return it }
        val term = entity(input)?.takeIf { it.kind == "weapon" } ?: return null
        if (table.hasRanking) return table.weapon(term.zh)
        return WeaponStats.Binding(term.zh, term.en, term.rankingTarget?.takeIf { target -> table.rows.any { it.name == target } })
    }

    fun isRankedWeapon(table: WeaponStats, input: String) = binding(table, input)?.target != null

    fun isUnlistedWeapon(table: WeaponStats, input: String): Boolean {
        binding(table, input)?.let { return it.target == null }
        val agent = entity(input)?.takeIf { it.kind == "character" } ?: return false
        return table.rows.none { it.name == agent.rankingName }
    }

    fun rankingQuery(table: WeaponStats, input: String): String? {
        binding(table, input)?.let { return it.target }
        return entity(input)?.rankingName
    }

    // Keep source keys intact: the same predicate drives ranking, comparison and range suggestions.
    fun weaponMatcher(table: WeaponStats, input: String): (WeaponStat) -> Boolean {
        val term = normalize(input)
        val bound = binding(table, input)
        if (bound != null && bound.target == null) return { false }
        val source = bound?.target ?: entity(input)?.rankingName
        return { row ->
            when {
                source != null -> row.name == source
                row.matches(input) -> true
                term.isEmpty() -> false
                english(row.name)?.let { normalize(it).contains(term) } == true -> true
                else -> normalize(buildName(row.state)).contains(term)
            }
        }
    }
}
