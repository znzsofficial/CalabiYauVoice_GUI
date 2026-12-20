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
import data.CommunityTopic
import data.InteractionKind
import data.ProfileComment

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
        if (filter.topic != null || filter.query.isNotEmpty()) {
            TextButton({ state.changeFilter(CommunityFilter()) },enabled = enabled,modifier = Modifier.weight(1f),shape = AppShapes.capsule) {
                Text(listOfNotNull(filter.topic?.let { stringResource(it.label) },filter.query.takeIf { it.isNotEmpty() }).joinToString(" · "),
                    Modifier.weight(1f,false),maxLines = 1,overflow = TextOverflow.Ellipsis)
                Icon(Icons.Outlined.Close,stringResource(R.string.core_ui_close))
            }
        } else Text(stringResource(R.string.core_ui_latest),Modifier.weight(1f),style = MaterialTheme.typography.titleSmall)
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
            Text(" ${state?.likeCount ?: comment.likeCount}",color = colors.onSurfaceVariant)
        }
        if (comment.rootId == null && state != null) IconButton({ social.toggle(comment.id, InteractionKind.BOOKMARK) },enabled = !social.busy) {
            Icon(if (saved) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder,
                stringResource(if (saved) R.string.community_unsave else R.string.community_save),Modifier.size(20.dp),
                tint = if (saved) colors.primary else colors.onSurfaceVariant)
        }
        if (social.owner != null) CommunityMenu(social,comment)
    }
}
