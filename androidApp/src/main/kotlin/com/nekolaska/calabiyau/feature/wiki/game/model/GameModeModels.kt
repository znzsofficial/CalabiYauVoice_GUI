package com.nekolaska.calabiyau.feature.wiki.game.model

import com.nekolaska.calabiyau.feature.wiki.extraction.model.extractionArticleUrl

internal fun modeArticleTitle(name: String) = "战斗模式/$name"

internal object MobileGameModes {
    const val PAGE_NAME = "战斗模式移动端"
    val overviewUrl = extractionArticleUrl(PAGE_NAME)
    val SOLO = modeEntry("个人乱斗")
    val QIUQIU = modeEntry("丘丘大作战")

    private fun modeEntry(name: String) = ModeEntry(name, modeArticleTitle(name))
}

data class ModeEntry(val displayName: String, val pageName: String) {
    val mobileOnly: Boolean get() = pageName == MobileGameModes.SOLO.pageName || pageName == MobileGameModes.QIUQIU.pageName
    internal val articleUrl: String get() = extractionArticleUrl(pageName)
}

data class GameModeDetail(
    val name: String,
    val summary: String,
    val winCondition: String,
    val settings: String,
    val maps: List<String>,
    val wikiUrl: String,
    val chapters: List<FieldGuideChapter> = emptyList(),
    val tutorial: String = "",
    val mobileOnly: Boolean = false
)

internal data class MobileGameModesPage(val chapters: List<FieldGuideChapter> = emptyList())
