package com.nekolaska.calabiyau.feature.wiki.hub

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import com.nekolaska.calabiyau.core.ui.PredictiveBackTransition
import com.nekolaska.calabiyau.core.ui.SeekablePredictiveBackHandler
import com.nekolaska.calabiyau.core.ui.rememberPredictiveBackTransition

/** A route can appear twice, or be reopened at the same depth while its exit is still animating. */
internal data class HubVisit(val id: Long, val target: HubTransitionTarget) {
    val route get() = target.route
    fun isPopFrom(previous: HubVisit) = target.isPopFrom(previous.target)
}

internal class HubNavigation private constructor(
    initial: List<HubVisit>,
    private val overlaid: State<Boolean>,
    private val discard: (Long) -> Unit
) {
    constructor(root: WikiRoute, overlaid: State<Boolean>, discard: (Long) -> Unit) :
        this(listOf(HubVisit(0, HubTransitionTarget(root, 0))), overlaid, discard)

    private var visits by mutableStateOf(initial)
    private var disposed = false
    private var nextId = initial.last().id + 1
    val current get() = visits.last()
    val previous get() = visits.getOrNull(visits.lastIndex - 1)
    val routes get() = visits.map { it.route }

    fun isActive(page: HubVisit) = !disposed && page == current && !overlaid.value

    fun dispose() { disposed = true }

    fun repeats(page: HubVisit) = visits.any { it.id < page.id && it.route == page.route }

    fun push(page: HubVisit, route: WikiRoute) {
        if (!isActive(page) || route == current.route) return
        visits = visits + HubVisit(nextId++, HubTransitionTarget(route, visits.size))
    }

    fun pop(page: HubVisit) {
        if (isActive(page) && visits.size > 1) retain(visits.lastIndex)
    }

    fun openWeaponUser(page: HubVisit, name: String, resolve: () -> WikiRoute.CharDetail?) {
        if (!isActive(page)) return
        val result = page.target.openWeaponUser(routes, false, name, resolve)
        when {
            result.size < visits.size -> retain(result.size)
            result.size > visits.size -> push(page, result.last())
        }
    }

    private fun retain(size: Int) {
        val old = visits
        visits = old.take(size)
        // A multi-pop can skip pages which already left composition. Release those snapshots too.
        old.drop(size).forEach { discard(it.id) }
    }

    fun handlesBack(page: HubVisit) =
        isActive(page) && previous != null && page.route != WikiRoute.QuickEntryEditor

    fun previewTarget(page: HubVisit): HubVisit? = previous?.takeIf {
        handlesBack(page) && !page.route.isDetailRoute && !it.route.isDetailRoute
    }

    internal fun save() = visits.map { "${it.id}:${it.route.encode()}" }

    companion object {
        fun restore(saved: List<String>, overlaid: State<Boolean>, discard: (Long) -> Unit): HubNavigation {
            val restored = mutableListOf<HubVisit>()
            // Earlier versions saved only encoded routes, without a visit ID.
            val legacy = saved.firstOrNull()?.substringBefore(':')?.toLongOrNull() == null
            for ((index, value) in saved.withIndex()) {
                val id = if (legacy) index.toLong() else value.substringBefore(':').toLongOrNull() ?: continue
                if (id <= (restored.lastOrNull()?.id ?: -1L)) continue
                val route = decodeRoute(if (legacy) value else value.substringAfter(':')) ?: continue
                restored += HubVisit(id, HubTransitionTarget(route, restored.size))
            }
            return if (restored.isEmpty()) HubNavigation(WikiRoute.Home, overlaid, discard)
                else HubNavigation(restored, overlaid, discard)
        }
    }
}

@Composable
internal fun rememberHubNavigation(
    initialPage: WikiRoute, isOverlaid: Boolean, holder: SaveableStateHolder
): HubNavigation {
    val overlay = rememberUpdatedState(isOverlaid)
    val discard: (Long) -> Unit = { holder.removeState(it) }
    val saver = listSaver<HubNavigation, String>(
        save = { it.save() },
        restore = { HubNavigation.restore(it, overlay, discard) }
    )
    val navigation = rememberSaveable(saver = saver) { HubNavigation(initialPage, overlay, discard) }
    DisposableEffect(navigation) { onDispose { navigation.dispose() } }
    return navigation
}

@Composable
internal fun HubNavigation.rememberPageTransition(): PredictiveBackTransition<HubVisit> {
    val page = current
    val preview = previewTarget(page)
    val transition = rememberPredictiveBackTransition(page, this)
    SeekablePredictiveBackHandler(
        enabled = preview != null,
        currentState = page,
        targetState = preview ?: page,
        transitionState = transition,
        onCommit = { pop(page) },
        resolveTarget = { previewTarget(page) }
    )
    BackHandler(enabled = handlesBack(page) && preview == null) { pop(page) }
    return transition
}
