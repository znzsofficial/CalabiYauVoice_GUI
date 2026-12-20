package com.nekolaska.calabiyau.core.navigation

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.NotificationsOff
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.core.ui.WikiErrorCard
import com.nekolaska.calabiyau.core.ui.smoothCornerShape
import com.nekolaska.calabiyau.core.ui.tacticalTabular
import data.ReplyNotification

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun NotificationsSheet(
    state: BoardNotificationsState,
    isOpen: () -> Boolean,
    onDismiss: () -> Unit,
    onOpen: (Long, Long) -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Text(stringResource(R.string.core_ui_notifications), style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.padding(horizontal = 20.dp))
        ReplyInbox(state,isOpen,onDismiss,onOpen,Modifier.fillMaxHeight(0.85f))
    }
}

@Composable
internal fun ReplyInbox(state: BoardNotificationsState, isOpen: () -> Boolean, onDismiss: () -> Unit,
                        onOpen: (Long,Long) -> Unit, modifier: Modifier,
                        position: LazyListState = remember { LazyListState() }) {
    val owner = state.listOwner
    val issue = state.issue
    val pageIssue = state.pageIssue
        Column(
            modifier
                .fillMaxWidth()
                .navigationBarsPadding()
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(
                    onClick = { if (isOpen()) state.markRead(owner) },
                    enabled = state.canMarkRead && state.unread > 0,
                    shape = smoothCornerShape(10.dp)
                ) { Text(stringResource(R.string.core_ui_mark_all)) }
                IconButton(
                    onClick = state::refresh,
                    enabled = !state.loading
                ) { Icon(Icons.Outlined.Refresh, contentDescription = stringResource(R.string.core_ui_refresh_notifications)) }
            }
            LazyColumn(
                Modifier.weight(1f),
                state = position,
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 8.dp,
                    bottom = 24.dp
                )
            ) {
                if (issue != null) item(key = "notification-issue") {
                    NotificationIssueCard(
                        issue = issue,
                        retainingItems = state.stale && state.items.isNotEmpty(),
                        loading = state.loading,
                        onDismiss = onDismiss,
                        onRecover = { state.recover(issue) }
                    )
                }
                items(state.items, key = { it.id }) { item ->
                    NotificationItem(item, enabled = !state.loading) {
                        if (isOpen() && state.canOpen(owner, item)) {
                            if (item.status == "available") onOpen(item.rootId, item.commentId)
                            if (!item.read) state.markRead(owner, item)
                        }
                    }
                }
                if (state.loading && issue == null && pageIssue == null) item {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(vertical = 12.dp),
                        horizontalArrangement = Arrangement.Center
                    ) { CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.5.dp) }
                }
                if (!state.loading && state.items.isEmpty() && issue == null) item {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .padding(vertical = 40.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            Icons.Outlined.NotificationsOff,
                            contentDescription = null,
                            modifier = Modifier
                                .size(36.dp)
                                .alpha(0.5f),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(stringResource(R.string.core_ui_no_notifications), style = MaterialTheme.typography.titleSmall)
                        Text(
                            stringResource(R.string.core_ui_notification_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (pageIssue != null) item(key = "notification-page-issue") {
                    NotificationIssueCard(
                        issue = pageIssue,
                        retainingItems = false,
                        loading = state.loading,
                        onDismiss = onDismiss,
                        onRecover = { state.recover(pageIssue) }
                    )
                } else if (state.nextCursor != null) item(key = "notification-more") {
                    TextButton(
                        onClick = { state.more(owner) },
                        enabled = !state.loading,
                        modifier = Modifier.fillMaxWidth(),
                        shape = smoothCornerShape(12.dp)
                    ) { Text(stringResource(R.string.core_ui_more)) }
                }
            }
        }
}

@Composable
internal fun NotificationIssueCard(
    issue: NotificationIssue,
    retainingItems: Boolean,
    loading: Boolean,
    onDismiss: () -> Unit,
    onRecover: () -> Unit
) {
    val failure = issue.failure
    val action = when (failure) {
        NotificationFailure.SIGN_IN -> stringResource(R.string.core_ui_close)
        NotificationFailure.MORE -> stringResource(R.string.core_ui_retry)
        else -> stringResource(R.string.core_ui_refresh_notifications)
    }
    WikiErrorCard(
        message = issue.cause?.let { LocalResources.current.accountError(it) }.orEmpty(),
        loading = loading,
        title = stringResource(failure.title),
        modifier = Modifier,
        retryLabel = action,
        supportingText = stringResource(R.string.core_ui_stale).takeIf { retainingItems },
        onRetry = if (failure == NotificationFailure.SIGN_IN) onDismiss else onRecover
    )
}

@Composable
private fun NotificationItem(item: ReplyNotification, enabled: Boolean, onClick: () -> Unit) {
    val readStatus = stringResource(if (item.read) R.string.core_ui_read else R.string.core_ui_unread)
    Surface(
        color = if (item.read) MaterialTheme.colorScheme.surfaceContainerLow else MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = smoothCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .semantics { stateDescription = readStatus }
            .clickable(enabled = enabled, onClick = onClick)
    ) {
        Row(
            Modifier.padding(12.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // 先留出顶部间距再定 8dp 尺寸，避免圆点被内边距压扁
            Box(Modifier.padding(top = 6.dp).size(8.dp)) {
                if (!item.read) {
                    Surface(
                        color = MaterialTheme.colorScheme.primary,
                        shape = CircleShape,
                        modifier = Modifier.fillMaxSize()
                    ) {}
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    if (item.status == "available") stringResource(R.string.core_ui_replied, item.authorLabel()) else stringResource(R.string.core_ui_unavailable),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (item.read) FontWeight.Normal else FontWeight.SemiBold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                Text(
                    when (item.status) {
                        "available" -> item.content.orEmpty()
                        "hidden" -> stringResource(R.string.core_ui_hidden)
                        "deleted" -> stringResource(R.string.core_ui_deleted)
                        else -> stringResource(R.string.core_ui_missing)
                    },
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    boardRelativeTime(item.createdAt),
                    style = MaterialTheme.typography.labelSmall.tacticalTabular(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
