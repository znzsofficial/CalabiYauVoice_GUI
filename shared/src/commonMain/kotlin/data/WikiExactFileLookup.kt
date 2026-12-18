package data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.net.URLEncoder
import java.text.Normalizer
import util.buildWikiUrl

data class ExactFileLookupResult(
    val entries: List<ExactFileEntry>,
    val error: String? = null,
    val issue: WikiLookupIssue? = error?.let { WikiLookupIssue.Reason.UNKNOWN }
) {
    /** For a retry of the same input. A confirmed missing file still replaces an earlier match. */
    fun retainUnresolvedFrom(previous: ExactFileLookupResult?): ExactFileLookupResult {
        if (error == null || previous == null) return this
        val previousMatches = previous.entries.filter { it.status == ExactFileStatus.FOUND && !it.url.isNullOrBlank() }
            .associateBy { it.name }
        var retained = 0
        val updated = entries.map { entry ->
            if (entry.status == ExactFileStatus.UNRESOLVED) {
                previousMatches[entry.name]?.copy(stale = true)?.also { retained++ } ?: entry
            } else entry
        }
        return if (retained == 0) this else copy(entries = updated, error = "$error；$retained 个文件沿用上次结果")
    }
}

data class ExactFileEntry(
    val name: String,
    val status: ExactFileStatus,
    val url: String? = null,
    val stale: Boolean = false
)

enum class ExactFileStatus { FOUND, MISSING, INVALID, UNRESOLVED }

object WikiExactFileLookup {
    private const val MAX_TITLES = 50
    private const val MAX_PAGES = 64
    private const val MAX_ENCODED_TITLES_LENGTH = 6_000
    private const val ENCODED_PIPE_LENGTH = 3 // %7C
    private const val MAX_NAME_BYTES = 255
    private const val FILE_NAMESPACE_ID = 6

    private const val SEPARATORS = """\r\n,，、;；"""
    private const val FIELD_SPACE = """[\p{Z}\t\u000B\f\uFEFF]"""
    private const val FILE_NAMESPACES = "File|文件|檔案|档案|Image|图像|圖像"
    // A quoted field consumes its separators and uses doubled quotes for literal quotes.
    private val fileListEntry = Regex(
        """(?:^|[$SEPARATORS])$FIELD_SPACE*(?:"((?:[^"]++|"")*+)"(?=$FIELD_SPACE*(?:[$SEPARATORS]|\z))|([^$SEPARATORS]+))"""
    )
    private val pastedNamespace = Regex("""^(?:$FILE_NAMESPACES)$FIELD_SPACE*[:：]""", RegexOption.IGNORE_CASE)
    // MediaWiki uses an ASCII colon for namespace syntax; a fullwidth colon can occur in an article title.
    private val wikiFileNamespace = Regex("""^(?:$FILE_NAMESPACES): *""", RegexOption.IGNORE_CASE)
    private val titleSpace = Regex("""[_\p{Z}\t\n\u000B\f\r\uFEFF]+""")
    private val invalidTitle = Regex("""[<>\[\]\{\}|#\u0000-\u0008\u000E-\u001F\u007F]""")

    suspend fun lookup(input: String, fetch: suspend (String) -> String?): ExactFileLookupResult =
        lookupWithFreshness(input) { url -> fetch(url)?.let { PublicWikiRead(it) } }

    internal suspend fun lookupWithFreshness(input: String, fetch: suspend (String) -> PublicWikiRead?): ExactFileLookupResult =
        lookupEntries(parseEntries(input), fetch)

    // The voice parser has already removed the outer namespace. Keep any prefix in the actual filename.
    internal suspend fun lookupLiteralFile(name: String, fetch: suspend (String) -> String): ExactFileLookupResult =
        lookupEntries(mutableListOf(fileEntry(name, titleKey(name)))) { url -> PublicWikiRead(fetch(url)) }

    private suspend fun lookupEntries(
        entries: MutableList<ExactFileEntry>,
        fetch: suspend (String) -> PublicWikiRead?
    ): ExactFileLookupResult {
        currentCoroutineContext().ensureActive()
        val batch = mutableListOf<Int>()
        var encodedLength = 0
        var usedStale = false
        fun finish(failure: Exception?): ExactFileLookupResult {
            val stale = when {
                !usedStale -> null
                entries.any { it.stale } -> WikiLookupIssue.Reason.PREVIOUS to "部分结果来自上次查询"
                else -> WikiLookupIssue.Reason.VERIFY to "Wiki 暂时无法核实文件，请稍后重试"
            }
            val diagnostic = failure?.let { it.message?.takeIf(String::isNotBlank) ?: "Wiki 文件查询失败" }
            val message = listOfNotNull(diagnostic, stale?.second).joinToString("；").ifEmpty { null }
            return ExactFileLookupResult(entries, message, failure?.wikiLookupIssue() ?: stale?.first)
        }
        for (index in entries.indices) {
            val entry = entries[index]
            if (entry.status == ExactFileStatus.INVALID) continue
            val titleLength = URLEncoder.encode("File:${entry.name}", "UTF-8").length
            val exceedsLength = encodedLength + ENCODED_PIPE_LENGTH + titleLength > MAX_ENCODED_TITLES_LENGTH
            if (batch.isNotEmpty() && (batch.size == MAX_TITLES || exceedsLength)) {
                val outcome = lookupBatch(batch, entries, fetch)
                usedStale = usedStale || outcome.usedStale
                if (outcome.failure != null) return finish(outcome.failure)
                batch.clear()
                encodedLength = 0
            }
            encodedLength += titleLength + if (batch.isEmpty()) 0 else ENCODED_PIPE_LENGTH
            batch.add(index)
        }
        val outcome = if (batch.isEmpty()) BatchOutcome(null, false) else lookupBatch(batch, entries, fetch)
        usedStale = usedStale || outcome.usedStale
        currentCoroutineContext().ensureActive()
        return finish(outcome.failure)
    }

    private suspend fun parseEntries(input: String): MutableList<ExactFileEntry> {
        val context = currentCoroutineContext()
        context.ensureActive()
        val entries = mutableListOf<ExactFileEntry>()
        val validKeys = mutableSetOf<String>()
        val invalidNames = mutableSetOf<String>()
        for (field in fileListEntry.findAll(input)) {
            context.ensureActive()
            val quoted = field.groups[1]?.value
            val name = (quoted?.replace("\"\"", "\"") ?: field.groupValues[2])
                .trimStart { it.isWhitespace() || it == '\uFEFF' }
                .replaceFirst(pastedNamespace, "")
                .trim { it.isWhitespace() || it == '\uFEFF' }
            val key = titleKey(name)
            if (key.isEmpty()) continue
            val entry = fileEntry(name, key)
            val first = if (entry.status == ExactFileStatus.INVALID) invalidNames.add(name) else validKeys.add(key)
            if (first) entries.add(entry)
        }
        return entries
    }

    private fun fileEntry(name: String, key: String): ExactFileEntry {
        val invalid = key.isEmpty() || key == "." || key == ".." || invalidTitle.containsMatchIn(name) ||
            name.toByteArray(Charsets.UTF_8).size > MAX_NAME_BYTES
        return ExactFileEntry(name, if (invalid) ExactFileStatus.INVALID else ExactFileStatus.UNRESOLVED)
    }

    private data class BatchOutcome(val failure: Exception?, val usedStale: Boolean)

    private suspend fun lookupBatch(
        batch: List<Int>,
        entries: MutableList<ExactFileEntry>,
        fetch: suspend (String) -> PublicWikiRead?
    ): BatchOutcome {
        val titles = batch.joinToString("|") { "File:${entries[it].name}" }
        val aliases = mutableMapOf<String, String>()
        val confirmed = mutableMapOf<String, ExactFileEntry>()
        val seenCursors = mutableSetOf<Continuation>()
        var stale: Boolean? = null
        val failure = try {
            var cursor: Continuation? = null
            do {
                currentCoroutineContext().ensureActive()
                val url = buildWikiUrl(
                    WikiEngineCore.API_BASE_URL,
                    "action" to "query", "prop" to "imageinfo", "iiprop" to "url", "redirects" to "1",
                    "titles" to titles, "format" to "json", "formatversion" to "2",
                    "continue" to cursor?.generic, "iicontinue" to cursor?.imageInfo
                )
                val response = fetch(url) ?: throw WikiQueryFailure("Wiki 文件查询请求失败")
                currentCoroutineContext().ensureActive()
                if (stale != null && stale != response.stale) {
                    // A cached continuation can contradict fresher rows, aliases or the order upstream used.
                    throw WikiQueryFailure("Wiki 分页结果的新旧状态不一致，部分文件未查完", issue = WikiLookupIssue.Reason.STALE)
                }
                val root = responseObject(response.body)
                val query = root["query"] as? JsonObject ?: invalidResponse()
                val pages = query["pages"] as? JsonArray ?: invalidResponse()
                stale = response.stale
                for ((from, to) in titleAliases(query)) aliases.putIfAbsent(from, to)
                var malformedRow: WikiQueryFailure? = null
                for (row in pages) {
                    val page = try { pageMatch(row) } catch (failure: WikiQueryFailure) {
                        if (malformedRow == null) malformedRow = failure
                        continue
                    } ?: continue
                    if (response.stale && page.status != ExactFileStatus.FOUND) continue
                    val key = wikiTitleKey(page.name)
                    if (confirmed[key]?.status != ExactFileStatus.FOUND) confirmed[key] = page
                }
                malformedRow?.let { throw it }
                // These rows are still valid when the server supplies a broken next cursor.
                cursor = continuation(root)
                if (cursor != null && !seenCursors.add(cursor)) {
                    throw WikiQueryFailure("Wiki 文件查询重复返回分页标记", issue = WikiLookupIssue.Reason.TOKEN)
                }
                if (seenCursors.size >= MAX_PAGES) throw WikiQueryFailure("Wiki 文件查询分页过多", issue = WikiLookupIssue.Reason.TOKEN)
            } while (cursor != null)
            null
        } catch (failure: CancellationException) {
            throw failure
        } catch (failure: Exception) {
            failure
        }

        currentCoroutineContext().ensureActive()
        val usedStale = stale == true
        val uncheckedStatus = if (failure == null && !usedStale) ExactFileStatus.MISSING else ExactFileStatus.UNRESOLVED
        for (index in batch) {
            val entry = entries[index]
            val title = resolvedTitle(wikiTitleKey("File:${entry.name}"), aliases)
            entries[index] = title?.let(confirmed::get)?.copy(name = entry.name, stale = usedStale)
                ?: entry.copy(status = uncheckedStatus)
        }
        return BatchOutcome(failure, usedStale)
    }

    private fun responseObject(body: String?): JsonObject {
        val text = body?.trimStart { it.isWhitespace() || it == '\uFEFF' }
        if (text.isNullOrBlank()) throw WikiQueryFailure("Wiki 文件查询请求失败")
        if (text.startsWith('<')) throw WikiQueryFailure("Wiki 文件查询返回了 HTML", issue = WikiLookupIssue.Reason.HTML)
        val root = try {
            SharedJson.parseToJsonElement(text) as? JsonObject
        } catch (failure: IllegalArgumentException) {
            throw WikiQueryFailure("Wiki 文件查询响应不是有效 JSON", failure, issue = WikiLookupIssue.Reason.JSON)
        } ?: invalidResponse()
        root["error"]?.let { throw WikiQueryFailure("Wiki 文件查询接口错误：$it", issue = WikiLookupIssue.Reason.API) }
        root["errors"]?.let {
            if (it !is JsonArray || it.isNotEmpty()) throw WikiQueryFailure("Wiki 文件查询接口错误：$it", issue = WikiLookupIssue.Reason.API)
        }
        return root
    }

    private fun titleAliases(query: JsonObject): Map<String, String> = buildMap {
        for (key in listOf("normalized", "redirects")) {
            val value = query[key] ?: continue
            for (element in value as? JsonArray ?: invalidResponse()) {
                val mapping = element as? JsonObject ?: invalidResponse()
                val from = wikiTitleKey(mapping["from"].nonBlankString() ?: invalidResponse())
                val to = wikiTitleKey(mapping["to"].nonBlankString() ?: invalidResponse())
                if (from != to) put(from, to)
            }
        }
    }

    private fun pageMatch(element: JsonElement): ExactFileEntry? {
        val page = element as? JsonObject ?: invalidResponse()
        val title = page["title"].nonBlankString() ?: invalidResponse()
        if (page["invalid"] == JsonPrimitive(true)) return ExactFileEntry(title, ExactFileStatus.INVALID)
        val namespace = (page["ns"] as? JsonPrimitive)?.takeUnless { it.isString }?.content?.toIntOrNull()
            ?: invalidResponse()
        if (namespace != FILE_NAMESPACE_ID) return ExactFileEntry(title, ExactFileStatus.MISSING)

        val imageInfo = page["imageinfo"]?.let { it as? JsonArray ?: invalidResponse() }
        val image = imageInfo?.firstOrNull()
        if (image != null) {
            val rawUrl = (image as? JsonObject)?.get("url").nonBlankString()?.trim() ?: invalidResponse()
            val url = if (rawUrl.startsWith("//")) "https:$rawUrl" else rawUrl
            if (url.toHttpUrlOrNull() == null) invalidResponse()
            return ExactFileEntry(title, ExactFileStatus.FOUND, url)
        }
        // A row without imageinfo may receive metadata on a later page.
        return if (page["missing"] == JsonPrimitive(true)) ExactFileEntry(title, ExactFileStatus.MISSING) else null
    }

    private data class Continuation(val generic: String?, val imageInfo: String)

    private fun continuation(root: JsonObject): Continuation? {
        val value = root["continue"] ?: return null
        val cursor = value as? JsonObject ?: invalidContinuation()
        if (cursor.keys.any { it != "continue" && it != "iicontinue" }) invalidContinuation()
        val imageInfo = cursor["iicontinue"].nonBlankString() ?: invalidContinuation()
        val generic = cursor["continue"]?.let { it.nonBlankString() ?: invalidContinuation() }
        return Continuation(generic, imageInfo)
    }

    private fun resolvedTitle(start: String, aliases: Map<String, String>): String? {
        val seen = mutableSetOf<String>()
        var title = start
        while (seen.add(title)) title = aliases[title] ?: return title
        return null
    }

    private fun wikiTitleKey(title: String): String = titleKey(title).replaceFirst(wikiFileNamespace, "File:")

    private fun titleKey(title: String): String =
        Normalizer.normalize(title, Normalizer.Form.NFC).replace(titleSpace, " ").trim()

    private fun JsonElement?.nonBlankString(): String? =
        (this as? JsonPrimitive)?.takeIf { it.isString }?.content?.takeIf(String::isNotBlank)

    private fun invalidResponse(): Nothing = throw WikiQueryFailure("Wiki 未返回有效的文件列表", issue = WikiLookupIssue.Reason.FILES)

    private fun invalidContinuation(): Nothing = throw WikiQueryFailure("Wiki 文件查询返回了无效的分页标记", issue = WikiLookupIssue.Reason.TOKEN)
}
