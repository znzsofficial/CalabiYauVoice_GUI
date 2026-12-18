package com.nekolaska.calabiyau.core.i18n

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import com.nekolaska.calabiyau.CalabiYauApplication
import data.SharedJson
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

internal class Glossary(terms: List<GameTerm>, private val builds: Map<String, String> = emptyMap()) {
    private val byName = buildMap {
        for (term in terms) {
            put(term.zh, term)
            for (alias in term.aliases) put(alias, term)
        }
    }
    private val agents = terms.filter { it.kind == "character" }.associateBy { normalize(it.en) }

    // Translate only a complete agent name. Never rewrite file names or free-text searches.
    fun agentQuery(query: String): String = agents[normalize(query)]?.zh ?: query

    private val rankingNames = buildMap {
        for (term in terms) put(normalize(term.en), term.rankingName)
        for ([source, label] in builds) put(normalize(label), source)
    }
    private fun normalize(value: String) = value.lowercase().filterNot { it.isWhitespace() || it in "-_" }

    fun english(name: String) = byName[name]?.en
    fun matches(name: String, query: String): Boolean {
        if (name.contains(query, ignoreCase = true)) return true
        val normalized = normalize(query)
        return normalized.isNotEmpty() && english(name)?.let { normalize(it).contains(normalized) } == true
    }
    fun buildName(state: String) = formatWeaponState(state).split(" + ").joinToString(" + ") { builds[it] ?: it }
    fun rankingQuery(input: String) = rankingNames[normalize(input)] ?: input
}

private inline fun <reified T> CalabiYauApplication.readTerms(file: String): T =
    assets.open(file).bufferedReader().use { SharedJson.decodeFromString<T>(it.readText()) }

// Match the exact source text so new Wiki values never show an old translation.
private val weaponNotes by lazy {
    CalabiYauApplication.instanceOrNull?.readTerms<Map<String, String>>("weapon-notes.json").orEmpty()
}

@Composable
internal fun weaponNote(source: String): String =
    if (LocalConfiguration.current.locales[0].language == "en") weaponNotes[source] ?: source else source

internal val gameTerms by lazy {
    val app = CalabiYauApplication.instanceOrNull
    val terms = app?.readTerms<List<GameTerm>>("glossary.json")
    val builds = app?.readTerms<Map<String, String>>("builds.json")
    Glossary(terms.orEmpty(), builds.orEmpty())
}

private val descriptors by lazy {
    CalabiYauApplication.instanceOrNull?.readTerms<Map<String, String>>("labels.json").orEmpty()
}

@Composable
internal fun gameName(source: String): String =
    if (LocalConfiguration.current.locales[0].language == "en") gameTerms.english(source) ?: descriptors[source] ?: source else source

@Composable
internal fun weaponBuild(state: String): String =
    if (LocalConfiguration.current.locales[0].language == "en") gameTerms.buildName(state) else formatWeaponState(state)
