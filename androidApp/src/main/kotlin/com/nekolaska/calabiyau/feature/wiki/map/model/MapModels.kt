package com.nekolaska.calabiyau.feature.wiki.map.model

import com.nekolaska.calabiyau.feature.wiki.extraction.model.extractionArticleUrl
import com.nekolaska.calabiyau.feature.wiki.game.model.FieldGuideChapter
import util.wikiPathEncode

internal const val RIFT_MAP = "维里昂裂隙"
internal const val RIFT_WIDGET_LABEL = "互动地图"
internal val RIFT_WIDGET_URL = extractionArticleUrl(RIFT_MAP) + "#" + RIFT_WIDGET_LABEL.wikiPathEncode()

data class MapInfo(
    val name: String,
    val wikiUrl: String,
    val imageUrl: String
)

data class GameModeData(
    val displayName: String,
    val templateName: String,
    val maps: List<MapInfo>,
    val loadError: data.ErrorKind? = null,
    val retryAfterSeconds: Long? = null,
    val offlineAgeMs: Long? = null
)

data class MapDetail(
    val name: String,
    val description: String,
    val supportedModes: String,
    val platforms: String,
    val terrainMapUrl: String?,
    val galleryUrls: List<String>,
    val updateHistory: List<UpdateEntry>,
    val overviewImageUrl: String? = null,
    val chapters: List<FieldGuideChapter> = emptyList()
)

data class UpdateEntry(
    val date: String,
    val changes: List<String>
)
