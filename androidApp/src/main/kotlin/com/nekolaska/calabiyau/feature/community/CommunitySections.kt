package com.nekolaska.calabiyau.feature.community

import com.nekolaska.calabiyau.core.ui.ShimmerBox
import com.nekolaska.calabiyau.core.wiki.accountError

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Feedback
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.core.ui.AppShapes
import com.nekolaska.calabiyau.core.ui.AppSpacing
import com.nekolaska.calabiyau.core.ui.AppTabRow
import com.nekolaska.calabiyau.core.ui.ShimmerGroup
import com.nekolaska.calabiyau.core.ui.expressivePressScale
import com.nekolaska.calabiyau.core.ui.tacticalTabular
import com.nekolaska.calabiyau.core.wiki.CustomProfileAvatar
import data.CommunityActivity
import data.CommunityTopic

internal enum class CommunityTab(val label: Int) {
    FEED(R.string.community_feed), BOARDS(R.string.community_topics),
    INBOX(R.string.community_inbox), PROFILE(R.string.community_me)
}

@Composable
internal fun CommunityTabs(tab: CommunityTab, unread: Int, enabled: Boolean, onSelect: (CommunityTab) -> Unit) {
    AppTabRow(selectedTabIndex = tab.ordinal, containerColor = MaterialTheme.colorScheme.background) {
        CommunityTab.entries.forEach { entry ->
            val selected = entry == tab
            val hasUnread = entry == CommunityTab.INBOX && unread > 0
            val status = if (hasUnread) stringResource(R.string.core_ui_unread) else null
            Tab(
                selected = selected,
                onClick = { onSelect(entry) },
                enabled = enabled,
                modifier = Modifier.heightIn(min = 48.dp).semantics { status?.let { stateDescription = it } },
                selectedContentColor = MaterialTheme.colorScheme.primary,
                unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant
            ) {
                BadgedBox(badge = { if (hasUnread) Badge() }) {
                    Text(
                        stringResource(entry.label), maxLines = 1, overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                    )
                }
            }
        }
    }
}

@Composable
internal fun CommunityLoading(profile: Boolean = false) {
    val loading = stringResource(R.string.core_ui_loading)
    ShimmerGroup {
        LazyColumn(
            modifier = Modifier.fillMaxSize().semantics { contentDescription = loading },
            userScrollEnabled = false,
            contentPadding = PaddingValues(horizontal = AppSpacing.screen, vertical = AppSpacing.large),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (profile) {
                item { ProfileCardSkeleton() }
                item { ShimmerBox(Modifier.width(168.dp).height(48.dp), AppShapes.capsule) }
            }
            items(4) { CommentItemSkeleton() }
        }
    }
}

private val CommunityTopic.coverUrl: String
    get() = "https://patchwiki.biligame.com/images/klbq/thumb/" + when (this) {
        CommunityTopic.GENERAL -> "5/59/gra390efzp9cmyl3o6oaj50d2v34oq5.jpg/889px-壁纸-汗珠闪耀晴空下.jpg"
        CommunityTopic.GUIDES -> "b/bc/c1sfe40nxl7ii40ns8mpm3x58wiq8lr.jpg/800px-壁纸-朝露公馆轶闻录.jpg"
        CommunityTopic.TEAM -> "5/52/q0lnzwrkznkd2taselrw2kwy16m3hpz.jpg/889px-壁纸-星际传奇联动2期.jpg"
        CommunityTopic.FEEDBACK -> "5/5a/oj0xo59gdidisx2twj0n1d8hln7cfxl.jpg/889px-壁纸-美学与格调.jpg"
    }

private val CommunityTopic.subtitleRes: Int
    get() = when (this) {
        CommunityTopic.GENERAL -> R.string.community_general_desc
        CommunityTopic.GUIDES -> R.string.community_guides_desc
        CommunityTopic.TEAM -> R.string.community_team_desc
        CommunityTopic.FEEDBACK -> R.string.community_feedback_desc
    }

@Composable
private fun CommunityCover(topic: CommunityTopic, modifier: Modifier, content: @Composable BoxScope.(Color) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val background = when (topic) {
        CommunityTopic.GENERAL -> colors.primaryContainer
        CommunityTopic.GUIDES -> colors.secondaryContainer
        CommunityTopic.TEAM -> colors.tertiaryContainer
        CommunityTopic.FEEDBACK -> colors.surfaceContainerHighest
    }
    val icon = when (topic) {
        CommunityTopic.GENERAL -> Icons.Outlined.Forum
        CommunityTopic.GUIDES -> Icons.AutoMirrored.Outlined.MenuBook
        CommunityTopic.TEAM -> Icons.Outlined.Groups
        CommunityTopic.FEEDBACK -> Icons.Outlined.Feedback
    }
    var loaded by remember(topic) { mutableStateOf(false) }
    Box(modifier.background(background), contentAlignment = Alignment.Center) {
        if (!loaded) Icon(
            icon,
            null,
            Modifier.padding(bottom = 28.dp).size(36.dp),
            tint = contentColorFor(background).copy(alpha = 0.72f)
        )
        AsyncImage(
            model = topic.coverUrl,
            onLoading = { loaded = false },
            onError = { loaded = false },
            onSuccess = { loaded = true },
            contentDescription = null,
            modifier = Modifier.matchParentSize(),
            contentScale = ContentScale.Crop
        )
        if (loaded) {
            Box(Modifier.matchParentSize().background(Brush.verticalGradient(
                0f to Color.Transparent,
                0.20f to Color.Black.copy(alpha = 0.08f),
                0.40f to Color.Black.copy(alpha = 0.30f),
                0.58f to Color.Black.copy(alpha = 0.56f),
                0.75f to Color.Black.copy(alpha = 0.68f),
                1f to Color.Black.copy(alpha = 0.76f)
            )))
        }
        content(if (loaded) Color.White else contentColorFor(background))
    }
}

@Composable
internal fun CommunitySection(
    tab: CommunityTab,
    board: MessageBoardState,
    notifications: BoardNotificationsState,
    social: CommunityState,
    position: LazyListState,
    second: Boolean,
    select: (Boolean) -> Unit,
    onLogin: () -> Unit,
    onEditProfile: (() -> Unit)? = null,
    choose: (CommunityTopic) -> Unit
) {
    if (tab == CommunityTab.BOARDS) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val columns = when {
                maxWidth / LocalDensity.current.fontScale >= 760.dp -> 4
                maxWidth / LocalDensity.current.fontScale >= 340.dp -> 2
                else -> 1
            }
            val recent = if (board.filter == CommunityFilter()) {
                board.comments.asSequence().filterNot { it.deleted || social.blocked(it.authorWikiUserId) }.take(3).toList()
            } else emptyList()
            LazyColumn(state = position, contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                items(CommunityTopic.entries.chunked(columns), key = { it.first().wire }) { topics ->
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        topics.forEach { topic ->
                            val interactionSource = remember { MutableInteractionSource() }
                            Surface(
                                onClick = { choose(topic) },
                                interactionSource = interactionSource,
                                modifier = Modifier
                                    .weight(1f)
                                    .expressivePressScale(interactionSource),
                                shape = AppShapes.card,
                                color = MaterialTheme.colorScheme.surfaceContainer
                            ) {
                                CommunityCover(topic, Modifier.fillMaxWidth().aspectRatio(if (columns == 1) 2.15f else 1.2f)) { foreground ->
                                    Column(
                                        Modifier
                                            .align(Alignment.BottomStart)
                                            .fillMaxWidth()
                                            .padding(horizontal = 14.dp, vertical = 12.dp),
                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Text(
                                            stringResource(topic.label),
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = foreground,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            stringResource(topic.subtitleRes),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = foreground.copy(alpha = 0.86f),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                if (recent.isNotEmpty()) item {
                    Text(
                        stringResource(R.string.community_recent),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                }
                items(recent, key = { it.id }) { post ->
                    Surface({ board.openThread(post) }, shape = AppShapes.compactCard, color = MaterialTheme.colorScheme.surfaceContainerLow) {
                        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(post.title ?: post.content, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(post.authorLabel(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                item { Spacer(Modifier.navigationBarsPadding()) }
            }
        }
        return
    }
    val user = board.userInfo
    if (user == null || !board.identityLoaded) {
        val colors = MaterialTheme.colorScheme
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier.size(88.dp),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    shape = CircleShape,
                    color = colors.surfaceContainer.copy(alpha = 0.72f)
                ) {}
                Surface(
                    modifier = Modifier.size(62.dp),
                    shape = CircleShape,
                    color = colors.primaryContainer
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Outlined.AccountCircle,
                            contentDescription = null,
                            modifier = Modifier.size(30.dp),
                            tint = colors.onPrimaryContainer
                        )
                    }
                }
            }
            Text(
                stringResource(if (tab == CommunityTab.INBOX) R.string.community_inbox_signin else R.string.community_signin),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
            Button(onLogin, shape = AppShapes.capsule) { Text(stringResource(R.string.drawer_login)) }
        }
        return
    }
    val profile = tab == CommunityTab.PROFILE
    val firstLabel = if (profile) R.string.community_posts else R.string.core_ui_reply
    val secondLabel = if (profile) R.string.community_bookmarks else R.string.community_likes
    val kind = when {
        !profile -> CommunityActivity.LIKES
        second -> null
        else -> CommunityActivity.MINE
    }
    @OptIn(ExperimentalMaterial3ExpressiveApi::class)
    @Composable fun filters() {
        Row(
            horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilledTonalToggleButton(
                checked = !second,
                onCheckedChange = { if (it) select(false) },
                shapes = ButtonGroupDefaults.connectedLeadingButtonShapes(),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                modifier = Modifier.weight(1f, fill = false).heightIn(min = 48.dp)
            ) {
                Text(
                    stringResource(firstLabel),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    style = MaterialTheme.typography.labelLarge
                )
            }
            FilledTonalToggleButton(
                checked = second,
                onCheckedChange = { if (it) select(true) },
                shapes = ButtonGroupDefaults.connectedTrailingButtonShapes(),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                modifier = Modifier.weight(1f, fill = false).heightIn(min = 48.dp)
            ) {
                Text(
                    stringResource(secondLabel),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    style = MaterialTheme.typography.labelLarge
                )
            }
        }
    }
    val replies = !profile && !second
    val ready = if (replies) notifications.firstPageResolved else social.activityReady(kind)
    val rows = rememberCommunityRows(tab, second, ready)
    if (!profile) {
        FlowRow(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(4.dp),
            itemVerticalAlignment = Alignment.CenterVertically
        ) {
            filters()
            ReplyActions(notifications, visible = !second) { board.userInfo?.id == user.id }
        }
    }
    if (replies) {
        ReplyInbox(
            state = notifications,
            isOpen = { board.userInfo?.id == user.id },
            onLogin = onLogin,
            onOpen = board::openNotification,
            modifier = rows.modifier.fillMaxSize(),
            showSkeleton = rows.showSkeleton,
            position = position
        )
        return
    }
    DisposableEffect(social, kind, social.sessionKey, social.rules) {
        social.openActivity(kind)
        onDispose { social.clearActivity() }
    }
    val showRules = profile && !social.rules.isNullOrEmpty()
    val headers = (if (profile) 2 else 0) + (if (social.hasNewerActivity) 1 else 0)
    val historyPosition = remember(social, kind, social.sessionKey, social.rules) { LazyListState() }
    if (ready) {
        LaunchedEffect(historyPosition, headers) {
            // Restore against the resolved rows before recording any placeholder position.
            val (target, shift) = social.activityPosition(headers)
            historyPosition.scrollToItem(target, shift)
            snapshotFlow {
                historyPosition.firstVisibleItemIndex to historyPosition.firstVisibleItemScrollOffset
            }.collect { (index, offset) -> social.rememberActivityPosition(index - headers, offset) }
        }
    }
    LazyColumn(
        state = historyPosition,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = if (profile) 16.dp else 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (profile) {
            item(key = "profile") { ProfileCard(board, user.name, onEditProfile) }
            item(key = "filters") {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    itemVerticalAlignment = Alignment.CenterVertically
                ) {
                    filters()
                    if (showRules) CommunityRuleList(social)
                }
            }
        }
        if (!ready) {
            if (!rows.showSkeleton) return@LazyColumn
            item(key = "activity-loading") {
                val label = stringResource(R.string.core_ui_loading)
                ShimmerGroup {
                    Column(rows.modifier.fillMaxWidth().semantics { contentDescription = label }, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        repeat(4) { CommentItemSkeleton() }
                    }
                }
            }
            return@LazyColumn
        }
        if (social.hasNewerActivity) item {
            TextButton({ social.openActivity(kind, newest = true) }, modifier = rows.modifier) { Text(stringResource(R.string.community_show_latest)) }
        }
        items(social.activityItems, key = { it.id }) { post ->
            Box(rows.modifier) {
                if (social.blocked(post.authorWikiUserId)) {
                    BlockedComment(social,checkNotNull(post.authorWikiUserId))
                    return@Box
                }
                val topic = CommunityTopic.entries.firstOrNull { it.wire == post.topic }
                Surface({
                    val root = post.rootId
                    if (root == null) board.openThread(post) else board.openNotification(root,post.id)
                }, shape = AppShapes.card, color = MaterialTheme.colorScheme.surfaceContainerLow) {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(when {
                                !profile -> stringResource(R.string.community_received, post.receivedLikes)
                                second -> post.authorLabel()
                                post.rootId != null && (post.replyToName.isNullOrBlank() || social.blocked(post.replyToWikiId)) -> stringResource(R.string.core_ui_reply)
                                post.rootId != null -> post.replyLabel()
                                else -> stringResource(topic?.label ?: R.string.community_feed)
                            }, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                boardRelativeTime(post.createdAt),
                                style = MaterialTheme.typography.labelSmall.tacticalTabular(),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        post.title?.let { Text(it, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }
                        Text(post.content, style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        // The inbox already shows receivedLikes, excluding self and blocked accounts.
                        val showTotalLikes = profile && post.likeCount > 0
                        if (post.rootId == null && (topic != null || post.replyCount > 0 || showTotalLikes)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (topic != null) CommunityTopicPill(topic) else Spacer(Modifier.width(1.dp))
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (post.replyCount > 0) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Icon(Icons.Outlined.Forum, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                            Text(post.replyCount.toString(), style = MaterialTheme.typography.labelSmall.tacticalTabular(), color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                    if (showTotalLikes) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Icon(Icons.Outlined.FavoriteBorder, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                            Text(post.likeCount.toString(), style = MaterialTheme.typography.labelSmall.tacticalTabular(), color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        item {
            Column(rows.modifier) {
                val error = social.activityError
                when {
                    social.loadingActivity -> Box(Modifier.fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.5.dp)
                    }
                    error != null -> Column(
                        Modifier.fillMaxWidth().padding(vertical = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(LocalResources.current.accountError(error), style = MaterialTheme.typography.bodyMedium)
                        FilledTonalButton({ social.loadActivity(kind) }, shape = AppShapes.capsule) {
                            Text(stringResource(R.string.core_ui_retry))
                        }
                    }
                    social.next != null -> TextButton(
                        { social.loadActivity(kind) },
                        modifier = Modifier.fillMaxWidth(),
                        shape = AppShapes.chip
                    ) { Text(stringResource(R.string.core_ui_more)) }
                    social.activityItems.isEmpty() -> CommunityEmptyState(
                        icon = when (kind) {
                            null -> Icons.Outlined.BookmarkBorder
                            CommunityActivity.LIKES -> Icons.Outlined.FavoriteBorder
                            CommunityActivity.MINE -> Icons.Outlined.Forum
                        },
                        title = stringResource(when (kind) {
                            null -> R.string.community_empty
                            CommunityActivity.LIKES -> R.string.community_no_likes
                            CommunityActivity.MINE -> R.string.core_ui_no_posts
                        })
                    )
                }
                Spacer(Modifier.navigationBarsPadding())
            }
        }
    }
}

@Composable
private fun ProfileCardSkeleton() {
    Surface(shape = AppShapes.card, color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.fillMaxWidth()) {
            Box(Modifier.fillMaxWidth()) {
                ShimmerBox(Modifier.fillMaxWidth().height(78.dp))
                Row(Modifier.fillMaxWidth().padding(top = 44.dp, start = 16.dp, end = 16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Bottom) {
                    ShimmerBox(Modifier.size(68.dp).border(3.dp, MaterialTheme.colorScheme.surfaceContainerLow, CircleShape), CircleShape)
                    ShimmerBox(Modifier.width(96.dp).height(48.dp), AppShapes.capsule)
                }
            }
            val typography = MaterialTheme.typography
            val density = LocalDensity.current
            Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                ShimmerBox(Modifier.fillMaxWidth(.42f).height(with(density) { typography.titleLarge.lineHeight.toDp() }))
                ShimmerBox(Modifier.fillMaxWidth(.72f).height(with(density) { typography.bodyMedium.lineHeight.toDp() }))
            }
        }
    }
}

@Composable
private fun ProfileCard(board: MessageBoardState, name: String, onEditProfile: (() -> Unit)?) {
    val colors = MaterialTheme.colorScheme
    Surface(shape = AppShapes.card, color = colors.surfaceContainerLow) {
        Column(Modifier.fillMaxWidth()) {
            Box(Modifier.fillMaxWidth()) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(78.dp)
                        .background(
                            Brush.linearGradient(
                                listOf(
                                    colors.primaryContainer,
                                    colors.secondaryContainer.copy(alpha = 0.85f),
                                    colors.tertiaryContainer.copy(alpha = 0.65f)
                                )
                            )
                        )
                )
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = 44.dp, start = 16.dp, end = 16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Bottom
                ) {
                    Box(
                        Modifier
                            .size(68.dp)
                            .border(3.dp, colors.surfaceContainerLow, CircleShape)
                            .padding(3.dp)
                    ) {
                        CustomProfileAvatar(board.profile, name, Modifier.fillMaxSize())
                    }
                    if (onEditProfile != null) {
                        FilledTonalButton(
                            onClick = onEditProfile,
                            shape = AppShapes.capsule,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(stringResource(R.string.ui_edit_profile), style = MaterialTheme.typography.labelMedium, maxLines = 1)
                        }
                    }
                }
            }
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    itemVerticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        board.profile?.displayName(name) ?: name,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    board.profile?.badge?.takeIf { it.isNotBlank() }?.let { badge ->
                        Surface(
                            shape = AppShapes.capsule,
                            color = colors.primaryContainer
                        ) {
                            Text(
                                badge,
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.onPrimaryContainer,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
                board.profile?.bio?.takeIf { it.isNotBlank() }?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant
                    )
                }
            }
        }
    }
}
