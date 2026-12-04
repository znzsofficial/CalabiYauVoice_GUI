package com.nekolaska.calabiyau.feature.wiki.extraction.model

enum class DropDifficulty(
    val label: String,
    internal val key: String,
    internal val ratePrefix: String,
    internal val exclusiveLabel: String? = null
) {
    BASE("基点", "base", "掉落"),
    RISE("升变", "rise", "升变", "升变新增"),
    PEAK("危峰", "peak", "危峰", "危峰专属"),
    LEGACY("旧版缓存", "legacy", "掉落");

    internal val isLegacy get() = this == LEGACY
    internal val catalogPage get() = page("掉落图鉴")
    internal val containersPage get() = page("掉落表格")

    private fun page(name: String): String = "$EXTRACTION_MODE_PAGE/$name" + if (isLegacy) "" else "($label)"

    // IDs from different difficulty tables can have the same numeric part.
    internal fun containerId(raw: String) = if (isLegacy) raw else "$key:$raw"

    internal companion object {
        val current = listOf(BASE, RISE, PEAK)
    }
}
