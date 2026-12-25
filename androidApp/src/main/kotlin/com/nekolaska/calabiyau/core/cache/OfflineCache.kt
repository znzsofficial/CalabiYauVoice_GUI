package com.nekolaska.calabiyau.core.cache

import util.ReadSingleFlight

import android.content.Context
import android.system.ErrnoException
import android.system.Os
import com.nekolaska.calabiyau.CrashContextStore
import com.nekolaska.calabiyau.core.network.NetworkMonitor
import com.nekolaska.calabiyau.core.preferences.AppPrefs
import data.ErrorKind
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext

/**
 * 离线缓存管理器。
 *
 * 将 API 响应的原始内容缓存到磁盘，离线时可读取。
 * 缓存按类型分目录存储，文件名为 key 的 MD5 哈希。
 *
 * 缓存策略：
 * - 有网络时：角色、地图列表普通打开可复用近期有效副本；其余优先联网，失败时回退磁盘
 * - 无网络时：读取磁盘缓存（即便已过期），返回数据 + 离线标记
 * - 缓存有效期：默认 7 天，可按类型自定义。过期条目不会在读取时自动删除，
 *   由 [pruneExpired] 定期清理（建议挂在应用启动流程中异步执行一次）
 *
 * 请求去重：
 * - 并发调用相同 key 的 `fetchWithCache` 会共享同一次网络请求，
 *   避免切换 Tab 时重复打网
 */
object OfflineCache {

    private lateinit var cacheDir: File
    private lateinit var appContext: Context

    /** 缓存类型（子目录） */
    enum class Type(val dir: String, val maxAgeMs: Long) {
        CHARACTER_DETAIL("character_detail", 7 * DAY),
        WEAPON_DETAIL("weapon_detail", 7 * DAY),
        MAP_DETAIL("map_detail", 7 * DAY),
        CHARACTER_LIST("character_list", 7 * DAY),
        WEAPON_LIST("weapon_list", 7 * DAY),
        WEAPON_STATS("weapon_stats", 30 * DAY),
        MAP_LIST("map_list", 7 * DAY),
        ANNOUNCEMENTS("announcements", 2 * HOUR),
        ACTIVITIES("activities", 2 * HOUR),
        GAME_MODES("game_modes", 3 * DAY),
        ITEMS("items", 3 * DAY),
        COSTUMES("costumes", 3 * DAY),
        WEAPON_SKINS("weapon_skins", 3 * DAY),
        BIO_CARDS("bio_cards", 3 * DAY),
        GALLERY("gallery", 3 * DAY),
        GAME_HISTORY("game_history", 3 * DAY),
        DECORATIONS("decorations", 3 * DAY),
        NAVIGATION("navigation", 3 * DAY),
        BALANCE_DATA("balance_data", 1 * DAY),
        MEOW_LANGUAGE("meow_language", 3 * DAY),
        GAME_TIPS("game_tips", 3 * DAY),
        OATH("oath", 3 * DAY),
        IMPRINTS("imprints", 3 * DAY),
        MEMES("memes", 3 * DAY),
        COLLABORATIONS("collaborations", 3 * DAY),
        BGM("bgm", 3 * DAY),
        ACHIEVEMENTS("achievements", 3 * DAY),
        PLAYER_LEVELS("player_levels", 3 * DAY),
        SUBMISSIONS("submissions", 3 * DAY),
    }

    private val typeByDir = Type.entries.associateBy { it.dir }

    private const val HOUR = 3_600_000L
    private const val DAY = 86_400_000L
    internal const val LIST_FRESH_MS = 6 * HOUR
    internal fun retentionMs(type: Type): Long = when (type) {
        Type.CHARACTER_LIST, Type.MAP_LIST, Type.WEAPON_LIST -> type.maxAgeMs + 7 * DAY
        else -> type.maxAgeMs
    }

    /** 磁盘缓存读取结果（含年龄与过期标记）。 */
    data class CacheEntry(
        val content: String,
        val ageMs: Long,
        val expired: Boolean
    )

    /**
     * [fetchWithCache] 返回结果。
     *
     * 这里的 [payload] 始终表示缓存中存放的原始网络响应内容。
     * 页面解析后的 HTML / wikitext 等内容应由各自的 source / api 数据类单独承载，
     * 不要再复用这个字段表达不同语义。
     *
     * @param payload 原始 JSON 响应（来自网络或磁盘）
     * @param isFromCache 是否来自磁盘缓存
     * @param ageMs 缓存年龄（毫秒），仅在 [isFromCache] == true 时有意义
     */
    data class CacheResult(
        val payload: String,
        val isFromCache: Boolean,
        val ageMs: Long,
        internal val incompleteArticleReason: String? = null,
        internal val fallbackKind: ErrorKind? = null,
        internal val freshListHit: Boolean = false,
        internal val retryAfterSeconds: Long? = null
    ) {
        internal val isFallback: Boolean get() = isFromCache && !freshListHit

        // The list APIs reserve zero for live data eligible for a session snapshot.
        internal val listAgeMs: Long get() = if (freshListHit) ageMs.coerceAtLeast(1L) else ageMs
    }

    // ── 请求去重 ──
    private val inflight = ReadSingleFlight<String, CacheResult?>()
    private val cacheLocks = ConcurrentHashMap<String, Mutex>()
    private val cacheMutationLock = Mutex()
    private val typeGenerations = ConcurrentHashMap<Type, AtomicLong>()
    private val keyGenerations = ConcurrentHashMap<String, AtomicLong>()
    private val contentVersions = Type.entries.associateWith { AtomicLong() }
    internal fun diskContentVersion(type: Type) = contentVersions.getValue(type).get()

    // Cache-only APIs can map a missing file and a failed read to the same error.
    internal class ReadTrace : AbstractCoroutineContextElement(Key) {
        companion object Key : CoroutineContext.Key<ReadTrace>
        @Volatile var missing = false
        @Volatile var found = false
        @Volatile var failed = false
        val onlyMissing get() = missing && !found && !failed
    }
    // Guarded by cacheMutationLock. An ordinary reader can share the version, but not the owner's ticket.
    private class Refresh(val owner: WriteTicket, var published: Boolean = false)
    private val refreshVersions = mutableMapOf<String, Refresh>()

    private fun typeGeneration(type: Type): AtomicLong =
        typeGenerations.computeIfAbsent(type) { AtomicLong() }

    private fun keyGeneration(type: Type, key: String): AtomicLong =
        keyGenerations.computeIfAbsent("${type.dir}:$key") { AtomicLong() }

    private fun generation(type: Type, key: String): WriteTicket =
        WriteTicket(type, key, typeGeneration(type).get(), keyGeneration(type, key).get(),
            refreshVersions["${type.dir}:$key"]?.owner?.refresh ?: 0L)

    fun init(context: Context) {
        appContext = context.applicationContext
        cacheDir = File(context.cacheDir, "offline_cache")
        cacheDir.mkdirs()
    }

    /**
     * 读取缓存条目（不删除过期文件）。
     * 调用方据 [CacheEntry.expired] 判断是否可用。
     */
    suspend fun getEntry(type: Type, key: String): CacheEntry? = withContext(Dispatchers.IO) {
        if (!::cacheDir.isInitialized) return@withContext null
        val file = cacheFile(type, key, createDir = false)
        val trace = currentCoroutineContext()[ReadTrace]
        if (!file.exists()) {
            trace?.missing = true
            return@withContext null
        }
        trace?.found = true
        val age = System.currentTimeMillis() - file.lastModified()
        val expired = !AppPrefs.offlineCacheNeverExpire && age > type.maxAgeMs
        try {
            CacheEntry(
                content = file.readText(),
                ageMs = age,
                expired = expired
            )
        } catch (_: Exception) {
            trace?.failed = true
            null
        }
    }

    /**
     * 读取未过期的缓存。
     * 过期条目不会删除，仅作为 [fetchWithCache] 的离线回退。
     */
    suspend fun get(type: Type, key: String): String? =
        getEntry(type, key)?.takeIf { !it.expired }?.content

    internal data class EntryInfo(val size: Long, val updatedAt: Long, val publishedRefresh: Long? = null)

    /** Read the published file only, never a sibling page or a pending replacement. */
    internal suspend fun entryInfo(type: Type, key: String): EntryInfo? = withContext(Dispatchers.IO) {
        cacheMutationLock.withLock {
            if (!::cacheDir.isInitialized) return@withLock null
            val file = cacheFile(type, key, createDir = false)
            if (!file.isFile) return@withLock null
            val refresh = refreshVersions["${type.dir}:$key"]
            EntryInfo(file.length(), file.lastModified(), refresh?.takeIf { it.published }?.owner?.refresh)
        }
    }

    /**
     * 写入缓存。
     */
    internal data class WriteTicket(val type: Type, val key: String, val typeVersion: Long, val keyVersion: Long, val refresh: Long)

    /** Reserve before reading dependencies. A newer reservation or an invalidation revokes this writer. */
    internal suspend fun captureWrite(type: Type, key: String): WriteTicket = cacheMutationLock.withLock {
        keyGeneration(type, key).incrementAndGet()
        generation(type, key)
    }

    internal suspend fun put(ticket: WriteTicket, json: String) = putIfCurrent(ticket.type, ticket.key, json, ticket)

    internal suspend fun publishIfCurrent(ticket: WriteTicket, publish: () -> Unit) = cacheMutationLock.withLock {
        if (generation(ticket.type, ticket.key) == ticket) publish()
    }

    /**
     * 使单个缓存条目失效（用于 forceRefresh）。
     */
    suspend fun invalidate(type: Type, key: String) {
        removeEntry(type, key, clearMemory = false)
    }

    internal suspend fun removeEntry(type: Type, key: String, clearMemory: Boolean = true) = withContext(Dispatchers.IO) {
        cacheMutationLock.withLock {
            keyGeneration(type, key).incrementAndGet()
            // Registered readers hold versioned values, including public Wiki metadata.
            if (clearMemory) clearMemoryCaches()
            if (!::cacheDir.isInitialized) return@withLock true
            val f = cacheFile(type, key, createDir = false)
            val existed = f.exists()
            val removed = !existed || f.delete()
            if (existed && removed) contentVersions.getValue(type).incrementAndGet()
            removed
        }
    }

    /**
     * 清除指定类型的所有缓存。
     */
    suspend fun clear(type: Type) = withContext(Dispatchers.IO) {
        cacheMutationLock.withLock {
            typeGeneration(type).incrementAndGet()
            if (!::cacheDir.isInitialized) return@withLock
            File(cacheDir, type.dir).deleteRecursively()
            contentVersions.getValue(type).incrementAndGet()
        }
    }

    /**
     * 清除所有离线缓存。
     */
    suspend fun clearAll() = withContext(Dispatchers.IO) {
        cacheMutationLock.withLock {
            Type.entries.forEach { typeGeneration(it).incrementAndGet() }
            clearMemoryCaches()
            if (!::cacheDir.isInitialized) return@withLock
            val cleared = cacheDir.deleteRecursively()
            contentVersions.values.forEach { it.incrementAndGet() }
            cacheDir.mkdirs()
            if (!cleared) throw java.io.IOException("Could not clear all offline entries")
        }
    }

    /**
     * 清除所有 API 的内存缓存，与 [clearAll] 配合使用。
     */
    fun clearMemoryCaches() {
        MemoryCacheRegistry.clearAll()
    }

    /**
     * 获取缓存总大小（字节）。
     */
    fun totalSize(): Long {
        if (!::cacheDir.isInitialized) return 0L
        return cacheDir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }

    /**
     * 清理所有过期缓存条目。
     * 建议在 App 启动时异步调用一次。
     */
    suspend fun pruneExpired() = withContext(Dispatchers.IO) {
        if (!::cacheDir.isInitialized) return@withContext
        // Public posts can be hidden or removed. Retire the pre-community snapshot even on unlimited retention.
        val retired = File(cacheDir, "message_board")
        if (retired.isDirectory) cacheMutationLock.withLock { retired.deleteRecursively() }
        if (AppPrefs.offlineCacheNeverExpire) return@withContext
        val now = System.currentTimeMillis()
        cacheDir.walkTopDown().filter { it.isFile }.forEach { file ->
            val dirName = file.parentFile?.name ?: return@forEach
            val type = typeByDir[dirName] ?: return@forEach
            if (now - file.lastModified() <= retentionMs(type)) return@forEach
            // The same path may have been replaced by a completed refresh since the directory was listed.
            cacheMutationLock.withLock {
                if (file.isFile && now - file.lastModified() > retentionMs(type)) {
                    if (file.delete()) contentVersions.getValue(type).incrementAndGet()
                }
            }
        }
    }

    /**
     * 带缓存的网络请求封装。
     *
     * 行为：
     * 1. `forceRefresh` → 更新写入代数但保留旧磁盘副本，使用独立 inflight
     * 2. 并发相同 key 的请求共享同一个 [CompletableDeferred]（请求去重）
     * 3. 普通打开角色、地图列表可复用近期验证通过的副本；联网失败时可回退过期副本
     * 4. 无网络：直接读磁盘缓存（即便已过期）
     *
     * @return [CacheResult]；全部失败（无网络且无缓存）返回 null
     */
    suspend fun fetchWithCache(
        type: Type,
        key: String,
        forceRefresh: Boolean = false,
        validatePayload: (String) -> Boolean = { true },
        preferRecent: Boolean = false,
        networkFetch: suspend () -> String?
    ): CacheResult? = fetchWithPolicy(type, key, forceRefresh, validatePayload) { ticket ->
        doFetch(type, key, ticket, forceRefresh, validatePayload, preferRecent, networkFetch)
    }

    /** Keep a source-specific read policy inside the existing single flight and write generation. */
    internal suspend fun fetchWithPolicy(
        type: Type, key: String, forceRefresh: Boolean, validatePayload: (String) -> Boolean,
        fetch: suspend (WriteTicket) -> CacheResult?
    ): CacheResult? {
        // 强制刷新走独立命名空间，避免搭便车拿到旧数据；
        // 也避免强制刷新的 Deferred 覆盖非强制请求者正在等待的结果
        val dedupKey = if (forceRefresh) "force:${type.dir}:$key" else "${type.dir}:$key"

        val requestedGeneration = cacheMutationLock.withLock { generation(type, key) }
        // A forced follower may take over from a cancelled forced owner in the SAME clear epoch.
        // It must never adopt a clear/invalidate or a newer explicitly reserved derived writer.
        val flightGeneration = if (forceRefresh) requestedGeneration.copy(refresh = 0) else requestedGeneration
        return inflight.run("$dedupKey:$flightGeneration") {
            val lockKey = "${type.dir}:$key"
            val cacheLock = cacheLocks.computeIfAbsent(lockKey) { Mutex() }
            try {
                cacheLock.withLock fetchForKey@{
                    val ticket = cacheMutationLock.withLock {
                        val now = generation(type, key)
                        val invalidated = now.typeVersion != requestedGeneration.typeVersion ||
                            now.keyVersion != requestedGeneration.keyVersion
                        when {
                            invalidated -> null
                            forceRefresh -> {
                                now.copy(refresh = now.refresh + 1).also { refreshVersions[lockKey] = Refresh(it) }
                            }
                            now.refresh != requestedGeneration.refresh -> null
                            else -> requestedGeneration
                        }
                    } ?: return@fetchForKey getEntry(type, key)
                        ?.takeIf { validatePayload(it.content) }
                        ?.toCacheResult()

                    val result = fetch(ticket)
                    if (::appContext.isInitialized) {
                        val detail = when {
                            result == null -> "null result | type=${type.dir} | key=$key | forceRefresh=$forceRefresh"
                            result.isFallback -> "cache fallback | type=${type.dir} | key=$key | ageMs=${result.ageMs}"
                            else -> null
                        }
                        if (detail != null) CrashContextStore.record(appContext, "OfflineCache.fetchWithCache", detail)
                    }
                    result
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (::appContext.isInitialized) {
                    val description = "${e::class.java.simpleName}: ${e.message.orEmpty().take(120)}"
                    CrashContextStore.record(
                        appContext,
                        "OfflineCache.fetchWithCache",
                        "exception | type=${type.dir} | key=$key | $description"
                    )
                }
                throw e
            }
        }
    }

    private suspend fun doFetch(
        type: Type,
        key: String,
        cacheGeneration: WriteTicket,
        forceRefresh: Boolean,
        validatePayload: (String) -> Boolean,
        preferRecent: Boolean,
        networkFetch: suspend () -> String?
    ): CacheResult? {
        val route = defaultRoute()

        return fetchValidatedCachePayload(route.networkFirst(forceRefresh),
            preferRecentList = preferRecent && !forceRefresh,
            tryNetworkOnMiss = route == NetworkMonitor.Route.UNVALIDATED, network = {
            try {
                networkFetch()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (::appContext.isInitialized) {
                    CrashContextStore.record(
                        appContext,
                        "OfflineCache.doFetch",
                        "networkFetch exception | type=${type.dir} | key=$key | ${e::class.java.simpleName}: ${e.message.orEmpty().take(120)}"
                    )
                }
                null
            }
        }, read = { getEntry(type, key)?.toCacheResult() },
            publish = { putIfCurrent(type, key, it, cacheGeneration) }, validate = validatePayload)
    }

    private fun CacheEntry.toCacheResult(): CacheResult =
        CacheResult(payload = content, isFromCache = true, ageMs = ageMs)

    internal fun defaultRoute() = try {
        NetworkMonitor.defaultRoute(appContext)
    } catch (_: Exception) {
        NetworkMonitor.Route.UNVALIDATED
    }

    private suspend fun putIfCurrent(
        type: Type,
        key: String,
        json: String,
        expectedGeneration: WriteTicket
    ) = withContext(Dispatchers.IO) {
        if (!::cacheDir.isInitialized) return@withContext
        try {
            val writer = currentCoroutineContext()
            val target = cacheFile(type, key)
            // Stage on the same filesystem. Only the generation check and atomic rename require the lock.
            val temp = File.createTempFile(".cache-", ".tmp", target.parentFile)
            try {
                temp.writeText(json, Charsets.UTF_8)
                publishIfCurrent(expectedGeneration) {
                    writer.ensureActive()
                    try {
                        Os.rename(temp.absolutePath, target.absolutePath)
                        contentVersions.getValue(type).incrementAndGet()
                        refreshVersions["${type.dir}:$key"]?.let { it.published = it.owner === expectedGeneration }
                    } catch (error: ErrnoException) {
                        throw java.io.IOException("Could not publish cache entry", error)
                    }
                }
            } finally {
                temp.delete()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (::appContext.isInitialized) {
                CrashContextStore.record(
                    appContext,
                    "OfflineCache.put",
                    "cache write failed | type=${type.dir} | key=$key | ${e::class.java.simpleName}: ${e.message.orEmpty().take(120)}"
                )
            }
        }
    }

    private fun cacheFile(type: Type, key: String, createDir: Boolean = true): File {
        val hash = MessageDigest.getInstance("MD5")
            .digest(key.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        val dir = File(cacheDir, type.dir)
        if (createDir) dir.mkdirs()
        return File(dir, "$hash.json")
    }
}
