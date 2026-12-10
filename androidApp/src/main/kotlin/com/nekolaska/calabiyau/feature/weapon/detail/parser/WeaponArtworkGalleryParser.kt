package com.nekolaska.calabiyau.feature.weapon.detail.parser

import com.nekolaska.calabiyau.core.wiki.collapseWikiWhitespace
import com.nekolaska.calabiyau.feature.weapon.detail.model.WEAPON_ARTWORK_HEADING
import com.nekolaska.calabiyau.feature.weapon.detail.model.WeaponArtwork
import com.nekolaska.calabiyau.feature.weapon.detail.model.WeaponArtworkGallery
import com.nekolaska.calabiyau.feature.weapon.detail.originalWeaponImageUrl
import com.nekolaska.calabiyau.feature.weapon.detail.weaponImageUrl
import org.jsoup.nodes.Element
import util.wikiPathEncode
import java.net.URI

private val wikiBase = URI("https://wiki.biligame.com/klbq/")
private const val IMAGE_CDN = "https://patchwiki.biligame.com"
private const val IMAGE_PATH = "/images/klbq/"
private val fileNamespaces = setOf("文件", "file", "image")
private val imageExtensions = setOf("jpg", "jpeg", "png", "webp", "gif", "avif")

internal fun parseWeaponArtworkGallery(name: String, sections: WeaponArticleSections): WeaponArtworkGallery? {
    val headings = sections.legacyHeadings(setOf(WEAPON_ARTWORK_HEADING))
    val heading = (if (headings.isEmpty()) sections.regularHeadings(setOf(WEAPON_ARTWORK_HEADING)).orEmpty() else headings)
        .singleOrNull() ?: return null
    if (heading.isHiddenArtwork()) return null
    val anchor = (heading.selectFirst(".mw-headline[id]") ?: heading).id().ifBlank { WEAPON_ARTWORK_HEADING }
    val artworks = linkedMapOf<String, WeaponArtwork>()
    for (block in sections.content(heading)) {
        for (card in block.select(".official-artwork-gallery .static-card")) {
            val artwork = readArtwork(card) ?: continue
            val previous = artworks[artwork.fileName]
            artworks[artwork.fileName] = previous?.copy(
                caption = previous.caption ?: artwork.caption,
                originalUrl = previous.originalUrl ?: artwork.originalUrl,
                previewUrl = previous.previewUrl ?: artwork.previewUrl
            ) ?: artwork
        }
    }
    return WeaponArtworkGallery("$wikiBase${name.wikiPathEncode()}#${anchor.wikiPathEncode()}", artworks.values.toList())
}

private fun readArtwork(card: Element): WeaponArtwork? {
    val slot = card.selectFirst(".static-image") ?: return null
    if (slot.isHiddenArtwork() || slot.parents().any { it.isHiddenArtwork() }) return null
    val link = slot.selectFirst("a.image")
    if (link != null && (link.hasClass("new") || link.isHiddenArtwork())) return null
    val image = (link ?: slot).selectFirst("img")
    val urls = image?.let { listOfNotNull(artworkImageUrl(it.attr("data-src")), artworkImageUrl(it.attr("src"))) }.orEmpty()
    val original = urls.firstNotNullOfOrNull(::originalWeaponImageUrl)
    // A missing link only proves a file identity when MediaWiki itself emitted an original image.
    val fileName = if (link != null) {
        filePageName(link.attr("href"))
    } else {
        image?.takeIf { original != null && it.hasAttr("data-file-width") && it.hasAttr("data-file-height") }
            ?.attr("alt")?.let(::imageFileName)
    } ?: return null
    val caption = card.selectFirst(".static-title")?.text()?.takeIf(String::isNotBlank)
    return WeaponArtwork(fileName, caption, original, urls.firstOrNull())
}

private fun filePageName(href: String): String? {
    val uri = runCatching { wikiBase.resolve(href.trim()) }.getOrNull() ?: return null
    if (uri.scheme != "https" || uri.host != wikiBase.host || (uri.port != -1 && uri.port != 443) ||
        uri.userInfo != null || uri.rawQuery != null || uri.rawFragment != null) return null
    val path = uri.path.orEmpty()
    if (!path.startsWith("/klbq/")) return null
    val title = path.removePrefix("/klbq/")
    if (title.substringBefore(':', "").lowercase() !in fileNamespaces) return null
    return imageFileName(title.substringAfter(':'))
}

private fun imageFileName(raw: String): String? {
    val name = raw.replace('_', ' ').collapseWikiWhitespace().trim()
    return name.takeIf {
        name.substringBeforeLast('.').isNotBlank() && name.substringAfterLast('.', "").lowercase() in imageExtensions &&
            name.none { it.isISOControl() || it in "#/\\<>[]{}|" }
    }?.replaceFirstChar { it.uppercaseChar() }
}

private fun artworkImageUrl(raw: String): String? {
    val value = raw.trim()
    val absolute = if (value.startsWith(IMAGE_PATH)) "$IMAGE_CDN$value" else value
    return weaponImageUrl(absolute)?.takeIf { it.startsWith("$IMAGE_CDN$IMAGE_PATH") }
}

private fun Element.isHiddenArtwork(): Boolean = hasAttr("hidden") || attr("style").split(';').any { declaration ->
    declaration.substringBefore(':').trim().equals("display", ignoreCase = true) &&
        declaration.substringAfter(':', "").substringBefore('!').trim().equals("none", ignoreCase = true)
}
