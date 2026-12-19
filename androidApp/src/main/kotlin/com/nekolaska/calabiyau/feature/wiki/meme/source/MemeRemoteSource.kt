package com.nekolaska.calabiyau.feature.wiki.meme.source

import com.nekolaska.calabiyau.core.cache.OfflineCache
import com.nekolaska.calabiyau.feature.wiki.ReadableWikiArticle
import com.nekolaska.calabiyau.feature.wiki.meme.model.MEME_PAGE_NAME
import com.nekolaska.calabiyau.feature.wiki.meme.parser.MemeParsers

internal object MemeRemoteSource {
    val article = ReadableWikiArticle(
        MEME_PAGE_NAME, OfflineCache.Type.MEMES, "meme_encyclopedia", prop = "text"
    ) { html, _ -> MemeParsers.parseChecked(html) }
}
