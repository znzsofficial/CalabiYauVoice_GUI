package com.nekolaska.calabiyau.feature.wiki.gallery.parser

import com.nekolaska.calabiyau.core.wiki.HtmlText
import com.nekolaska.calabiyau.core.wiki.WikiParseLogger
import com.nekolaska.calabiyau.core.wiki.collapseWikiWhitespace
import com.nekolaska.calabiyau.core.wiki.htmlHeadingLevel
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.nodes.TextNode
import java.net.URLDecoder
import kotlin.math.roundToInt

data class RawGalleryImage(
    val fileName: String,
    val caption: String,
    val directImageUrl: String?,
    val description: String = "",
    val obtainMethod: String = ""
)

object GalleryParsers {
    private const val FIELD_START = '\uE000'
    private const val FIELD_END = '\uE001'
    private val galleryField = Regex("""(?ms)$FIELD_START.*?$FIELD_END|(?:^|(?<=$FIELD_END))[ \t]*(?:获取|获得)方式[：:]""")

    fun parseHtml(pageName: String, html: String): List<Pair<String, List<RawGalleryImage>>> {
        val document = Jsoup.parse(html)
        val rootChildren = document.select(".mw-parser-output").firstOrNull()?.children().orEmpty()
        if (rootChildren.isEmpty()) return emptyList()

        val sections = mutableListOf<Pair<String, List<RawGalleryImage>>>()
        var currentTitle = pageName
        var currentElements = mutableListOf<Element>()
        var seenHeading = false

        fun flushSection() {
            val images = currentElements.flatMap { extractImagesFromElement(it) }
                .distinctBy { it.fileName }
            if (images.isNotEmpty()) {
                sections += currentTitle to images
            }
            currentElements = mutableListOf()
        }

        rootChildren.forEach { element ->
            if (element.isHeading()) {
                if (seenHeading) flushSection()
                seenHeading = true
                currentTitle = extractHeadingText(element).ifBlank { pageName }
            } else if (seenHeading) {
                currentElements.add(element)
            }
        }
        if (seenHeading) {
            flushSection()
        } else {
            currentElements = rootChildren.toMutableList()
            flushSection()
        }

        return WikiParseLogger.finishList("GalleryApi.parseHtml", sections, html, "page=$pageName")
    }

    private fun extractImagesFromElement(element: Element): List<RawGalleryImage> {
        return when {
            element.hasClass("resp-tabs") -> extractRespTabsImages(element)
            element.hasClass("tab") -> extractTabImages(element)
            else -> extractPlainImages(element)
        }
    }

    private fun extractRespTabsImages(container: Element): List<RawGalleryImage> {
        val labels = container.select(".resp-tabs-list .tab-panel").map { it.text().trim() }
        return container.select(".resp-tabs-container > .resp-tab-content").flatMap { pane ->
            val index = pane.elementSiblingIndex()
            val paneLabel = labels.getOrNull(index).orEmpty()
            extractMixedImages(pane, paneLabel)
        }
    }

    private fun extractTabImages(container: Element): List<RawGalleryImage> {
        val labels = container.select(".tab-nav > li > a").map { it.text().trim() }
        return container.select(".tab-content > .tab-pane").flatMap { pane ->
            val paneIndex = pane.elementSiblingIndex()
            val paneLabel = labels.getOrNull(paneIndex).orEmpty()
            extractMixedImages(pane, paneLabel)
        }
    }

    private fun extractPlainImages(element: Element): List<RawGalleryImage> {
        return extractMixedImages(element, fallbackCaption = null)
    }

    private fun extractMixedImages(container: Element, fallbackCaption: String?): List<RawGalleryImage> {
        return buildList {
            addAll(container.select("li.gallerybox").mapNotNull { box -> extractGalleryBoxImage(box, fallbackCaption) })
            addAll(container.select("a.image").filterNot(::isInsideGalleryBox).mapNotNull { link ->
                extractStandaloneImage(link, fallbackCaption)
            })
        }
    }

    private fun extractGalleryBoxImage(box: Element, fallbackCaption: String?): RawGalleryImage? {
        val link = box.selectFirst("a.image") ?: return null
        val fileName = extractFileName(link) ?: return null
        val text = parseGalleryText(box.selectFirst(".gallerytext"))
        val caption = text.caption
            ?: fallbackCaption.takeIf { !it.isNullOrBlank() }
            ?: imageAlt(link)
            ?: defaultCaption(fileName)
        return RawGalleryImage(
            fileName = fileName,
            caption = caption,
            directImageUrl = extractDirectImageUrl(link),
            description = text.description.orEmpty(),
            obtainMethod = text.obtainMethod.orEmpty()
        )
    }

    private fun extractStandaloneImage(link: Element, fallbackCaption: String?): RawGalleryImage? {
        val fileName = extractFileName(link) ?: return null
        val caption = fallbackCaption.takeIf { !it.isNullOrBlank() }
            ?: imageAlt(link)
            ?: defaultCaption(fileName)
        return RawGalleryImage(fileName, caption, extractDirectImageUrl(link))
    }

    private data class GalleryText(
        val caption: String?,
        val description: String?,
        val obtainMethod: String?
    )

    private fun parseGalleryText(element: Element?): GalleryText {
        if (element == null) return GalleryText(null, null, null)
        val body = element.clone()
        val inlineFields = body.select("big, small").filterNot { field ->
            field.parents().any { it.normalName() == "big" || it.normalName() == "small" }
        }
        // Mark formatting boundaries without removing the text: <small> and <big> can also
        // occur inside the acquisition value, and old markup omits the break after <small>.
        for (field in inlineFields) {
            field.before(TextNode(FIELD_START.toString()))
            field.after(TextNode(FIELD_END.toString()))
        }
        val text = HtmlText.detail(body)
        val fields = galleryField.findAll(text).toList()
        val label = fields.firstOrNull { !it.value.startsWith(FIELD_START) }
        val metadata = inlineFields.take(fields.takeWhile { it.value.startsWith(FIELD_START) }.size)
        fun String.withoutFieldMarkers() = replace(FIELD_START.toString(), "").replace(FIELD_END.toString(), "")
        val caption = metadata.firstOrNull { it.normalName() == "big" }?.text()?.cleanText()?.takeIf(String::isNotBlank)
        val description = HtmlText.detail(metadata.firstOrNull { it.normalName() == "small" }).ifBlank { null }
        return GalleryText(
            caption = caption ?: element.text().trim().takeIf { it.isNotBlank() && label == null },
            description = description,
            obtainMethod = label?.let { text.substring(it.range.last + 1).withoutFieldMarkers().trim().ifBlank { null } }
        )
    }

    private fun extractFileName(link: Element): String? {
        val href = link.attr("href")
        if (href.isNotBlank()) {
            val pageTitle = extractPageTitleFromHref(href)
            if (!pageTitle.isNullOrBlank()) {
                return pageTitle.removePrefix("文件:").removePrefix("File:")
            }
        }

        return link.selectFirst("img")?.attr("alt")?.trim()?.takeIf { it.isNotBlank() }
    }

    private fun extractDirectImageUrl(link: Element): String? {
        val img = link.selectFirst("img") ?: return null
        return extractOriginalFromSrcSet(img.attr("srcset"))
            ?: normalizeImageUrl(img.attr("data-src")).takeIf { !it.isNullOrBlank() && "/thumb/" !in it }
            ?: normalizeImageUrl(img.attr("src")).takeIf { !it.isNullOrBlank() && "/thumb/" !in it }
    }

    private fun isInsideGalleryBox(link: Element): Boolean {
        return link.parents().any { it.tagName() == "li" && it.hasClass("gallerybox") }
    }

    private fun extractOriginalFromSrcSet(srcSet: String): String? {
        return srcSet.split(',')
            .asSequence()
            .mapNotNull(::parseSrcSetCandidate)
            .filter { "/thumb/" !in it.url }
            .maxByOrNull { it.scale }
            ?.url
    }

    private data class SrcSetCandidate(val url: String, val scale: Int)

    private val descriptorSeparator = Regex("""\s+""")

    private fun parseSrcSetCandidate(raw: String): SrcSetCandidate? {
        val parts = raw.trim().split(descriptorSeparator).filter { it.isNotBlank() }
        val url = normalizeImageUrl(parts.firstOrNull().orEmpty()) ?: return null
        val descriptor = parts.getOrNull(1).orEmpty()
        val scale = when {
            descriptor.endsWith("x") -> (descriptor.removeSuffix("x").toFloatOrNull()?.takeIf { it.isFinite() && it > 0 } ?: return null).times(100).roundToInt()
            descriptor.endsWith("w") -> descriptor.removeSuffix("w").toIntOrNull() ?: 0
            else -> 1
        }
        return SrcSetCandidate(url, scale)
    }

    private fun normalizeImageUrl(url: String): String? {
        val clean = url.trim().takeIf { it.isNotBlank() } ?: return null
        return when {
            clean.startsWith("//") -> "https:$clean"
            clean.startsWith("/") -> "https://wiki.biligame.com$clean"
            clean.startsWith("https://", true) || clean.startsWith("http://", true) -> clean
            else -> null
        }
    }

    private fun extractPageTitleFromHref(href: String): String? {
        val encodedPart = when {
            "/klbq/" in href -> href.substringAfter("/klbq/")
            href.startsWith("/") -> href.removePrefix("/")
            else -> href
        }
            .substringBefore('#')
            .substringBefore('?')
            .takeIf { it.isNotBlank() }
            ?: return null

        return runCatching { URLDecoder.decode(encodedPart, "UTF-8") }.getOrNull()
    }

    private fun Element.isHeading(): Boolean = htmlHeadingLevel() != null

    private fun extractHeadingText(element: Element): String {
        return element.selectFirst("span.mw-headline")?.text()?.cleanText()
            ?: element.ownText().cleanText().takeIf { it.isNotBlank() }
            ?: element.text().cleanText().substringBefore('[').trim()
    }

    private fun imageAlt(link: Element): String? {
        return link.selectFirst("img")?.attr("alt")?.cleanText()?.takeIf { it.isNotBlank() }
    }

    private fun String.cleanText(): String = collapseWikiWhitespace().trim()

    private fun defaultCaption(fileName: String): String {
        return fileName.substringBeforeLast('.')
    }
}
