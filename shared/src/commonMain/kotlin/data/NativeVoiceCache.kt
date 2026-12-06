package data

import java.io.File
import java.io.IOException
import java.security.MessageDigest
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import util.atomicReplaceFile

/** Persist validated chapters, or a short-lived confirmation that the voice page is absent. */
internal class NativeVoiceCache(directory: File) {
    private val root = File(directory, "native-voice")
    private val catalogFile = File(root, "catalog-v$CATALOG_SCHEMA.json")
    private val lock = Mutex()
    private var catalog: List<NativeVoiceRole>? = null
    private val pages = LinkedHashMap<String, CachedPage>(16, 0.75f, true)
    private var pageWeight = 0

    @Volatile
    var generation: Long = 0
        private set

    internal data class Page(val sections: List<NativeVoiceSection>, val fetchedAtMs: Long?) {
        val isMissing: Boolean get() = sections.isEmpty()

        fun isFresh(now: Long): Boolean {
            val time = fetchedAtMs ?: return false
            val ttl = if (isMissing) MISSING_TTL_MS else PAGE_TTL_MS
            return time in 0..now && now - time < ttl
        }
    }

    private data class CachedPage(val page: Page, val weight: Int)

    @Serializable
    private data class CatalogRecord(val schemaVersion: Int, val bundledAt: String, val roles: List<NativeVoiceRole>)

    @Serializable
    private data class PageRecord(
        val schemaVersion: Int,
        val character: String,
        val sections: List<NativeVoiceSection>,
        // Older chapter records remain usable as last-good data, but need revalidation.
        val fetchedAtMs: Long? = null,
        val confirmedMissing: Boolean = false
    )

    suspend fun readCatalog(): List<NativeVoiceRole> = lock.withLock {
        currentCoroutineContext().ensureActive()
        catalog?.let { return@withLock it }
        val roles = readFile(catalogFile, MAX_CATALOG_BYTES) { payload ->
            SharedJson.decodeFromString<CatalogRecord>(payload).takeIf {
                it.schemaVersion == CATALOG_SCHEMA && it.bundledAt == NativeVoiceCatalog.UPDATED_AT &&
                    NativeVoiceCatalog.isComplete(it.roles)
            }?.roles
        } ?: NativeVoiceCatalog.bundled
        currentCoroutineContext().ensureActive()
        catalog = roles
        roles
    }

    suspend fun writeCatalog(roles: List<NativeVoiceRole>, generation: Long) = lock.withLock {
        if (generation != this.generation) return@withLock
        val record = CatalogRecord(CATALOG_SCHEMA, NativeVoiceCatalog.UPDATED_AT, roles)
        writeFile(catalogFile, SharedJson.encodeToString(CatalogRecord.serializer(), record), MAX_CATALOG_BYTES)
        currentCoroutineContext().ensureActive()
        catalog = roles
    }

    suspend fun readPage(character: String): Page? = lock.withLock {
        currentCoroutineContext().ensureActive()
        pages[character]?.let { return@withLock it.page }
        val found = readFile(pageFile(character), MAX_PAGE_BYTES) { payload ->
            SharedJson.decodeFromString<PageRecord>(payload).takeIf {
                it.schemaVersion == PAGE_SCHEMA && it.character == character && it.hasValidContent()
            }?.let { CachedPage(Page(it.sections, it.fetchedAtMs), payload.length) }
        } ?: return@withLock null
        currentCoroutineContext().ensureActive()
        remember(character, found)
        found.page
    }

    private fun PageRecord.hasValidContent(): Boolean = if (confirmedMissing) {
        sections.isEmpty() && fetchedAtMs != null && fetchedAtMs >= 0
    } else {
        sections.any { it.lines.isNotEmpty() } && sections.all { it.lines.all(NativeVoiceLine::hasVoiceContent) }
    }

    suspend fun writePage(
        character: String,
        sections: List<NativeVoiceSection>,
        fetchedAtMs: Long,
        generation: Long
    ): Unit = lock.withLock {
        if (generation != this.generation) return@withLock
        val record = PageRecord(PAGE_SCHEMA, character, sections, fetchedAtMs, confirmedMissing = sections.isEmpty())
        val payload = SharedJson.encodeToString(PageRecord.serializer(), record)
        val target = pageFile(character)
        val saved = writeFile(target, payload, MAX_PAGE_BYTES)
        currentCoroutineContext().ensureActive()
        remember(character, CachedPage(Page(sections, fetchedAtMs), payload.length))
        if (saved) prunePages(target)
    }

    suspend fun clear(): Unit = lock.withLock {
        currentCoroutineContext().ensureActive()
        generation++
        catalog = null
        pages.clear()
        pageWeight = 0
        if (!root.deleteRecursively()) throw IOException("无法清除台词缓存")
    }

    private fun remember(character: String, next: CachedPage) {
        pages.put(character, next)?.let { pageWeight -= it.weight }
        pageWeight += next.weight
        val oldest = pages.entries.iterator()
        while (pages.size > MAX_PAGE_COUNT || pageWeight > MAX_MEMORY_CHARS) {
            pageWeight -= oldest.next().value.weight
            oldest.remove()
        }
    }

    private fun pageFile(character: String): File {
        val digest = MessageDigest.getInstance("SHA-256").digest(character.toByteArray(Charsets.UTF_8))
        return File(root, "page-v$PAGE_SCHEMA-${digest.joinToString("") { "%02x".format(it) }}.json")
    }

    private suspend fun <T> readFile(file: File, maxBytes: Int, decode: (String) -> T?): T? {
        try {
            if (!file.isFile || file.length() !in 1..maxBytes.toLong()) return null
            val context = currentCoroutineContext()
            val text = file.bufferedReader(Charsets.UTF_8).use { input ->
                val chunk = CharArray(8192)
                val payload = StringBuilder()
                while (true) {
                    context.ensureActive()
                    val count = input.read(chunk)
                    if (count < 0) break
                    if (payload.length + count > maxBytes) return null
                    payload.append(chunk, 0, count)
                }
                payload.toString()
            }
            return decode(text)
        } catch (_: IOException) {
            return null
        } catch (_: IllegalArgumentException) {
            return null
        } catch (_: SecurityException) {
            return null
        }
    }

    private suspend fun writeFile(target: File, payload: String, maxBytes: Int): Boolean {
        val context = currentCoroutineContext()
        context.ensureActive()
        val bytes = payload.toByteArray(Charsets.UTF_8)
        if (bytes.size > maxBytes) return false
        return try {
            if (!root.isDirectory && !root.mkdirs() && !root.isDirectory) return false
            val temp = File.createTempFile("voice-cache-", ".tmp", root)
            try {
                temp.writeBytes(bytes)
                context.ensureActive()
                atomicReplaceFile(temp, target)
            } finally {
                temp.delete()
            }
            true
        } catch (_: IOException) {
            false
        } catch (_: SecurityException) {
            false
        }
    }

    private fun prunePages(keep: File) {
        try {
            val otherPages = root.listFiles { candidate ->
                candidate != keep && candidate.isFile && pageName.matches(candidate.name)
            } ?: return
            var kept = 1
            var bytes = keep.length()
            for (file in otherPages.sortedByDescending { it.lastModified() }) {
                val size = file.length()
                if (kept == MAX_PAGE_COUNT || size !in 1..MAX_PAGE_BYTES.toLong() || bytes + size > MAX_DISK_BYTES) {
                    file.delete()
                } else {
                    kept++
                    bytes += size
                }
            }
        } catch (_: SecurityException) {
            // A cache directory can be cleared or revoked while the app is running.
        }
    }

    private companion object {
        const val CATALOG_SCHEMA = NativeVoiceCatalog.SCHEMA_VERSION
        const val PAGE_SCHEMA = 1
        const val MAX_CATALOG_BYTES = 64 * 1024
        const val MAX_PAGE_BYTES = 2 * 1024 * 1024
        const val MAX_PAGE_COUNT = 64
        const val MAX_MEMORY_CHARS = 4 * 1024 * 1024
        const val MAX_DISK_BYTES = 32L * 1024 * 1024
        const val PAGE_TTL_MS = 24 * 60 * 60_000L
        const val MISSING_TTL_MS = 5 * 60_000L
        val pageName = Regex("page-v$PAGE_SCHEMA-[a-f0-9]{64}\\.json")
    }
}
