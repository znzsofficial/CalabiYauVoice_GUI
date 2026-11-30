package com.nekolaska.calabiyau.feature.wiki.game.source

import com.nekolaska.calabiyau.core.cache.OfflineCache
import com.nekolaska.calabiyau.core.wiki.WikiParseSource
import com.nekolaska.calabiyau.core.wiki.WikiArticleLoader
import com.nekolaska.calabiyau.core.wiki.WikiArticleRequest
import com.nekolaska.calabiyau.core.wiki.WikiArticleSnapshot
import com.nekolaska.calabiyau.feature.wiki.game.parser.GameModeParsers
import com.nekolaska.calabiyau.feature.wiki.game.parser.ModeMapMappingParser
import com.nekolaska.calabiyau.feature.wiki.game.model.GameModeDetail
import com.nekolaska.calabiyau.feature.wiki.game.model.ModeEntry
import com.nekolaska.calabiyau.feature.wiki.extraction.model.EXTRACTION_MODE_PAGE

object GameModeRemoteSource {

    internal suspend fun readModeMapMapping(forceRefresh: Boolean, cacheOnly: Boolean,
        load: WikiArticleLoader): WikiArticleSnapshot<Map<String, List<String>>>? {
        val request = WikiArticleRequest("模板:卡拉彼丘", OfflineCache.Type.GAME_MODES, "mode_map_mapping",
            forceRefresh, cacheOnly, prop = "wikitext")
        return WikiParseSource.readArticle(request, load) { wt, _ ->
            wt?.let(ModeMapMappingParser::parse)
                ?.takeIf { it.mapping.isNotEmpty() && it.duplicateModes.isEmpty() }
                ?.mapping
        }
    }

    internal suspend fun readMode(mode: ModeEntry, maps: List<String>, force: Boolean, cacheOnly: Boolean,
        load: WikiArticleLoader): WikiArticleSnapshot<GameModeDetail>? {
        val type = OfflineCache.Type.GAME_MODES
        val key = "mode_${mode.pageName}"
        if (mode.pageName == EXTRACTION_MODE_PAGE) {
            return WikiParseSource.readArticle(WikiArticleRequest(mode.pageName, type, key, force, cacheOnly), load) { wt, html ->
                wt?.let { GameModeParsers.validatedExtraction(mode, it, maps, html) }
            }
        }
        return WikiParseSource.readArticle(WikiArticleRequest(mode.pageName, type, key, force, cacheOnly, prop = "wikitext"), load) { wt, _ ->
            wt?.let { GameModeParsers.validatedOrdinaryMode(mode, it, maps) }
        }
    }
}
