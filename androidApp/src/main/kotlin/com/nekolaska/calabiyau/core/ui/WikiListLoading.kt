package com.nekolaska.calabiyau.core.ui

import com.nekolaska.calabiyau.R
import androidx.compose.ui.res.stringResource
import com.nekolaska.calabiyau.core.i18n.gameName
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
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

internal data class WikiListIssue(
    val titleId: Int,
    val diagnostic: String,
    val label: String? = null,
    val kind: data.ErrorKind? = null,
    val retryAfterSeconds: Long? = null,
    val labelRes: Int? = null
) {
    val details: String
        @Composable get() {
            val reason = kind ?: return diagnostic
            val strings = androidx.compose.ui.platform.LocalResources.current
            val detail = reason.wikiReason()?.let { strings.getString(it) }.orEmpty()
            val seconds = retryAfterSeconds ?: return detail
            return stringResource(R.string.wiki_retry_seconds, seconds)
        }

    val title: String
        @Composable get() = when {
            labelRes != null -> stringResource(titleId, stringResource(labelRes))
            label != null -> stringResource(titleId, gameName(label))
            else -> stringResource(titleId)
        }
}

/** Pass only the selected group's data here. The page error takes precedence after a total failure. */
internal fun wikiListIssue(
    label: String,
    hasContent: Boolean,
    isPending: Boolean,
    groupError: String? = null,
    pageError: ApiResult.Error? = null,
    groupKind: data.ErrorKind? = null,
    retryAfterSeconds: Long? = null
): WikiListIssue? {
    if (isPending) return null
    if (pageError == null && groupError == null && groupKind == null) return null
    val diagnostic = pageError?.message ?: groupError.orEmpty()
    val title = when {
        !hasContent -> R.string.wiki_group_failed
        pageError != null -> retainedWikiPageError(pageError.kind)
        else -> R.string.wiki_group_retained
    }
    return WikiListIssue(title, diagnostic, label.takeIf { !hasContent || pageError == null },
        pageError?.kind ?: groupKind, retryAfterSeconds.takeIf { pageError == null })
}

@Composable
internal fun WikiListGroupFeedback(
    issue: WikiListIssue?,
    offlineAgeMs: Long?,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (issue != null) {
        val retryNotice = issue.retryAfterSeconds?.let { stringResource(R.string.wiki_retry_seconds, it) }
        val offlineNotice = offlineAgeMs?.let { offlineDataLabel(it) }
        val supporting = listOfNotNull(retryNotice, offlineNotice).joinToString("\n").ifBlank { null }
        WikiErrorCard(
            message = issue.details,
            loading = false,
            title = issue.title,
            supportingText = supporting,
            modifier = modifier,
            onRetry = onRetry
        )
    } else if (offlineAgeMs != null) {
        OfflineBanner(ageMs = offlineAgeMs)
    }
}

/** The catalog owns its selected group's body; only a total failure with no readable data takes over. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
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
        pullToRefresh -> {
            val pullState = rememberPullToRefreshState()
            PullToRefreshBox(
                isRefreshing = isPending && hasContent,
                onRefresh = onRetry,
                state = pullState,
                indicator = {
                    PullToRefreshDefaults.LoadingIndicator(
                        state = pullState,
                        isRefreshing = isPending && hasContent,
                        modifier = Modifier.align(Alignment.TopCenter)
                    )
                },
                modifier = modifier.fillMaxSize()
            ) { content() }
        }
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
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val measurer = rememberTextMeasurer()
        val cellWidth = constraints.maxWidth / labels.size.coerceAtLeast(1)
        val style = MaterialTheme.typography.labelLarge
        fun fits(labelStyle: TextStyle) = labels.all {
            measurer.measure(it, labelStyle, softWrap = false).size.width <= cellWidth
        }
        val compact = !fits(style)
        val labelStyle = if (compact) MaterialTheme.typography.labelMedium else style
        val scroll = compact && !fits(labelStyle)
        val tabs: @Composable () -> Unit = {
            labels.forEachIndexed { index, label ->
                Tab(
                    selected = selected == index,
                    onClick = { onSelect(index) },
                    selectedContentColor = colors.primary,
                    unselectedContentColor = colors.onSurfaceVariant
                ) {
                    Box(
                        Modifier.heightIn(min = 48.dp).padding(horizontal = if (scroll) 12.dp else 0.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(label, style = labelStyle, textAlign = TextAlign.Center, maxLines = 1, softWrap = false)
                    }
                }
            }
        }
        if (scroll) {
            PrimaryScrollableTabRow(
                selectedTabIndex = selected,
                containerColor = containerColor,
                edgePadding = 0.dp,
                indicator = { AppTabIndicator(selectedTabIndex = selected) },
                divider = { AppTabDivider() },
                tabs = tabs
            )
        } else {
            AppTabRow(selectedTabIndex = selected, containerColor = containerColor, tabs = tabs)
        }
    }
}
