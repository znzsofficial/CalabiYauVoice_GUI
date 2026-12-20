package com.nekolaska.calabiyau.core.navigation

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.core.ui.AppShapes
import com.nekolaska.calabiyau.core.ui.tacticalTabular
import data.CommunityTopic
import data.InteractionKind
import data.ProfileComment
import data.ReplyNotification

// The Worker supplies a Chinese fallback for unnamed guests, including legacy rows.
// Only translate that fallback on tagged guests. Never translate a Wiki account name.
@Composable
private fun guestLabel(name: String?, tag: String?): String? {
    if (tag.isNullOrBlank() || (!name.isNullOrBlank() && name != "访客")) return null
    return stringResource(R.string.community_guest_author, tag)
}

@Composable
internal fun ProfileComment.authorLabel(): String =
    if (isGuest && !deleted) guestLabel(authorName, authorTag) ?: displayAuthor() else displayAuthor()

@Composable
internal fun ReplyNotification.authorLabel(): String =
    if (authorBid == "anon") guestLabel(authorName, authorTag) ?: displayAuthor() else displayAuthor()

@Composable
internal fun ProfileComment.replyLabel(): String {
    if (replyPreview == null && replyToTag == null && replyToWikiId == null) {
        when (replyToName) {
            "已隐藏留言" -> return stringResource(R.string.community_hidden_target)
            "已删除留言" -> return stringResource(R.string.community_deleted_target)
        }
    }
    val author = guestLabel(replyToName, replyToTag)
        ?: (replyToName.orEmpty() + replyToTag?.let { "#$it" }.orEmpty())
    return stringResource(R.string.core_ui_reply_to, author)
}

internal val CommunityTopic.label get() = when (this) {
    CommunityTopic.GENERAL -> R.string.community_general
    CommunityTopic.GUIDES -> R.string.community_guides
    CommunityTopic.TEAM -> R.string.community_team
    CommunityTopic.FEEDBACK -> R.string.community_feedback
}

@Composable
internal fun RowScope.CommunityIdentity(state: MessageBoardState, busy: Boolean, editName: () -> Unit) {
    val user = state.userInfo
    val guest = state.postingAsGuest || (user == null && state.identityLoaded)
    if (guest) {
        TextButton(editName, enabled = !busy, modifier = Modifier.weight(1f), shape = AppShapes.capsule,
            contentPadding = PaddingValues(horizontal = 4.dp)) {
            Icon(Icons.Outlined.VisibilityOff, null, Modifier.size(16.dp))
            Text(state.nickname.ifBlank { stringResource(R.string.community_guest) },
                Modifier.weight(1f, fill = false).padding(horizontal = 6.dp), maxLines = 1,
                style = MaterialTheme.typography.labelMedium, overflow = TextOverflow.Ellipsis)
            Icon(Icons.Outlined.Edit, stringResource(R.string.core_ui_edit_name), Modifier.size(16.dp))
        }
    } else {
        Text(user?.let { state.profile?.displayName(it.name) ?: it.name } ?: stringResource(R.string.core_ui_checking),
            Modifier.weight(1f), maxLines = 1, style = MaterialTheme.typography.labelLarge, overflow = TextOverflow.Ellipsis)
    }
    if (state.postingAsGuest || user != null || !state.identityLoaded) {
        IconButton(state::togglePostingAsGuest, enabled = !busy) {
            Icon(Icons.Outlined.SwapHoriz, stringResource(if (guest) R.string.core_ui_use_account else R.string.core_ui_use_guest))
        }
    }
}

@Composable
internal fun CommunityTopics(selected: CommunityTopic?, enabled: Boolean, choose: (CommunityTopic) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        CommunityTopic.entries.forEach { topic ->
            FilterChip(selected == topic, { choose(topic) }, label = { Text(stringResource(topic.label)) },
                enabled = enabled, shape = AppShapes.capsule)
        }
    }
}

@Composable
internal fun CommunityFilters(state: MessageBoardState, enabled: Boolean) {
    var search by remember { mutableStateOf(false) }
    val filter = state.filter
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp),verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            val label = filter.topic?.label ?: if (filter.query.isEmpty()) R.string.community_recent else R.string.ui_search_results
            Text(stringResource(label), style = MaterialTheme.typography.titleSmall)
            if (filter.query.isNotEmpty()) Text(filter.query, maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (filter.topic != null || filter.query.isNotEmpty()) {
            IconButton({ state.changeFilter(CommunityFilter()) }, enabled = enabled) {
                Icon(Icons.Outlined.Close,stringResource(R.string.community_clear_filter))
            }
        }
        IconButton({ search = true },enabled = enabled) { Icon(Icons.Outlined.Search,stringResource(R.string.community_search)) }
    }
    if (search) {
        var query by remember { mutableStateOf(filter.query) }
        AlertDialog(onDismissRequest = { search = false }, shape = AppShapes.dialog,
            title = { Text(stringResource(R.string.community_search)) },
            text = { OutlinedTextField(query, { if (it.length <= 60) query = it },singleLine = true,
                shape = AppShapes.compactCard, placeholder = { Text(stringResource(R.string.community_search_hint)) }) },
            confirmButton = { TextButton({ state.changeFilter(filter.copy(query = query.trim())); search = false }) {
                Text(stringResource(R.string.community_search)) } },
            dismissButton = { TextButton({ search = false }) { Text(stringResource(R.string.core_ui_cancel)) } })
    }
}

@Composable
internal fun CommunityActions(social: CommunityState, comment: ProfileComment, action: (@Composable () -> Unit)?) {
    val state = social.state(comment.id)
    val liked = state?.liked == true
    val saved = state?.bookmarked == true
    val colors = MaterialTheme.colorScheme
    FlowRow(Modifier.fillMaxWidth(),verticalArrangement = Arrangement.Center, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        CommunityTopic.entries.find { it.wire == comment.topic }?.let {
            Text(stringResource(it.label),Modifier.align(Alignment.CenterVertically),style = MaterialTheme.typography.labelMedium,color = colors.primary)
        }
        action?.invoke()
        TextButton({ social.toggle(comment.id, InteractionKind.LIKE) },enabled = state != null && !social.busy,
            contentPadding = PaddingValues(6.dp),shape = AppShapes.capsule) {
            Icon(if (liked) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                stringResource(if (liked) R.string.community_unlike else R.string.community_like),Modifier.size(18.dp),
                tint = if (liked) colors.error else colors.onSurfaceVariant)
            Text(" ${state?.likeCount ?: comment.likeCount}",style = MaterialTheme.typography.labelMedium.tacticalTabular(),color = colors.onSurfaceVariant)
        }
        if (comment.rootId == null && state != null) IconButton({ social.toggle(comment.id, InteractionKind.BOOKMARK) },enabled = !social.busy) {
            Icon(if (saved) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder,
                stringResource(if (saved) R.string.community_unsave else R.string.community_save),Modifier.size(20.dp),
                tint = if (saved) colors.primary else colors.onSurfaceVariant)
        }
    }
}
