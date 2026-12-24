package com.nekolaska.calabiyau.feature.community

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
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
        onClick = onClick, enabled = enabled, shape = AppShapes.compactCard,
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
        shape = AppShapes.card,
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
    social: CommunityState,
    isPinned: Boolean = false,
    isRootThread: Boolean = false,
    focused: Boolean = false,
    canDelete: Boolean,
    onDelete: () -> Unit,
    onAuthor: () -> Unit,
    onCardClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    action: (@Composable () -> Unit)? = null
) {
    if (!comment.deleted && social.blocked(comment.authorWikiUserId)) {
        BlockedComment(social, checkNotNull(comment.authorWikiUserId))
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

    val shape = AppShapes.card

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
        border = if (isPinned) BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)) else null,
        color = when {
            focused -> MaterialTheme.colorScheme.secondaryContainer
            isPinned || isRootThread -> MaterialTheme.colorScheme.surfaceContainer
            else -> MaterialTheme.colorScheme.surfaceContainerLow
        }
    ) {
        Column(
            Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(
                    modifier = Modifier.weight(1f).then(if (comment.isGuest) Modifier else Modifier.clickable(onClick = onAuthor)),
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
                        Modifier.size(38.dp).clearAndSetSemantics {}
                    )
                    Column(
                        Modifier.weight(1f)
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
                                            contentDescription = null,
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
                }
                if (social.owner != null) {
                    CommunityMenu(social, comment, onDelete.takeIf { canDelete })
                }
            }
            comment.title?.let { Text(it,style = MaterialTheme.typography.titleMedium,fontWeight = FontWeight.Bold) }
            if (comment.replyToId != null && !social.blocked(comment.replyToWikiId) &&
                (!comment.replyToName.isNullOrBlank() || comment.replyPreview != null)
            ) {
                Surface(
                    shape = AppShapes.compactCard,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh
                ) {
                    Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (!comment.replyToName.isNullOrBlank()) {
                            Text(comment.replyLabel(), style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        comment.replyPreview?.let {
                            Text(it, style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
            Text(
                comment.content,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            CommunityActions(social, comment, action)
        }
    }
}
