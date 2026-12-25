package com.nekolaska.calabiyau.feature.community

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.core.ui.AppDropdownMenu
import com.nekolaska.calabiyau.core.ui.AppShapes
import com.nekolaska.calabiyau.core.ui.WikiSheetFrame
import com.nekolaska.calabiyau.core.ui.tacticalTabular
import com.nekolaska.calabiyau.core.wiki.CustomProfileAvatar

@Composable
internal fun NewPostSheet(state: MessageBoardState, busy: Boolean, onDismiss: () -> Unit) {
    var editingNickname by remember { mutableStateOf(false) }
    val user = state.userInfo
    val showGuestNickname = state.postingAsGuest || (state.identityLoaded && user == null)
    val editable = !busy && (state.identityLoaded || state.postingAsGuest)
    LaunchedEffect(showGuestNickname) {
        if (!showGuestNickname) editingNickname = false
    }

    WikiSheetFrame(onDismiss = onDismiss, dismissEnabled = !busy) {
        val scroll = rememberScrollState()
        Column(
            Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
                .verticalScroll(scroll)
                .padding(horizontal = 20.dp)
                .padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                stringResource(if (state.legacyDraft) R.string.community_legacy_draft else R.string.community_new),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
            if (!state.legacyDraft) {
                CommunityTopics(state.postTopic, editable) { state.editPost(state.postTitle, it) }
                OutlinedTextField(
                    value = state.postTitle,
                    onValueChange = { state.editPost(it, state.postTopic) },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = editable,
                    singleLine = true,
                    shape = AppShapes.compactCard,
                    label = { Text(stringResource(R.string.community_subject)) },
                    supportingText = {
                        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                            Text(
                                "${state.postTitle.length} / 60",
                                style = MaterialTheme.typography.labelSmall.tacticalTabular()
                            )
                        }
                    }
                )
            }
            OutlinedTextField(
                value = state.draft,
                onValueChange = { state.draft = it },
                modifier = Modifier.fillMaxWidth(),
                enabled = editable,
                placeholder = {
                    Text(
                        stringResource(if (!state.legacyDraft) R.string.community_body_hint else R.string.core_ui_post_hint),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                minLines = 3,
                maxLines = 6,
                shape = AppShapes.compactCard,
                supportingText = {
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                        DraftLength(state.draft.length)
                    }
                }
            )
            if (showGuestNickname && editingNickname) {
                BoardNicknameField(state)
            }
            // Reveal newly inserted content once, without following keyboard or text size changes.
            LaunchedEffect(editingNickname, state.error) {
                if (editingNickname || state.error != null) {
                    withFrameNanos { }
                    scroll.scrollTo(scroll.maxValue)
                }
            }
            state.error?.let { err ->
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = AppShapes.chip,
                    color = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Outlined.ErrorOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text(
                            LocalResources.current.boardError(err),
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.38f))
        BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
            val compact = maxWidth / LocalDensity.current.fontScale < 320.dp
            val publish = stringResource(R.string.core_ui_send_post)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (showGuestNickname) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            GuestIdentity(state, busy) { editingNickname = !editingNickname }
                        }
                    } else if (user != null) {
                        val name = state.profile?.displayName(user.name) ?: user.name
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            AccountIdentity(state, name, busy)
                            Text(
                                name,
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                if (compact) {
                    FilledIconButton(
                        onClick = state::send,
                        enabled = !busy && state.canSend,
                        modifier = Modifier.size(48.dp)
                    ) {
                        if (state.posting) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        else Icon(Icons.AutoMirrored.Filled.Send, contentDescription = publish)
                    }
                } else Button(
                    onClick = state::send,
                    enabled = !busy && state.canSend,
                    shape = AppShapes.capsule,
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    if (state.posting) {
                        CircularProgressIndicator(
                            Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    } else {
                        Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(publish)
                    }
                }
            }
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
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = AppShapes.card,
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
                    shape = AppShapes.compactCard,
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
        AppDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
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
    Surface(
        onClick = editName,
        enabled = !busy,
        shape = AppShapes.capsule,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.weight(1f, fill = false).heightIn(min = 48.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(Icons.Outlined.VisibilityOff, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
            Text(
                state.nickname.ifBlank { stringResource(R.string.community_guest) },
                modifier = Modifier.weight(1f, fill = false),
                maxLines = 1,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface,
                overflow = TextOverflow.Ellipsis
            )
            Icon(
                Icons.Outlined.Edit,
                stringResource(R.string.core_ui_edit_name),
                Modifier.size(14.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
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
        shape = AppShapes.compactCard,
        colors = OutlinedTextFieldDefaults.colors(
            unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
            focusedBorderColor = MaterialTheme.colorScheme.primary
        )
    )
}
