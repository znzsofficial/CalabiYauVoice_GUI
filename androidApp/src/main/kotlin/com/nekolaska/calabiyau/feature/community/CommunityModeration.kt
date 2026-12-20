package com.nekolaska.calabiyau.feature.community

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.core.ui.AppShapes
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
        DropdownMenu(menu,{ menu = false },shape = AppShapes.compactCard) {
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
    AlertDialog(onDismissRequest = close,shape = AppShapes.dialog,title = { Text(stringResource(R.string.community_report)) },
        text = {
            Column {
                ReportReason.entries.forEach { option ->
                    Surface(selected = reason == option,onClick = { reason = option },shape = AppShapes.compactCard,
                        color = if (reason == option) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh) {
                        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(reason == option,null)
                            Text(stringResource(when (option) {
                                ReportReason.SPAM -> R.string.community_spam
                                ReportReason.ABUSE -> R.string.community_abuse
                                ReportReason.OTHER -> R.string.community_other
                            }))
                        }
                    }
                }
            }
        },confirmButton = { TextButton({ reason?.let(send) },enabled = reason != null) { Text(stringResource(R.string.community_submit_report)) } },
        dismissButton = { TextButton(close) { Text(stringResource(R.string.core_ui_cancel)) } })
}

@Composable
internal fun BlockedComment(social: CommunityState, author: Long) {
    Surface(shape = AppShapes.compactCard,color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp),verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.community_blocked),Modifier.weight(1f),style = MaterialTheme.typography.bodySmall)
            TextButton({ social.changeRule(CommunityRule("block",author),null) },enabled = !social.busy) {
                Text(stringResource(R.string.community_unblock))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CommunityRuleList(social: CommunityState) {
    var open by remember(social.owner) { mutableStateOf(false) }
    TextButton({ open = true }) { Text(stringResource(R.string.community_rules)) }
    if (open) ModalBottomSheet(onDismissRequest = { open = false },shape = AppShapes.sheet) {
        LazyColumn(contentPadding = PaddingValues(16.dp)) {
            items(social.rules.orEmpty().toList(),key = { "${it.kind}:${it.target}" }) { rule ->
                val block = rule.kind == "block"
                Row(Modifier.fillMaxWidth(),verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(if (block) R.string.community_user_id else R.string.community_thread_id,rule.target),Modifier.weight(1f))
                    TextButton({ social.changeRule(rule,null) },enabled = !social.busy) {
                        Text(stringResource(if (block) R.string.community_unblock else R.string.community_unmute))
                    }
                }
            }
        }
    }
}
