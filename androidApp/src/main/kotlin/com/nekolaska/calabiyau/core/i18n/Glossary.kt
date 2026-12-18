package com.nekolaska.calabiyau.core.i18n

import data.WeaponStat
import data.formatWeaponState
import kotlinx.serialization.Serializable

@Serializable
internal data class GameTerm(
    val kind: String,
    val zh: String,
    val en: String,
    val aliases: List<String> = emptyList(),
    val rankingName: String = zh,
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
    private val agents = terms.filter { it.kind == "character" }.associateBy { normalize(it.en) }

    // Translate only a complete agent name. Never rewrite file names or free-text searches.
    fun agentQuery(query: String): String = agents[normalize(query)]?.zh ?: query

    private val rankingNames = terms.associate { normalize(it.en) to it.rankingName }
    private fun normalize(value: String) = value.lowercase().filterNot { it.isWhitespace() || it in "-_" }

    fun english(name: String) = byName[name]?.en ?: descriptors[name]
    fun matches(name: String, query: String): Boolean {
        if (name.contains(query, ignoreCase = true)) return true
        val normalized = normalize(query)
        return normalized.isNotEmpty() && english(name)?.let { normalize(it).contains(normalized) } == true
    }
    fun buildName(state: String) = formatWeaponState(state).split(" + ").joinToString(" + ") { builds[it] ?: it }
    fun rankingQuery(input: String) = byName[input.trim()]?.rankingName ?: rankingNames[normalize(input)] ?: input

    // Keep source keys intact: the same predicate drives ranking, comparison and range suggestions.
    fun weaponMatcher(input: String): (WeaponStat) -> Boolean {
        val term = normalize(input)
        val source = byName[input.trim()]?.rankingName ?: rankingNames[term]
        return { row ->
            when {
                row.matches(input) -> true
                source != null -> row.name == source
                term.isEmpty() -> false
                english(row.name)?.let { normalize(it).contains(term) } == true -> true
                else -> normalize(buildName(row.state)).contains(term)
            }
        }
    }
}
