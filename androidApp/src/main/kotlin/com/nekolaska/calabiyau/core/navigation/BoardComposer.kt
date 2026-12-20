package com.nekolaska.calabiyau.core.navigation

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.core.ui.AppShapes
import com.nekolaska.calabiyau.core.ui.smoothCornerShape
import com.nekolaska.calabiyau.core.ui.tacticalTabular

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun NewPostSheet(state: MessageBoardState, busy: Boolean, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = { if (!busy) onDismiss() }, shape = AppShapes.sheet,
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

@Composable
internal fun BoardComposerPanel(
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
                ComposerIdentity(state, busy) { editingNickname = !editingNickname }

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
private fun RowScope.ComposerIdentity(state: MessageBoardState, busy: Boolean, editName: () -> Unit) {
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
