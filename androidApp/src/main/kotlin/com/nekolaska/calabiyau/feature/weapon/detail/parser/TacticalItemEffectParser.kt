package com.nekolaska.calabiyau.feature.weapon.detail.parser

import com.nekolaska.calabiyau.core.wiki.HtmlText
import com.nekolaska.calabiyau.core.wiki.splitWikiTopLevel
import org.jsoup.Jsoup
import org.jsoup.nodes.Document

/** ITEM EFFECT is separate from the tactical item's short introduction. No network access. */
internal object TacticalItemEffectParser {
    private val wikiLink = Regex("""\[\[([^\[\]]+)\]\]""")
    private val externalLink = Regex("""\[(https?://\S+)\s+([^\]]+)\]""")
    private val emphasis = Regex("'{2,5}")
    private val listMarker = Regex("""(?m)^\s*[*#]+\s*""")

    fun parse(renderedHtml: String, templateEffect: String): String = parse(Jsoup.parse(renderedHtml), templateEffect)

    fun parse(document: Document, templateEffect: String): String {
        val rendered = document.select(".klbq-tac-effect__body")
            .map { cleanHtml(it.html()) }
            .filter { it.isNotBlank() }
            .distinct()
            .joinToString("\n\n")
        if (rendered.isNotBlank()) return rendered

        // Older cached responses can contain wikitext only. Preserve prose, breaks and links,
        // but do not leak #info tooltips or list/template punctuation into the native card.
        val fallback = expandTemplates(templateEffect)
            .replace(wikiLink) { match ->
                match.groupValues[1].substringAfterLast('|')
            }
            .replace(externalLink, "$2")
            .replace(emphasis, "")
            .replace(listMarker, "• ")
        return cleanHtml(fallback)
    }

    private fun cleanHtml(raw: String): String {
        val document = Jsoup.parseBodyFragment(raw)
        document.outputSettings().prettyPrint(false)
        val body = document.body()
        body.select(".smwttcontent, .smwtticon, .mw-editsection, sup.reference, script, style").remove()
        body.select("li").forEach { it.prependText("• ") }
        return HtmlText.clean(body.html())
    }

    private fun expandTemplates(raw: String, nesting: Int = 0): String {
        if (nesting >= 16) return ""
        val result = StringBuilder()
        var cursor = 0
        while (cursor < raw.length) {
            val start = raw.indexOf("{{", cursor).takeIf { it >= 0 } ?: break
            result.append(raw, cursor, start)
            var end = start
            var depth = 0
            while (end < raw.length) {
                when {
                    raw.startsWith("{{", end) -> { depth++; end += 2 }
                    raw.startsWith("}}", end) -> { depth--; end += 2; if (depth == 0) break }
                    else -> end++
                }
            }
            if (depth != 0) return result.append(raw, start, raw.length).toString()
            val parts = raw.substring(start + 2, end - 2).splitWikiTopLevel('|')
            val name = parts.first().trim().lowercase()
            val args = parts.drop(1).map { expandTemplates(it, nesting + 1).trim() }
            when {
                name.startsWith("#info:") -> Unit // Hidden tooltip, not the item's body text.
                name == "ul" || name == "ol" -> result.append(args.filter { it.isNotBlank() }
                    .joinToString("\n", prefix = "\n", postfix = "\n") { "• $it" })
                name == "黑幕" -> result.append(args.firstOrNull().orEmpty())
                name == "color" -> result.append(args.getOrNull(1).orEmpty())
                // Unknown templates are not executable here. Keep their visible argument
                // instead of displaying raw braces; rendered HTML remains the preferred path.
                else -> result.append(args.lastOrNull().orEmpty())
            }
            cursor = end
        }
        return result.append(raw, cursor, raw.length).toString()
    }
}
