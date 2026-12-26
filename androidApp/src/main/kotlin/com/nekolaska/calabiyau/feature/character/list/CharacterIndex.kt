package com.nekolaska.calabiyau.feature.character.list

import com.nekolaska.calabiyau.feature.character.list.CharacterListApi.CharacterInfo
import com.nekolaska.calabiyau.feature.character.list.CharacterListApi.FactionData

/** Keep the displayed roster authoritative. Only filter keys can refer to a bundled alias or absent card. */
internal class CharacterIndex(val factions: List<FactionData>) {
    data class Entry(val faction: String, val info: CharacterInfo)

    val byName = factions.flatMap { group -> group.characters.map { Entry(group.faction, it) } }
        .associateBy { it.info.name }

    private val aliases = (byName.keys + BundledCharacters.factions.flatMap { group -> group.characters.map { it.name } })
        .flatMap { name ->
            val full = name.replace('・', '·')
            listOfNotNull(normalize(full), normalize(full.substringBefore('·')).takeIf { it.length >= 2 })
                .distinct().map { it to name }
        }.groupBy({ it.first }, { it.second })

    fun selectorName(name: String): String {
        if (name in byName || name in bundled.byName) return name
        return aliases[normalize(name)]?.singleOrNull() ?: name
    }

    private fun normalize(name: String) = name.filterNot { it.isWhitespace() || it == '·' || it == '・' }

    companion object {
        val bundled = CharacterIndex(BundledCharacters.factions)
    }
}
