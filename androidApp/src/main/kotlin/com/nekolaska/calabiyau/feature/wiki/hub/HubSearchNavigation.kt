package com.nekolaska.calabiyau.feature.wiki.hub

import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import com.nekolaska.calabiyau.feature.wiki.activity.model.ActivityEntry

/** Only the panel is transient. A result must still belong to the visible query and snapshot. */
internal class HubSearchPanelState {
    var active by mutableStateOf(false)
        private set

    fun open() { active = true }
    fun collapse() { active = false }

    fun acceptResult(
        pageActive: Boolean,
        input: CharSequence,
        renderedQuery: String,
        renderedGeneration: Long,
        currentGeneration: Long
    ): Boolean {
        if (!active || !pageActive || renderedGeneration != currentGeneration) return false
        if (renderedQuery.isBlank() || input.toString().trim() != renderedQuery) return false
        collapse()
        return true
    }
}

/** Only the hand-off is transient. The destination owns the selection and its existing saver. */
internal data class HubSearchSelection(
    val route: WikiRoute,
    val key: String,
    val activity: ActivityEntry? = null,
)

internal class HubSearchNavigation {
    private var pending: HubSearchSelection? = null

    fun prepare(selection: HubSearchSelection?) { pending = selection }

    fun forRoute(route: WikiRoute): HubSearchSelection? = pending?.takeIf { it.route == route }

    fun discardUnless(route: WikiRoute) {
        if (pending?.route != route) pending = null
    }

    fun consume(selection: HubSearchSelection) {
        if (pending === selection) pending = null
    }
}

internal val LocalHubSearchNavigation = staticCompositionLocalOf<HubSearchNavigation?> { null }

@Composable
internal fun rememberHubSearchNavigation(resetKey: Int, currentRoute: WikiRoute): HubSearchNavigation {
    val navigation = remember(resetKey, HubListDataSnapshot.generation) { HubSearchNavigation() }
    SideEffect { navigation.discardUnless(currentRoute) }
    return navigation
}

@Composable
internal fun initialHubSearchSelection(route: WikiRoute?): HubSearchSelection? {
    val navigation = LocalHubSearchNavigation.current ?: return null
    val selection = route?.let(navigation::forRoute) ?: return null
    SideEffect { navigation.consume(selection) }
    return selection
}
