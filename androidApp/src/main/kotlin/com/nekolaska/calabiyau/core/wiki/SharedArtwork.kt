package com.nekolaska.calabiyau.core.wiki

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import coil3.memory.MemoryCache

internal const val ARTWORK_TRANSITION_MS = 350

/** The overlay draws outside the source card, so both endpoints must supply its clip. */
@Composable
internal fun sharedArtworkModifier(
    key: String,
    sharedScope: SharedTransitionScope?,
    visibilityScope: AnimatedVisibilityScope?,
    clipShape: Shape
): Modifier {
    if (sharedScope == null || visibilityScope == null) return Modifier
    return with(sharedScope) {
        Modifier.sharedElement(
            rememberSharedContentState(key),
            visibilityScope,
            boundsTransform = { _, _ -> tween(ARTWORK_TRANSITION_MS) },
            clipInOverlayDuringTransition = remember(sharedScope, clipShape) { OverlayClip(clipShape) }
        )
    }
}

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
