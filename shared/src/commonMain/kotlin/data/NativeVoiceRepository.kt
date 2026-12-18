package data

import java.io.File
import java.io.InterruptedIOException
import java.net.SocketException
import java.net.UnknownHostException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import util.HttpStatusFailure
import util.buildParseUrl
import util.buildWikiUrl

/** [readWiki] reads anonymous Wiki metadata and must reject stale fallback bodies with [WikiMetadataCooldown]. */
class NativeVoiceRepository internal constructor(
    cacheDir: File,
    private val readWiki: suspend (String, Boolean) -> String,
    private val waitForIndexRead: suspend (Long) -> Unit,
    private val nanoTime: () -> Long = System::nanoTime,
    private val readCachedPages: (suspend (List<String>) -> Map<String, String>)? = null,
    private val nowMillis: () -> Long = System::currentTimeMillis,
    private val edgeBudgetMs: Long = EDGE_BUDGET_MS
) {
    constructor(cacheDir: File, readWiki: suspend (String, Boolean) -> String) : this(cacheDir, readWiki, { delay(it) })

    private val cache = NativeVoiceCache(cacheDir)
    private val catalogLock = Mutex()
    private val pageRequest = Mutex()
    private var lastIndexReadAt: Long? = null

    suspend fun clearCache(): Unit = withContext(Dispatchers.IO) { cache.clear() }

    suspend fun catalog(forceRefresh: Boolean = false): List<String> = loadCatalog(forceRefresh, cache.generation)

    private suspend fun loadCatalog(forceRefresh: Boolean, generation: Long): List<String> =
        withContext(Dispatchers.IO) {
            val roles = if (forceRefresh) catalogLock.withLock {
                NativeVoiceCatalog.refresh { readJson(it, true).requireWikiSuccess() }
                    .also { cache.writeCatalog(it, generation) }
            } else cache.readCatalog()
            roles.map { it.title }
        }

    suspend fun sections(character: String, forceRefresh: Boolean = false): List<NativeVoiceSection> =
        loadSections(character, forceRefresh, indexing = false, generation = cache.generation)

    private suspend fun loadSections(
        character: String,
        forceRefresh: Boolean,
        indexing: Boolean,
        generation: Long,
        revalidateExpired: Boolean = false
    ): List<NativeVoiceSection> = withContext(Dispatchers.IO) {
        val title = character.trim()
        require(isNativeVoiceRoleTitle(title)) { "无效的角色名称" }
        if (!forceRefresh && !indexing) {
            cache.readPage(title)?.takeIf { !it.isMissing || it.isFresh(nowMillis()) }
                ?.let { return@withContext it.sections }
        }

        // Scope the request to its caller, and recheck after queued detail/index work.
        pageRequest.withLock {
            val local = cache.readPage(title)
            val fresh = local?.isFresh(nowMillis()) == true
            if (!forceRefresh && local != null && (fresh || !indexing && !local.isMissing)) {
                return@withLock local.sections
            }
            val refreshRead = forceRefresh || revalidateExpired || local != null && !fresh
            val next = fetchSections(title) { url ->
                if (indexing) lastIndexReadAt?.let { previous ->
                    val remaining = INDEX_GAP_MS - (nanoTime() - previous) / 1_000_000L
                    if (remaining > 0) waitForIndexRead(remaining)
                }
                currentCoroutineContext().ensureActive()
                try {
                    readJson(url, refreshRead).requireWikiSuccess()
                } finally {
                    if (indexing) lastIndexReadAt = nanoTime()
                }
            }
            if (next.isEmpty() && forceRefresh && local?.isMissing == false) {
                throw WikiQueryFailure("Wiki 未找到此角色的语音页", issue = WikiLookupIssue.Reason.PAGE)
            }
            cache.writePage(title, next, nowMillis(), generation)
            next
        }
    }

    /** Match local chapters first, then fill misses and revalidate expired entries. */
    suspend fun search(
        query: String,
        onProgress: (NativeVoiceSearchResult) -> Unit = {}
    ): NativeVoiceSearchResult {
        val context = currentCoroutineContext()
        context.ensureActive()
        val keyword = query.trim()
        if (keyword.isEmpty()) return NativeVoiceSearchResult(emptyList(), 0, 0)

        val generation = cache.generation
        val characters = loadCatalog(forceRefresh = false, generation = generation)
        val pending = linkedMapOf<String, Boolean>()
        val siteCandidates = mutableListOf<String>()
        val hits = linkedMapOf<String, List<NativeVoiceHit>>()
        val scanned = mutableSetOf<String>()
        var failed = 0

        suspend fun scan(character: String, chapters: List<NativeVoiceSection>, fresh: Boolean = true) {
            hits[character] = matchingLines(character, chapters, keyword)
            if (fresh) scanned.add(character)
        }

        fun publish(message: String? = null, issue: WikiLookupIssue? = null): NativeVoiceSearchResult {
            context.ensureActive()
            return NativeVoiceSearchResult(hits.values.flatten(), scanned.size, characters.size, message, issue).also {
                onProgress(it)
                context.ensureActive()
            }
        }

        for (character in characters) {
            val local = withContext(Dispatchers.IO) { cache.readPage(character) }
            val fresh = local?.isFresh(nowMillis()) == true
            if (local != null && (fresh || !local.isMissing)) scan(character, local.sections, fresh)
            if (!fresh) {
                pending[character] = local != null
                // Only Wiki can re-confirm an expired absence. An older edge copy may still have the removed page.
                if (local?.isMissing != true && character.length <= SITE_TITLE_LIMIT && ':' !in character) {
                    siteCandidates += character
                }
            }
        }
        if (pending.isEmpty()) return publish()
        if (hits.isNotEmpty()) publish()

        val warmed = readIndexCache(siteCandidates, generation) { batch ->
            for ((character, chapters) in batch) scan(character, chapters)
            publish()
        }

        val cold = pending.keys.filterNot(warmed::contains)
        for ((index, character) in cold.withIndex()) {
            context.ensureActive()
            val chapters = try {
                loadSections(
                    character, forceRefresh = false, indexing = true, generation = generation,
                    revalidateExpired = pending.getValue(character)
                )
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                if (error.isVoiceCooldown()) return publish("Wiki 正在冷却，已保留部分搜索结果。请稍后重试。", WikiLookupIssue.Reason.LIMITED)
                if (error is WikiProbePending) return publish(error.message, error.wikiLookupIssue())
                if (error.isVoiceServiceUnavailable()) {
                    return publish("Wiki 暂时不可用，已停止继续查询。请稍后重试。", WikiLookupIssue.Reason.PAUSED)
                }
                failed++
                null
            }
            if (chapters != null) scan(character, chapters)
            if ((index == 0 || (index + 1) % 4 == 0) && index < cold.lastIndex) publish()
        }
        return if (failed == 0) publish() else publish(
            "有 $failed 个角色的台词未能读取，可重试搜索。", WikiLookupIssue.Incomplete(failed)
        )
    }

    private suspend fun readIndexCache(
        pending: List<String>,
        generation: Long,
        onBatch: suspend (Map<String, List<NativeVoiceSection>>) -> Unit
    ): Set<String> {
        val read = readCachedPages ?: return emptySet()
        if (pending.isEmpty()) return emptySet()
        val accepted = mutableSetOf<String>()
        try {
            withTimeout(edgeBudgetMs) {
                for (batch in pending.chunked(WikiCachedVoicePages.BATCH_SIZE)) {
                    val pages = try {
                        read(batch)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        // This service is optional. Any role without a validated page still uses the Wiki.
                        break
                    }
                    val verified = validateEdgeBatch(batch, pages, generation)
                    if (verified.isNotEmpty()) {
                        onBatch(verified)
                        accepted.addAll(verified.keys)
                    }
                }
            }
        } catch (_: TimeoutCancellationException) {
            // An expired optional budget falls back; a cancelled search must not start direct reads.
            currentCoroutineContext().ensureActive()
        }
        return accepted
    }

    private suspend fun validateEdgeBatch(
        batch: List<String>,
        pages: Map<String, String>,
        generation: Long
    ): Map<String, List<NativeVoiceSection>> {
        val verifiedPages = linkedMapOf<String, List<NativeVoiceSection>>()
        for (character in batch) {
            val tree = pages[character] ?: continue
            val sections = try {
                withContext(Dispatchers.Default) { parseNativeVoiceTree(tree) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                continue
            }
            if (sections.none { it.lines.isNotEmpty() }) continue
            val verified = withContext(Dispatchers.IO) {
                pageRequest.withLock {
                    val local = cache.readPage(character)
                    val now = nowMillis()
                    when {
                        local?.isFresh(now) == true -> local.sections
                        local?.isMissing == true -> null
                        else -> sections.also { cache.writePage(character, it, now, generation) }
                    }
                }
            }
            if (verified != null) verifiedPages[character] = verified
        }
        return verifiedPages
    }

    /** Resolve one literal filename when the player asks for it. Subtitle paths never call this. */
    suspend fun audioUrl(fileName: String, forceRefresh: Boolean = false): String {
        if (fileName.isBlank() || fileName.length > 300) throw WikiQueryFailure("无效的语音文件名", issue = WikiLookupIssue.Reason.NAME)
        val result = WikiExactFileLookup.lookupLiteralFile(fileName) { readWiki(it, forceRefresh) }
        val entry = result.entries.singleOrNull()
        if (entry?.status == ExactFileStatus.FOUND && entry.url != null) return entry.url
        result.error?.let { throw WikiQueryFailure(it, issue = result.issue ?: WikiLookupIssue.Reason.UNKNOWN) }
        throw when (entry?.status) {
            ExactFileStatus.INVALID, null -> WikiQueryFailure("无效的语音文件名", issue = WikiLookupIssue.Reason.NAME)
            ExactFileStatus.MISSING -> WikiQueryFailure("Wiki 未找到此语音文件", issue = WikiLookupIssue.Reason.FILE)
            else -> WikiQueryFailure("无法取得语音文件地址", issue = WikiLookupIssue.Reason.ADDRESS)
        }
    }

    private suspend fun fetchSections(character: String, read: suspend (String) -> JsonObject): List<NativeVoiceSection> {
        val pageTitle = "$character/语音台词"
        val directUrl = buildParseUrl(WikiEngineCore.API_BASE_URL, pageTitle, "parsetree")
        // Only a missing title or a received page with unusable identity/content merits an ID lookup.
        val directError = try {
            val response = read(directUrl)
            try {
                return parseSections(response, pageTitle)
            } catch (error: WikiQueryFailure) {
                error
            }
        } catch (error: WikiMetadataApiFailure) {
            if (error.code != "missingtitle") throw error
            error
        }

        val page = resolveVoicePage(character, pageTitle, read)
        if (page == null) {
            if (directError is WikiMetadataApiFailure && directError.code == "missingtitle") return emptyList()
            throw directError
        }
        val pageIdUrl = buildWikiUrl(
            WikiEngineCore.API_BASE_URL,
            "action" to "parse", "pageid" to page.pageId.toString(), "prop" to "parsetree", "format" to "json"
        )
        return parseSections(read(pageIdUrl), page.title, page.pageId)
    }

    private suspend fun resolveVoicePage(
        character: String,
        pageTitle: String,
        read: suspend (String) -> JsonObject
    ): NativeVoiceRole? {
        val url = buildWikiUrl(
            WikiEngineCore.API_BASE_URL, "action" to "query", "titles" to "$pageTitle|$character", "format" to "json"
        )
        val root = read(url)
        if ("continue" in root) invalidVoiceLookup()
        val query = root["query"] as? JsonObject ?: invalidVoiceLookup()
        val rows = when (val pages = query["pages"]) {
            is JsonObject -> pages.values
            is JsonArray -> pages
            else -> invalidVoiceLookup()
        }
        val voiceKey = pageTitle.voiceTitleKey()
        val characterKey = character.voiceTitleKey()
        var voicePage: NativeVoiceRole? = null
        var voiceMissing = false
        var characterExists = false
        for (element in rows) {
            val row = element as? JsonObject ?: invalidVoiceLookup()
            val title = row["title"].nativeVoiceString()?.takeIf { it.isNotBlank() } ?: invalidVoiceLookup()
            val key = title.voiceTitleKey()
            if (key == characterKey && row["pageid"].voicePageId() != null) characterExists = true
            if (key != voiceKey) continue
            if (row["ns"]?.let { it != JsonPrimitive(0) } == true || "invalid" in row) invalidVoiceLookup()
            val pageId = row["pageid"].voicePageId()
            if (row["missing"] == JsonPrimitive("") || row["missing"] == JsonPrimitive(true)) {
                if (pageId != null) invalidVoiceLookup()
                voiceMissing = true
            } else {
                voicePage = NativeVoiceRole(pageId ?: invalidVoiceLookup(), title)
            }
        }
        voicePage?.let {
            if (voiceMissing) invalidVoiceLookup()
            return it
        }
        if (voiceMissing && !characterExists) return null

        // Older pages may be listed under the bare name; a normal character article alone proves nothing.
        val voiceMembers = NativeVoiceCatalog.readCategory("语音台词", VOICE_CATEGORY_LIMIT, read)
        val member = voiceMembers.firstOrNull { it.title.voiceTitleKey() == voiceKey }
            ?: voiceMembers.firstOrNull { it.title.voiceTitleKey() == characterKey }
        if (member != null) return member
        if (voiceMissing) return null
        invalidVoiceLookup()
    }

    private suspend fun parseSections(root: JsonObject, pageTitle: String, pageId: Long? = null): List<NativeVoiceSection> {
        val parse = root["parse"] as? JsonObject ?: throw WikiQueryFailure("Wiki 未返回语音页", issue = WikiLookupIssue.Reason.PAGE)
        val returnedTitle = parse["title"]?.let { it.nativeVoiceString() ?: throw WikiQueryFailure("Wiki 返回了无效的语音页标题", issue = WikiLookupIssue.Reason.VOICE_INVALID) }
        val returnedId = parse["pageid"].voicePageId()
        if (returnedTitle != null && returnedTitle.voiceTitleKey() != pageTitle.voiceTitleKey() ||
            pageId != null && (if ("pageid" in parse) returnedId != pageId else returnedTitle == null)
        ) {
            throw WikiQueryFailure("Wiki 返回了其他角色的语音页", issue = WikiLookupIssue.Reason.VOICE_INVALID)
        }
        val tree = (parse["parsetree"] as? JsonObject)?.get("*").nativeVoiceString()
            ?: throw WikiQueryFailure("Wiki 未返回语音台词结构", issue = WikiLookupIssue.Reason.VOICE_INVALID)
        val entries = parseNativeVoiceTree(tree)
        if (entries.none { it.lines.isNotEmpty() }) throw WikiQueryFailure("语音页未解析到台词", issue = WikiLookupIssue.Reason.LINES)
        return entries
    }

    private fun invalidVoiceLookup(): Nothing = throw WikiQueryFailure("Wiki 未返回有效的语音页查询结果", issue = WikiLookupIssue.Reason.VOICE_INVALID)

    private suspend fun readJson(url: String, forceRefresh: Boolean): JsonObject {
        val body = readWiki(url, forceRefresh)
        currentCoroutineContext().ensureActive()
        if (body.length > MAX_WIKI_BODY_CHARS) throw WikiQueryFailure("Wiki 语音响应过大", issue = WikiLookupIssue.Reason.VOICE_INVALID)
        val text = body.trimStart { it.isWhitespace() || it == '\uFEFF' }
        return try {
            SharedJson.parseToJsonElement(text) as? JsonObject
        } catch (error: IllegalArgumentException) {
            throw WikiQueryFailure("Wiki 未返回有效的语音 JSON", error, issue = WikiLookupIssue.Reason.JSON)
        } ?: throw WikiQueryFailure("Wiki 未返回有效的语音 JSON", issue = WikiLookupIssue.Reason.JSON)
    }

    companion object {
        fun usingSiteCache(cacheDir: File, readWiki: suspend (String, Boolean) -> String): NativeVoiceRepository =
            NativeVoiceRepository(cacheDir, readWiki, waitForIndexRead = { delay(it) }, readCachedPages = WikiCachedVoicePages::read)

        private const val MAX_WIKI_BODY_CHARS = 4 * 1024 * 1024
        private const val EDGE_BUDGET_MS = 2_500L
        private const val INDEX_GAP_MS = 750L
        private const val SITE_TITLE_LIMIT = 80
        private const val VOICE_CATEGORY_LIMIT = 1_024
    }
}

internal fun JsonElement?.nativeVoiceString(): String? = (this as? JsonPrimitive)?.takeIf { it.isString }?.content

private fun JsonElement?.voicePageId(): Long? =
    (this as? JsonPrimitive)?.takeUnless { it.isString }?.content?.toLongOrNull()?.takeIf { it > 0 }

private fun String.voiceTitleKey(): String = replace('_', ' ').trim()

private fun JsonObject.errorCode(): String? =
    this["error"]?.let { (it as? JsonObject)?.get("code").nativeVoiceString() ?: "" }

private fun JsonObject.requireWikiSuccess(): JsonObject {
    val code = errorCode() ?: return this
    throw WikiMetadataApiFailure(code.ifBlank { null })
}

private fun Exception.isVoiceCooldown(): Boolean = when (this) {
    is WikiMetadataCooldown -> true
    is WikiMetadataApiFailure -> code == "ratelimited" || code == "toomanyconcurrent" || code == "maxlag"
    is HttpStatusFailure -> status == 403 || status == 429 || status == 567
    else -> false
}

private fun Exception.isVoiceServiceUnavailable(): Boolean = when (this) {
    is HttpStatusFailure -> status == 408 || status in 500..599
    is UnknownHostException, is SocketException, is InterruptedIOException -> true
    else -> false
}

private suspend fun matchingLines(
    role: String,
    chapters: List<NativeVoiceSection>,
    keyword: String
): List<NativeVoiceHit> = withContext(Dispatchers.Default) {
    val context = currentCoroutineContext()
    buildList {
        for ((chapterIndex, chapter) in chapters.withIndex()) {
            val chapterMatches = chapter.title.contains(keyword, ignoreCase = true)
            for ((lineIndex, line) in chapter.lines.withIndex()) {
                context.ensureActive()
                if (chapterMatches || line.category.contains(keyword, ignoreCase = true) ||
                    line.cnText.contains(keyword, ignoreCase = true) || line.jpText.contains(keyword, ignoreCase = true) ||
                    line.enText.contains(keyword, ignoreCase = true)
                ) add(NativeVoiceHit(role, chapter.title, line, chapterIndex, lineIndex))
            }
        }
    }
}
