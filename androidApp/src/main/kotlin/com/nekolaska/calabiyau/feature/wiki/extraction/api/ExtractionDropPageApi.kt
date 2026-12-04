package com.nekolaska.calabiyau.feature.wiki.extraction.api

import com.nekolaska.calabiyau.core.wiki.UnusableWikiHtml
import com.nekolaska.calabiyau.feature.wiki.extraction.model.DropDifficulty
import com.nekolaska.calabiyau.feature.wiki.extraction.model.ExtractionCatalogKind
import com.nekolaska.calabiyau.feature.wiki.extraction.model.ExtractionEntry
import com.nekolaska.calabiyau.feature.wiki.extraction.source.ExtractionCatalogRemoteSource
import com.nekolaska.calabiyau.feature.wiki.extraction.source.ExtractionDropPage
import data.ApiResult
import data.ErrorKind
import data.ioApiCall

internal suspend fun fetchExtractionDropPage(
    difficulty: DropDifficulty,
    page: ExtractionDropPage,
    cacheOnly: Boolean = false,
    force: Boolean = false
): ApiResult<List<ExtractionEntry>> = if (difficulty.isLegacy) {
    when (page) {
        ExtractionDropPage.CATALOG -> ExtractionCatalogApi.fetch(ExtractionCatalogKind.DROPS, cacheOnly = true)
        ExtractionDropPage.TABLE -> extractionContainersApi.fetch(cacheOnly = true)
    }
} else ioApiCall("${page.title}加载失败") {
    val snapshot = try {
        ExtractionCatalogRemoteSource.readDropPage(difficulty, page, force, cacheOnly)
    } catch (_: UnusableWikiHtml) {
        return@ioApiCall ApiResult.Error("${page.title}内容不完整", kind = ErrorKind.PARSE)
    } ?: return@ioApiCall ApiResult.Error(if (cacheOnly) "暂无离线资料" else "${page.title}加载失败", kind = ErrorKind.NETWORK)
    ApiResult.Success(snapshot.value, snapshot.isFromCache, snapshot.ageMs)
}
