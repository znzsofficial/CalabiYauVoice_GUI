package com.nekolaska.calabiyau.core.wiki

/** A balanced invocation; [range] indexes the original wikitext. */
internal data class WikiTemplate(val name: String, val arguments: List<String>, val range: IntRange) {
    fun namedParameters(): Map<String, String> = arguments.wikiNamedArguments().toMap()
}

/** Match exact names after trimming surrounding whitespace, and return invocations in source order. */
internal fun String.wikiTemplates(exactName: String? = null): List<WikiTemplate> = readWikiTemplates(exactName) {}

/** Replace outer invocations and drop any unfinished invocation at the end of the source. */
internal fun String.replaceWikiTemplates(replacement: (WikiTemplate) -> String): String {
    var end = length
    val templates = readWikiTemplates(null) { end = it }
    return buildString {
        var from = 0
        for (template in templates) {
            if (template.range.first < from || template.range.first >= end) continue
            append(this@replaceWikiTemplates, from, template.range.first)
            append(replacement(template))
            from = template.range.last + 1
        }
        append(this@replaceWikiTemplates, from, end)
    }
}

private fun String.readWikiTemplates(exactName: String?, onUnclosedTemplate: (Int) -> Unit): List<WikiTemplate> {
    val found = mutableListOf<WikiTemplate>()
    val remaining = walkWikiMarkup(onPipe = { frame, index -> frame.pipes.add(index) }, onTemplate = { frame, close ->
        val start = frame.start + Markup.TEMPLATE.open.length
        val name = substring(start, frame.pipes.firstOrNull() ?: close).withoutWikiComments().trim()
        if (exactName == null || name == exactName) {
            val arguments = frame.pipes.mapIndexed { index, pipe ->
                substring(pipe + 1, frame.pipes.getOrNull(index + 1) ?: close).withoutWikiComments().trim()
            }
            found += WikiTemplate(name, arguments, frame.start until close + Markup.TEMPLATE.close.length)
        }
    })
    remaining.firstOrNull { it.markup == Markup.TEMPLATE }?.let { onUnclosedTemplate(it.start) }
    return found.sortedBy { it.range.first }
}

internal fun String.splitWikiTopLevel(delimiter: Char, limit: Int = Int.MAX_VALUE): List<String> {
    require(limit > 0)
    val parts = mutableListOf<String>()
    var start = 0
    walkWikiMarkup(onTopLevel = { index ->
        if (this[index] == delimiter && parts.size < limit - 1) {
            parts += substring(start, index).withoutWikiComments()
            start = index + 1
        }
    })
    parts += substring(start).withoutWikiComments()
    return parts
}

/** Ordered pairs allow callers that require unique parameters to detect duplicates. */
internal fun List<String>.wikiNamedArguments(): List<Pair<String, String>> = mapNotNull { argument ->
    val parts = argument.splitWikiTopLevel('=', limit = 2)
    val value = parts.getOrNull(1) ?: return@mapNotNull null
    val key = parts[0].trim().takeIf { it.isNotEmpty() } ?: return@mapNotNull null
    key to value.trim()
}

private enum class Markup(val open: String, val close: String) {
    TEMPLATE("{{", "}}"), PARAMETER("{{{", "}}}"), LINK("[[", "]]"), EXTERNAL_LINK("[", "]")
}

private class Frame(val markup: Markup, val start: Int) {
    val pipes = mutableListOf<Int>()
}

private val nowikiOpen = Regex("""<nowiki(?:\s+[^>]*?)?\s*/?>""", RegexOption.IGNORE_CASE)
private val nowikiClose = Regex("""</nowiki\s*>""", RegexOption.IGNORE_CASE)

private fun String.wikiLiteralEnd(index: Int): Int? {
    if (startsWith("<!--", index)) {
        val close = indexOf("-->", index + 4)
        return if (close < 0) length else close + 3
    }
    val opening = nowikiOpen.matchAt(this, index) ?: return null
    val end = opening.range.last + 1
    return if (opening.value.endsWith("/>")) end else nowikiClose.find(this, end)?.let { it.range.last + 1 } ?: length
}

/** Remove unpublished comments and literal examples in source order. */
internal fun String.withoutWikiLiterals(removeNowiki: Boolean = true): String {
    if (if (removeNowiki) '<' !in this else "<!--" !in this) return this
    val visible = StringBuilder(length)
    var start = 0
    var index = indexOf('<')
    while (index >= 0) {
        val end = wikiLiteralEnd(index)
        if (end != null && (removeNowiki || startsWith("<!--", index))) {
            visible.append(this, start, index)
            start = end
        }
        index = indexOf('<', end ?: index + 1)
    }
    return visible.append(this, start, length).toString()
}

private inline fun String.walkWikiMarkup(
    onTopLevel: (Int) -> Unit = {},
    onPipe: (Frame, Int) -> Unit = { _, _ -> },
    onTemplate: (Frame, Int) -> Unit = { _, _ -> }
): ArrayDeque<Frame> {
    val stack = ArrayDeque<Frame>()
    var index = 0
    while (index < length) {
        if (this[index] == '<') {
            val end = wikiLiteralEnd(index)
            if (end != null) {
                index = end
                continue
            }
        }
        val frame = stack.lastOrNull()
        if (frame?.markup == Markup.EXTERNAL_LINK && this[index] == '}') {
            val parent = stack.getOrNull(stack.lastIndex - 1)
            if (parent != null && (parent.markup == Markup.TEMPLATE || parent.markup == Markup.PARAMETER) &&
                startsWith(parent.markup.close, index)
            ) {
                // No closing bracket before the enclosing brace boundary. Treat the opening bracket as text.
                stack.removeLast()
                parent.pipes.addAll(frame.pipes)
                continue
            }
        }
        if (frame != null && startsWith(frame.markup.close, index)) {
            stack.removeLast()
            if (frame.markup == Markup.TEMPLATE) onTemplate(frame, index)
            index += frame.markup.close.length
            continue
        }
        val markup = when {
            startsWith("{{{", index) && !startsWith("{{{{", index) -> Markup.PARAMETER
            startsWith("{{", index) -> Markup.TEMPLATE
            startsWith("[[", index) -> Markup.LINK
            startsWith("[http://", index, ignoreCase = true) || startsWith("[https://", index, ignoreCase = true) ||
                startsWith("[//", index) -> Markup.EXTERNAL_LINK
            else -> null
        }
        if (markup != null) {
            stack.addLast(Frame(markup, index))
            index += markup.open.length
        } else {
            if (frame == null) onTopLevel(index)
            if (this[index] == '|' && frame != null && (frame.markup == Markup.TEMPLATE || frame.markup == Markup.EXTERNAL_LINK)) {
                onPipe(frame, index)
            }
            index++
        }
    }
    return stack
}
