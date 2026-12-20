package com.nekolaska.calabiyau.core.wiki

import androidx.compose.runtime.staticCompositionLocalOf
import coil3.memory.MemoryCache

internal const val ARTWORK_TRANSITION_MS = 350

/** Hub-scoped handoff from visible cards. Only Coil owns the decoded images. */
internal class SharedArtwork {
    private val keys = object : LinkedHashMap<String, MemoryCache.Key>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, MemoryCache.Key>) = size > 64
    }

    fun record(url: String, key: MemoryCache.Key?) {
        if (key != null) keys[url] = key else keys.remove(url)
    }

    operator fun get(url: String?) = url?.let(keys::get)
}

internal val LocalSharedArtwork = staticCompositionLocalOf<SharedArtwork?> { null }
