package com.nekolaska.calabiyau.feature.weapon.detail.parser

import org.jsoup.nodes.Document

/** Embedded articles may have unrelated tables. A separate, shared cooldown page must be complete. */
internal fun parseCooldownTable(document: Document, weaponName: String): Map<String, Int> =
    cooldownsByItem(document, requireComplete = false)?.get(weaponName).orEmpty()

internal fun cooldownsByItem(document: Document, requireComplete: Boolean = true): Map<String, Map<String, Int>>? {
    val result = mutableMapOf<String, MutableMap<String, Int>>()
    document.select("table.klbqtable").forEach { table ->
        val modeName = table.selectFirst("caption")?.text()?.trim().orEmpty()
        val rows = table.select("tr").drop(1)
        if (requireComplete && (modeName.isBlank() || rows.isEmpty())) return null
        if (modeName.isBlank()) return@forEach

        for (row in rows) {
            val cells = row.select("> th, > td")
            val item = cells.getOrNull(0)?.text()?.trim().orEmpty()
            val seconds = cells.getOrNull(1)?.text()?.trim()?.toIntOrNull()
            if (item.isEmpty() || seconds == null || seconds < 0) {
                if (requireComplete) return null
                continue
            }
            val original = result.getOrPut(item) { mutableMapOf() }.put(modeName, seconds)
            if (requireComplete && original != null && original != seconds) return null
        }
    }
    return result.takeIf { it.isNotEmpty() }
}
