package com.nekolaska.calabiyau.feature.wiki.playerlevel.source

import com.nekolaska.calabiyau.core.cache.OfflineCache
import com.nekolaska.calabiyau.feature.wiki.ReadableWikiArticle
import com.nekolaska.calabiyau.feature.wiki.playerlevel.model.PLAYER_LEVEL_PAGE_NAME
import com.nekolaska.calabiyau.feature.wiki.playerlevel.parser.PlayerLevelParsers

internal object PlayerLevelRemoteSource {
    val article = ReadableWikiArticle(
        PLAYER_LEVEL_PAGE_NAME, OfflineCache.Type.PLAYER_LEVELS, "player_level_page_v2", prop = "wikitext|text"
    ) { html, wikitext -> PlayerLevelParsers.parseChecked(html, wikitext) }
}
