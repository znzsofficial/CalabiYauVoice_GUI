package com.nekolaska.calabiyau.feature.wiki.achievement.source

import com.nekolaska.calabiyau.core.cache.OfflineCache
import com.nekolaska.calabiyau.feature.wiki.ReadableWikiArticle
import com.nekolaska.calabiyau.feature.wiki.achievement.model.ACHIEVEMENT_PAGE_NAME
import com.nekolaska.calabiyau.feature.wiki.achievement.parser.AchievementParsers

internal object AchievementRemoteSource {
    val article = ReadableWikiArticle(
        ACHIEVEMENT_PAGE_NAME, OfflineCache.Type.ACHIEVEMENTS, "achievement_page", prop = "text"
    ) { html, _ -> AchievementParsers.parseChecked(html) }
}
