package data

import kotlinx.coroutines.CompletableDeferred

/** Earlier entries win ties. Promoting a waiter never starts a second transport. */
enum class WikiReadPriority { INTERACTIVE, PAGE, SUPPLEMENTAL }

/** No request data crosses this boundary. Observers must enqueue work without blocking. */
enum class WikiReadEvent { START, RESPONSE, HTTP_567, BLOCKED, MEMORY, JOINED, PROBE, RECOVERED }

/** Accessed under the metadata owner's lock. Reservations start only at the actual send gate. */
internal class WikiReadQueue<K : Any>(private val limit: Int) {
    init { require(limit > 0) }

    private val pending = linkedMapOf<K, WikiReadPriority>()
    private val running = mutableMapOf<K, WikiReadPriority>()
    private val supplementalLimit = (limit / 2).coerceAtLeast(1)
    private var probing: K? = null
    private val waiting = mutableMapOf<K, CompletableDeferred<Unit>>()

    fun enqueue(key: K, priority: WikiReadPriority) {
        if (key in running) return
        val old = pending[key]
        if (old == null || priority < old) {
            pending[key] = priority
            if (old != null) wakeNext()
        }
    }

    private fun next(): K? {
        if (probing != null || running.size >= limit) return null
        val allowImages = running.values.count { it == WikiReadPriority.SUPPLEMENTAL } < supplementalLimit
        return pending.entries.asSequence()
            .filter { allowImages || it.value != WikiReadPriority.SUPPLEMENTAL }
            .minByOrNull { it.value }?.key
    }

    fun turn(key: K): CompletableDeferred<Unit>? =
        if (next() == key) null else waiting.getOrPut(key) { CompletableDeferred() }

    fun start(key: K, probe: Boolean) {
        running[key] = checkNotNull(pending.remove(key))
        if (probe) probing = key
        wakeNext()
    }

    fun remove(key: K) {
        if (probing == key) probing = null
        waiting.remove(key)
        if (pending.remove(key) != null || running.remove(key) != null) wakeNext()
    }

    // One wakeup per available turn, independent of how many requests are queued.
    private fun wakeNext() {
        val key = next() ?: return
        waiting.remove(key)?.complete(Unit)
    }
}

/** Absolute wall time only at the persistence boundary. Zero clears a recovered restriction. */
interface WikiCooldownStore {
    fun readUntilMillis(): Long
    fun saveUntilMillis(until: Long)
}

data class WikiReadStats(
    val starts: Long,
    val memoryHits: Long,
    val joined: Long,
    val restrictedLocally: Long,
    val responses567: Long
)
