package com.nekolaska.calabiyau.core.usage

import data.WikiReadEvent

/** A single outcome per response. Only the Worker combines the two response counters. */
internal enum class WikiMetric(val key: String) {
    START("start"), OTHER_RESPONSE("other"), HTTP_567("http567"), BLOCKED("blocked"),
    MEMORY("memory"), JOINED("joined"), PROBE("probe"), RECOVERED("recovered"),
    FRESH_LIST("fresh"), LIST_FALLBACK("fallback"), LIST_FAILED("failed")
}

internal fun WikiReadEvent.metric() = when (this) {
    WikiReadEvent.START -> WikiMetric.START
    WikiReadEvent.RESPONSE -> WikiMetric.OTHER_RESPONSE
    WikiReadEvent.HTTP_567 -> WikiMetric.HTTP_567
    WikiReadEvent.BLOCKED -> WikiMetric.BLOCKED
    WikiReadEvent.MEMORY -> WikiMetric.MEMORY
    WikiReadEvent.JOINED -> WikiMetric.JOINED
    WikiReadEvent.PROBE -> WikiMetric.PROBE
    WikiReadEvent.RECOVERED -> WikiMetric.RECOVERED
}

// Keep even eight backfilled snapshots within the 16 KiB POST limit.
internal fun MutableMap<String, Int>.recordWiki(version: String, metric: WikiMetric): Boolean {
    val prefix = "wiki_${version}_"
    val key = prefix + metric.key
    if (key !in this && keys.none { it.startsWith(prefix) } &&
        keys.filter { it.startsWith("wiki_") }.distinctBy { it.substringBeforeLast('_') }.size >= 3) return false
    val current = this[key] ?: 0
    if (current >= 100_000) return false
    this[key] = current + 1
    return true
}
