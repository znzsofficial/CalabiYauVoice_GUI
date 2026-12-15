package com.nekolaska.calabiyau.feature.wiki.map.source

import com.nekolaska.calabiyau.core.cache.OfflineCache
import com.nekolaska.calabiyau.core.wiki.WikiEngine
import com.nekolaska.calabiyau.core.wiki.WikiArticleLoader
import com.nekolaska.calabiyau.core.wiki.WikiArticleRequest
import com.nekolaska.calabiyau.core.wiki.WikiArticleSnapshot
import com.nekolaska.calabiyau.core.wiki.WikiParseSource
import com.nekolaska.calabiyau.core.wiki.WikiListReader
import com.nekolaska.calabiyau.core.wiki.WikiListResult
import com.nekolaska.calabiyau.feature.wiki.map.model.MapInfo
import com.nekolaska.calabiyau.feature.wiki.map.model.MapDetail
import com.nekolaska.calabiyau.feature.wiki.map.model.RIFT_MAP
import com.nekolaska.calabiyau.feature.wiki.map.parser.MapDetailParsers
import com.nekolaska.calabiyau.feature.wiki.map.parser.MapListParsers
import util.buildWikiUrl

object MapRemoteSource {

    private const val API = "https://wiki.biligame.com/klbq/api.php"

    internal suspend fun readMode(templateName: String, forceRefresh: Boolean, cacheOnly: Boolean): WikiListResult<MapInfo>? =
        WikiListReader(MapListParsers::decode).read(
            OfflineCache.Type.MAP_LIST, "mode_card_$templateName", cacheOnly, forceRefresh
        ) {
            val url = buildWikiUrl(API, "action" to "parse", "text" to "{{游戏地图|$templateName}}",
                "prop" to "text", "contentmodel" to "wikitext", "format" to "json")
            WikiEngine.readPublicWiki(url, forceRefresh = true)
        }

    internal suspend fun readMapDetail(mapName: String, forceRefresh: Boolean, cacheOnly: Boolean,
        load: WikiArticleLoader): WikiArticleSnapshot<MapDetail>? {
        val request = WikiArticleRequest(mapName, OfflineCache.Type.MAP_DETAIL, mapName, forceRefresh, cacheOnly)
        if (mapName == RIFT_MAP) {
            return WikiParseSource.readArticle(request, load, MapDetailParsers::validatedRift)
        }
        return WikiParseSource.readArticle(request, load) { wikitext, html ->
            MapDetailParsers.validatedMap(mapName, wikitext, html)
        }
    }
}
