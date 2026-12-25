package com.nekolaska.calabiyau.feature.community

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.NotificationsOff
import androidx.compose.material.icons.outlined.PersonOff
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.core.ui.AppDropdownMenu
import com.nekolaska.calabiyau.core.ui.AppShapes
import com.nekolaska.calabiyau.core.ui.SelectionOptionRow
import com.nekolaska.calabiyau.core.ui.WikiSheetFrame
import com.nekolaska.calabiyau.core.ui.tacticalTabular
import data.CommunityRule
import data.ProfileComment
import data.ReportReason

@Composable
internal fun CommunityMenu(social: CommunityState, comment: ProfileComment, delete: (() -> Unit)?) {
    val owner = social.owner ?: return
    val own = owner == comment.authorWikiUserId
    val mute = CommunityRule("mute",comment.rootId ?: comment.id)
    val muted = social.rules?.contains(mute) == true
    var menu by remember(owner,comment.id) { mutableStateOf(false) }
    var report by remember(owner,comment.id) { mutableStateOf(false) }
    Box {
        IconButton({ menu = true },enabled = !social.busy) {
            Icon(Icons.Outlined.MoreHoriz,stringResource(R.string.community_options),Modifier.size(20.dp))
        }
        AppDropdownMenu(menu, { menu = false }) {
            if (delete != null) DropdownMenuItem(text = { Text(stringResource(R.string.core_ui_delete)) },
                onClick = { menu = false; delete() })
            if (!own) DropdownMenuItem(text = { Text(stringResource(R.string.community_report)) },onClick = {
                menu = false; report = true
            })
            if (!own && comment.authorWikiUserId != null) DropdownMenuItem(
                text = { Text(stringResource(R.string.community_block)) },onClick = {
                    menu = false
                    social.changeRule(CommunityRule("block",checkNotNull(comment.authorWikiUserId)),comment.id)
                })
            DropdownMenuItem(text = { Text(stringResource(if (muted) R.string.community_unmute else R.string.community_mute)) },
                enabled = social.rules != null, onClick = {
                    menu = false; social.changeRule(mute,if (muted) null else comment.id)
                })
        }
    }
    if (report) ReportDialog({ report = false }) { reason -> report = false; social.report(comment.id,reason) }
}

@Composable
private fun ReportDialog(close: () -> Unit, send: (ReportReason) -> Unit) {
    var reason by remember { mutableStateOf<ReportReason?>(null) }
    AlertDialog(
        onDismissRequest = close,
        shape = AppShapes.dialog,
        title = { Text(stringResource(R.string.community_report)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ReportReason.entries.forEach { option ->
                    SelectionOptionRow(
                        label = stringResource(when (option) {
                            ReportReason.SPAM -> R.string.community_spam
                            ReportReason.ABUSE -> R.string.community_abuse
                            ReportReason.OTHER -> R.string.community_other
                        }),
                        selected = reason == option,
                        onClick = { reason = option }
                    )
                }
            }
        },
        confirmButton = {
            FilledTonalButton({ reason?.let(send) }, enabled = reason != null, shape = AppShapes.capsule) {
                Text(stringResource(R.string.community_submit_report))
            }
        },
        dismissButton = { TextButton(close) { Text(stringResource(R.string.core_ui_cancel)) } }
    )
}

@Composable
internal fun BlockedComment(social: CommunityState, author: Long) {
    Surface(shape = AppShapes.compactCard, color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Row(
            Modifier.fillMaxWidth().padding(start = 14.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                stringResource(R.string.community_blocked),
                Modifier.weight(1f),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            TextButton(
                { social.changeRule(CommunityRule("block", author), null) },
                enabled = !social.busy,
                shape = AppShapes.compactCard
            ) {
                Text(stringResource(R.string.community_unblock))
            }
        }
    }
}

@Composable
internal fun CommunityRuleList(social: CommunityState) {
    var open by remember(social.owner) { mutableStateOf(false) }
    val count = social.rules?.size ?: 0
    OutlinedButton(
        onClick = { open = true },
        shape = AppShapes.capsule,
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
        modifier = Modifier.heightIn(min = 48.dp)
    ) {
        Icon(Icons.Outlined.Shield, contentDescription = null, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(
            stringResource(R.string.community_rules) + if (count > 0) " ($count)" else "",
            style = MaterialTheme.typography.labelMedium.tacticalTabular()
        )
    }
    if (open) WikiSheetFrame(onDismiss = { open = false }) {
        val rules = social.rules.orEmpty().toList()
        Column(Modifier.fillMaxWidth()) {
            Text(
                stringResource(R.string.community_rules),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
            )
            LazyColumn(
                modifier = Modifier.fillMaxWidth().weight(1f, fill = false).heightIn(max = 420.dp),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(rules, key = { "${it.kind}:${it.target}" }) { rule ->
                    val block = rule.kind == "block"
                    Surface(
                        shape = AppShapes.compactCard,
                        color = MaterialTheme.colorScheme.surfaceContainer
                    ) {
                        Row(
                            Modifier.fillMaxWidth().padding(start = 14.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                if (block) Icons.Outlined.PersonOff else Icons.Outlined.NotificationsOff,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                stringResource(if (block) R.string.community_user_id else R.string.community_thread_id, rule.target),
                                modifier = Modifier.weight(1f),
                                style = MaterialTheme.typography.bodyMedium.tacticalTabular()
                            )
                            TextButton(
                                onClick = { social.changeRule(rule, null) },
                                enabled = !social.busy,
                                shape = AppShapes.compactCard
                            ) {
                                Text(stringResource(if (block) R.string.community_unblock else R.string.community_unmute))
                            }
                        }
                    }
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.38f))
            Box(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
                contentAlignment = Alignment.CenterEnd
            ) {
                OutlinedButton(onClick = { open = false }, shape = AppShapes.capsule) {
                    Text(stringResource(R.string.core_ui_close))
                }
            }
        }
    }
}
