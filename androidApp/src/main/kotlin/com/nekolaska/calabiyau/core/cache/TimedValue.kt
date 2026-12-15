package com.nekolaska.calabiyau.core.cache

/** A read never renews the lifetime. A backwards clock jump invalidates a timed value. */
internal data class TimedValue<T>(val value: T, val savedAt: Long, val lifetimeMs: Long?) {
    fun fresh(now: Long): T? =
        value.takeIf { lifetimeMs == null || now - savedAt in 0L until lifetimeMs }
}
