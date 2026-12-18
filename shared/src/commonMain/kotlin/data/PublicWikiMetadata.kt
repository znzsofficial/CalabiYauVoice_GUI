package data

import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import util.HttpStatusFailure
import util.HttpTextResponse
import java.io.IOException
import java.util.LinkedHashMap

data class PublicWikiRead(val body: String, val stale: Boolean = false, val retryAfterSeconds: Long = 0)

class WikiMetadataCooldown(val retryAfterSeconds: Long) :
    IOException("Wiki 暂时限制访问，请稍后重试（${retryAfterSeconds} 秒）")

/** Keeps MediaWiki codes such as `missingtitle` available to the caller. */
class WikiMetadataApiFailure(val code: String?) : IOException("Wiki API 返回错误")

internal class WikiProbePending(val retryAfterSeconds: Long) :
    IOException("Wiki 暂未恢复，请稍后重试（$retryAfterSeconds 秒）")

/**
 * Share one instance per app for anonymous Wiki Action API GETs. [transport] must be cancellable
 * and return the initial response, without status retries or redirects to another origin. Cached
 * successes are fresh for 60 seconds and can be served as stale during cooldown until evicted.
 */
class PublicWikiMetadata(
    private val transport: suspend (String) -> HttpTextResponse,
    private val nowMillis: () -> Long = { System.nanoTime() / 1_000_000 },
    private val wallClockMillis: () -> Long = System::currentTimeMillis,
    private val maxCacheEntries: Int = 100,
    private val maxCacheBytes: Long = 16L * 1024 * 1024,
    maxConcurrentReads: Int = 4,
    private val minStartIntervalMillis: Long = 0L,
    private val pause: suspend (Long) -> Unit = { delay(it) },
    private val cooldownStore: WikiCooldownStore? = null,
    private val onEvent: (WikiReadEvent) -> Unit = {}
) {
    private fun record(event: WikiReadEvent) {
        // Diagnostics must never change the fate of a read or strand a waiter.
        try { onEvent(event) } catch (_: Exception) { }
    }

    init {
        require(maxCacheEntries >= 0 && maxCacheBytes >= 0)
        require(minStartIntervalMillis in 0..Long.MAX_VALUE / MAX_RECOVERY_MULTIPLIER)
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val queue = WikiReadQueue<Flight>(maxConcurrentReads)
    private var starts = 0L
    private var memoryHits = 0L
    private var joined = 0L
    private var restrictedLocally = 0L
    private var responses567 = 0L
    private var nextStartAt: Long? = null
    private var intervalMultiplier = 1L
    private var recoveryMultiplier = RECOVERY_MULTIPLIER
    private var lastRecoveryAt: Long? = null
    private val lock = Any()
    private val flights = mutableMapOf<FlightKey, Flight>()
    private val cache = LinkedHashMap<String, CachedRead>(16, 0.75f, true)
    private var cacheBytes = 0L
    private var cacheGeneration = 0L
    private var cooldown: Cooldown? = null
    private var restored = false

    fun stats(): WikiReadStats = synchronized(lock) {
        WikiReadStats(starts, memoryHits, joined, restrictedLocally, responses567)
    }

    // Read preferences on the first dispatcher job, never during UI initialization.
    private fun restoreCooldown(now: Long) {
        if (restored) return
        restored = true
        val until = runCatching { cooldownStore?.readUntilMillis() }.getOrNull() ?: return
        if (until <= 0L) return
        val remaining = (until - wallClockMillis()).coerceAtLeast(0)
        cooldown = Cooldown(deadline(now, remaining))
    }

    private fun persistCooldown(now: Long) {
        val store = cooldownStore ?: return
        val remaining = cooldown?.let { (it.probeAfter - now).coerceAtLeast(0L) }
        val expiry = if (remaining == null) 0L else deadline(wallClockMillis(), remaining)
        // A storage failure must not disable the in-process gate or discard the response.
        try {
            store.saveUntilMillis(expiry)
        } catch (_: Exception) {
            // The in-memory cooldown still applies if persistence fails.
        }
    }

    private class Cooldown(val until: Long, var probeAfter: Long = until)
    private data class CachedRead(val body: String, val savedAt: Long, val bytes: Long, val verified: Boolean = true)
    private data class FlightKey(val url: String, val generation: Long)

    private inner class Flight(val key: FlightKey) {
        val waiters = mutableMapOf<CancellableContinuation<PublicWikiRead>, Boolean>()
        val job = scope.launch(start = CoroutineStart.LAZY) { fetch(this@Flight) }
        // Even cancellation before the lazy job's first instruction must release its queue entry.
        init { job.invokeOnCompletion { synchronized(lock) { queue.remove(this@Flight) } } }
        fun hasActiveWaiters(): Boolean = waiters.keys.any { it.isActive }
        fun hasForcedWaiter(): Boolean = waiters.any { (waiter, forced) -> forced && waiter.isActive }
    }

    private data class Completion(
        val waiters: List<CancellableContinuation<PublicWikiRead>>,
        val result: Result<PublicWikiRead>
    )

    /** A forced read bypasses fresh hits; during cooldown it can only serve flagged stale data. */
    suspend fun get(
        url: String, forceRefresh: Boolean = false, priority: WikiReadPriority = WikiReadPriority.INTERACTIVE
    ): PublicWikiRead =
        suspendCancellableCoroutine { waiter ->
            val (flight, abandoned) = synchronized(lock) {
                if (!waiter.isActive) return@suspendCancellableCoroutine
                val now = nowMillis()
                val key = FlightKey(url, cacheGeneration)
                coolingRead(key, now, forceRefresh)?.let {
                    waiter.resumeWith(it)
                    return@suspendCancellableCoroutine
                }
                if (!forceRefresh) {
                    val cached = cache[url]
                    if (cached != null && cached.verified && now - cached.savedAt < CACHE_TTL_MS) {
                        memoryHits++
                        record(WikiReadEvent.MEMORY)
                        waiter.resumeWith(Result.success(PublicWikiRead(cached.body)))
                        return@suspendCancellableCoroutine
                    }
                }

                pendingProbe(now)?.let {
                    if (forceRefresh) markUnverified(key)
                    waiter.resumeWith(Result.failure(it))
                    return@suspendCancellableCoroutine
                }
                val previous = flights[key]
                val current = previous?.takeIf { it.hasActiveWaiters() }?.also {
                    joined++
                    record(WikiReadEvent.JOINED)
                }
                    ?: Flight(key).also { flights[key] = it }
                current.waiters[waiter] = forceRefresh
                queue.enqueue(current, priority)
                current to previous?.takeUnless { it === current }
            }
            waiter.invokeOnCancellation { cancelWaiter(flight, waiter) }
            abandoned?.job?.cancel()
            flight.job.start()
        }

    /** Use [get] when callers distinguish stale data from a fresh response. */
    suspend fun read(
        url: String, forceRefresh: Boolean = false, allowStale: Boolean = true,
        priority: WikiReadPriority = WikiReadPriority.INTERACTIVE
    ): String = get(url, forceRefresh, priority).bodyForRead(allowStale)

    /** For background image enrichment only. Refresh bypasses the TTL, not the concurrency limit. */
    suspend fun readSupplemental(url: String, forceRefresh: Boolean = false): String =
        get(url, forceRefresh, WikiReadPriority.SUPPLEMENTAL).bodyForRead(allowStale = false)

    private fun PublicWikiRead.bodyForRead(allowStale: Boolean): String {
        if (stale && !allowStale) throw WikiMetadataCooldown(retryAfterSeconds)
        return body
    }

    /** Separates new reads from pre-clear flights; active readers and the cooldown are preserved. */
    fun clear() {
        synchronized(lock) {
            cache.clear()
            cacheBytes = 0
            cacheGeneration++
        }
    }

    private fun cancelWaiter(flight: Flight, waiter: CancellableContinuation<PublicWikiRead>) {
        synchronized(lock) {
            if (flights[flight.key] !== flight) return
            flight.waiters.remove(waiter)
            if (flight.hasActiveWaiters()) return
            flights.remove(flight.key)
        }
        flight.job.cancel()
    }

    private suspend fun fetch(flight: Flight) {
        val completion = try {
            fetchIfAllowed(flight)
        } catch (failure: Throwable) {
            finish(flight) {
                if (failure !is CancellationException) markUnverified(flight.key)
                Result.failure(failure)
            }
        }
        completion?.let { completed -> completed.waiters.forEach { it.resumeWith(completed.result) } }
    }

    private suspend fun fetchIfAllowed(flight: Flight): Completion? {
        // Re-select after every suspension. An interactive read can take the next start
        // even when an image is already sleeping for the minimum interval.
        while (true) {
            currentCoroutineContext().ensureActive()
            var probe: Cooldown? = null
            var wait = 0L
            val turn = synchronized(lock) {
                if (!isLive(flight)) return null
                val now = nowMillis()
                restoreCooldown(now)
                coolingRead(flight.key, now, flight.hasForcedWaiter())?.let { paused ->
                    return finish(flight) { paused }
                }
                pendingProbe(now)?.let { paused ->
                    return finish(flight) {
                        if (flight.hasForcedWaiter()) markUnverified(flight.key)
                        Result.failure(paused)
                    }
                }
                queue.turn(flight).also { signal ->
                    if (signal == null) {
                        probe = cooldown
                        wait = reserveStart(now, probe != null)
                        if (wait == 0L) {
                            queue.start(flight, probe != null)
                            starts++
                            record(WikiReadEvent.START)
                            if (probe != null) record(WikiReadEvent.PROBE)
                        }
                    }
                }
            }
            when {
                turn != null -> turn.await()
                wait > 0L -> pause(wait)
                else -> return fetchResponse(flight, probe)
            }
        }
    }

    // Start-to-start, with no saved-up burst after idle time. Only verified responses
    // speed up the next start. Failed requests must not consume recovery steps.
    private fun reserveStart(now: Long, probing: Boolean): Long {
        if (minStartIntervalMillis == 0L) return 0L
        nextStartAt?.let { if (now < it) return it - now }
        if (probing) intervalMultiplier = recoveryMultiplier
        nextStartAt = deadline(now, minStartIntervalMillis * intervalMultiplier)
        return 0L
    }

    private suspend fun fetchResponse(flight: Flight, observedCooldown: Cooldown?): Completion? {
        val (url, generation) = flight.key
        currentCoroutineContext().ensureActive()
        val response = try {
            transport(url)
        } catch (failure: IOException) {
            currentCoroutineContext().ensureActive()
            return finishUnavailable(flight, failure, observedCooldown, PROBE_RETRY_MS)
        }
        currentCoroutineContext().ensureActive()
        record(if (response.code == 567) WikiReadEvent.HTTP_567 else WikiReadEvent.RESPONSE)
        val validation = try {
            validate(url, response)
        } catch (failure: IOException) {
            // A structured result such as missingtitle can be followed by a different API query.
            if (failure is WikiMetadataApiFailure && failure.code != null) throw failure
            return finishUnavailable(flight, failure, observedCooldown, retryDelay(response, PROBE_RETRY_MS))
        }
        return finish(flight) {
            val now = nowMillis()
            val retryIn = validation.cooldownMillis
            if (retryIn != null) {
                // Count a new episode or a rejected probe once, even if several older reads fail.
                if (minStartIntervalMillis > 0 && (cooldown == null || cooldown === observedCooldown)) {
                    val recent = lastRecoveryAt?.let { now - it in 0L until RECOVERY_WINDOW_MS } == true
                    recoveryMultiplier = if (observedCooldown != null || recent) {
                        minOf(MAX_RECOVERY_MULTIPLIER, recoveryMultiplier + 2L)
                    } else RECOVERY_MULTIPLIER
                }
                val until = maxOf(cooldown?.until ?: now, deadline(now, retryIn))
                cooldown = Cooldown(until, probeAfter = maxOf(until, cooldown?.probeAfter ?: now))
                if (response.code == 567) responses567++
                persistCooldown(now)
                markUnverified(flight.key)
                restrictedRead(url, until - now)
            } else {
                if (validation.cacheable) {
                    if (observedCooldown != null && cooldown === observedCooldown) {
                        cooldown = null
                        persistCooldown(now)
                        lastRecoveryAt = now
                        record(WikiReadEvent.RECOVERED)
                    }
                    if (cooldown == null && intervalMultiplier > 1L) intervalMultiplier--
                    if (generation == cacheGeneration) remember(url, response.body, now)
                } else {
                    postponeProbe(observedCooldown, retryDelay(response, PROBE_RETRY_MS))
                    markUnverified(flight.key)
                }
                Result.success(PublicWikiRead(response.body))
            }
        }
    }

    private fun finishUnavailable(flight: Flight, failure: IOException, probe: Cooldown?, retryIn: Long): Completion? =
        finish(flight) {
            // A failed recovery probe retains its actual error. Keep queued probes from immediately
            // following it, without starting a rate-limit cooldown for healthy reads.
            postponeProbe(probe, retryIn)
            markUnverified(flight.key)
            Result.failure(failure)
        }

    private fun postponeProbe(probe: Cooldown?, retryIn: Long) {
        if (probe != null && cooldown === probe) {
            val now = nowMillis()
            probe.probeAfter = deadline(now, maxOf(retryIn, PROBE_RETRY_MS))
            persistCooldown(now)
        }
    }

    private fun deadline(now: Long, delay: Long): Long = now + minOf(delay, Long.MAX_VALUE - now.coerceAtLeast(0))

    private fun markUnverified(key: FlightKey) {
        if (key.generation == cacheGeneration) {
            cache[key.url]?.let { cache[key.url] = it.copy(verified = false) }
        }
    }

    private fun isLive(flight: Flight): Boolean = flights[flight.key] === flight && flight.hasActiveWaiters()

    private fun finish(flight: Flight, result: () -> Result<PublicWikiRead>): Completion? = synchronized(lock) {
        // An abandoned transport can finish after a new flight has taken its place.
        if (!isLive(flight)) return@synchronized null
        val completed = Completion(flight.waiters.keys.toList(), result())
        flights.remove(flight.key)
        flight.waiters.clear()
        completed
    }

    private fun coolingRead(key: FlightKey, now: Long, forced: Boolean): Result<PublicWikiRead>? {
        val until = cooldown?.until ?: return null
        if (now >= until) return null
        restrictedLocally++
        record(WikiReadEvent.BLOCKED)
        if (forced) markUnverified(key)
        return restrictedRead(key.url, until - now)
    }

    private fun pendingProbe(now: Long): WikiProbePending? {
        val probeAfter = cooldown?.probeAfter ?: return null
        return if (now < probeAfter) WikiProbePending(retrySeconds(probeAfter - now)) else null
    }

    private fun retrySeconds(remainingMillis: Long): Long =
        remainingMillis / 1_000 + if (remainingMillis % 1_000 == 0L) 0 else 1

    private fun restrictedRead(url: String, remainingMillis: Long): Result<PublicWikiRead> {
        val seconds = retrySeconds(remainingMillis)
        val cached = cache[url]
        if (cached != null) return Result.success(PublicWikiRead(cached.body, stale = true, retryAfterSeconds = seconds))
        return Result.failure(WikiMetadataCooldown(seconds))
    }

    private fun remember(url: String, body: String, now: Long) {
        cache.remove(url)?.let { cacheBytes -= it.bytes }
        // Allow up to two bytes per UTF-16 code unit, including the key.
        val bytes = 2L * (url.length.toLong() + body.length)
        if (bytes > maxCacheBytes) return
        cache[url] = CachedRead(body, now, bytes)
        cacheBytes += bytes
        val oldest = cache.entries.iterator()
        while (cache.size > maxCacheEntries || cacheBytes > maxCacheBytes) {
            cacheBytes -= oldest.next().value.bytes
            oldest.remove()
        }
    }

    private data class Validation(val cooldownMillis: Long? = null, val cacheable: Boolean = true)

    private fun validate(url: String, response: HttpTextResponse): Validation {
        val status = response.code
        if (status == 404 || status == 410) throw HttpStatusFailure(status)
        if (status == 429) return Validation(retryDelay(response, RATE_LIMIT_MS))
        // The native transport is direct. A 403 from a different URL needs corroboration below.
        val wikiForbidden = status == 403 && url.substringBefore('?') == WikiEngineCore.API_BASE_URL
        if (status == 567 || wikiForbidden) return Validation(retryDelay(response, WAF_COOLDOWN_MS))

        val start = response.body.trimStart { it.isWhitespace() || it == '\uFEFF' }
        val isMarkup = start.startsWith('<')
        val challenge = if (isMarkup) start.take(8_192) else ""
        if (response.headers.isWikiChallenge() ||
            WAF_MARKERS.any { challenge.contains(it, ignoreCase = true) }
        ) return Validation(retryDelay(response, WAF_COOLDOWN_MS))

        val root = if (start.startsWith('{')) parseObject(start) else null
        val errors = root?.get("errors")
        val errorCode = root?.get("error").apiErrorCode()
        val errorList = errors as? JsonArray
        if (errorCode.isRateLimit() || errorList?.any { it.apiErrorCode().isRateLimit() } == true) {
            return Validation(retryDelay(response, RATE_LIMIT_MS))
        }
        if (!response.isSuccessful) throw HttpStatusFailure(status)
        val contentType = response.headers["Content-Type"]?.substringBefore(';')?.trim()
        if (isMarkup || contentType.equals("text/html", ignoreCase = true) ||
            contentType.equals("application/xhtml+xml", ignoreCase = true)
        ) throw WikiQueryFailure("Wiki 返回了 HTML", issue = WikiLookupIssue.Reason.HTML)
        if (root == null) throw WikiQueryFailure("Wiki 响应不是有效的 JSON 对象", issue = WikiLookupIssue.Reason.JSON)
        if ("error" in root || "errorCode" in root || errors != null && (errorList == null || errorList.isNotEmpty())) {
            throw WikiMetadataApiFailure(errorCode ?: errorList?.firstNotNullOfOrNull { it.apiErrorCode() })
        }
        val request = url.toHttpUrlOrNull()
        try {
            if (request?.let { readWikiResourcePage(it, root) } == null && !hasWikiEnvelope(root)) {
                throw WikiQueryFailure("Wiki 响应缺少公开查询结果", issue = WikiLookupIssue.Reason.MISSING)
            }
        } catch (failure: WikiQueryFailure) {
            // Exact lookup can salvage confirmed rows from a bad page; do not replay the faulty body.
            if (request == null || request.queryParameter("prop") != "imageinfo" || request.queryParameter("formatversion") != "2" ||
                request.queryParameter("titles") == null || (root["query"] as? JsonObject)?.get("pages") !is JsonArray
            ) throw failure
            return Validation(cacheable = false)
        }
        return Validation()
    }

    private fun hasWikiEnvelope(root: JsonObject): Boolean = when {
        "query" in root -> root["query"] is JsonObject
        "parse" in root -> root["parse"] is JsonObject
        else -> root.isCompletedWikiBatch()
    }

    private fun retryDelay(response: HttpTextResponse, fallbackMillis: Long): Long {
        val value = response.headers["Retry-After"]?.trim().orEmpty()
        if (value.isEmpty()) return fallbackMillis
        if (value.all { it in '0'..'9' }) {
            val seconds = value.toLongOrNull() ?: return Long.MAX_VALUE
            return if (seconds > Long.MAX_VALUE / 1_000) Long.MAX_VALUE else seconds * 1_000
        }
        return response.headers.getDate("Retry-After")?.let { (it.time - wallClockMillis()).coerceAtLeast(0) }
            ?: fallbackMillis
    }

    private fun parseObject(body: String): JsonObject? = try {
        SharedJson.parseToJsonElement(body) as? JsonObject
    } catch (_: IllegalArgumentException) {
        null
    }

    private fun JsonElement?.apiErrorCode(): String? =
        ((this as? JsonObject)?.get("code") as? JsonPrimitive)?.takeIf { it.isString }?.content

    private fun String?.isRateLimit(): Boolean = this == "ratelimited" || this == "toomanyconcurrent" || this == "maxlag"

    private companion object {
        const val RECOVERY_MULTIPLIER = 3L
        const val MAX_RECOVERY_MULTIPLIER = 7L
        const val RECOVERY_WINDOW_MS = 120_000L
        const val CACHE_TTL_MS = 60_000L
        const val RATE_LIMIT_MS = 60_000L
        const val WAF_COOLDOWN_MS = 300_000L
        const val PROBE_RETRY_MS = 2_000L
        val WAF_MARKERS = listOf(
            "access denied", "request blocked", "request has been blocked", "too many requests",
            "web application firewall", "challenge-platform", "security verification", "just a moment",
            "captcha challenge", "<title>blocked", "<html>blocked", "访问被拒绝", "请求被拦截", "安全验证"
        )
    }
}

internal data class WikiResourcePage(val rows: List<JsonObject>, val continuation: Map<String, String>)

private enum class ResourceQuery(val label: String, vararg val cursorNames: String) {
    PREFIX("文件前缀搜索", "aicontinue"),
    SEARCH("全文搜索", "sroffset"),
    MEMBERS("分类成员", "cmcontinue"),
    CATEGORY_FILES("分类文件", "gcmcontinue", "iicontinue"),
    FILE_INFO("文件详情", "iicontinue");

    fun invalidRows(): Nothing = throw WikiQueryFailure("Wiki ${label}响应包含无效的查询结果")
    fun invalidCursor(): Nothing = throw WikiQueryFailure("Wiki ${label}返回了无效的分页标记", issue = WikiLookupIssue.Reason.TOKEN)
}

/** Match the consumer's row and cursor contract before admitting a body to the short cache. */
internal fun readWikiResourcePage(request: HttpUrl, root: JsonObject): WikiResourcePage? {
    val list = request.queryParameter("list")
    val kind = when {
        list == "allimages" -> ResourceQuery.PREFIX
        list == "search" -> ResourceQuery.SEARCH
        list == "categorymembers" -> ResourceQuery.MEMBERS
        request.queryParameter("prop") != "imageinfo" -> return null
        request.queryParameter("generator") == "categorymembers" -> ResourceQuery.CATEGORY_FILES
        else -> ResourceQuery.FILE_INFO
    }

    val query = root["query"] as? JsonObject
    val explicitlyEmpty = root.isCompletedWikiBatch() && ("query" !in root || query?.isEmpty() == true)
    val continuation = readResourceCursor(root, request, kind)
    val rows = when (kind) {
        ResourceQuery.PREFIX, ResourceQuery.SEARCH, ResourceQuery.MEMBERS -> {
            val result = query?.get(checkNotNull(list))
            val zeroHits = kind == ResourceQuery.SEARCH && root.isCompletedWikiBatch() &&
                (query?.get("searchinfo") as? JsonObject)?.get("totalhits") == JsonPrimitive(0)
            if (result == null && (explicitlyEmpty || zeroHits)) emptyList()
            else (result as? JsonArray ?: kind.invalidRows()).map { element ->
                val row = element as? JsonObject ?: kind.invalidRows()
                when (kind) {
                    ResourceQuery.PREFIX -> if (row["name"].wikiNonBlankString() == null || !row.hasValidMime() ||
                        ("url" in row && row["url"].wikiMediaUrl() == null)
                    ) kind.invalidRows()
                    ResourceQuery.SEARCH -> if (row["title"].wikiNonBlankString() == null ||
                        ("pageid" in row && row["pageid"].wikiPageId() == null) ||
                        ("ns" in row && row["ns"].wikiInteger() == null)
                    ) kind.invalidRows()
                    ResourceQuery.MEMBERS -> if (row["title"].wikiNonBlankString() == null || row["ns"].wikiInteger() == null ||
                        ("pageid" in row && row["pageid"].wikiPageId() == null)
                    ) kind.invalidRows()
                }
                row
            }
        }
        ResourceQuery.CATEGORY_FILES, ResourceQuery.FILE_INFO -> {
            val byPageId = request.queryParameter("pageids") != null
            val version2 = request.queryParameter("formatversion") == "2"
            val badIds = query?.get("badpageids")
            if (byPageId && badIds != null) {
                val missing = if (version2) badIds as? JsonArray else (badIds as? JsonObject)?.values
                if (missing == null || missing.any { (it as? JsonObject)?.isAbsentWikiPage() != true }) kind.invalidRows()
            }
            val pages = query?.get("pages")
            val absentPages = pages == null && (
                explicitlyEmpty && (kind == ResourceQuery.CATEGORY_FILES || byPageId) || byPageId && badIds != null
            )
            val entries = when {
                absentPages -> emptyList()
                version2 -> pages as? JsonArray ?: kind.invalidRows()
                byPageId && pages is JsonArray && pages.isEmpty() -> emptyList()
                else -> (pages as? JsonObject)?.values ?: kind.invalidRows()
            }
            for (key in listOf("normalized", "redirects")) {
                val mappings = query?.get(key) ?: continue
                if (mappings !is JsonArray || mappings.any { mapping ->
                        mapping !is JsonObject || mapping["from"].wikiNonBlankString() == null || mapping["to"].wikiNonBlankString() == null
                    }
                ) kind.invalidRows()
            }
            entries.mapNotNull { element ->
                val page = element as? JsonObject ?: kind.invalidRows()
                if (page["title"].wikiNonBlankString() == null) {
                    if (byPageId && page.isAbsentWikiPage() && "title" !in page) return@mapNotNull null
                    kind.invalidRows()
                }
                if (version2 && page["invalid"] == JsonPrimitive(true)) return@mapNotNull null
                val namespace = page["ns"].wikiInteger()
                if (namespace == null && (version2 || "ns" in page)) kind.invalidRows()
                if (namespace != null && namespace != 6) return@mapNotNull null
                val info = page["imageinfo"] ?: return@mapNotNull null
                if (info !is JsonArray || info.any { (it as? JsonObject)?.hasMediaUrl() != true }) kind.invalidRows()
                page.takeIf { info.isNotEmpty() && !page.isAbsentWikiPage() }
            }
        }
    }
    return WikiResourcePage(rows, continuation)
}

private fun readResourceCursor(root: JsonObject, request: HttpUrl, kind: ResourceQuery): Map<String, String> {
    val value = root["continue"] ?: return emptyMap()
    val cursor = value as? JsonObject ?: kind.invalidCursor()
    if (cursor.keys.none { it in kind.cursorNames }) kind.invalidCursor()
    val next = cursor.mapValues { (name, field) ->
        if (name !in kind.cursorNames && name != "continue") kind.invalidCursor()
        if (name == "sroffset") {
            val offset = field.wikiInteger() ?: kind.invalidCursor()
            val current = request.queryParameter(name)?.toIntOrNull() ?: 0
            if (offset <= current) kind.invalidCursor()
            offset.toString()
        } else {
            field.wikiNonBlankString()?.takeIf { token -> token.length <= 4_096 && token.none { it.isISOControl() } }
                ?: kind.invalidCursor()
        }
    }
    if (kind.cursorNames.all { next[it] == request.queryParameter(it) }) kind.invalidCursor()
    return next
}

private fun JsonObject.isCompletedWikiBatch(): Boolean =
    "continue" !in this && (this["batchcomplete"] == JsonPrimitive("") || this["batchcomplete"] == JsonPrimitive(true))

internal fun JsonElement?.wikiNonBlankString(): String? =
    (this as? JsonPrimitive)?.takeIf { it.isString }?.content?.takeIf(String::isNotBlank)

private fun JsonElement?.wikiInteger(): Int? =
    (this as? JsonPrimitive)?.takeUnless { it.isString }?.content?.toIntOrNull()

internal fun JsonElement?.wikiPageId(): Long? =
    (this as? JsonPrimitive)?.takeUnless { it.isString }?.content?.toLongOrNull()?.takeIf { it > 0 }

private fun JsonObject.isAbsentWikiPage(): Boolean = listOf("missing", "invalid").any {
    this[it] == JsonPrimitive("") || this[it] == JsonPrimitive(true)
}

private fun JsonObject.hasMediaUrl(): Boolean = this["url"].wikiMediaUrl() != null && hasValidMime()

private fun JsonObject.hasValidMime(): Boolean = "mime" !in this || this["mime"].wikiNonBlankString() != null

internal fun JsonElement?.wikiMediaUrl(): String? {
    val raw = wikiNonBlankString()?.trim() ?: return null
    val url = if (raw.startsWith("//")) "https:$raw" else raw
    return url.takeIf { it.toHttpUrlOrNull() != null }
}
