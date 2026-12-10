package com.nekolaska.calabiyau.feature.weapon.detail

import com.nekolaska.calabiyau.core.wiki.WikiImageUrls
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.jsoup.nodes.Document

private const val IMAGE_CDN = "https://patchwiki.biligame.com"
private const val IMAGE_PATH = "/images/klbq/"
private const val HERO_IMAGE = ".klbq-weapon-hero__image, .klbq-sub-hero__image, .klbq-tac-hero__image, " +
    ".klbq-melee-hero__image, table.weapon-table [itemprop=image]"

/** Only the weapon template's image slot is authoritative; galleries and diagrams have other artwork. */
internal fun renderedWeaponImageUrl(document: Document): String? {
    val article = document.selectFirst(".mw-parser-output") ?: document.body()
    val image = article.select(HERO_IMAGE).singleOrNull()?.select("img")?.singleOrNull() ?: return null
    return sequenceOf(image.attr("data-src"), image.attr("src")).firstNotNullOfOrNull { source ->
        val raw = source.trim()
        val absolute = if (raw.startsWith(IMAGE_PATH)) "$IMAGE_CDN$raw" else raw
        weaponImageUrl(absolute)?.takeIf { it.startsWith("$IMAGE_CDN$IMAGE_PATH") }
    }
}

/** BWiki's rendered thumbnails include the original hashed CDN path before the size segment. */
internal fun originalWeaponHeroUrl(renderedUrl: String?): String? {
    if (renderedUrl == null || !renderedUrl.isWikiThumbnail()) return renderedUrl
    val path = renderedUrl.removePrefix("$IMAGE_CDN$IMAGE_PATH").substringBefore('?').substringBefore('#').split('/')
    if (path.size != 5 || path[0] != "thumb" || path[3].isBlank()) return null
    val width = path.last().substringBefore("px-", "").toIntOrNull() ?: return null
    if (width <= 0) return null
    return WikiImageUrls.originalFromThumbnail(renderedUrl)
}

internal fun weaponImageUrl(raw: String?): String? = raw?.trim()?.let { url ->
    (if (url.startsWith("//")) "https:$url" else url).toHttpUrlOrNull()?.toString()
}

internal fun originalWeaponImageUrl(raw: String?): String? = weaponImageUrl(raw)?.takeUnless { it.isWikiThumbnail() }

private fun String.isWikiThumbnail(): Boolean = "/thumb/" in substringBefore('?').substringBefore('#')

internal data class WeaponDisplayImage(val url: String, val isOriginal: Boolean)

internal fun weaponDisplayImages(
    detail: WeaponDetailApi.WeaponDetail,
    listImageUrl: String?,
    resolvedMainImage: String? = null
): List<WeaponDisplayImage> =
    listOfNotNull(
        (detail.imageUrl ?: resolvedMainImage)?.let { WeaponDisplayImage(it, originalWeaponImageUrl(it) != null) },
        detail.imageThumbnailUrl?.let { WeaponDisplayImage(it, false) },
        weaponImageUrl(listImageUrl)?.let { WeaponDisplayImage(it, !it.isWikiThumbnail()) }
    ).distinctBy(WeaponDisplayImage::url)
