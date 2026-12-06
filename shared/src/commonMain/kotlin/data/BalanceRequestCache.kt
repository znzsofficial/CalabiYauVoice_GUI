package data

import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine

@ConsistentCopyVisibility
data class BalanceQueryKey private constructor(
    val mode: String,
    val map: String,
    val ranks: List<String>,
    val season: String,
    val compareSeason: String
) {
    companion object {
        fun of(mode: String, map: String, ranks: List<String>, season: String, compareSeason: String = "0") =
            BalanceQueryKey(
                mode, map.ifEmpty { "-255" }, ranks.distinct().sorted().ifEmpty { listOf("-255") },
                season, compareSeason.ifEmpty { "0" }
            )
    }
}

/** Short-lived successes and shared in-flight reads for the official balance origin. */
class BalanceRequestCache<K : Any, T>(
    private val maxEntries: Int = 24,
    private val ttlMillis: Long = 60_000L,
    private val nowMillis: () -> Long = { System.nanoTime() / 1_000_000L },
    private val reuseLastGoodOnError: Boolean = false,
    private val mergeSuccess: (latest: T, previous: T?) -> T = { latest, _ -> latest },
    private val isComplete: (T) -> Boolean = { true }
) {
    private data class Cached<T>(val result: ApiResult.Success<T>, val storedAt: Long, val complete: Boolean)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Any()
    private val cached = linkedMapOf<K, Cached<T>>()
    private val active = mutableMapOf<K, Flight>()

    private inner class Flight(val key: K, read: suspend () -> ApiResult<T>) {
        val waiters = mutableSetOf<CancellableContinuation<ApiResult<T>>>()
        val job = scope.launch(start = CoroutineStart.LAZY) { fetch(this@Flight, read) }
        fun hasWaiters(): Boolean = waiters.any { it.isActive }
    }

    suspend fun load(key: K, forceRefresh: Boolean = false, read: suspend () -> ApiResult<T>): ApiResult<T> {
        val result = awaitResult(key, forceRefresh, read)
        // Catalogs and incomplete comparisons can still offer useful last-good data on re-open.
        // Explicit refreshes return the failure so the screen can report it alongside its current rows.
        if (forceRefresh || result !is ApiResult.Error) return result
        return synchronized(lock) {
            val entry = cached[key] ?: return@synchronized result
            if (entry.complete && !reuseLastGoodOnError) return@synchronized result
            entry.result.copy(isOffline = true, cacheAgeMs = nowMillis() - entry.storedAt)
        }
    }

    private suspend fun awaitResult(key: K, forceRefresh: Boolean, read: suspend () -> ApiResult<T>): ApiResult<T> =
        suspendCancellableCoroutine { waiter ->
            val (flight, abandoned) = synchronized(lock) {
                if (!waiter.isActive) return@suspendCancellableCoroutine
                // A refresh skips completed entries; an equivalent in-flight read is already fresh work.
                if (!forceRefresh) {
                    val entry = cached[key]
                    if (entry != null && entry.complete && nowMillis() - entry.storedAt < ttlMillis) {
                        cached.remove(key)
                        cached[key] = entry
                        waiter.resumeWith(Result.success(entry.result))
                        return@suspendCancellableCoroutine
                    }
                }
                val previous = active[key]
                val current = previous?.takeIf { it.hasWaiters() } ?: Flight(key, read).also { active[key] = it }
                current.waiters.add(waiter)
                current to previous?.takeUnless { it === current }
            }
            waiter.invokeOnCancellation { cancelWaiter(flight, waiter) }
            abandoned?.job?.cancel()
            flight.job.start()
        }

    private fun cancelWaiter(flight: Flight, waiter: CancellableContinuation<ApiResult<T>>) {
        synchronized(lock) {
            flight.waiters.remove(waiter)
            if (flight.hasWaiters()) return
            if (active[flight.key] === flight) active.remove(flight.key)
        }
        flight.job.cancel()
    }

    private suspend fun fetch(flight: Flight, read: suspend () -> ApiResult<T>) {
        val outcome = runCatching {
            currentCoroutineContext().ensureActive()
            read().also { currentCoroutineContext().ensureActive() }
        }
        val key = flight.key
        val (readers, published) = synchronized(lock) {
            var published = outcome
            if (active[key] === flight) {
                active.remove(key)
                if (flight.hasWaiters()) {
                    published = outcome.mapCatching { result ->
                        if (result !is ApiResult.Success || result.isOffline) return@mapCatching result
                        val prior = cached[key]?.result?.value
                        val merged = mergeSuccess(result.value, prior)
                        val next = if (merged === result.value) result else result.copy(value = merged)
                        val entry = Cached(next, nowMillis(), isComplete(merged))
                        cached.remove(key)
                        cached[key] = entry
                        if (cached.size > maxEntries) cached.remove(cached.keys.first())
                        next
                    }
                }
            }
            flight.waiters.toList().also { flight.waiters.clear() } to published
        }
        readers.forEach { it.resumeWith(published) }
    }

    /** Old readers may finish, but cannot repopulate the cache or be joined after a clear. */
    fun clear() = synchronized(lock) {
        cached.clear()
        active.clear()
    }
}
