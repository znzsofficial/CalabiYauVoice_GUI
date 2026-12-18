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
    // Verified weapon row key, never an alias of the weapon itself.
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
    fun isRankedWeapon(name: String): Boolean {
        val term = entity(name) ?: return false
        return term.kind == "weapon" && !term.rankingTarget.isNullOrBlank()
    }

    fun rankingQuery(input: String) = entity(input)?.let { it.rankingTarget ?: it.rankingName } ?: input

    // Keep source keys intact: the same predicate drives ranking, comparison and range suggestions.
    fun weaponMatcher(input: String): (WeaponStat) -> Boolean {
        val term = normalize(input)
        val source = entity(input)?.let { it.rankingTarget ?: it.rankingName }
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
