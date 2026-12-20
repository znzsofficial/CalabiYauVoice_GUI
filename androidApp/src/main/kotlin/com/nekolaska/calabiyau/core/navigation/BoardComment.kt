package com.nekolaska.calabiyau.core.navigation

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.core.ui.AppShapes
import com.nekolaska.calabiyau.core.ui.ShimmerBox
import com.nekolaska.calabiyau.core.ui.smoothCornerShape
import com.nekolaska.calabiyau.core.ui.tacticalTabular
import com.nekolaska.calabiyau.core.wiki.CustomProfileAvatar
import data.CustomUserProfile
import data.ProfileComment

@Composable
internal fun ReplyPill(
    icon: (@Composable () -> Unit)?,
    text: String,
    onClick: () -> Unit,
    enabled: Boolean,
    count: Int? = null
) {
    TextButton(
        onClick = onClick, enabled = enabled, shape = smoothCornerShape(10.dp),
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
        modifier = Modifier.heightIn(min = 48.dp),
        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant)
    ) {
        icon?.invoke()
        if (icon != null) Spacer(Modifier.width(4.dp))
        Text(count?.toString() ?: text, style = MaterialTheme.typography.labelMedium.tacticalTabular(),
            modifier = if (count == null) Modifier else Modifier.clearAndSetSemantics { contentDescription = text })
    }
}

@Composable
internal fun CommentItemSkeleton() {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = smoothCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ShimmerBox(Modifier.size(38.dp), shape = CircleShape)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    ShimmerBox(Modifier.width(92.dp).height(14.dp))
                    ShimmerBox(Modifier.width(56.dp).height(11.dp))
                }
            }
            ShimmerBox(Modifier.fillMaxWidth(0.92f).height(14.dp))
            ShimmerBox(Modifier.fillMaxWidth(0.68f).height(14.dp))
            ShimmerBox(Modifier.width(84.dp).height(24.dp), shape = AppShapes.chip)
        }
    }
}

@Composable
internal fun CommentItem(
    comment: ProfileComment,
    social: CommunityState? = null,
    viewer: CommunityState? = social,
    isPinned: Boolean = false,
    isRootThread: Boolean = false,
    isThreadReply: Boolean = false,
    focused: Boolean = false,
    canDelete: Boolean,
    onDelete: () -> Unit,
    onAuthor: () -> Unit,
    onCardClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    action: (@Composable () -> Unit)? = null
) {
    if (viewer != null && !comment.deleted && viewer.blocked(comment.authorWikiUserId)) {
        BlockedComment(viewer, checkNotNull(comment.authorWikiUserId))
        return
    }
    if (comment.deleted) {
        // 已删除留言收成紧凑提示条，避免在长讨论中占一整张大卡片
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = AppShapes.chip,
            color = MaterialTheme.colorScheme.surfaceContainerLow
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    Icons.Outlined.DeleteOutline,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    stringResource(R.string.core_ui_removed),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    boardRelativeTime(comment.createdAt),
                    style = MaterialTheme.typography.labelSmall.tacticalTabular(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        return
    }

    val authorClickable = !comment.isGuest
    val containerColor = when {
        isPinned -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.24f)
        isRootThread -> MaterialTheme.colorScheme.surfaceContainer
        isThreadReply -> MaterialTheme.colorScheme.surfaceContainerLow
        else -> MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val border = when {
        isPinned -> BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.28f))
        isRootThread -> BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
        else -> null
    }
    val shape = if (social != null) AppShapes.card else smoothCornerShape(16.dp)

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .let { mod ->
                if (onCardClick != null || onLongClick != null) {
                    mod.combinedClickable(
                        onClick = onCardClick ?: {},
                        onLongClick = onLongClick
                    )
                } else mod
            },
        shape = shape,
        color = when {
            focused -> MaterialTheme.colorScheme.secondaryContainer
            social != null -> MaterialTheme.colorScheme.surfaceContainerLow
            else -> containerColor
        },
        border = if (social != null) null else border
    ) {
        Column(
            Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                CustomProfileAvatar(
                    CustomUserProfile(
                        comment.authorBid,
                        customName = comment.authorName,
                        avatarUrl = comment.authorAvatarUrl
                    ),
                    comment.authorLabel(),
                    Modifier
                        .size(38.dp)
                        .clickable(enabled = authorClickable, onClick = onAuthor)
                )
                Column(
                    Modifier
                        .weight(1f)
                        .clickable(enabled = authorClickable, onClick = onAuthor)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            comment.authorLabel(),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (comment.pinnedAt != null) {
                            Surface(
                                shape = AppShapes.chip,
                                color = MaterialTheme.colorScheme.primaryContainer
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Icon(
                                        Icons.Outlined.PushPin,
                                        contentDescription = stringResource(R.string.core_ui_pinned),
                                        modifier = Modifier.size(11.dp),
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                    Text(
                                        stringResource(R.string.core_ui_pinned),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                }
                            }
                        }
                    }
                    Text(
                        boardRelativeTime(comment.createdAt),
                        style = MaterialTheme.typography.labelSmall.tacticalTabular(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (social?.owner != null) {
                    CommunityMenu(social, comment, onDelete.takeIf { canDelete })
                } else if (canDelete) {
                    IconButton(onClick = onDelete, modifier = Modifier.size(48.dp)) {
                        Icon(
                            Icons.Outlined.Delete,
                            contentDescription = if (comment.rootId == null) stringResource(R.string.core_ui_delete_comment) else stringResource(R.string.core_ui_delete_response),
                            modifier = Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            comment.title?.let { Text(it,style = MaterialTheme.typography.titleMedium,fontWeight = FontWeight.Bold) }
            if (comment.replyToId != null && !comment.replyToName.isNullOrBlank() && viewer?.blocked(comment.replyToWikiId) != true) {
                Surface(
                    shape = AppShapes.chip,
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                ) {
                    Text(
                        comment.replyLabel(),
                        style = MaterialTheme.typography.labelMedium.tacticalTabular(),
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }
            comment.replyPreview?.takeUnless { viewer?.blocked(comment.replyToWikiId) == true }?.let {
                Text(it,style = MaterialTheme.typography.bodySmall,color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,overflow = TextOverflow.Ellipsis)
            }
            Text(
                comment.content,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (social != null) CommunityActions(social,comment,action)
            else if (action != null) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Start,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    action()
                }
            }
        }
    }
}
