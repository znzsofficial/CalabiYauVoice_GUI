package com.nekolaska.calabiyau.feature.wiki.interactionitem.source

import com.nekolaska.calabiyau.core.cache.OfflineCache
import com.nekolaska.calabiyau.feature.wiki.ReadableWikiArticle
import com.nekolaska.calabiyau.feature.wiki.interactionitem.model.INTERACTION_ITEM_PAGE_NAME
import com.nekolaska.calabiyau.feature.wiki.interactionitem.parser.InteractionItemParsers

internal object InteractionItemRemoteSource {
    val article = ReadableWikiArticle(
        INTERACTION_ITEM_PAGE_NAME, OfflineCache.Type.ITEMS, "friend_interaction_items", prop = "text"
    ) { html, _ -> InteractionItemParsers.parseChecked(html) }
}
