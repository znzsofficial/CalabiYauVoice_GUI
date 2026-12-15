package com.nekolaska.calabiyau.core.wiki

import data.WikiEngineCore
import kotlin.test.Test
import kotlin.test.assertEquals
import okhttp3.HttpUrl.Companion.toHttpUrl
import util.buildWikiUrl

class WikiReadCategoryTest {
    @Test fun onlyFixedLabelsAreLoggedForBlockedRequests() {
        fun category(action: String, key: String, value: String) = wikiReadCategory(
            buildWikiUrl(WikiEngineCore.API_BASE_URL, "action" to action, key to value,
                "srsearch" to "private search", "titles" to "private file").toHttpUrl()
        )
        assertEquals("map-list", category("parse", "text", "{{游戏地图|一般爆破}}"))
        assertEquals("character-list", category("parse", "text", "{{阵营角色|欧泊}}"))
        assertEquals("template", category("parse", "text", "{{private}}"))
        assertEquals("article", category("parse", "page", "private page"))
        assertEquals("image-info", category("query", "prop", "imageinfo"))
        assertEquals("search", category("query", "list", "search"))
        assertEquals("other", category("private action", "key", "private value"))
    }
}
