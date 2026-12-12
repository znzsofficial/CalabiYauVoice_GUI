package com.nekolaska.calabiyau.core.ui

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.core.content.edit
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle

/** Keep just the latest chapter per article. In-session navigation still owns per-chapter state. */
internal data class ReadingPosition(val index: Int = 0, val offset: Int = 0)

/** A cached preview and a replacement with a different layout must not share a scroll state. */
internal fun readingStateKey(section: String, count: Int) = "$count:$section"

// A forced refresh clears the preview flag before replacing its data. A finished read can
// retain a usable offline article alongside a refresh error.
internal val <T> LoadState<T>.settledReadingData: T?
    get() = if (isWikiListPending) null else data

internal fun restoreReadingPosition(
    savedSection: String?, section: String, savedCount: Int, count: Int, index: Int, offset: Int
): ReadingPosition {
    if (savedSection != section || savedCount != count || index !in 0 until count || offset !in 0..100_000) {
        return ReadingPosition()
    }
    return ReadingPosition(index, offset)
}

@Composable
private fun readingPreferences() = LocalContext.current.applicationContext.let { context ->
    remember(context) { context.getSharedPreferences("wiki_reading_progress", Context.MODE_PRIVATE) }
}

@Composable
internal fun rememberReadingSelection(page: String, available: List<String>): SectionSelectionState {
    val prefs = readingPreferences()
    val selection = rememberSaveable(page, saver = SectionSelectionState.Saver) {
        SectionSelectionState(prefs.getString("$page.section", null))
    }
    LaunchedEffect(selection, available) { selection.reconcile(available) }
    return selection
}

@Composable
internal fun rememberReadingPosition(page: String, section: String, count: Int): ReadingPosition {
    val prefs = readingPreferences()
    return remember(page, section, count) {
        restoreReadingPosition(prefs.getString("$page.section", null), section,
            prefs.getInt("$page.count", 0), count, prefs.getInt("$page.index", 0), prefs.getInt("$page.offset", 0))
    }
}

@Composable
internal fun SaveReadingPosition(page: String, section: String, count: Int, position: () -> ReadingPosition?) {
    if (!LocalWikiReadActive.current || count == 0) return
    val prefs = readingPreferences()
    val latest = rememberUpdatedState(position)
    val window = LocalWindowInfo.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(page, section, count, window, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            snapshotFlow { if (window.isWindowFocused) latest.value() else null }.collect { current ->
                if (current == null || current.index !in 0 until count) return@collect
                prefs.edit {
                    putString("$page.section", section)
                    putInt("$page.count", count)
                    putInt("$page.index", current.index)
                    putInt("$page.offset", current.offset)
                }
            }
        }
    }
}
