package com.nekolaska.calabiyau.core.ui

import androidx.compose.ui.res.stringResource
import com.nekolaska.calabiyau.R
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.WifiOff
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import data.ApiResult
import data.ErrorKind
import data.toErrorKind
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.milliseconds

// ════════════════════════════════════════════════════════
//  Empty / error / loading states
// ════════════════════════════════════════════════════════

/**
 * Centered empty placeholder. A failed load uses the shared error treatment, with [errorMessage]
 * available as diagnostic detail.
 */
@Composable
fun EmptyState(
    icon: ImageVector = Icons.Outlined.SearchOff,
    message: String,
    errorMessage: String? = null,
    onRetry: (() -> Unit)? = null
) {
    if (errorMessage != null) {
        ErrorState(message = errorMessage, onRetry = onRetry)
        return
    }

    val colors = MaterialTheme.colorScheme
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(horizontal = AppSpacing.xxxLarge)
        ) {
            Box(
                modifier = Modifier.size(96.dp),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    shape = CircleShape,
                    color = colors.surfaceContainer.copy(alpha = 0.72f)
                ) {}
                Surface(
                    modifier = Modifier.size(72.dp),
                    shape = CircleShape,
                    color = colors.surfaceContainerHigh
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            icon,
                            null,
                            modifier = Modifier.size(32.dp),
                            tint = colors.onSurfaceVariant.copy(alpha = 0.7f)
                        )
                    }
                }
            }
            Spacer(Modifier.height(AppSpacing.sectionGap))
            Text(
                message,
                color = colors.onSurfaceVariant,
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center
            )
        }
    }
}

/**
 * Friendly error page mapped from [ErrorKind].
 */
@Composable
fun ErrorState(
    modifier: Modifier = Modifier,
    message: String,
    onRetry: (() -> Unit)? = null,
    kind: ErrorKind = ErrorKind.UNKNOWN
) {
    val [title, icon] = when (kind) {
        ErrorKind.NETWORK -> stringResource(R.string.core_ui_network) to Icons.Outlined.WifiOff
        ErrorKind.TIMEOUT -> stringResource(R.string.core_ui_timeout) to Icons.Outlined.Timer
        ErrorKind.CDN_BLOCKED -> stringResource(R.string.core_ui_restricted) to Icons.Outlined.Shield
        ErrorKind.PARSE -> stringResource(R.string.core_ui_parse) to Icons.Outlined.ErrorOutline
        ErrorKind.NOT_FOUND -> stringResource(R.string.core_ui_missing_data) to Icons.Outlined.SearchOff
        ErrorKind.UNKNOWN -> stringResource(R.string.core_ui_failed) to Icons.Outlined.ErrorOutline
    }
    val colors = MaterialTheme.colorScheme
    Box(
        modifier.fillMaxSize().padding(horizontal = AppSpacing.screen, vertical = AppSpacing.medium),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier.widthIn(max = 360.dp).fillMaxWidth(),
            shape = AppShapes.card,
            color = colors.surfaceContainerLow,
            contentColor = colors.onSurface
        ) {
            Column(
                modifier = Modifier
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(AppSpacing.xLarge),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(AppSpacing.itemGap)
            ) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(AppSizes.iconLarge), tint = colors.error)
                Text(
                    title,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    style = AppTextStyles.cardTitle,
                    textAlign = TextAlign.Center
                )
                ErrorStateActions(
                    title,
                    message,
                    onRetry,
                    modifier = Modifier.fillMaxWidth(),
                    alignment = Alignment.CenterHorizontally
                )
            }
        }
    }
}

/**
 * Centered spinner used while a page has no renderable data yet.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun LoadingState(
    modifier: Modifier = Modifier,
    message: String = stringResource(R.string.core_ui_loading)
) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            LoadingIndicator()
            Spacer(Modifier.height(AppSpacing.large))
            Text(message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

// ════════════════════════════════════════════════════════
//  API resource loading state
// ════════════════════════════════════════════════════════

/**
 * Small Compose-aware holder for API resources.
 *
 * It prevents stale concurrent requests from overwriting newer data, can show cached data before a
 * network refresh finishes, and keeps offline/cache metadata close to the data it describes.
 */
@Stable
class LoadState<T> internal constructor(
    initial: T,
    private val scope: CoroutineScope,
    private val fetchRef: State<suspend (forceRefresh: Boolean) -> ApiResult<T>>,
    private val cachedFetchRef: State<(suspend () -> ApiResult<T>)?> = mutableStateOf(null),
    private val cachedPrefetchDelayMs: Long = 0L,
    startLoading: Boolean = true,
    private val mergeData: (previous: T, incoming: T) -> T = { _, incoming -> incoming },
    private val shouldPrefetch: (T) -> Boolean = { true },
    private val needsCachedFallback: (T) -> Boolean = { false }
) {
    private var activeRequestJob: Job? = null
    private var requestVersion: Long = 0L
    var data: T by mutableStateOf(initial)
        private set
    var isLoading: Boolean by mutableStateOf(startLoading)
        private set
    var error: ApiResult.Error? by mutableStateOf(null)
        private set
    var isOffline: Boolean by mutableStateOf(false)
        private set
    internal var isPartial: Boolean by mutableStateOf(false)
        private set
    internal var fallbackKind: ErrorKind? by mutableStateOf(null)
        private set
    var isShowingCachedPrefetch: Boolean by mutableStateOf(false)
        private set
    var cacheAgeMs: Long by mutableLongStateOf(0L)
        private set

    /**
     * Starts a new load and cancels the previous one. [forceRefresh] bypasses the cached prefetch.
     */
    fun reload(forceRefresh: Boolean = false) {
        val currentVersion = ++requestVersion
        val previousRequest = activeRequestJob
        val request = scope.launch(start = CoroutineStart.LAZY) {
            isLoading = true
            error = null
            isShowingCachedPrefetch = false

            try {
                val cachedFetch = cachedFetchRef.value
                val cachedRead = if (!forceRefresh && cachedFetch != null && shouldPrefetch(data)) {
                    async { readResource(cachedFetch) as? ApiResult.Success<T> }
                } else null
                val preview = cachedRead?.let { read ->
                    launch {
                        val cached = read.await()
                        if (cached != null) {
                            if (cachedPrefetchDelayMs > 0L) delay(cachedPrefetchDelayMs.milliseconds)
                            ensureActive()
                            if (currentVersion == requestVersion) {
                                showCachedData(cached)
                                isShowingCachedPrefetch = true
                                isLoading = false
                            }
                        }
                    }
                }

                val result = readResource { fetchRef.value(forceRefresh) }
                preview?.cancel()
                // Partial results can still use disk data. The preview delay must not delay the merge.
                val needsFallback = when (result) {
                    is ApiResult.Success -> needsCachedFallback(result.value)
                    is ApiResult.Error -> true
                }
                val fallback = if (needsFallback) {
                    cachedRead?.await()
                } else {
                    cachedRead?.cancel()
                    null
                }
                ensureActive()
                if (currentVersion != requestVersion) return@launch
                when (result) {
                    is ApiResult.Success -> {
                        val previous = if (fallback == null) data else fallback.value
                        data = mergeData(previous, result.value)
                        isOffline = result.isOffline
                        isPartial = result.isPartial
                        fallbackKind = result.fallbackKind
                        cacheAgeMs = result.cacheAgeMs
                    }
                    is ApiResult.Error -> {
                        if (fallback != null) showCachedData(fallback)
                        error = result
                    }
                }
            } finally {
                if (currentVersion == requestVersion) {
                    isLoading = false
                    isShowingCachedPrefetch = false
                    activeRequestJob = null
                }
            }
        }
        activeRequestJob = request
        previousRequest?.cancel()
        request.start()
    }

    /** Stop this read without clearing the last result or disposing the owning composition. */
    internal fun cancelPending() {
        val request = activeRequestJob ?: return
        requestVersion++
        activeRequestJob = null
        request.cancel()
        isLoading = false
        isShowingCachedPrefetch = false
    }

    private fun showCachedData(cached: ApiResult.Success<T>) {
        data = cached.value
        isOffline = true
        isPartial = cached.isPartial
        fallbackKind = cached.fallbackKind
        cacheAgeMs = cached.cacheAgeMs
    }
}

private suspend fun <T> readResource(read: suspend () -> ApiResult<T>): ApiResult<T> {
    val result = try {
        read()
    } catch (e: CancellationException) {
        // An interrupted upstream read is retryable only while this reader is still active.
        ApiResult.Error("读取已中断，请重试")
    } catch (e: Exception) {
        val detail = e.message?.takeIf { it.isNotBlank() } ?: e.javaClass.simpleName
        ApiResult.Error(detail, e.toErrorKind())
    }
    currentCoroutineContext().ensureActive()
    return result
}

/**
 * Remembers a [LoadState] and reloads whenever [key] changes.
 */
@Composable
fun <T> rememberLoadState(
    initial: T,
    key: Any? = Unit,
    enabled: Boolean = true,
    fetch: suspend (forceRefresh: Boolean) -> ApiResult<T>
): LoadState<T> {
    val scope = rememberCoroutineScope()
    val fetchRef = rememberUpdatedState(fetch)
    val state = remember(scope) { LoadState(initial, scope, fetchRef) }
    LaunchedEffect(key, enabled) { if (enabled) state.reload() }
    return state
}

/**
 * Remembers a [LoadState] that first attempts [cachedFetch] before the network fetch.
 *
 * [initiallyLoaded] marks [initial] as ready-to-show data restored from a process-level snapshot:
 * the first frame renders content instead of a loading skeleton.
 * [reloadOnEnter] = false skips the automatic reload in that case (stale data is refreshed
 * manually via pull-to-refresh), so re-entering the screen does not flash a skeleton.
 */
@Composable
fun <T> rememberLoadState(
    initial: T,
    key: Any? = Unit,
    enabled: Boolean = true,
    initiallyLoaded: Boolean = false,
    reloadOnEnter: Boolean = true,
    cachedPrefetchDelayMs: Long = 0L,
    cachedFetch: suspend () -> ApiResult<T>,
    fetch: suspend (forceRefresh: Boolean) -> ApiResult<T>
): LoadState<T> {
    val scope = rememberCoroutineScope()
    val fetchRef = rememberUpdatedState(fetch)
    val cachedFetchRef = rememberUpdatedState<(suspend () -> ApiResult<T>)?>(cachedFetch)
    val state = remember(scope) {
        LoadState(initial, scope, fetchRef, cachedFetchRef, cachedPrefetchDelayMs, startLoading = !initiallyLoaded)
    }
    LaunchedEffect(key, enabled) { if (enabled && reloadOnEnter) state.reload() }
    return state
}

/**
 * Standard wrapper for API-backed screens.
 *
 * It handles initial loading and failure, retained-content refresh failures, offline cache status,
 * and optional pull-to-refresh while leaving success content to the caller.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun <T> ApiResourceContent(
    state: LoadState<T>,
    modifier: Modifier = Modifier,
    isDataEmpty: (T) -> Boolean = ::defaultIsDataEmpty,
    enablePullToRefresh: Boolean = true,
    loading: @Composable (Modifier) -> Unit = { mod -> LoadingState(modifier = mod) },
    content: @Composable (T) -> Unit
) {
    val data = state.data
    val dataEmpty = isDataEmpty(data)
    val prefetching = state.isShowingCachedPrefetch
    val pending = state.isLoading || prefetching
    val failure = if (pending) null else state.error
    val retry = { state.reload(forceRefresh = true) }
    when {
        dataEmpty && pending -> loading(modifier)
        dataEmpty && failure != null -> {
            ErrorState(
                message = failure.message,
                kind = failure.kind,
                onRetry = retry,
                modifier = modifier
            )
        }
        else -> {
            val body: @Composable () -> Unit = {
                Column(Modifier.fillMaxSize()) {
                    if (failure != null) {
                        WikiErrorCard(
                            message = failure.message,
                            loading = false,
                            title = stringResource(retainedWikiPageError(failure.kind)),
                            modifier = Modifier.padding(horizontal = AppSpacing.screen, vertical = AppSpacing.small),
                            supportingText = if (state.isOffline) offlineDataLabel(state.cacheAgeMs) else null,
                            onRetry = retry
                        )
                    } else if (!pending && (state.isPartial || (state.isOffline && state.fallbackKind == ErrorKind.PARSE))) {
                        WikiErrorCard(
                            message = "", loading = false,
                            title = stringResource(if (state.isPartial) R.string.page_partial_read else R.string.wiki_retained_parse),
                            modifier = Modifier.padding(horizontal = AppSpacing.screen, vertical = AppSpacing.small),
                            supportingText = if (state.isOffline) offlineDataLabel(state.cacheAgeMs) else null,
                            onRetry = retry
                        )
                    } else if (state.isOffline && !prefetching) {
                        OfflineBanner(ageMs = state.cacheAgeMs)
                    }
                    content(data)
                }
            }

            if (enablePullToRefresh) {
                val pullState = rememberPullToRefreshState()
                PullToRefreshBox(
                    isRefreshing = state.isLoading,
                    onRefresh = retry,
                    state = pullState,
                    indicator = {
                        PullToRefreshDefaults.LoadingIndicator(
                            state = pullState,
                            isRefreshing = state.isLoading,
                            modifier = Modifier.align(Alignment.TopCenter)
                        )
                    },
                    modifier = modifier.fillMaxSize()
                ) {
                    body()
                }
            } else {
                Box(modifier = modifier.fillMaxSize()) {
                    body()
                }
            }
        }
    }
}

/** Refresh failure copy for screens already showing previously loaded data. */
internal fun retainedWikiPageError(kind: ErrorKind): Int = when (kind) {
    ErrorKind.PARSE -> R.string.wiki_retained_parse
    ErrorKind.TIMEOUT -> R.string.wiki_retained_timeout
    ErrorKind.CDN_BLOCKED -> R.string.wiki_retained_cdn_blocked
    ErrorKind.NETWORK -> R.string.wiki_retained_network
    ErrorKind.NOT_FOUND -> R.string.wiki_retained_not_found
    ErrorKind.UNKNOWN -> R.string.wiki_retained_unknown
}

private fun defaultIsDataEmpty(data: Any?): Boolean = when (data) {
    null -> true
    is Collection<*> -> data.isEmpty()
    is Map<*, *> -> data.isEmpty()
    else -> false
}
