package com.nekolaska.calabiyau.core.navigation

import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import com.nekolaska.calabiyau.R
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Favorite
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.NotificationsOff
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nekolaska.calabiyau.core.ui.AppShapes
import com.nekolaska.calabiyau.core.ui.AppSpacing
import com.nekolaska.calabiyau.core.ui.BackNavButton
import com.nekolaska.calabiyau.core.ui.ShimmerBox
import com.nekolaska.calabiyau.core.ui.WikiErrorCard
import com.nekolaska.calabiyau.core.ui.rememberPlainTextClipboardCopier
import com.nekolaska.calabiyau.core.ui.rememberSnackbarLauncher
import com.nekolaska.calabiyau.core.ui.smoothCornerShape
import com.nekolaska.calabiyau.core.ui.tacticalTabular
import com.nekolaska.calabiyau.core.wiki.CustomProfileAvatar
import data.ApiResult
import data.CustomUserApi
import data.CustomUserProfile
import data.ProfileComment
import data.ReplyNotification
import java.text.SimpleDateFormat
import java.util.Date
import kotlinx.coroutines.flow.first
import kotlin.time.Duration.Companion.milliseconds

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
        ModalBottomSheet(onDismissRequest = { if (!busy) editing = false }, shape = AppShapes.sheet,
            sheetState = rememberBottomSheetState(initialValue = SheetValue.Hidden,
                enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded))) {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Column(Modifier.padding(horizontal = 20.dp),verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.community_new),style = MaterialTheme.typography.titleLarge,fontWeight = FontWeight.Bold)
                    val editable = !busy && (state.identityLoaded || state.postingAsGuest)
                    CommunityTopics(state.postTopic,editable) { state.editPost(state.postTitle,it) }
                    OutlinedTextField(state.postTitle, { state.editPost(it,state.postTopic) }, Modifier.fillMaxWidth(),
                        enabled = editable,singleLine = true,shape = AppShapes.compactCard,
                        label = { Text(stringResource(R.string.community_subject)) },
                        supportingText = { Text("${state.postTitle.length} / 60") })
                    state.error?.let { Text(it,color = MaterialTheme.colorScheme.error,style = MaterialTheme.typography.bodySmall) }
                }
                BoardComposerPanel(state, false, busy)
            }
        }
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
private fun BoardComposerPanel(
    state: MessageBoardState,
    thread: Boolean,
    busy: Boolean
) {
    var editingNickname by remember { mutableStateOf(false) }
    val user = state.userInfo
    val showGuestNickname = state.postingAsGuest || (state.identityLoaded && user == null)
    LaunchedEffect(showGuestNickname) {
        if (!showGuestNickname) editingNickname = false
    }

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = smoothCornerShape(22.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
        modifier = Modifier
            .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // 紧凑身份栏（主列表与讨论详情共用，默认不占屏）
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (state.community != null) {
                    CommunityIdentity(state, busy) { editingNickname = !editingNickname }
                } else when {
                    state.postingAsGuest -> {
                        Surface(
                            onClick = { editingNickname = !editingNickname },
                            shape = AppShapes.capsule,
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier.weight(1f, fill = false)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    Icons.Outlined.VisibilityOff,
                                    contentDescription = null,
                                    modifier = Modifier.size(15.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = stringResource(R.string.core_ui_anonymous_label, state.nickname.ifBlank { stringResource(R.string.core_ui_anonymous_label_hint) }),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                Icon(
                                    Icons.Outlined.Edit,
                                    contentDescription = stringResource(R.string.core_ui_edit_name),
                                    modifier = Modifier.size(13.dp),
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                        Spacer(Modifier.weight(1f))
                        TextButton(
                            onClick = state::togglePostingAsGuest,
                            enabled = !state.posting,
                            contentPadding = PaddingValues(horizontal = 8.dp),
                            modifier = Modifier.heightIn(min = 30.dp)
                        ) {
                            Icon(Icons.Outlined.SwapHoriz, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(stringResource(R.string.core_ui_use_account), style = MaterialTheme.typography.labelMedium)
                        }
                    }

                    user != null -> {
                        CustomProfileAvatar(state.profile, user.name, Modifier.size(22.dp))
                        Text(
                            text = state.profile?.displayName(user.name) ?: user.name,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Surface(
                            shape = AppShapes.chip,
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Text(
                                stringResource(R.string.core_ui_signed_in),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                        Spacer(Modifier.weight(1f))
                        TextButton(
                            onClick = state::togglePostingAsGuest,
                            enabled = !state.posting,
                            contentPadding = PaddingValues(horizontal = 8.dp),
                            modifier = Modifier.heightIn(min = 30.dp)
                        ) {
                            Icon(Icons.Outlined.SwapHoriz, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(stringResource(R.string.core_ui_use_guest), style = MaterialTheme.typography.labelMedium)
                        }
                    }

                    !state.identityLoaded -> {
                        val cached = state.cachedIdentityLabel
                        if (cached != null) {
                            Icon(
                                Icons.Outlined.History,
                                contentDescription = null,
                                modifier = Modifier.size(15.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                stringResource(R.string.core_ui_recent, cached),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                        } else {
                            CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                            Text(
                                stringResource(R.string.core_ui_checking),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        TextButton(
                            onClick = state::togglePostingAsGuest,
                            enabled = !state.posting,
                            contentPadding = PaddingValues(horizontal = 8.dp),
                            modifier = Modifier.heightIn(min = 30.dp)
                        ) {
                            Text(stringResource(R.string.core_ui_anonymous), style = MaterialTheme.typography.labelMedium)
                        }
                    }

                    else -> {
                        Surface(
                            onClick = { editingNickname = !editingNickname },
                            shape = AppShapes.capsule,
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier.weight(1f, fill = false)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    Icons.Outlined.VisibilityOff,
                                    contentDescription = null,
                                    modifier = Modifier.size(15.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = stringResource(R.string.core_ui_guest_label, state.nickname.ifBlank { stringResource(R.string.core_ui_guest_label_hint) }),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                Icon(
                                    Icons.Outlined.Edit,
                                    contentDescription = stringResource(R.string.core_ui_edit_name),
                                    modifier = Modifier.size(13.dp),
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                        Spacer(Modifier.weight(1f))
                    }
                }

                // 字数计数移至身份行末尾，避免在输入框内遮挡末字
                Text(
                    "${state.draft.length}/200",
                    style = MaterialTheme.typography.labelSmall.tacticalTabular(),
                    color = if (state.draft.length >= 180) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            AnimatedVisibility(
                visible = showGuestNickname && editingNickname,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                BoardNicknameField(state)
            }

            if (thread) {
                state.replyTargetIssue?.let { issue ->
                    Text(
                        stringResource(issue),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                if (state.replyTarget != null || state.replyTargetUnavailable) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            if (state.replyTargetBlocked) stringResource(R.string.community_blocked)
                            else state.replyTarget?.let { stringResource(R.string.core_ui_reply_to, it.authorLabel()) } ?: stringResource(R.string.core_ui_reply_root),
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.labelLarge,
                            color = if (state.replyTarget != null) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        TextButton(
                            onClick = { state.selectReply(null) },
                            enabled = !busy,
                            contentPadding = PaddingValues(horizontal = 8.dp),
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text(
                                if (state.replyTargetUnavailable) stringResource(R.string.core_ui_change_target) else stringResource(R.string.core_ui_cancel),
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                    }
                }
            }

            Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = state.draft,
                    onValueChange = { state.draft = it },
                    modifier = Modifier.weight(1f),
                    placeholder = { Text(stringResource(when {
                        thread -> R.string.core_ui_reply_hint
                        state.community != null -> R.string.community_body_hint
                        else -> R.string.core_ui_post_hint
                    })) },
                    maxLines = 4,
                    enabled = !state.posting && (state.identityLoaded || state.postingAsGuest),
                    shape = smoothCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                        focusedBorderColor = MaterialTheme.colorScheme.primary
                    )
                )
                FilledIconButton(
                    onClick = state::send,
                    enabled = state.canSend,
                    modifier = Modifier.size(52.dp),
                    shape = CircleShape
                ) {
                    if (state.posting) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(
                            Icons.AutoMirrored.Filled.Send,
                            contentDescription = if (thread) stringResource(R.string.core_ui_send_reply) else stringResource(R.string.core_ui_send_post)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ReplyPill(
    icon: (@Composable () -> Unit)?,
    text: String,
    onClick: () -> Unit,
    enabled: Boolean,
    count: Int? = null
) {
    TextButton(
        onClick = onClick, enabled = enabled, shape = smoothCornerShape(10.dp),
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
        modifier = Modifier.heightIn(min = 48.dp),
        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant)
    ) {
        icon?.invoke()
        if (icon != null) Spacer(Modifier.width(4.dp))
        Text(count?.toString() ?: text, style = MaterialTheme.typography.labelMedium.tacticalTabular(),
            modifier = if (count == null) Modifier else Modifier.clearAndSetSemantics { contentDescription = text })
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NotificationsSheet(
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
                    relativeTime(item.createdAt),
                    style = MaterialTheme.typography.labelSmall.tacticalTabular(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun BoardNicknameField(state: MessageBoardState) {
    OutlinedTextField(
        state.nickname,
        state::updateNickname,
        modifier = Modifier.fillMaxWidth(),
        placeholder = { Text(stringResource(R.string.core_ui_guest_hint), maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) },
        singleLine = true,
        enabled = !state.posting,
        shape = smoothCornerShape(14.dp),
        colors = OutlinedTextFieldDefaults.colors(
            unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
            focusedBorderColor = MaterialTheme.colorScheme.primary
        )
    )
}

@Composable
private fun CommentItemSkeleton() {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = smoothCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ShimmerBox(Modifier.size(38.dp), shape = CircleShape)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    ShimmerBox(Modifier.width(92.dp).height(14.dp))
                    ShimmerBox(Modifier.width(56.dp).height(11.dp))
                }
            }
            ShimmerBox(Modifier.fillMaxWidth(0.92f).height(14.dp))
            ShimmerBox(Modifier.fillMaxWidth(0.68f).height(14.dp))
            ShimmerBox(Modifier.width(84.dp).height(24.dp), shape = AppShapes.chip)
        }
    }
}

@Composable
private fun CommentItem(
    comment: ProfileComment,
    social: CommunityState? = null,
    viewer: CommunityState? = social,
    isPinned: Boolean = false,
    isRootThread: Boolean = false,
    isThreadReply: Boolean = false,
    focused: Boolean = false,
    canDelete: Boolean,
    onDelete: () -> Unit,
    onAuthor: () -> Unit,
    onCardClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    action: (@Composable () -> Unit)? = null
) {
    if (viewer != null && !comment.deleted && viewer.blocked(comment.authorWikiUserId)) {
        BlockedComment(viewer, checkNotNull(comment.authorWikiUserId))
        return
    }
    if (comment.deleted) {
        // 已删除留言收成紧凑提示条，避免在长讨论中占一整张大卡片
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = AppShapes.chip,
            color = MaterialTheme.colorScheme.surfaceContainerLow
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    Icons.Outlined.DeleteOutline,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    stringResource(R.string.core_ui_removed),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    relativeTime(comment.createdAt),
                    style = MaterialTheme.typography.labelSmall.tacticalTabular(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        return
    }

    val authorClickable = !comment.isGuest
    val containerColor = when {
        isPinned -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.24f)
        isRootThread -> MaterialTheme.colorScheme.surfaceContainer
        isThreadReply -> MaterialTheme.colorScheme.surfaceContainerLow
        else -> MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val border = when {
        isPinned -> BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.28f))
        isRootThread -> BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
        else -> null
    }
    val shape = if (social != null) AppShapes.card else smoothCornerShape(16.dp)

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .let { mod ->
                if (onCardClick != null || onLongClick != null) {
                    mod.combinedClickable(
                        onClick = onCardClick ?: {},
                        onLongClick = onLongClick
                    )
                } else mod
            },
        shape = shape,
        color = when {
            focused -> MaterialTheme.colorScheme.secondaryContainer
            social != null -> MaterialTheme.colorScheme.surfaceContainerLow
            else -> containerColor
        },
        border = if (social != null) null else border
    ) {
        Column(
            Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                CustomProfileAvatar(
                    CustomUserProfile(
                        comment.authorBid,
                        customName = comment.authorName,
                        avatarUrl = comment.authorAvatarUrl
                    ),
                    comment.authorLabel(),
                    Modifier
                        .size(38.dp)
                        .clickable(enabled = authorClickable, onClick = onAuthor)
                )
                Column(
                    Modifier
                        .weight(1f)
                        .clickable(enabled = authorClickable, onClick = onAuthor)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            comment.authorLabel(),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (comment.pinnedAt != null) {
                            Surface(
                                shape = AppShapes.chip,
                                color = MaterialTheme.colorScheme.primaryContainer
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Icon(
                                        Icons.Outlined.PushPin,
                                        contentDescription = stringResource(R.string.core_ui_pinned),
                                        modifier = Modifier.size(11.dp),
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                    Text(
                                        stringResource(R.string.core_ui_pinned),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                }
                            }
                        }
                    }
                    Text(
                        relativeTime(comment.createdAt),
                        style = MaterialTheme.typography.labelSmall.tacticalTabular(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (social?.owner != null) {
                    CommunityMenu(social, comment, onDelete.takeIf { canDelete })
                } else if (canDelete) {
                    IconButton(onClick = onDelete, modifier = Modifier.size(48.dp)) {
                        Icon(
                            Icons.Outlined.Delete,
                            contentDescription = if (comment.rootId == null) stringResource(R.string.core_ui_delete_comment) else stringResource(R.string.core_ui_delete_response),
                            modifier = Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            comment.title?.let { Text(it,style = MaterialTheme.typography.titleMedium,fontWeight = FontWeight.Bold) }
            if (comment.replyToId != null && !comment.replyToName.isNullOrBlank() && viewer?.blocked(comment.replyToWikiId) != true) {
                Surface(
                    shape = AppShapes.chip,
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                ) {
                    Text(
                        comment.replyLabel(),
                        style = MaterialTheme.typography.labelMedium.tacticalTabular(),
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }
            comment.replyPreview?.takeUnless { viewer?.blocked(comment.replyToWikiId) == true }?.let {
                Text(it,style = MaterialTheme.typography.bodySmall,color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,overflow = TextOverflow.Ellipsis)
            }
            Text(
                comment.content,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (social != null) CommunityActions(social,comment,action)
            else if (action != null) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Start,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    action()
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ProfileDetailSheet(bid: String, wikiId: Long? = null, onDismiss: () -> Unit) {
    var profile by remember(bid, wikiId) { mutableStateOf<CustomUserProfile?>(null) }
    var profileLoaded by remember(bid, wikiId) { mutableStateOf(false) }
    var loading by remember(bid, wikiId) { mutableStateOf(true) }
    var likes by remember(bid, wikiId) { mutableStateOf<Int?>(null) }
    val accountStrings = LocalResources.current
    var profileError by remember(bid, wikiId) { mutableStateOf<ApiResult.Error?>(null) }
    var likesError by remember(bid, wikiId) { mutableStateOf<ApiResult.Error?>(null) }
    var retry by remember(bid, wikiId) { mutableIntStateOf(0) }
    LaunchedEffect(bid, wikiId, retry) {
        loading = true
        val priorLikesBid = profile?.bid ?: bid
        try {
            if (!profileLoaded || profileError != null) {
                profileError = null
                when (val result = CustomUserApi.fetchProfile(bid = bid, wikiId = wikiId)) {
                    is ApiResult.Success -> {
                        profile = result.value
                        profileLoaded = true
                    }
                    is ApiResult.Error -> profileError = result
                }
            }
            val likesBid = profile?.bid ?: bid
            if (likesBid != priorLikesBid) likes = null
            if (likes == null || likesError != null) {
                likesError = null
                when (val result = CustomUserApi.fetchLikes(bid = likesBid)) {
                    is ApiResult.Success -> likes = result.value.count
                    is ApiResult.Error -> likesError = result
                }
            }
        } finally {
            loading = false
        }
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (loading && !profileLoaded && likes == null) {
                // 首载骨架：避免空白面板+小转圈的空洞感
                Box(
                    Modifier
                        .size(72.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                )
                ShimmerBox(Modifier.width(140.dp).height(22.dp))
                ShimmerBox(Modifier.width(90.dp).height(14.dp))
                Spacer(Modifier.height(4.dp))
                ShimmerBox(Modifier.fillMaxWidth().height(14.dp))
                ShimmerBox(Modifier.width(180.dp).height(14.dp))
            } else {
                Box(
                    Modifier
                        .size(72.dp)
                        .border(2.dp, MaterialTheme.colorScheme.surfaceContainerHighest, CircleShape)
                        .padding(2.dp)
                ) {
                    CustomProfileAvatar(profile, bid, Modifier.fillMaxSize())
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        profile?.displayName(bid) ?: bid,
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    profile?.badge?.takeIf { it.isNotBlank() }?.let {
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            shape = smoothCornerShape(8.dp)
                        ) {
                            Text(
                                it,
                                style = MaterialTheme.typography.labelMedium,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                }
                // 统计行：获赞与 WikiID 合并，替代两个孤立元素
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    likes?.let {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Outlined.Favorite,
                                contentDescription = null,
                                modifier = Modifier.size(14.dp),
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                " $it",
                                style = MaterialTheme.typography.labelLarge.tacticalTabular(),
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    profile?.wikiUserId?.let {
                        Text(
                            "WikiID $it",
                            style = MaterialTheme.typography.labelLarge.tacticalTabular(),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                profile?.bio?.takeIf { it.isNotBlank() }?.let {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Text(
                        it,
                        style = MaterialTheme.typography.bodyMedium,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                // 技术标识弱化到底部
                Text(
                    "BID $bid",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.outline,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (loading) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                if (!loading && (profileError != null || likesError != null)) {
                    val title = when {
                        profileError != null && likesError != null -> stringResource(R.string.core_ui_profile_likes_error)
                        profileError != null -> stringResource(R.string.core_ui_profile_error)
                        else -> stringResource(R.string.core_ui_likes_error)
                    }
                    WikiErrorCard(
                        title = title,
                        message = listOfNotNull(profileError, likesError).map { accountStrings.accountError(it) }.distinct().joinToString("\n"),
                        modifier = Modifier,
                        loading = false,
                        onRetry = { retry++ }
                    )
                }
            }
        }
    }
}

@Composable
private fun relativeTime(epochSeconds: Long): String {
    val locale = LocalConfiguration.current.locales[0]
    val diff = System.currentTimeMillis() / 1000 - epochSeconds
    fun formatted(pattern: String) = SimpleDateFormat(pattern, locale).format(Date(epochSeconds * 1000))
    return when {
        diff < 60 -> stringResource(R.string.core_ui_now)
        diff < 3600 -> stringResource(R.string.core_ui_minutes, diff / 60)
        diff < 86400 -> stringResource(R.string.core_ui_hours, diff / 3600)
        diff < 172800 -> stringResource(R.string.core_ui_yesterday, formatted("HH:mm"))
        diff < 31536000 -> formatted("MM-dd HH:mm")
        else -> formatted("yyyy-MM-dd")
    }
}
