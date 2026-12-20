package com.nekolaska.calabiyau.feature.community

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
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.core.ui.AppShapes
import com.nekolaska.calabiyau.core.ui.smoothCornerShape
import com.nekolaska.calabiyau.core.ui.tacticalTabular
import com.nekolaska.calabiyau.core.wiki.CustomProfileAvatar

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun NewPostSheet(state: MessageBoardState, busy: Boolean, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, shape = AppShapes.sheet,
        sheetGesturesEnabled = !busy,
        sheetState = rememberBottomSheetState(initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded))) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Column(Modifier.padding(horizontal = 20.dp),verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    stringResource(if (state.legacyDraft) R.string.community_legacy_draft else R.string.community_new),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                if (!state.legacyDraft) {
                    val editable = !busy && (state.identityLoaded || state.postingAsGuest)
                    CommunityTopics(state.postTopic, editable) { state.editPost(state.postTitle, it) }
                    OutlinedTextField(
                        state.postTitle, { state.editPost(it, state.postTopic) }, Modifier.fillMaxWidth(),
                        enabled = editable, singleLine = true, shape = AppShapes.compactCard,
                        label = { Text(stringResource(R.string.community_subject)) },
                        supportingText = { Text("${state.postTitle.length} / 60") }
                    )
                }
                state.error?.let {
                    Text(LocalResources.current.boardError(it), color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall)
                }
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
            if (showGuestNickname) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    GuestIdentity(state, busy) { editingNickname = !editingNickname }
                    DraftLength(state.draft.length)
                }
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
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (!showGuestNickname && user != null) {
                    AccountIdentity(state, state.profile?.displayName(user.name) ?: user.name, busy)
                }
                OutlinedTextField(
                    value = state.draft,
                    onValueChange = { state.draft = it },
                    modifier = Modifier.weight(1f),
                    placeholder = { Text(stringResource(when {
                        thread -> R.string.core_ui_reply_hint
                        !state.legacyDraft -> R.string.community_body_hint
                        else -> R.string.core_ui_post_hint
                    }), maxLines = 1, overflow = TextOverflow.Ellipsis) },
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
                    modifier = Modifier.size(48.dp),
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
            AnimatedVisibility(
                visible = !showGuestNickname && state.draft.length >= 160,
                modifier = Modifier.align(Alignment.End)
            ) {
                DraftLength(state.draft.length)
            }
        }
    }
}

@Composable
private fun DraftLength(length: Int) {
    Text(
        "$length / 200",
        style = MaterialTheme.typography.labelSmall.tacticalTabular(),
        color = if (length == 200) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
    )
}

@Composable
private fun AccountIdentity(state: MessageBoardState, name: String, busy: Boolean) {
    var expanded by remember(state.viewerId) { mutableStateOf(false) }
    val label = stringResource(R.string.community_post_as, name)
    Box {
        IconButton(
            onClick = { expanded = true },
            enabled = !busy
        ) {
            CustomProfileAvatar(state.profile, name, Modifier.size(34.dp).clearAndSetSemantics { contentDescription = label })
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            Text(
                label, Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.core_ui_use_guest)) },
                leadingIcon = { Icon(Icons.Outlined.VisibilityOff, null) },
                onClick = {
                    expanded = false
                    state.togglePostingAsGuest()
                }
            )
        }
    }
}

@Composable
private fun RowScope.GuestIdentity(state: MessageBoardState, busy: Boolean, editName: () -> Unit) {
    TextButton(editName, enabled = !busy, modifier = Modifier.weight(1f), shape = AppShapes.capsule,
        contentPadding = PaddingValues(horizontal = 4.dp)) {
        Icon(Icons.Outlined.VisibilityOff, null, Modifier.size(16.dp))
        Text(state.nickname.ifBlank { stringResource(R.string.community_guest) },
            Modifier.weight(1f, fill = false).padding(horizontal = 6.dp), maxLines = 1,
            style = MaterialTheme.typography.labelMedium, overflow = TextOverflow.Ellipsis)
        Icon(Icons.Outlined.Edit, stringResource(R.string.core_ui_edit_name), Modifier.size(16.dp))
    }
    if (state.postingAsGuest && (state.userInfo != null || !state.identityLoaded)) {
        IconButton(state::togglePostingAsGuest, enabled = !busy) {
            Icon(Icons.Outlined.SwapHoriz, stringResource(R.string.core_ui_use_account))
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
