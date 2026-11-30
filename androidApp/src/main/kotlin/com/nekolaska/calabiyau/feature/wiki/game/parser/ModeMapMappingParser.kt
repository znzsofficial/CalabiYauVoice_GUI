package com.nekolaska.calabiyau.feature.wiki.game.parser

import com.nekolaska.calabiyau.core.wiki.splitWikiTopLevel
import com.nekolaska.calabiyau.core.wiki.wikiNamedArguments
import com.nekolaska.calabiyau.core.wiki.wikiTemplates

/** Read group/list pairs within the same template, including multiline and nested navboxes. */
internal object ModeMapMappingParser {
    private val link = Regex("""\[\[([^\]|#]+)(?:#[^\]|]*)?(?:\|[^\]]*)?\]\]""")
    private val navboxParameter = Regex("""(?:group|list)\d+""")

    /** Identical definitions are usable for direct callers, but still reported as duplicates. */
    data class Result(val mapping: Map<String, List<String>>, val duplicateModes: Set<String>)

    fun parse(raw: String): Result {
        val source = ModeWikitext(raw)
        val text = source.markup
        val frames = text.wikiTemplates().map { it.arguments }
        // Fixtures/older cached fragments can be a raw sequence of navbox parameters.
        val parameterLists = frames.ifEmpty { listOf(text.splitWikiTopLevel('|')) }
        val candidates = linkedMapOf<String, MutableList<List<String>>>()
        val duplicates = mutableSetOf<String>()
        for (arguments in parameterLists) {
            val params = arguments.wikiNamedArguments().filter { (key, _) -> navboxParameter.matches(key) }
                .groupBy({ it.first }, { it.second })
            for ((key, groups) in params.filterKeys { it.startsWith("group") }) {
                val lists = params["list" + key.removePrefix("group")] ?: continue
                val modes = groups.asSequence().flatMap { links(it, source) }
                    .filter { it.startsWith("战斗模式/") }.map { it.removePrefix("战斗模式/") }
                    .filter { it.isNotBlank() }.distinct().toList()
                if (modes.isEmpty()) continue
                val mapLists = lists.map { list ->
                    links(list, source).map { it.replace('_', ' ') }
                        .filter { it.isNotBlank() && ':' !in it && '/' !in it }.distinct().toList()
                }
                if (mapLists.all { it.isEmpty() }) continue
                if (groups.size > 1 || lists.size > 1) {
                    duplicates.addAll(modes)
                    continue
                }
                for (mode in modes) candidates.getOrPut(mode) { mutableListOf() }.add(mapLists.single())
            }
        }
        duplicates.addAll(candidates.filterValues { it.size > 1 }.keys)
        val mapping = candidates.mapNotNull { (mode, lists) ->
            lists.distinct().singleOrNull()?.let { mode to it }
        }.toMap()
        return Result(mapping, duplicates)
    }

    // Nested navboxes own their children; don't mix their links into the outer group.
    private fun links(value: String, source: ModeWikitext): Sequence<String> =
        if ("{{" in value) emptySequence()
        else link.findAll(value).map { it.groupValues[1].trim() }.filterNot(source::containsLiteral)
}
