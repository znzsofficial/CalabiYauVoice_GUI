package com.nekolaska.calabiyau.core.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.core.ui.AppShapes
import com.nekolaska.calabiyau.core.ui.AppSpacing
import com.nekolaska.calabiyau.core.ui.BackNavButton
import com.nekolaska.calabiyau.core.ui.rememberPlainTextClipboardCopier
import com.nekolaska.calabiyau.core.ui.rememberSnackbarLauncher
import com.nekolaska.calabiyau.core.ui.tacticalTabular
import data.CustomUserApi
import data.ProfileComment
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.flow.first

@Composable
internal fun MessageBoardScreen(onBack: () -> Unit) {
    val strings = LocalResources.current
    val scope = rememberCoroutineScope()
    val state = remember(scope) {
        MessageBoardState(scope, textFor = { id, _ -> strings.getString(id) }, errorText = { strings.accountError(it) },
            fetchPage = { cursor, rootId, focusId ->
                CustomUserApi.fetchComments("__public__", before = cursor, rootId = rootId, focusId = focusId,
                    discover = cursor == null && rootId == null)
            })
    }
    val notifications = remember(scope) { BoardNotificationsState(scope, state::handleSessionError) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(state, notifications, lifecycle) {
        var returning = false
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            if (returning) state.resumeBoard()
            returning = true
            while (true) {
                state.syncIdentity()
                notifications.syncAccount()
                kotlinx.coroutines.delay(250.milliseconds)
            }
        }
    }
    LaunchedEffect(state.userInfo?.id, state.viewer?.sessionKey, state.viewer?.rules, state.viewerPending) {
        notifications.reset()
        if (state.userInfo != null && !state.viewerPending) notifications.refresh()
    }
    MessageBoardContent(state, notifications, onBack)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MessageBoardContent(state: MessageBoardState, notifications: BoardNotificationsState, onBack: () -> Unit,
                                 initialTab: CommunityTab = CommunityTab.FEED) {
    val strings = LocalResources.current
    val showSnack = rememberSnackbarLauncher()
    val haptics = LocalHapticFeedback.current
    val copyCommentText = rememberPlainTextClipboardCopier { showSnack(strings.getString(R.string.core_ui_copied)) }
    val viewer = state.viewer
    val waiting = state.viewerPending
    val session = viewer?.sessionKey ?: state.userInfo?.id
    var showNotifications by remember(session) { mutableStateOf(false) }
    var profileAuthor by remember(session) { mutableStateOf<ProfileComment?>(null) }
    var deleteTarget by remember(session) { mutableStateOf<ProfileComment?>(null) }
    val thread = state.threadId != null
    val social = state.community
    var tab by remember(viewer, state.published) { mutableStateOf(initialTab) }
    var secondary by remember(tab,state.userInfo?.id) { mutableStateOf(false) }
    val busy = state.posting || state.deletingId != null || social?.busy == true
    var editing by remember(session, state.published) { mutableStateOf(false) }
    LaunchedEffect(viewer, session) { viewer?.loadRules() }
    if (social != null) {
        val reported = stringResource(R.string.community_reported)
        var seen by remember(social) { mutableIntStateOf(social.reportReceipt) }
        LaunchedEffect(social.reportReceipt) {
            if (seen != social.reportReceipt) { seen = social.reportReceipt; showSnack(reported) }
        }
        var loadedRevision by remember(session) { mutableIntStateOf(-1) }
        LaunchedEffect(session, social.rules, waiting, state.pageRevision, state.threadId, state.loading) {
            if (!waiting && state.identityLoaded && state.userInfo != null && !state.loading) {
                val rows = listOfNotNull(state.root) + state.pinned + state.comments
                val revision = state.pageRevision
                social.hydrate(rows.filterNot { it.deleted || social.blocked(it.authorWikiUserId) }.map { it.id }.toSet(), loadedRevision != revision)
                loadedRevision = revision
            }
        }
    }
    val back = { when {
        thread -> state.closeThread()
        tab != CommunityTab.FEED -> tab = CommunityTab.FEED
        else -> onBack()
    } }
    BackHandler(enabled = thread || busy || tab != CommunityTab.FEED) { if (!busy) back() }
    val feedPosition = remember(state.filter, state.published) { LazyListState() }
    val sections = remember(session) { mutableMapOf<Pair<CommunityTab, Boolean>, LazyListState>() }
    val listState = if (thread) remember(state.threadId) { LazyListState() } else feedPosition
    LaunchedEffect(listState, state.focusedReplyId, state.loading, state.focusScrollPending, waiting) {
        val index = state.comments.indexOfFirst { it.id == state.focusedReplyId }
        if (!waiting && state.focusScrollPending && !state.loading && state.root != null && index >= 0) {
            // Wait for the discussion header and replies to replace the loading placeholders.
            val target = index + 2
            snapshotFlow { listState.layoutInfo }.first { layout ->
                layout.totalItemsCount > target && layout.visibleItemsInfo.any { it.key == "root" || it.key is Long }
            }
            listState.scrollToItem(target)
            state.finishFocusScroll()
        }
    }

    Scaffold(
        floatingActionButton = {
            if (!waiting && social != null && !thread && !busy && tab == CommunityTab.FEED) {
                Box(Modifier.navigationBarsPadding()) {
                    FloatingActionButton(onClick = { editing = true }, shape = AppShapes.compactCard,
                        containerColor = MaterialTheme.colorScheme.primary) {
                        Icon(Icons.Outlined.Edit,stringResource(R.string.community_new))
                    }
                }
            }
        },
        contentWindowInsets = WindowInsets.safeDrawing.only(
            WindowInsetsSides.Horizontal + WindowInsetsSides.Top
        ),
        containerColor = if (social != null) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.surfaceContainerLowest,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        stringResource(when {
                            thread -> R.string.core_ui_discussion
                            social != null -> R.string.community_title
                            else -> R.string.core_ui_board
                        }),
                        fontWeight = FontWeight.Bold
                    )
                },
                navigationIcon = {
                    BackNavButton(onClick = back, enabled = !busy)
                },
                actions = {
                    if (!waiting && social == null && state.userInfo != null) IconButton(onClick = {
                        showNotifications = true; notifications.refresh()
                    }, enabled = !busy) {
                        BadgedBox(badge = {
                            if (notifications.unread > 0) {
                                Badge {
                                    Text(
                                        if (notifications.unread > 99) "99+" else notifications.unread.toString(),
                                        style = MaterialTheme.typography.labelSmall.tacticalTabular()
                                    )
                                }
                            }
                        }) {
                            Icon(
                                Icons.Outlined.Notifications,
                                contentDescription = stringResource(R.string.core_ui_notification_count, notifications.unread)
                            )
                        }
                    }
                    if (social == null || thread || tab == CommunityTab.FEED) IconButton(
                        onClick = state::refresh,
                        enabled = !busy && !state.loading
                    ) {
                        Icon(Icons.Outlined.Refresh, contentDescription = stringResource(R.string.core_ui_refresh))
                    }
                }
            )
        }
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .consumeWindowInsets(padding)
        ) {
            if (waiting) {
                val ruleFailure = viewer?.ruleError
                val failure = ruleFailure?.let { strings.accountError(it) } ?: state.error
                if (state.verifyingIdentity || failure == null) LinearProgressIndicator(Modifier.fillMaxWidth())
                else Column(Modifier.padding(16.dp)) {
                    Text(failure)
                    TextButton({ if (ruleFailure != null) viewer.reloadRules() else state.refresh() }) {
                        Text(stringResource(R.string.core_ui_retry))
                    }
                    if (state.canContinueAsGuest) {
                        TextButton(state::togglePostingAsGuest) { Text(stringResource(R.string.community_continue_guest)) }
                    }
                }
                return@Column
            }
            if (!thread && social != null) {
                CommunityTabs(tab, notifications.unread, !busy) { destination ->
                    if (destination == CommunityTab.FEED) state.changeFilter(CommunityFilter())
                    if (destination == CommunityTab.INBOX && state.userInfo != null) notifications.refresh()
                    tab = destination
                }
                if (tab != CommunityTab.FEED) {
                    val position = sections.getOrPut(tab to secondary) { LazyListState() }
                    CommunitySection(tab,state,notifications,social,position,secondary,{ secondary = it }) { topic ->
                        state.changeFilter(CommunityFilter(topic)); tab = CommunityTab.FEED
                    }
                    return@Column
                }
                CommunityFilters(state, !busy)
            }
            key(state.threadId) {
                // In the feed a placeholder per blocked post would reveal search matches.
                // Keep reply slots in discussions so notification offsets stay stable.
                val pins = remember(state.pinned, viewer?.rules) {
                    state.pinned.filterNot { viewer?.blocked(it.authorWikiUserId) == true }
                }
                val displayComments = remember(thread, state.comments, pins, viewer?.rules) {
                    if (thread) state.comments else state.comments.filterNot { row ->
                        viewer?.blocked(row.authorWikiUserId) == true || pins.any { it.id == row.id }
                    }
                }

                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentPadding = PaddingValues(AppSpacing.screen, AppSpacing.large, AppSpacing.screen,
                        if (social != null && !thread) 96.dp else AppSpacing.large),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (!thread && pins.isNotEmpty()) {
                        item(key = "pinned-heading") {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    Icons.Outlined.PushPin,
                                    contentDescription = null,
                                    modifier = Modifier.size(14.dp),
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    stringResource(R.string.core_ui_pinned_posts),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                        items(pins, key = { "pinned-${it.id}" }) { comment ->
                            CommentItem(
                                comment = comment,
                                isPinned = true,
                                social = social,
                                viewer = viewer,
                                canDelete = !busy && !state.loading && state.userInfo?.let { user ->
                                    comment.isOwnedBy(user.id, user.name)
                                } == true,
                                onDelete = { deleteTarget = comment },
                                onAuthor = { profileAuthor = comment },
                                onCardClick = { if (!busy) state.openThread(comment) },
                                onLongClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    copyCommentText(strings.getString(R.string.core_ui_comment), comment.content)
                                },
                                action = {
                                    ReplyPill(
                                        icon = {
                                            Icon(
                                                Icons.Outlined.Forum,
                                                contentDescription = null,
                                                modifier = Modifier.size(14.dp)
                                            )
                                        },
                                        text = if (comment.replyCount > 0) stringResource(R.string.core_ui_discussion_count, comment.replyCount) else stringResource(R.string.core_ui_view_discussion),
                                        onClick = { state.openThread(comment) },
                                        enabled = !busy
                                    )
                                }
                            )
                        }
                        item(key = "regular-heading") {
                            Text(
                                stringResource(R.string.core_ui_latest),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 6.dp)
                            )
                        }
                    }
                    if (thread) {
                        state.root?.let { root ->
                            item(key = "root") {
                                CommentItem(
                                    comment = root,
                                    isRootThread = true,
                                    social = social,
                                    viewer = viewer,
                                    canDelete = !busy && !state.loading && !root.deleted && state.userInfo?.let { user ->
                                        root.isOwnedBy(user.id, user.name)
                                    } == true,
                                    onDelete = { deleteTarget = root },
                                    onAuthor = { profileAuthor = root },
                                    onLongClick = {
                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                        copyCommentText(strings.getString(R.string.core_ui_comment), root.content)
                                    }
                                )
                            }
                            item(key = "heading") {
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        stringResource(R.string.core_ui_newest, root.replyCount),
                                        style = MaterialTheme.typography.labelLarge.tacticalTabular(),
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    if (state.focusedReplyId != null) {
                                        TextButton(
                                            onClick = state::refresh,
                                            enabled = !busy && !state.loading,
                                            shape = AppShapes.compactCard,
                                            contentPadding = PaddingValues(horizontal = 10.dp)
                                        ) { Text(stringResource(R.string.core_ui_focused)) }
                                    }
                                }
                            }
                        }
                    }
                    items(displayComments, key = { it.id }) { comment ->
                        CommentItem(
                            comment = comment,
                            isThreadReply = thread,
                            focused = thread && comment.id == state.focusedReplyId,
                            social = social,
                            viewer = viewer,
                            canDelete = !busy && !state.loading && !comment.deleted && state.userInfo?.let { user ->
                                comment.isOwnedBy(user.id, user.name)
                            } == true,
                            onDelete = { deleteTarget = comment },
                            onAuthor = { profileAuthor = comment },
                            onCardClick = if (!thread) {
                                { if (!busy) state.openThread(comment) }
                            } else null,
                            onLongClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                copyCommentText(strings.getString(R.string.core_ui_comment), comment.content)
                            },
                            action = if (!thread) {
                                {
                                    ReplyPill(
                                        icon = {
                                            Icon(
                                                Icons.Outlined.Forum,
                                                contentDescription = null,
                                                modifier = Modifier.size(14.dp)
                                            )
                                        },
                                        text = if (comment.replyCount > 0) stringResource(R.string.core_ui_reply_count, comment.replyCount) else stringResource(R.string.core_ui_reply),
                                        count = if (social != null) comment.replyCount else null,
                                        onClick = { state.openThread(comment) },
                                        enabled = !busy
                                    )
                                }
                            } else if (!comment.deleted && state.root?.deleted == false) {
                                {
                                    ReplyPill(
                                        icon = null,
                                        text = stringResource(R.string.core_ui_reply),
                                        onClick = { state.selectReply(comment) },
                                        enabled = !busy
                                    )
                                }
                            } else null
                        )
                    }
                    if (state.loading) {
                        if (displayComments.isEmpty() && (!thread || state.root == null)) {
                            items(4, key = { "skeleton-$it" }) {
                                CommentItemSkeleton()
                            }
                        } else {
                            item(key = "loading") {
                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 12.dp),
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    CircularProgressIndicator(
                                        Modifier.size(22.dp),
                                        strokeWidth = 2.5.dp
                                    )
                                }
                            }
                        }
                    } else if (displayComments.isEmpty() && pins.isEmpty() && state.error == null && state.nextCursor == null) {
                        item(key = "empty") {
                            val filtered = !thread && social != null &&
                                (state.filter.query.isNotEmpty() || state.comments.isNotEmpty())
                            BoardEmpty(
                                stringResource(when {
                                    thread -> R.string.core_ui_no_replies
                                    filtered -> R.string.core_ui_no_match
                                    social != null -> R.string.community_no_posts
                                    else -> R.string.core_ui_no_posts
                                }),
                                stringResource(when {
                                    thread -> R.string.core_ui_first_reply
                                    filtered -> R.string.community_empty_filtered
                                    else -> R.string.core_ui_first_post
                                })
                            )
                        }
                    }
                    if (state.nextCursor != null) {
                        item(key = "more") {
                            TextButton(
                                onClick = state::loadMore,
                                enabled = !state.loading && !busy,
                                modifier = Modifier.fillMaxWidth(),
                                shape = AppShapes.chip
                            ) {
                                Text(stringResource(when {
                                    thread -> R.string.core_ui_more_replies
                                    social != null -> R.string.core_ui_more
                                    else -> R.string.core_ui_more_posts
                                }))
                            }
                        }
                    }
                }
            }

            AnimatedVisibility(
                visible = state.error != null,
                enter = fadeIn() + scaleIn(initialScale = 0.96f),
                exit = fadeOut() + scaleOut(targetScale = 0.96f)
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    shape = AppShapes.chip,
                    modifier = Modifier
                        .padding(horizontal = AppSpacing.screen, vertical = AppSpacing.small)
                        .let { mod ->
                            when {
                                thread && state.root?.deleted == true -> mod.navigationBarsPadding()
                                !thread && social != null -> mod.padding(end = 72.dp)
                                else -> mod
                            }
                        }
                ) {
                    Text(
                        state.error.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }

            if (thread && state.root?.deleted == true) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    shape = AppShapes.chip,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = AppSpacing.screen, vertical = AppSpacing.small)
                        .navigationBarsPadding()
                ) {
                    Text(
                        stringResource(R.string.core_ui_locked),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                    )
                }
            } else if (social == null || thread) {
                BoardComposerPanel(
                    state = state,
                    thread = thread,
                    busy = busy
                )
            } else Spacer(Modifier.navigationBarsPadding())
        }
    }
    if (waiting) return
    if (social != null && editing) {
        NewPostSheet(state, busy) { editing = false }
    }
    deleteTarget?.let { comment ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            icon = { Icon(Icons.Outlined.DeleteOutline, contentDescription = null) },
            title = { Text(stringResource(if (comment.rootId == null) R.string.core_ui_delete_post_question else R.string.core_ui_delete_reply_question)) },
            text = { Text(if (comment.rootId == null) stringResource(R.string.core_ui_delete_post) else stringResource(R.string.core_ui_delete_reply)) },
            confirmButton = {
                TextButton(onClick = {
                    deleteTarget = null; state.delete(comment)
                }) { Text(stringResource(R.string.core_ui_delete)) }
            },
            dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text(stringResource(R.string.core_ui_cancel)) } }
        )
    }
    profileAuthor?.let { author ->
        ProfileDetailSheet(author.authorBid, author.authorWikiUserId) { profileAuthor = null }
    }
    if (showNotifications) {
        NotificationsSheet(
            notifications,
            isOpen = { showNotifications },
            onDismiss = { showNotifications = false },
            onOpen = { rootId, commentId ->
                if (showNotifications) {
                    showNotifications = false
                    state.openNotification(rootId, commentId)
                }
            }
        )
    }
}

@Composable
private fun BoardEmpty(title: String, subtitle: String) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(
            Icons.Outlined.Forum,
            contentDescription = null,
            modifier = Modifier
                .size(36.dp)
                .alpha(0.5f),
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(title, style = MaterialTheme.typography.titleSmall)
        Text(
            subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}
