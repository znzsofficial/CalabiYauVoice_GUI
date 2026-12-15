package com.nekolaska.calabiyau.core.cache

/** Latest-started request wins. Clearing also invalidates all outstanding writers. */
internal class VersionedMemoryCache<K, V : Any>(
    private val lifetimeMs: Long? = null,
    private val now: () -> Long = System::currentTimeMillis
) {
    private val values = mutableMapOf<K, TimedValue<V>>()
    private val requests = mutableMapOf<K, Long>()
    private var version = 0L

    @Synchronized fun get(key: K): V? {
        val saved = values[key] ?: return null
        val value = saved.fresh(now())
        if (value == null) values.remove(key)
        return value
    }
    @Synchronized fun begin(key: K): Long = (++version).also { requests[key] = it }

    /** Replaces or removes a value without changing which request owns the key. */
    @Synchronized fun publish(key: K, token: Long, value: V?) {
        if (requests[key] != token) return
        if (value == null) values.remove(key) else values[key] = TimedValue(value, now(), lifetimeMs)
    }
    @Synchronized fun put(key: K, value: V?) {
        publish(key, begin(key), value)
    }
    @Synchronized fun clear() { values.clear(); requests.clear(); version++ }
}
