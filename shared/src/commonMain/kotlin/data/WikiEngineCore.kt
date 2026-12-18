package data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.text.Normalizer
import java.util.concurrent.ConcurrentHashMap
import util.DownloadDirectoryFailure
import util.HttpStatusFailure
import util.buildWikiUrl
import util.atomicReplaceFile

/**
 * Wiki API 核心业务逻辑 —— 纯函数集合，不持有状态。
 *
 * 每个函数接收 [client] / [jsonParser] / [fetchStringFn] 等参数，
 * 由各平台的 WikiEngine 负责提供具体实现。
 */
class WikiQueryFailure(
    message: String,
    cause: Throwable? = null,
    val issue: WikiLookupIssue = WikiLookupIssue.Reason.UNKNOWN
) : IOException(message, cause)

/** A finalized batch with per-file failures. [missingCount] is included in [failedCount]. */
class ResourceDownloadBatchFailure(
    message: String,
    cause: Throwable?,
    val completedFiles: List<File>,
    val failedCount: Int,
    val missingCount: Int
) : IOException(message, cause)

object WikiEngineCore {

    const val API_BASE_URL = "https://wiki.biligame.com/klbq/api.php"

    private val downloadDirectoryLocks = ConcurrentHashMap<String, Mutex>()
    private const val DOWNLOAD_MANIFEST = ".calabiyau-downloads.tsv"
    private const val DOWNLOAD_NAME_CHAR_BUDGET = 180
    private const val DOWNLOAD_NAME_BYTE_BUDGET = 255
    private const val LEGACY_DOWNLOAD_NAME_CHAR_LIMIT = 255
    private const val MAX_WIKI_LIST_PAGES = 128
    private const val MAX_IMAGEINFO_PAGES = 64
    private val downloadExtensionRegex = Regex("[a-z0-9]{1,10}")
    private val downloadDeviceNameRegex = Regex("""(?i)(con|prn|aux|nul|conin\$|conout\$|(?:com|lpt)[1-9¹²³])""")
    private val manifestSha256Regex = Regex("[a-f0-9]{64}")
    private val namedDownloadKeyRegex = Regex("named:[a-f0-9]{64}")

    // ========== 角色名缓存（双平台共享语义，但各自持有实例） ==========

    /** PublicWikiMetadata shares the two underlying directory reads between active callers. */
    class CharacterNameCache(initialNames: Set<String> = emptySet()) {
        @Volatile var cache: Set<String> = initialNames.toSet()
            private set

        suspend fun ensure(getAllNames: suspend () -> List<String>) {
            if (cache.isNotEmpty()) return
            val names = getAllNames().toSet()
            currentCoroutineContext().ensureActive()
            synchronized(this) {
                if (cache.isEmpty()) cache = names
            }
        }
    }

    // ========== 公共业务函数 ==========

    suspend fun lookupExactFiles(
        input: String,
        metadata: PublicWikiMetadata,
        forceRefresh: Boolean = false
    ): ExactFileLookupResult = WikiExactFileLookup.lookupWithFreshness(input) { url -> metadata.get(url, forceRefresh) }

    /**
     * 获取所有角色名（合并 "晶源体" 与 "超弦体" 分类），并行请求。
     */
    suspend fun getAllCharacterNames(
        fetchStringFn: suspend (String) -> String?,
        jsonParser: Json
    ): List<String> = withContext(Dispatchers.IO) {
        val (a, b) = awaitAll(
            async { getCharacterNames("Category:晶源体", fetchStringFn, jsonParser) },
            async { getCharacterNames("Category:超弦体", fetchStringFn, jsonParser) }
        )
        (a + b).toSortedSet().toList()
    }

    private suspend fun getCharacterNames(
        categoryName: String,
        fetchStringFn: suspend (String) -> String?,
        jsonParser: Json
    ): List<String> = fetchPagedCategoryMembers(categoryName, 0, "page", fetchStringFn, jsonParser)

    /**
     * 搜索并分组角色分类。
     */
    suspend fun searchAndGroupCharacters(
        keyword: String,
        voiceOnly: Boolean = true,
        fetchStringFn: suspend (String) -> String?,
        jsonParser: Json,
        nameCache: CharacterNameCache
    ): List<CharacterGroup> = withContext(Dispatchers.IO) {
        val url = buildWikiUrl(API_BASE_URL, "action" to "query", "list" to "search", "srsearch" to keyword, "srnamespace" to "14", "format" to "json", "srlimit" to "200")

        val rawList = fetchResourcePage(url, "搜索", fetchStringFn, jsonParser).rows.map { it.resourceTitle() }
        val filteredList = if (voiceOnly) rawList.filter { it.endsWith("语音") } else rawList
        if (filteredList.isEmpty()) return@withContext emptyList()
        groupCategories(filteredList, voiceOnly, fetchStringFn, jsonParser, nameCache)
    }

    /**
     * 扫描指定分类的所有子分类（展开树），按层并发发出请求。
     */
    suspend fun scanCategoryTree(
        rootCategory: String,
        fetchStringFn: suspend (String) -> String?,
        jsonParser: Json
    ): List<String> = scanCategoryTrees(listOf(rootCategory), fetchStringFn, jsonParser)

    /** Search families are name-based and need not be linked in the Wiki category tree. */
    suspend fun scanCategoryTrees(
        roots: List<String>,
        fetchStringFn: suspend (String) -> String?,
        jsonParser: Json
    ): List<String> = withContext(Dispatchers.IO) {
        val seeds = roots.distinct()
        val found = ConcurrentHashMap.newKeySet<String>()
        found.addAll(seeds)
        val semaphore = Semaphore(4)
        var currentLayer = seeds
        while (currentLayer.isNotEmpty()) {
            val nextLayer = currentLayer.map { cat ->
                async {
                    semaphore.acquire()
                    try { getCategoryMembers(cat, 14, fetchStringFn, jsonParser) }
                    finally { semaphore.release() }
                }
            }.awaitAll().flatten().filter { found.add(it) }
            currentLayer = nextLayer
        }
        seeds + (found - seeds.toSet()).sorted()
    }

    /**
     * 在 File 命名空间中搜索文件（前缀 + 全文双路径），返回 List<文件名 to CDN URL>。
     */
    suspend fun searchFiles(
        keyword: String,
        audioOnly: Boolean,
        fetchStringFn: suspend (String) -> String?,
        jsonParser: Json
    ): List<Pair<String, String>> = withContext(Dispatchers.IO) {
        // --- 路径 1：allimages 前缀搜索 ---
        val path1 = LinkedHashMap<String, String>()
        val seenPrefixCursors = mutableSetOf<Map<String, String>>()
        var prefixCursor = emptyMap<String, String>()
        do {
            val url = buildWikiUrl(API_BASE_URL, "action" to "query", "list" to "allimages",
                "aiprefix" to keyword, "aiprop" to "url|mime", "ailimit" to "500", "format" to "json",
                *prefixCursor.toList().toTypedArray())
            val page = fetchResourcePage(url, "文件前缀搜索", fetchStringFn, jsonParser)
            prefixCursor = nextResourcePage(page, seenPrefixCursors, MAX_WIKI_LIST_PAGES, "文件前缀搜索")
            for (item in page.rows) {
                val mediaUrl = item["url"].wikiMediaUrl() ?: continue
                if (matchesFileFilter(mediaUrl, item["mime"].wikiNonBlankString(), audioOnly)) {
                    path1[(item.getValue("name") as JsonPrimitive).content] = mediaUrl
                }
            }
        } while (prefixCursor.isNotEmpty())

        // --- 路径 2：search 全文搜索 ---
        val path2 = LinkedHashMap<String, String>()
        val fullTextMatches = mutableSetOf<String>()
        val requestedNames = mutableSetOf<String>()
        val requestedIds = mutableSetOf<Long>()
        val seenSearchCursors = mutableSetOf<Map<String, String>>()
        var searchCursor = mapOf("sroffset" to "0")
        do {
            val url = buildWikiUrl(API_BASE_URL, "action" to "query", "list" to "search", "srsearch" to keyword,
                "srnamespace" to "6", "format" to "json", "srlimit" to "100", *searchCursor.toList().toTypedArray())
            val page = fetchResourcePage(url, "文件全文搜索", fetchStringFn, jsonParser)
            // allimages already supplied the media URL for identical titles. Keep the full-text
            // request and pagination so deduplication cannot discard full-text-only matches.
            val unresolved = page.rows.filter { row ->
                val name = row.resourceTitle().replace(filePrefixRegex, "")
                if (name in path1) {
                    fullTextMatches.add(name)
                    false
                } else {
                    val id = row["pageid"].wikiPageId()
                    requestedNames.add(name) && (id == null || requestedIds.add(id))
                }
            }
            for ((byId, rows) in unresolved.groupBy { it["pageid"].wikiPageId() != null }) {
                val parameter = if (byId) "pageids" else "titles"
                for (chunk in rows.chunked(50)) {
                    val values = chunk.joinToString("|") { row ->
                        if (byId) checkNotNull(row["pageid"].wikiPageId()).toString() else row.resourceTitle()
                    }
                    val details = fetchImageFiles(
                        listOf(parameter to values, "redirects" to "1"), "文件详情", MAX_IMAGEINFO_PAGES,
                        audioOnly, fetchStringFn, jsonParser
                    )
                    for ((name, mediaUrl) in details) {
                        fullTextMatches.add(name)
                        path2.putIfAbsent(name, mediaUrl)
                    }
                }
            }
            if (fullTextMatches.size >= 1000) break
            searchCursor = nextResourcePage(page, seenSearchCursors, MAX_WIKI_LIST_PAGES, "文件全文搜索")
        } while (searchCursor.isNotEmpty())

        val merged = LinkedHashMap<String, String>(path1)
        path2.forEach { (k, v) -> merged.putIfAbsent(k, v) }
        val seenUrls = HashSet<String>()
        merged.entries.filter { seenUrls.add(it.value) }.map { (k, v) -> k to v }
    }

    /**
     * 获取分类下所有文件的详细信息。
     */
    suspend fun fetchFilesInCategory(
        category: String,
        audioOnly: Boolean = true,
        fetchStringFn: suspend (String) -> String?,
        jsonParser: Json
    ): List<Pair<String, String>> = withContext(Dispatchers.IO) {
        getCategoryFilesDetail(category, audioOnly, fetchStringFn, jsonParser)
    }

    /**
     * 直接下载给定的文件列表。进度只统计通过完整性检查的文件；单项失败已结算时保留已完成清单。
     * @throws ResourceDownloadBatchFailure 如果部分或全部文件失败（已验证的路径可从结果读取）。
     */
    suspend fun downloadSpecificFiles(
        files: List<Pair<String, String>>,
        saveDir: File,
        maxConcurrency: Int,
        onLog: (String) -> Unit,
        onProgress: (Int, Int, String) -> Unit,
        downloadFileFn: suspend (String, File) -> Unit,
        manifestFile: File? = null,
        staging: util.ResourceDownloadStaging? = null,
        keepAliases: Boolean = false
    ): List<File> = withContext(Dispatchers.IO) {
        require(maxConcurrency > 0) { "maxConcurrency must be greater than 0" }
        val uniqueFiles = if (keepAliases) files.distinct() else files.distinctBy { it.second }
        val total = uniqueFiles.size
        if (total == 0) return@withContext emptyList()
        val normalizedDir = saveDir.canonicalFile
        val directoryLock = downloadDirectoryLocks.computeIfAbsent(downloadNameKey(normalizedDir.path)) { Mutex() }

        directoryLock.withDownloadLease(staging) {
            if (!normalizedDir.exists() && !normalizedDir.mkdirs()) {
                throw DownloadDirectoryFailure(DownloadDirectoryFailure.Reason.CREATE, "Could not create download directory: $normalizedDir")
            }
            if (!normalizedDir.isDirectory) throw DownloadDirectoryFailure(DownloadDirectoryFailure.Reason.NOT_DIRECTORY, "Download target is not a directory: $normalizedDir")
            staging?.recover()

            val legacyManifest = File(normalizedDir, DOWNLOAD_MANIFEST)
            val requestedRecord = (manifestFile ?: legacyManifest).absoluteFile
            val recordFile = File(checkNotNull(requestedRecord.parentFile).canonicalFile, requestedRecord.name)
            // Android stores records privately. Import a readable old sidecar once, but never write/delete it.
            val manifest = readDownloadManifest(if (recordFile.exists()) recordFile else legacyManifest)
            val diskEntries = normalizedDir.listFiles()?.groupBy { downloadNameKey(it.name) }
                ?: throw DownloadDirectoryFailure(DownloadDirectoryFailure.Reason.READ, "Could not list download directory: $normalizedDir")
            val recordNames = mutableSetOf(downloadNameKey(legacyManifest.name))
            if (recordFile.parentFile == normalizedDir) recordNames.add(downloadNameKey(recordFile.name))
            val usedNames = diskEntries.keys.toMutableSet().apply { addAll(recordNames) }

            suspend fun manifestTarget(entry: DownloadManifestEntry): File? {
                val key = downloadNameKey(entry.name)
                if (key in recordNames) return null
                return resolveDownloadTarget(normalizedDir, entry, diskEntries[key].orEmpty())
            }

            var namesChanged = false
            // A reserved name is owned even while its file is absent. Repair old many-to-one
            // records before allocating anything. Separate on-disk spellings may both be valid.
            for ((name, owners) in manifest.entries.groupBy { downloadNameKey(it.value.name) }) {
                usedNames.add(name)
                if (owners.size == 1) continue
                val exactNames = diskEntries[name].orEmpty().mapTo(mutableSetOf()) { it.name }
                val retainedPaths = mutableSetOf<String>()
                // Prefer the exact owner if a case-insensitive alias matches the same bytes.
                for ((key, entry) in owners.sortedByDescending { it.value.name in exactNames }) {
                    val target = manifestTarget(entry)
                    if (target != null && target.name !in retainedPaths && entry.matches(target)) {
                        retainedPaths.add(target.name)
                    } else {
                        // No matching checksum: keep the existing bytes unclaimed.
                        manifest.remove(key)
                        namesChanged = true
                    }
                }
            }
            val downloads = uniqueFiles.map { (name, url) ->
                val namedKey = namedDownloadKey(name, url)
                val ordinary = manifest[url]
                val sameOrdinaryName = ordinary?.let { entry ->
                    entry.requestedNameKey?.let { it == namedKey } ?: (entry.name == name)
                } == true
                // Reuse the same input name across both modes without coalescing distinct aliases.
                val recordKey = when {
                    namedKey in manifest -> namedKey
                    !keepAliases || sameOrdinaryName -> url
                    else -> namedKey
                }
                val mappedTarget = manifest[recordKey]?.let { manifestTarget(it) }
                if (mappedTarget != null) {
                    return@map ScheduledDownload(url, recordKey, mappedTarget)
                }

                val target = reserveDownloadTarget(normalizedDir, name, url, usedNames)
                manifest[recordKey] = DownloadManifestEntry(
                    target.name, requestedNameKey = namedKey.takeIf { recordKey == url && target.name != name }
                )
                namesChanged = true
                ScheduledDownload(url, recordKey, target)
            }
            // Reserve names once. Skip items and unchanged retries must not republish the record.
            if (namesChanged) writeDownloadManifest(recordFile, manifest)

            val semaphore = Semaphore(maxConcurrency)
            val progressLock = Mutex()
            var completedCount = 0
            var verifiedChanged = false
            val expectedFiles = manifest.toMap()
            val jobs = downloads.map { (url, recordKey, targetFile) ->
                async(Dispatchers.IO) {
                    semaphore.withPermit {
                        val verified = try {
                            val saved = expectedFiles.getValue(recordKey)
                            val valid = saved.matches(targetFile)
                            if (!valid) downloadFileFn(url, targetFile)
                            currentCoroutineContext().ensureActive()
                            val size = targetFile.length()
                            if (!targetFile.isFile || size == 0L) throw IOException("Download produced no file: ${targetFile.name}")
                            if (valid) null else saved.copy(name = targetFile.name, size = size, sha256 = fileSha256(targetFile))
                        } catch (failure: CancellationException) {
                            throw failure
                        } catch (failure: Exception) {
                            val message = failure.missingDownloadStatus()?.let { "源文件已不存在 ($it)" }
                                ?: failure.message ?: failure::class.simpleName.orEmpty()
                            onLog("[错误] ${targetFile.name}: $message")
                            return@withPermit failure
                        }
                        progressLock.withLock {
                            if (verified != null) {
                                manifest[recordKey] = verified
                                verifiedChanged = true
                            }
                            onProgress(++completedCount, total, targetFile.name)
                        }
                        null
                    }
                }
            }
            var interrupted: Throwable? = null
            var recordFailure: Exception? = null
            val outcomes = try {
                jobs.awaitAll()
            } catch (failure: Throwable) {
                interrupted = failure
                jobs.forEach { it.cancel() }
                throw failure
            } finally {
                // A cancelled waiter may return before siblings finish writing their records.
                try {
                    withContext(NonCancellable) {
                        jobs.joinAll()
                        val snapshot = progressLock.withLock { if (verifiedChanged) LinkedHashMap(manifest) else null }
                        if (snapshot != null) writeDownloadManifest(recordFile, snapshot)
                    }
                } catch (failure: Exception) {
                    val original = interrupted
                    if (original == null) {
                        currentCoroutineContext().ensureActive()
                        // Fingerprints are resume bookkeeping. Their write failing does not unsave verified files.
                        recordFailure = failure
                        onLog("[警告] 下载校验记录未保存，已保存的文件仍保留。")
                    } else if (failure !== original) {
                        original.addSuppressed(failure)
                    }
                }
            }
            currentCoroutineContext().ensureActive()
            val failures = outcomes.filterNotNull()
            if (failures.isNotEmpty()) {
                val completedFiles = downloads.filterIndexed { index, _ -> outcomes[index] == null }.map { it.target }
                val missingCount = failures.count { it.missingDownloadStatus() != null }
                val message = "${failures.size} of $total downloads failed"
                throw ResourceDownloadBatchFailure(
                    if (missingCount > 0) "$message · $missingCount 个源文件已不存在" else message,
                    failures.first(), completedFiles, failures.size, missingCount
                ).also { error -> recordFailure?.let(error::addSuppressed) }
            }
            downloads.map { it.target }
        }
    }

    private fun Exception.missingDownloadStatus(): Int? = (this as? HttpStatusFailure)?.status?.takeIf { it == 404 || it == 410 }

    private suspend inline fun <T> Mutex.withDownloadLease(staging: util.ResourceDownloadStaging?, action: () -> T): T =
        withLock { staging?.acquireDirectoryLease().use { action() } }

    private data class ScheduledDownload(val url: String, val recordKey: String, val target: File)
    private data class DownloadManifestEntry(
        val name: String,
        val size: Long? = null,
        val sha256: String? = null,
        // URL-owned rows need this only when the allocated filename no longer identifies the input.
        val requestedNameKey: String? = null
    )

    // Fold for reservation, not for explicit Wiki alias identity. Uppercasing also unifies final sigma.
    private fun downloadNameKey(name: String): String = Normalizer.normalize(
        Normalizer.normalize(name.trimEnd('.', ' '), Normalizer.Form.NFC).lowercase().uppercase(),
        Normalizer.Form.NFC
    )

    private fun isDownloadDeviceName(name: String): Boolean =
        downloadDeviceNameRegex.matches(name.substringBefore('.').trimEnd(' '))

    private fun String.utf8RoundTrip(): String = toByteArray(Charsets.UTF_8).toString(Charsets.UTF_8)

    private fun isSafeStoredDownloadName(name: String): Boolean =
        name.isNotBlank() && name.length <= LEGACY_DOWNLOAD_NAME_CHAR_LIMIT && !name.endsWith('.') && !name.endsWith(' ') &&
            replaceInvalidFileNameCharacters(name) == name && name.utf8RoundTrip() == name && !isDownloadDeviceName(name)

    private fun reserveDownloadTarget(directory: File, name: String, url: String, usedNames: MutableSet<String>): File {
        val cleaned = replaceInvalidFileNameCharacters(name.utf8RoundTrip()).trimStart()
            .trimEnd { it == '.' || it.isWhitespace() }.ifEmpty { "_" }
        val safe = if (isDownloadDeviceName(cleaned)) "_$cleaned" else cleaned
        val dot = safe.lastIndexOf('.')
        val stem = if (dot > 0) safe.substring(0, dot) else safe
        val extension = when {
            dot > 0 -> safe.substring(dot)
            dot == 0 -> ""
            else -> url.substringBefore('?').substringAfterLast('.', "").lowercase()
                .takeIf(downloadExtensionRegex::matches)?.let { ".$it" }.orEmpty()
        }
        var number = 1
        while (true) {
            val suffix = if (number == 1) "" else " ($number)"
            val targetName = fitDownloadName(stem, extension, suffix)
            val target = File(directory, targetName)
            // exists() also covers filesystem aliases not expressible by a portable comparison key.
            if (usedNames.add(downloadNameKey(targetName)) && !target.exists()) return target
            number++
        }
    }

    private fun fitDownloadName(stem: String, extension: String, suffix: String): String {
        // Keep a character for the stem even when the extension itself is too long.
        val charBudget = DOWNLOAD_NAME_CHAR_BUDGET - suffix.length
        val byteBudget = DOWNLOAD_NAME_BYTE_BUDGET - suffix.length
        val fittedExtension = extension.fitUtf8Prefix(charBudget - 1, byteBudget - 1).trimEnd('.', ' ')
        val stemChars = charBudget - fittedExtension.length
        val stemBytes = byteBudget - fittedExtension.toByteArray(Charsets.UTF_8).size
        fun compose(base: String): String {
            val fittedStem = base.fitUtf8Prefix(stemChars, stemBytes).ifEmpty { "_" }
            return "$fittedStem$suffix$fittedExtension".trimEnd('.', ' ').ifEmpty { "_" }
        }
        val candidate = compose(stem)
        return if (isDownloadDeviceName(candidate)) compose("_$stem") else candidate
    }

    private fun String.fitUtf8Prefix(charBudget: Int, byteBudget: Int): String {
        var end = 0
        var bytes = 0
        while (end < length) {
            val char = this[end]
            val charCount = if (char.isHighSurrogate()) 2 else 1
            val byteCount = when {
                charCount == 2 -> 4
                char <= '\u007f' -> 1
                char <= '\u07ff' -> 2
                else -> 3
            }
            if (end + charCount > charBudget || bytes + byteCount > byteBudget) break
            end += charCount
            bytes += byteCount
        }
        return substring(0, end)
    }

    private suspend fun resolveDownloadTarget(directory: File, entry: DownloadManifestEntry, occupants: List<File>): File? {
        val target = File(directory, entry.name)
        occupants.firstOrNull { it.name == entry.name }?.let { exact ->
            return exact.takeIf { it.isFile && it.isDirectDownloadPath() }
        }
        if (occupants.isEmpty()) {
            if (target.exists() || !target.isDirectDownloadPath()) return null
            // Existing legacy files can be larger than the new portable budget. An absent path
            // that cannot fit on this filesystem must be allocated again.
            if (File.separatorChar != '\\' && entry.name.toByteArray(Charsets.UTF_8).size > DOWNLOAD_NAME_BYTE_BUDGET) return null
            return target
        }
        // A case- or normalization-insensitive filesystem may list a different spelling of a
        // recorded file. Reuse it only when both paths identify it and its fingerprint agrees.
        val existing = occupants.singleOrNull() ?: return null
        return existing.takeIf {
            target.isFile && it.isDirectDownloadPath() && target.canonicalFile == it.canonicalFile && entry.matches(it)
        }
    }

    private suspend fun DownloadManifestEntry.matches(file: File): Boolean =
        sha256 != null && size != null && size > 0 && file.isFile && file.length() == size && fileSha256(file) == sha256

    private fun File.isDirectDownloadPath(): Boolean = runCatching {
        isDownloadLink?.let { !it(this) } ?: (canonicalFile == this)
    }.getOrDefault(false)

    // Canonical paths alone can miss Windows and dangling symlinks. Android API 25 has no java.nio.file.
    private val isDownloadLink: ((File) -> Boolean)? by lazy {
        try {
            val toPath = File::class.java.getMethod("toPath")
            val isLink = Class.forName("java.nio.file.Files").getMethod("isSymbolicLink", toPath.returnType)
            val check: (File) -> Boolean = { file -> isLink.invoke(null, toPath.invoke(file)) == true }
            check
        } catch (_: ReflectiveOperationException) {
            null
        }
    }

    private fun namedDownloadKey(name: String, url: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest("${name.length}:$name$url".toByteArray(Charsets.UTF_8))
        val hex = "0123456789abcdef"
        return buildString {
            append("named:")
            for (byte in digest) {
                val value = byte.toInt() and 0xff
                append(hex[value ushr 4])
                append(hex[value and 0xf])
            }
        }
    }

    private suspend fun fileSha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                currentCoroutineContext().ensureActive()
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun readDownloadManifest(file: File): LinkedHashMap<String, DownloadManifestEntry> {
        val result = LinkedHashMap<String, DownloadManifestEntry>()
        if (!file.isFile || !file.isDirectDownloadPath()) return result
        try {
            file.forEachLine { line ->
                val parts = line.split('\t')
                if (parts.size < 2) return@forEachLine
                val targetName = parts[0]
                val recordKey = parts[1]
                if (isSafeStoredDownloadName(targetName) && recordKey.isNotBlank()) {
                    val sha = parts.getOrNull(3)?.takeIf(manifestSha256Regex::matches)
                    val requestedKey = parts.getOrNull(4)?.takeIf(namedDownloadKeyRegex::matches)
                    result[recordKey] = DownloadManifestEntry(targetName, parts.getOrNull(2)?.toLongOrNull(), sha, requestedKey)
                }
            }
        } catch (_: IOException) {
            // Keep entries already parsed if reading the rest of the manifest fails.
        } catch (_: SecurityException) {
            // Storage access may have been revoked after the file check.
        }
        return result
    }

    private fun writeDownloadManifest(file: File, manifest: Map<String, DownloadManifestEntry>) {
        val parent = checkNotNull(file.parentFile)
        if (!parent.isDirectory && !parent.mkdirs() && !parent.isDirectory) {
            throw IOException("Could not create download records directory: $parent")
        }
        if (!file.isDirectDownloadPath() || file.exists() && !file.isFile) {
            throw IOException("Unsafe download manifest path: $file")
        }
        val content = manifest.entries
            .sortedBy { it.key }
            .joinToString("\n", postfix = if (manifest.isEmpty()) "" else "\n") { (recordKey, target) ->
                require('\t' !in recordKey && '\r' !in recordKey && '\n' !in recordKey) { "Invalid download identity" }
                val requestedKey = target.requestedNameKey?.let { "\t$it" }.orEmpty()
                "${target.name}\t$recordKey\t${target.size ?: ""}\t${target.sha256 ?: ""}$requestedKey"
        }
        val temp = File.createTempFile(".wiki-manifest-", ".tmp", parent)
        try {
            temp.writeText(content)
            atomicReplaceFile(temp, file)
        } catch (error: IOException) {
            throw IOException("Could not publish download manifest", error)
        } finally {
            temp.delete()
        }
    }

    // ========== 内部工具函数 ==========

    internal suspend fun groupCategories(
        rawList: List<String>,
        voiceOnly: Boolean = true,
        fetchStringFn: suspend (String) -> String?,
        jsonParser: Json,
        nameCache: CharacterNameCache
    ): List<CharacterGroup> {
        nameCache.ensure { getAllCharacterNames(fetchStringFn, jsonParser) }
        val officialNames = nameCache.cache
        val cleanMap = rawList.associateWith { it.replace(categoryPrefixRegex, "") }
        val sortedItems = cleanMap.entries.sortedBy { it.value.length }
        val groups = mutableListOf<CharacterGroup>()
        val assigned = mutableSetOf<String>()
        for ((originalName, cleanName) in sortedItems) {
            if (assigned.contains(originalName)) continue
            val coreName = if (voiceOnly) cleanName.removeSuffix("语音") else cleanName
            if (coreName.isBlank()) continue
            val familyMembers = if (voiceOnly) {
                rawList.filter { raw -> val cl = cleanMap[raw]!!; cl.startsWith(coreName) && cl.endsWith("语音") }
            } else {
                rawList.filter { raw -> cleanMap[raw]!!.startsWith(coreName) }
            }
            val resolvedName = if (officialNames.isNotEmpty()) {
                when {
                    officialNames.contains(coreName) -> coreName
                    else -> officialNames.sortedWith(compareByDescending<String> { it.length }.thenBy { it })
                        .firstOrNull { coreName.startsWith(it) }
                        ?: officialNames.sorted().firstOrNull { it.startsWith(coreName) }
                        ?: coreName
                }
            } else coreName
            groups.add(CharacterGroup(resolvedName, originalName, familyMembers))
            assigned.addAll(familyMembers)
        }
        return groups.groupBy { it.characterName }.map { (name, family) ->
            CharacterGroup(name, family.first().rootCategory,
                family.flatMap { listOf(it.rootCategory) + it.subCategories }.distinct())
        }.sortedBy { it.characterName }
    }

    internal suspend fun fetchPagedCategoryMembers(
        category: String,
        namespace: Int,
        cmtype: String,
        fetchStringFn: suspend (String) -> String?,
        jsonParser: Json
    ): List<String> {
        val list = mutableListOf<String>()
        val seenCursors = mutableSetOf<Map<String, String>>()
        var cursor = emptyMap<String, String>()
        do {
            val url = buildWikiUrl(API_BASE_URL, "action" to "query", "list" to "categorymembers", "cmtitle" to category,
                "cmnamespace" to namespace.toString(), "cmtype" to cmtype, "cmlimit" to "500", "format" to "json",
                *cursor.toList().toTypedArray())
            val page = fetchResourcePage(url, "分类成员", fetchStringFn, jsonParser)
            cursor = nextResourcePage(page, seenCursors, MAX_WIKI_LIST_PAGES, "分类成员")
            page.rows.mapTo(list) { it.resourceTitle() }
        } while (cursor.isNotEmpty())
        return list
    }

    internal suspend fun getCategoryMembers(
        category: String,
        namespace: Int,
        fetchStringFn: suspend (String) -> String?,
        jsonParser: Json
    ): List<String> =
        fetchPagedCategoryMembers(category, namespace, if (namespace == 14) "subcat" else "file", fetchStringFn, jsonParser)

    internal suspend fun getCategoryFilesDetail(
        category: String,
        audioOnly: Boolean = true,
        fetchStringFn: suspend (String) -> String?,
        jsonParser: Json
    ): List<Pair<String, String>> = fetchImageFiles(
        listOf("generator" to "categorymembers", "gcmtitle" to category, "gcmnamespace" to "6", "gcmlimit" to "500"),
        "分类文件", MAX_WIKI_LIST_PAGES, audioOnly, fetchStringFn, jsonParser
    ).distinctBy { it.second }

    private suspend fun fetchImageFiles(
        parameters: List<Pair<String, String>>,
        action: String,
        maxPages: Int,
        audioOnly: Boolean,
        fetchStringFn: suspend (String) -> String?,
        jsonParser: Json
    ): List<Pair<String, String>> {
        val files = mutableListOf<Pair<String, String>>()
        val seenCursors = mutableSetOf<Map<String, String>>()
        var cursor = emptyMap<String, String>()
        do {
            val url = buildWikiUrl(API_BASE_URL, "action" to "query", *parameters.toTypedArray(),
                "prop" to "imageinfo", "iiprop" to "url|mime", "format" to "json", *cursor.toList().toTypedArray())
            val page = fetchResourcePage(url, action, fetchStringFn, jsonParser)
            cursor = nextResourcePage(page, seenCursors, maxPages, action)
            for (row in page.rows) {
                val info = (row.getValue("imageinfo") as JsonArray).first() as JsonObject
                val mediaUrl = checkNotNull(info["url"].wikiMediaUrl())
                if (matchesFileFilter(mediaUrl, info["mime"].wikiNonBlankString(), audioOnly)) {
                    files.add(row.resourceTitle().replace(filePrefixRegex, "") to mediaUrl)
                }
            }
        } while (cursor.isNotEmpty())
        return files
    }

    private fun nextResourcePage(
        page: WikiResourcePage, seenCursors: MutableSet<Map<String, String>>, maxPages: Int, action: String
    ): Map<String, String> = page.continuation.also { next ->
        if (next.isNotEmpty()) {
            if (!seenCursors.add(next - "continue")) throw WikiQueryFailure("${action}重复返回分页标记", issue = WikiLookupIssue.Reason.TOKEN)
            if (seenCursors.size >= maxPages) throw WikiQueryFailure("${action}分页过多", issue = WikiLookupIssue.Reason.TOKEN)
        }
    }

    private fun JsonObject.resourceTitle(): String = (getValue("title") as JsonPrimitive).content

    private fun matchesFileFilter(url: String, mime: String?, audioOnly: Boolean): Boolean =
        !audioOnly || mime?.startsWith("audio/") == true || util.isAudioFile("", url.substringBefore('?'))

    private suspend fun fetchResourcePage(
        url: String, action: String, fetchStringFn: suspend (String) -> String?, jsonParser: Json
    ): WikiResourcePage {
        val body = fetchStringFn(url)?.trimStart { it.isWhitespace() || it == '\uFEFF' }
        currentCoroutineContext().ensureActive()
        if (body.isNullOrBlank()) throw WikiQueryFailure("${action}请求失败")
        if (body.startsWith('<')) throw WikiQueryFailure("${action}返回了 HTML，可能被 CDN 拦截", issue = WikiLookupIssue.Reason.HTML)
        val root = try {
            jsonParser.parseToJsonElement(body) as? JsonObject
        } catch (e: IllegalArgumentException) {
            throw WikiQueryFailure("${action}响应不是有效 JSON", e, issue = WikiLookupIssue.Reason.JSON)
        } ?: throw WikiQueryFailure("${action}响应不是有效 JSON 对象", issue = WikiLookupIssue.Reason.JSON)
        root["error"]?.let { throw WikiQueryFailure("${action}接口错误: $it", issue = WikiLookupIssue.Reason.API) }
        root["errors"]?.let {
            if (it !is JsonArray || it.isNotEmpty()) throw WikiQueryFailure("${action}接口错误: $it", issue = WikiLookupIssue.Reason.API)
        }
        if ("errorCode" in root) throw WikiQueryFailure("${action}接口错误: ${root["errorCode"]}", issue = WikiLookupIssue.Reason.API)
        return checkNotNull(readWikiResourcePage(checkNotNull(url.toHttpUrlOrNull()), root))
    }
}
