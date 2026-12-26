package com.nekolaska.calabiyau.feature.community

import com.nekolaska.calabiyau.core.wiki.accountError

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalFocusManager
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
import com.nekolaska.calabiyau.core.ui.OnReadReconnect
import com.nekolaska.calabiyau.core.ui.rememberPlainTextClipboardCopier
import com.nekolaska.calabiyau.core.ui.rememberSnackbarLauncher
import com.nekolaska.calabiyau.core.ui.tacticalTabular
import data.ProfileComment
import data.CustomUserProfile
import data.CustomUserApi
import com.nekolaska.calabiyau.core.wiki.WikiAuthHelper
import kotlinx.coroutines.flow.first

@Composable
internal fun MessageBoardScreen(
    onBack: () -> Unit,
    onLogin: () -> Unit = onBack,
    onSessionExpired: (Long) -> Unit = {},
    active: Boolean = true,
    onProfileSaved: (CustomUserProfile) -> Unit = {}
) {
    val scope = rememberCoroutineScope()
    val currentExpired by rememberUpdatedState(onSessionExpired)
    val state = remember(scope) {
        MessageBoardState(scope, fetchRules = CustomUserApi.community::fetchRules,
            bootstrap = CustomUserApi.community::bootstrap, onSessionExpired = { currentExpired(it) })
    }
    val notifications = remember(scope) { BoardNotificationsState(scope, state::handleSessionError) }
    if (state.waitingForNetwork) OnReadReconnect(state) { state.reconnect() }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(state, notifications, lifecycle) {
        var returning = false
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            WikiAuthHelper.refreshCookies()
            if (returning) state.onForeground(notifications.stale)
            returning = true
            WikiAuthHelper.session.watch(state::nextIdentityCheck) {
                state.syncIdentity()
                notifications.syncAccount()
            }
        }
    }
    // Keep the editor outside the list: returning from the avatar picker revalidates the board.
    var editor by remember(active, state.viewerId, state.sessionVersion) { mutableStateOf<BoardProfileEditor?>(null) }
    val showSnack = rememberSnackbarLauncher()
    val changed = stringResource(R.string.community_changed)
    MessageBoardContent(state, notifications, onBack, onLogin = onLogin, onEditProfile = {
        if (active && editor == null) {
            editor = state.beginProfileEditor()
            if (editor == null) {
                state.syncIdentity()
                showSnack(changed)
            }
        }
    })
    editor?.let { request ->
        key(request) {
            BoardProfileEditorDialog(request, state, { editor === request }, { editor = null }, onProfileSaved)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MessageBoardContent(state: MessageBoardState, notifications: BoardNotificationsState, onBack: () -> Unit,
                                 initialTab: CommunityTab = CommunityTab.FEED, onLogin: () -> Unit = {},
                                 onEditProfile: (() -> Unit)? = null) {
    val strings = LocalResources.current
    val showSnack = rememberSnackbarLauncher()
    val haptics = LocalHapticFeedback.current
    val copyCommentText = rememberPlainTextClipboardCopier { showSnack(strings.getString(R.string.core_ui_copied)) }
    val social = state.community
    val waiting = state.viewerPending
    val session = social.sessionKey ?: state.userInfo?.id
    var profileAuthor by remember(session) { mutableStateOf<ProfileComment?>(null) }
    var deleteTarget by remember(session) { mutableStateOf<ProfileComment?>(null) }
    val thread = state.threadId != null
    var tab by remember(state.published) { mutableStateOf(initialTab) }
    var searching by remember(tab, thread) { mutableStateOf(false) }
    val secondaryTabs = remember(state.viewerId) { mutableStateMapOf<CommunityTab, Boolean>() }
    val secondary = secondaryTabs[tab] == true
    val busy = state.posting || state.deletingId != null || social.navigationBusy
    var initialized by remember(session) { mutableStateOf(false) }
    LaunchedEffect(session, social.rules, waiting) {
        if (state.userInfo == null || waiting) notifications.reset()
        else {
            notifications.initialize(if (initialized) null else state.initialUnread)
            initialized = true
        }
    }
    var editing by remember(state.viewerId, state.published) { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    var seenPosts by remember(state) { mutableIntStateOf(state.published) }
    var seenReplies by remember(state) { mutableIntStateOf(state.repliesSent) }
    LaunchedEffect(state.published, state.repliesSent) {
        when {
            seenPosts != state.published -> showSnack(strings.getString(R.string.community_post_sent))
            seenReplies != state.repliesSent -> {
                focus.clearFocus()
                showSnack(strings.getString(R.string.community_reply_sent))
            }
        }
        seenPosts = state.published
        seenReplies = state.repliesSent
    }
    if (session != null) LaunchedEffect(social, session) { if (social.rules == null) social.loadRules() }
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
    val back = { when {
        searching -> searching = false
        thread -> state.closeThread()
        tab != CommunityTab.FEED -> tab = CommunityTab.FEED
        state.filter != CommunityFilter() -> state.changeFilter(CommunityFilter())
        else -> onBack()
    } }
    BackHandler(enabled = searching || thread || busy || tab != CommunityTab.FEED || state.filter != CommunityFilter()) {
        if (!busy) back()
    }
    val feedPosition = remember(state.filter, state.published) { LazyListState() }
    val sections = remember(state.viewerId) { mutableMapOf<Pair<CommunityTab, Boolean>, LazyListState>() }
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
            if (!waiting && !thread && !searching && tab == CommunityTab.FEED) {
                val expanded = !feedPosition.canScrollBackward && state.error == null
                val label = stringResource(if (state.hasPostDraft) R.string.community_resume else R.string.community_compose)
                ExtendedFloatingActionButton(
                    onClick = { if (!busy) editing = true },
                    modifier = Modifier.navigationBarsPadding(),
                    expanded = expanded,
                    icon = { Icon(Icons.Outlined.Edit, if (expanded) null else label) },
                    text = { Text(label) }
                )
            }
        },
        contentWindowInsets = WindowInsets.safeDrawing.only(
            WindowInsetsSides.Horizontal + WindowInsetsSides.Top
        ),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                ),
                title = {
                    Text(
                        stringResource(if (thread) R.string.core_ui_discussion else R.string.community_title),
                        fontWeight = FontWeight.Bold
                    )
                },
                navigationIcon = {
                    BackNavButton(onClick = back, enabled = !busy)
                },
                actions = {
                    if (thread || tab == CommunityTab.FEED) IconButton(
                        onClick = state::refresh,
                        enabled = !busy && !social.busy && !state.loading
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
            if (!thread) {
                CommunityTabs(tab, notifications.unread, !busy && !waiting) { destination ->
                    tab = destination
                }
                if (tab == CommunityTab.FEED) {
                    Column(Modifier.fillMaxWidth().animateContentSize()) {
                        CommunityFilters(state, !busy && !waiting, searching) { searching = it }
                    }
                }
            }
            if (waiting) {
                val ruleFailure = social.ruleError
                val failure = ruleFailure?.let { strings.accountError(it) } ?: state.error?.let(strings::boardError)
                if (state.verifyingIdentity || failure == null) CommunityLoading(profile = !thread && tab == CommunityTab.PROFILE)
                else Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = AppShapes.card,
                        color = MaterialTheme.colorScheme.surfaceContainerLow
                    ) {
                        Column(
                            Modifier.padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(failure, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
                            if (state.canContinueAsGuest) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(onLogin, shape = AppShapes.capsule) { Text(stringResource(R.string.drawer_login)) }
                                    OutlinedButton(state::togglePostingAsGuest, shape = AppShapes.capsule) {
                                        Text(stringResource(R.string.community_continue_guest))
                                    }
                                }
                            } else {
                                FilledTonalButton(
                                    { if (ruleFailure != null) social.reloadRules() else state.refresh() },
                                    shape = AppShapes.capsule
                                ) {
                                    Text(stringResource(R.string.core_ui_retry))
                                }
                            }
                        }
                    }
                }
                return@Column
            }
            if (!thread && tab != CommunityTab.FEED) {
                val position = sections.getOrPut(tab to secondary) { LazyListState() }
                CommunitySection(tab, state, notifications, social, position, secondary, { secondaryTabs[tab] = it }, onLogin, onEditProfile) { topic ->
                    state.changeFilter(CommunityFilter(topic))
                    tab = CommunityTab.FEED
                }
                return@Column
            }
            if (state.comments.isEmpty() && state.pinned.isEmpty() && state.root == null) {
                if (state.loading) {
                    CommunityLoading()
                    return@Column
                }
                val failure = state.error?.let(strings::boardError)
                if (failure != null) {
                    Column(
                        Modifier.fillMaxSize().padding(24.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(failure, textAlign = TextAlign.Center)
                        FilledTonalButton(state::refresh, enabled = !busy) {
                            Text(stringResource(R.string.core_ui_retry))
                        }
                    }
                    return@Column
                }
            }
            key(state.threadId) {
                // In the feed a placeholder per blocked post would reveal search matches.
                // Keep reply slots in discussions so notification offsets stay stable.
                val pins = remember(state.pinned, social.rules) {
                    state.pinned.filterNot { social.blocked(it.authorWikiUserId) }
                }
                val displayComments = remember(thread, state.comments, pins, social.rules) {
                    if (thread) state.comments else state.comments.filterNot { row ->
                        social.blocked(row.authorWikiUserId) || pins.any { it.id == row.id }
                    }
                }

                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentPadding = PaddingValues(AppSpacing.screen, AppSpacing.large, AppSpacing.screen,
                        if (!thread) 96.dp else AppSpacing.large),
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
                            focused = thread && comment.id == state.focusedReplyId,
                            social = social,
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
                                        count = comment.replyCount,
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
                        item(key = "loading") {
                            Box(Modifier.fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.5.dp)
                            }
                        }
                    } else if (displayComments.isEmpty() && pins.isEmpty() && state.error == null && state.nextCursor == null) {
                        item(key = "empty") {
                            val filtered = !thread &&
                                (state.filter.query.isNotEmpty() || state.comments.isNotEmpty())
                            CommunityEmptyState(
                                icon = Icons.Outlined.Forum,
                                title = stringResource(when {
                                    thread -> R.string.core_ui_no_replies
                                    filtered -> R.string.core_ui_no_match
                                    else -> R.string.community_no_posts
                                }),
                                subtitle = stringResource(when {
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
                                    else -> R.string.core_ui_more
                                }))
                            }
                        }
                    }
                }
            }

            AnimatedVisibility(
                visible = state.error != null,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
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
                                !thread -> mod.padding(end = 72.dp)
                                else -> mod
                            }
                        }
                ) {
                    Text(
                        state.error?.let(strings::boardError).orEmpty(),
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
            } else if (thread) {
                BoardComposerPanel(
                    state = state,
                    thread = thread,
                    busy = busy
                )
            } else Spacer(Modifier.navigationBarsPadding())
        }
    }
    if (waiting) return
    if (editing) {
        NewPostSheet(state, busy) { editing = false }
    }
    deleteTarget?.let { comment ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            shape = AppShapes.dialog,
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
}

@Composable
internal fun CommunityEmptyState(icon: ImageVector, title: String, subtitle: String? = null) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 40.dp, horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(
            icon,
            contentDescription = null,
            modifier = Modifier
                .size(36.dp)
                .alpha(0.5f),
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(title, style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center)
        if (!subtitle.isNullOrBlank()) {
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}
