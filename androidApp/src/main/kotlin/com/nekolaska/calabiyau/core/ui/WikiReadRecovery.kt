package com.nekolaska.calabiyau.core.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.nekolaska.calabiyau.core.network.NetworkMonitor
import com.nekolaska.calabiyau.core.network.NetworkMonitor.Route
import data.ErrorKind
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first

/** Outgoing routes and routes covered by the Wiki browser can still be composed. */
internal val LocalWikiReadActive = compositionLocalOf { true }

internal class WikiReconnectGate {
    private var previous: Route? = null
    private var pending = false

    suspend fun observe(route: Route, onReconnect: suspend () -> Unit) {
        when (route) {
            Route.NONE -> pending = true
            // Validation loss on the same Wi-Fi is distinct from a newly restored route.
            Route.UNVALIDATED -> if (previous == null || previous == Route.VALIDATED) pending = true
            Route.VALIDATED -> Unit
        }
        val recovered = route == Route.VALIDATED || (route == Route.UNVALIDATED && previous == Route.NONE)
        if (pending && recovered) {
            // Commit only after the suspended read check survives a focus or route change.
            onReconnect()
            pending = false
        }
        previous = route
    }
}

internal fun LoadState<*>.retryReadIfNeeded() {
    if (isLoading || isShowingCachedPrefetch) return
    val retry = when (error?.kind ?: fallbackKind) {
        ErrorKind.NETWORK, ErrorKind.TIMEOUT -> true
        null -> isOffline
        else -> false
    }
    if (retry) reload(forceRefresh = true)
}

/** Opt in only for idempotent reads. Never replay a write on a network callback. */
@Composable
internal fun RetryWikiReadOnReconnect(state: LoadState<*>) {
    if (!LocalWikiReadActive.current) return
    OnReadReconnect(state) {
        snapshotFlow { state.isLoading || state.isShowingCachedPrefetch }.first { !it }
        state.retryReadIfNeeded()
    }
}

@Composable
internal fun OnReadReconnect(owner: Any, retry: suspend () -> Unit) {
    val currentRetry = rememberUpdatedState(retry)
    // The system shade pauses observation, but the same page still owns the offline read.
    val gate = remember(owner) { WikiReconnectGate() }
    if (!LocalWindowInfo.current.isWindowFocused) return
    val context = LocalContext.current.applicationContext
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(owner, context, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            NetworkMonitor.observeReadRoute(context).catch { failure ->
                // Registration can fail if the system callback quota is exhausted. Manual retry still works.
                if (failure !is RuntimeException) throw failure
            }.collectLatest { route ->
                // Ignore a stale loss callback when a replacement default route already exists.
                if (route == Route.NONE && runCatching { NetworkMonitor.defaultRoute(context) != Route.NONE }.getOrDefault(true)) {
                    return@collectLatest
                }
                gate.observe(route) { currentRetry.value() }
            }
        }
    }
}
