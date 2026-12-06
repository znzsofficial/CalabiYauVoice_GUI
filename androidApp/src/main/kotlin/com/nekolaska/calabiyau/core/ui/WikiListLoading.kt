package com.nekolaska.calabiyau.core.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import data.ApiResult

/** The cache preview clears [LoadState.isLoading] before the validation read finishes. */
internal val LoadState<*>.isWikiListPending: Boolean
    get() = isLoading || isShowingCachedPrefetch

/** Apply partial responses to the displayed lists only after the request-version check. */
@Composable
internal fun <Group> rememberGroupedWikiListState(
    initial: List<Group>,
    key: Any? = Unit,
    enabled: Boolean = true,
    initiallyLoaded: Boolean = false,
    reloadOnEnter: Boolean = true,
    isGroupIncomplete: (Group) -> Boolean,
    mergeData: (previous: List<Group>, incoming: List<Group>) -> List<Group>,
    cachedFetch: suspend () -> ApiResult<List<Group>>,
    fetch: suspend (forceRefresh: Boolean) -> ApiResult<List<Group>>
): LoadState<List<Group>> {
    val scope = rememberCoroutineScope()
    val fetchRef = rememberUpdatedState(fetch)
    val cachedFetchRef = rememberUpdatedState<(suspend () -> ApiResult<List<Group>>)?>(cachedFetch)
    val isGroupIncompleteRef = rememberUpdatedState(isGroupIncomplete)
    val mergeDataRef = rememberUpdatedState(mergeData)
    val state = remember(scope) {
        LoadState(
            initial, scope, fetchRef, cachedFetchRef,
            cachedPrefetchDelayMs = 300L,
            startLoading = !initiallyLoaded,
            mergeData = { previous, incoming -> mergeDataRef.value(previous, incoming) },
            shouldPrefetch = { it.isEmpty() },
            needsCachedFallback = { groups -> groups.any(isGroupIncompleteRef.value) }
        )
    }
    LaunchedEffect(key, enabled) { if (enabled && reloadOnEnter) state.reload() }
    return state
}

internal data class WikiListIssue(val title: String, val diagnostic: String)

/** Pass only the selected group's data here. The page error takes precedence after a total failure. */
internal fun wikiListIssue(
    label: String,
    hasContent: Boolean,
    isPending: Boolean,
    groupError: String?,
    pageError: ApiResult.Error? = null
): WikiListIssue? {
    if (isPending) return null
    val diagnostic = pageError?.message ?: groupError ?: return null
    val title = when {
        !hasContent -> "${label}加载失败"
        pageError != null -> retainedWikiPageError(pageError)
        else -> "${label}未能更新，正在显示上次内容"
    }
    return WikiListIssue(title, diagnostic)
}

@Composable
internal fun WikiListGroupFeedback(
    issue: WikiListIssue?,
    offlineAgeMs: Long?,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (issue != null) {
        WikiErrorCard(
            message = issue.diagnostic,
            loading = false,
            title = issue.title,
            supportingText = offlineAgeMs?.let(::offlineDataLabel),
            modifier = modifier,
            onRetry = onRetry
        )
    } else if (offlineAgeMs != null) {
        OfflineBanner(ageMs = offlineAgeMs)
    }
}

/** The catalog owns its selected group's body; only a total failure with no readable data takes over. */
@Composable
internal fun WikiGroupedListContent(
    modifier: Modifier,
    hasContent: Boolean,
    isPending: Boolean,
    pageError: ApiResult.Error?,
    onRetry: () -> Unit,
    pullToRefresh: Boolean = true,
    content: @Composable () -> Unit
) {
    when {
        pageError != null && !hasContent && !isPending -> ErrorState(
            modifier = modifier,
            message = pageError.message,
            kind = pageError.kind,
            onRetry = onRetry
        )
        pullToRefresh -> PullToRefreshBox(
            isRefreshing = isPending && hasContent,
            onRefresh = onRetry,
            state = rememberPullToRefreshState(),
            modifier = modifier.fillMaxSize()
        ) { content() }
        else -> Box(modifier.fillMaxSize()) {
            content()
            if (isPending && hasContent) {
                LinearProgressIndicator(Modifier.align(Alignment.TopCenter).fillMaxWidth())
            }
        }
    }
}

@Composable
internal fun WikiListTabs(
    labels: List<String>,
    selected: Int,
    containerColor: Color,
    onSelect: (Int) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Surface(color = containerColor) {
        PrimaryTabRow(selectedTabIndex = selected, containerColor = Color.Transparent) {
            labels.forEachIndexed { index, label ->
                Tab(
                    selected = selected == index,
                    onClick = { onSelect(index) },
                    selectedContentColor = colors.primary,
                    unselectedContentColor = colors.onSurfaceVariant,
                    text = {
                        Text(
                            label,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                )
            }
        }
    }
}
