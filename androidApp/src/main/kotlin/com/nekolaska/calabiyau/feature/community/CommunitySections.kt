package com.nekolaska.calabiyau.feature.community

import com.nekolaska.calabiyau.core.wiki.accountError

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.Feedback
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import com.nekolaska.calabiyau.core.ui.ShimmerGroup
import com.nekolaska.calabiyau.core.wiki.CustomProfileAvatar
import data.CommunityActivity
import data.CommunityTopic

internal enum class CommunityTab(val label: Int) {
    FEED(R.string.community_feed), BOARDS(R.string.community_topics),
    INBOX(R.string.community_inbox), PROFILE(R.string.community_me)
}

@Composable
internal fun CommunityTabs(tab: CommunityTab, unread: Int, enabled: Boolean, onSelect: (CommunityTab) -> Unit) {
    PrimaryTabRow(selectedTabIndex = tab.ordinal, containerColor = MaterialTheme.colorScheme.surface) {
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
internal fun CommunityLoading() {
    val loading = stringResource(R.string.core_ui_loading)
    ShimmerGroup {
        LazyColumn(
            modifier = Modifier.fillMaxSize().semantics { contentDescription = loading },
            userScrollEnabled = false,
            contentPadding = PaddingValues(horizontal = AppSpacing.screen, vertical = AppSpacing.large),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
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

@Composable
private fun CommunityCover(topic: CommunityTopic, modifier: Modifier) {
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
    Box(modifier.background(background), contentAlignment = Alignment.Center) {
        Icon(icon, null, Modifier.size(36.dp), tint = contentColorFor(background))
        AsyncImage(
            model = topic.coverUrl,
            contentDescription = null,
            modifier = Modifier.matchParentSize(),
            contentScale = ContentScale.Crop
        )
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
                items(CommunityTopic.entries.chunked(columns),key = { it.first().wire }) { topics ->
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        topics.forEach { topic ->
                            Surface({ choose(topic) },Modifier.weight(1f),shape = AppShapes.card,
                                color = MaterialTheme.colorScheme.surfaceContainer) {
                                Column {
                                    CommunityCover(topic, Modifier.fillMaxWidth().aspectRatio(if (columns == 1) 2.3f else 1.4f))
                                    Text(stringResource(topic.label),Modifier.padding(14.dp),style = MaterialTheme.typography.titleMedium,fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
                if (recent.isNotEmpty()) item {
                    Text(stringResource(R.string.community_recent),style = MaterialTheme.typography.titleMedium)
                }
                items(recent,key = { it.id }) { post ->
                    Surface({ board.openThread(post) },shape = AppShapes.compactCard,color = MaterialTheme.colorScheme.surfaceContainerLow) {
                        Column(Modifier.fillMaxWidth().padding(14.dp)) {
                            Text(post.title ?: post.content,style = MaterialTheme.typography.titleSmall,maxLines = 2,overflow = TextOverflow.Ellipsis)
                            Text(post.authorLabel(),style = MaterialTheme.typography.bodySmall,color = MaterialTheme.colorScheme.onSurfaceVariant)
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
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(Icons.Outlined.AccountCircle, null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.primary)
            Text(stringResource(if (tab == CommunityTab.INBOX) R.string.community_inbox_signin else R.string.community_signin), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            Button(onLogin) { Text(stringResource(R.string.drawer_login)) }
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
    @Composable fun filters() {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(!second,{ select(false) },{ Text(stringResource(firstLabel)) },shape = AppShapes.capsule)
            FilterChip(second,{ select(true) },{ Text(stringResource(secondLabel)) },shape = AppShapes.capsule)
        }
    }
    if (!profile && !second) {
        Box(Modifier.padding(horizontal = 16.dp)) { filters() }
        ReplyInbox(notifications,{ board.userInfo?.id == user.id },onLogin,board::openNotification,Modifier.fillMaxSize(),position)
        return
    }
    DisposableEffect(social, kind, social.sessionKey, social.rules) {
        social.openActivity(kind)
        onDispose { social.clearActivity() }
    }
    if (!social.activityReady(kind)) {
        CommunityLoading()
        return
    }
    val showRules = profile && !social.rules.isNullOrEmpty()
    val headers = 1 + listOf(profile, showRules, social.hasNewerActivity).count { it }
    val historyPosition = remember(social, kind, social.sessionKey, social.rules, social.hasNewerActivity) {
        val (index, offset) = social.activityPosition(headers)
        LazyListState(index, offset)
    }
    LaunchedEffect(historyPosition, headers) {
        snapshotFlow {
            historyPosition.firstVisibleItemIndex to historyPosition.firstVisibleItemScrollOffset
        }.collect { (index, offset) -> social.rememberActivityPosition(index - headers, offset) }
    }
    LazyColumn(state = historyPosition, contentPadding = PaddingValues(16.dp),verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (profile) item {
            Surface(shape = AppShapes.card,color = MaterialTheme.colorScheme.surfaceContainerLow) {
                Column {
                    CommunityCover(CommunityTopic.TEAM, Modifier.fillMaxWidth().heightIn(max = 200.dp).aspectRatio(2.35f))
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp).offset(y = (-10).dp),
                        verticalAlignment = Alignment.Bottom,horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        CustomProfileAvatar(board.profile,user.name,Modifier.size(58.dp))
                        Text(board.profile?.displayName(user.name) ?: user.name,Modifier.weight(1f).padding(bottom = 4.dp),
                            style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    board.profile?.bio?.takeIf { it.isNotBlank() }?.let {
                        Text(it,Modifier.padding(start = 16.dp,end = 16.dp,bottom = 14.dp),style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
        item { filters() }
        if (showRules) item { CommunityRuleList(social) }
        if (social.hasNewerActivity) item {
            TextButton({ social.openActivity(kind, newest = true) }) { Text(stringResource(R.string.community_show_latest)) }
        }
        items(social.activityItems,key = { it.id }) { post ->
            if (social.blocked(post.authorWikiUserId)) {
                BlockedComment(social,checkNotNull(post.authorWikiUserId))
                return@items
            }
            Surface({
                val root = post.rootId
                if (root == null) board.openThread(post) else board.openNotification(root,post.id)
            },shape = AppShapes.compactCard,color = MaterialTheme.colorScheme.surfaceContainerLow) {
                Column(Modifier.fillMaxWidth().padding(16.dp),verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(when {
                        !profile -> stringResource(R.string.community_received,post.receivedLikes)
                        second -> post.authorLabel()
                        post.rootId != null && (post.replyToName.isNullOrBlank() || social.blocked(post.replyToWikiId)) -> stringResource(R.string.core_ui_reply)
                        post.rootId != null -> post.replyLabel()
                        else -> stringResource(CommunityTopic.entries.firstOrNull { it.wire == post.topic }?.label ?: R.string.community_feed)
                    },style = MaterialTheme.typography.labelLarge,color = MaterialTheme.colorScheme.primary)
                    post.title?.let { Text(it,style = MaterialTheme.typography.titleMedium,fontWeight = FontWeight.Bold) }
                    Text(post.content,style = MaterialTheme.typography.bodyMedium,maxLines = 3,overflow = TextOverflow.Ellipsis)
                }
            }
        }
        item {
            val error = social.activityError
            when {
                social.loadingActivity -> CircularProgressIndicator(Modifier.size(24.dp))
                error != null -> {
                    Text(LocalResources.current.accountError(error))
                    TextButton({ social.loadActivity(kind) }) { Text(stringResource(R.string.core_ui_retry)) }
                }
                social.next != null -> TextButton({ social.loadActivity(kind) }) { Text(stringResource(R.string.core_ui_more)) }
                social.activityItems.isEmpty() -> Text(stringResource(when (kind) {
                    null -> R.string.community_empty
                    CommunityActivity.LIKES -> R.string.community_no_likes
                    CommunityActivity.MINE -> R.string.core_ui_no_posts
                }))
            }
            Spacer(Modifier.navigationBarsPadding())
        }
    }
}
