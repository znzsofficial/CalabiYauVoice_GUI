package com.nekolaska.calabiyau.feature.wiki

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WikiArticleImageTest {
    private val original = "https://patchwiki.biligame.com/images/klbq/6/65/mokl90nybh6zonm9k23fzns545ikqdo.png"
    private val thumbnail = "https://patchwiki.biligame.com/images/klbq/thumb/6/65/mokl90nybh6zonm9k23fzns545ikqdo.png/180px-CalabiYau.png"

    @Test
    fun articleThumbnailProvidesOriginalAndArticleFallback() {
        val protocolRelative = thumbnail.removePrefix("https:")
        val siteRelative = thumbnail.removePrefix("https://patchwiki.biligame.com")
        val candidates = listOf(original, thumbnail)

        assertEquals(candidates, wikiArticleImageUrls(thumbnail))
        assertEquals(candidates, wikiArticleImageUrls(protocolRelative))
        assertEquals(candidates, wikiArticleImageUrls(siteRelative))
    }

    @Test
    fun onlyKnownWikiThumbnailPathsCanProvideOriginals() {
        val external = thumbnail.replace("patchwiki.biligame.com", "example.org")
        val invalidThumbnail = thumbnail.replace("180px-", "small-")
        val originalWithQuery = "$original?version=1"

        assertEquals(listOf(external), wikiArticleImageUrls(external))
        assertEquals(listOf(invalidThumbnail), wikiArticleImageUrls(invalidThumbnail))
        assertEquals(listOf(originalWithQuery), wikiArticleImageUrls(originalWithQuery))
        assertTrue(wikiArticleImageUrls("javascript:alert(1)").isEmpty())
    }

    @Test
    fun filenameOnlyImagesAreEligibleForOnlineLookup() {
        assertTrue(hasWikiArticleImage(null, "CalabiYau.png", articleFromCache = false))
        assertFalse(hasWikiArticleImage(null, "CalabiYau.png", articleFromCache = true))
        assertTrue(hasWikiArticleImage(thumbnail, null, articleFromCache = true))
        assertFalse(hasWikiArticleImage(" ", null, articleFromCache = false))
    }
}
