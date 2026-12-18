package com.nekolaska.calabiyau.core.i18n

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import com.nekolaska.calabiyau.CalabiYauApplication
import data.SharedJson
import data.formatWeaponState

@Composable
internal fun isEnglishUi(): Boolean = LocalConfiguration.current.locales[0].language == "en"

private inline fun <reified T> CalabiYauApplication.readTerms(file: String): T =
    assets.open(file).bufferedReader().use { SharedJson.decodeFromString<T>(it.readText()) }

// Match the exact source text so new Wiki values never show an old translation.
private val weaponNotes by lazy {
    CalabiYauApplication.instanceOrNull?.readTerms<Map<String, String>>("weapon-notes.json").orEmpty()
}

@Composable
internal fun weaponNote(source: String): String =
    if (isEnglishUi()) weaponNotes[source] ?: source else source

internal val gameTerms by lazy {
    val app = CalabiYauApplication.instanceOrNull
    val terms = app?.readTerms<List<GameTerm>>("glossary.json")
    val builds = app?.readTerms<Map<String, String>>("builds.json")
    Glossary(terms.orEmpty(), builds.orEmpty(), descriptors)
}

private val descriptors by lazy {
    CalabiYauApplication.instanceOrNull?.readTerms<Map<String, String>>("labels.json").orEmpty()
}

@Composable
internal fun gameName(source: String): String =
    if (isEnglishUi()) gameTerms.english(source) ?: source else source

@Composable
internal fun weaponBuild(state: String): String =
    if (isEnglishUi()) gameTerms.buildName(state) else formatWeaponState(state)
