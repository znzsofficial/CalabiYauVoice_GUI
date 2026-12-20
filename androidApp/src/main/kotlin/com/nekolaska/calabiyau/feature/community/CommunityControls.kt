package com.nekolaska.calabiyau.feature.community

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.input.ImeAction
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
internal fun CommunityTopics(selected: CommunityTopic?, enabled: Boolean, choose: (CommunityTopic) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        CommunityTopic.entries.forEach { topic ->
            FilterChip(selected == topic, { choose(topic) }, label = { Text(stringResource(topic.label)) },
                enabled = enabled, shape = AppShapes.capsule)
        }
    }
}

@Composable
internal fun CommunityFilters(
    state: MessageBoardState,
    enabled: Boolean,
    searching: Boolean,
    onSearchChange: (Boolean) -> Unit
) {
    val filter = state.filter
    var choosing by remember { mutableStateOf(false) }
    val label = filter.topic?.label ?: R.string.community_recent
    if (searching) {
        var query by remember(filter) { mutableStateOf(filter.query) }
        val focus = remember { FocusRequester() }
        fun submit() {
            if (!enabled) return
            state.changeFilter(filter.copy(query = query.trim()))
            onSearchChange(false)
        }
        OutlinedTextField(
            query, { if (it.length <= 60) query = it },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).focusRequester(focus),
            singleLine = true,
            shape = AppShapes.capsule,
            placeholder = { Text(stringResource(R.string.community_search_hint), maxLines = 1, overflow = TextOverflow.Ellipsis) },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { submit() }),
            leadingIcon = {
                IconButton({ onSearchChange(false) }) { Icon(Icons.Outlined.Close, stringResource(R.string.core_ui_cancel)) }
            },
            trailingIcon = {
                IconButton(::submit, enabled = enabled) { Icon(Icons.Outlined.Search, stringResource(R.string.community_search)) }
            }
        )
        LaunchedEffect(focus) { focus.requestFocus() }
        return
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            TextButton({ choosing = true }, enabled = enabled) {
                Text(stringResource(label), Modifier.weight(1f, fill = false), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Icon(Icons.Outlined.ArrowDropDown, stringResource(R.string.community_topics))
            }
            DropdownMenu(expanded = choosing, onDismissRequest = { choosing = false }) {
                for (topic in listOf(null) + CommunityTopic.entries) {
                    DropdownMenuItem(
                        text = { Text(stringResource(topic?.label ?: R.string.core_ui_all)) },
                        trailingIcon = { if (filter.topic == topic) Icon(Icons.Outlined.Check, null) },
                        onClick = {
                            choosing = false
                            state.changeFilter(filter.copy(topic = topic))
                        }
                    )
                }
            }
        }
        if (filter.topic != null) {
            IconButton({ state.changeFilter(filter.copy(topic = null)) }, enabled = enabled) {
                Icon(Icons.Outlined.Close, stringResource(R.string.community_clear_filter))
            }
        }
        IconButton({ onSearchChange(true) }, enabled = enabled) {
            Icon(Icons.Outlined.Search, stringResource(R.string.community_search))
        }
    }
    if (filter.query.isNotBlank()) {
        InputChip(
            selected = true, onClick = { state.changeFilter(filter.copy(query = "")) },
            modifier = Modifier.padding(horizontal = 16.dp),
            enabled = enabled,
            label = { Text(filter.query, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            trailingIcon = { Icon(Icons.Outlined.Close, stringResource(R.string.community_clear_search)) }
        )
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
