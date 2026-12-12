package com.nekolaska.calabiyau.feature.wiki.story.source

import com.nekolaska.calabiyau.core.cache.OfflineCache
import com.nekolaska.calabiyau.core.wiki.WikiArticleLoader
import com.nekolaska.calabiyau.core.wiki.WikiArticleRequest
import com.nekolaska.calabiyau.core.wiki.WikiParseSource
import com.nekolaska.calabiyau.feature.wiki.story.model.STORY_PAGE_NAME
import com.nekolaska.calabiyau.feature.wiki.story.model.StorySection
import com.nekolaska.calabiyau.feature.wiki.story.parser.StoryParsers

internal object StoryRemoteSource : StoryIndexSource(
    STORY_PAGE_NAME, "story_page", StoryParsers::parseSections
)

internal abstract class StoryIndexSource(
    val page: String,
    private val key: String,
    private val parse: (String) -> List<StorySection>
) {
    suspend fun read(forceRefresh: Boolean, cacheOnly: Boolean, load: WikiArticleLoader) =
        WikiParseSource.readArticle(
            WikiArticleRequest(page, OfflineCache.Type.GAME_HISTORY, key, forceRefresh, cacheOnly, prop = "text"), load
        ) { _, html ->
            // Keep introductory sections, but an alert alone is not a readable directory.
            html?.let(parse)?.takeIf { sections -> sections.any { it.entries.isNotEmpty() } }
        }
}
