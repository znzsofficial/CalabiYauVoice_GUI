package com.nekolaska.calabiyau.core.navigation

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.core.ui.AppShapes
import com.nekolaska.calabiyau.core.wiki.CustomProfileAvatar
import data.CommunityActivity
import data.CommunityTopic

internal enum class CommunityTab(val label: Int) {
    FEED(R.string.community_feed), BOARDS(R.string.community_topics),
    INBOX(R.string.community_inbox), PROFILE(R.string.community_me)
}

@Composable
internal fun CommunityTabs(tab: CommunityTab, unread: Int, enabled: Boolean, onSelect: (CommunityTab) -> Unit) {
    Row(Modifier.fillMaxWidth()) {
        CommunityTab.entries.forEach { entry ->
            val selected = entry == tab
            Column(Modifier.weight(1f).selectable(selected,enabled,Role.Tab) { onSelect(entry) }.heightIn(min = 48.dp),
                horizontalAlignment = Alignment.CenterHorizontally,verticalArrangement = Arrangement.Center) {
                Box {
                    Text(stringResource(entry.label),style = MaterialTheme.typography.titleSmall,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                    if (entry == CommunityTab.INBOX && unread > 0) Badge(Modifier.align(Alignment.TopEnd).offset(8.dp,0.dp))
                }
                Spacer(Modifier.height(5.dp))
                Spacer(Modifier.size(24.dp,3.dp).background(if (selected) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.surface, AppShapes.capsule))
            }
        }
    }
}

private val CommunityTopic.cover get() = when (this) {
    CommunityTopic.GENERAL -> R.drawable.community_cover_0
    CommunityTopic.GUIDES -> R.drawable.community_cover_1
    CommunityTopic.TEAM -> R.drawable.community_cover_2
    CommunityTopic.FEEDBACK -> R.drawable.community_cover_3
}

@Composable
internal fun CommunitySection(tab: CommunityTab, board: MessageBoardState, notifications: BoardNotificationsState,
                              social: CommunityState, position: LazyListState, second: Boolean, select: (Boolean) -> Unit, choose: (CommunityTopic) -> Unit) {
    if (tab == CommunityTab.BOARDS) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val columns = when {
                maxWidth / LocalDensity.current.fontScale >= 760.dp -> 4
                maxWidth / LocalDensity.current.fontScale >= 340.dp -> 2
                else -> 1
            }
            val recent = board.comments.filterNot { it.deleted || social.blocked(it.authorWikiUserId) }.take(3)
            LazyColumn(state = position, contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                items(CommunityTopic.entries.chunked(columns),key = { it.first().wire }) { topics ->
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        topics.forEach { topic ->
                            Surface({ choose(topic) },Modifier.weight(1f),shape = AppShapes.card,
                                color = MaterialTheme.colorScheme.surfaceContainer) {
                                Column {
                                    Image(painterResource(topic.cover), null, Modifier.fillMaxWidth().aspectRatio(if (columns == 1) 2.3f else 1.4f),contentScale = ContentScale.Crop)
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
        Box(Modifier.fillMaxSize(),contentAlignment = Alignment.Center) {
            Text(board.error ?: stringResource(if (board.identityLoaded) R.string.community_signin else R.string.core_ui_checking))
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
        ReplyInbox(notifications,{ board.userInfo?.id == user.id },{},board::openNotification,Modifier.fillMaxSize(),position)
        return
    }
    DisposableEffect(social, kind, social.sessionKey, social.rules) {
        social.openActivity(kind)
        onDispose { social.clearActivity() }
    }
    if (!social.activityReady(kind)) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(Modifier.size(24.dp))
        }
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
                    Image(painterResource(R.drawable.community_cover_2),null,Modifier.fillMaxWidth().heightIn(max = 200.dp).aspectRatio(2.35f),contentScale = ContentScale.Crop)
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp).offset(y = (-10).dp),
                        verticalAlignment = Alignment.Bottom,horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        CustomProfileAvatar(board.profile,user.name,Modifier.size(58.dp))
                        Text(board.profile?.displayName(user.name) ?: user.name,Modifier.weight(1f).padding(bottom = 4.dp),
                            style = MaterialTheme.typography.titleLarge,fontWeight = FontWeight.Bold)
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
