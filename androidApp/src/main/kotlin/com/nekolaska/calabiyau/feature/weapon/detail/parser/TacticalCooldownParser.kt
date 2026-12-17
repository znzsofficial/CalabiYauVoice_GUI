package com.nekolaska.calabiyau.feature.weapon.detail.parser

import org.jsoup.nodes.Document

/** The same table can be embedded in a tactical article or fetched separately for older pages. */
internal fun parseCooldownTable(document: Document, weaponName: String): Map<String, Int> {
    val result = mutableMapOf<String, Int>()
    document.select("table.klbqtable").forEach { table ->
        val modeName = table.selectFirst("caption")?.text()?.trim().orEmpty()
        if (modeName.isBlank()) return@forEach

        table.select("tr").drop(1).forEach { row ->
            val cells = row.select("> th, > td")
                .map { it.text().trim() }
                .filter { it.isNotBlank() }
            if (cells.size >= 2 && cells[0] == weaponName) {
                cells[1].toIntOrNull()?.let { result[modeName] = it }
            }
        }
    }
    return result
}
