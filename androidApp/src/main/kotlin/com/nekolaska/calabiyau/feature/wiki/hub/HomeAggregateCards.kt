package com.nekolaska.calabiyau.feature.wiki.hub

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.core.ui.AppShapes
import com.nekolaska.calabiyau.core.ui.smoothCornerShape
import util.wikiPathEncode

// ────────────────────────────────────────────
//  通用内容块卡片（标题 + FlowRow 胶囊入口）
// ────────────────────────────────────────────

private const val WIKI_BASE = "https://wiki.biligame.com/klbq/"

@Composable
internal fun ContentBlockCard(
    title: String,
    icon: ImageVector,
    items: List<Pair<String, String>>,  // displayName to pageName
    onOpenWikiUrl: (String) -> Unit,
    nativePages: Map<String, () -> Unit> = emptyMap(),  // displayName → 原生导航
    backdrop: Backdrop
) {
    var expanded by rememberSaveable(title) { mutableStateOf(true) }
    val expandedDescription = stringResource(if (expanded) R.string.csv_expanded else R.string.csv_collapsed)
    val blockCardShape = AppShapes.card
    val clickableShape = smoothCornerShape(14.dp)
    val colors = MaterialTheme.colorScheme
    val material = rememberHubPanelMaterial(0.30f)
    Surface(
        shape = blockCardShape,
        color = material.containerColor,
        contentColor = colors.onSurface,
        modifier = Modifier
            .fillMaxWidth()
            .hubPanelGlass(backdrop, blockCardShape, material)
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(clickableShape)
                    .clickable(role = Role.Button, onClickLabel = if (expanded) stringResource(R.string.page_collapse) else stringResource(R.string.hub_expand)) {
                        expanded = !expanded
                    }
                    .semantics {
                        heading()
                        stateDescription = expandedDescription
                    }
                    .heightIn(min = 48.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                HubIconBadge(
                    icon = icon,
                    size = 40.dp,
                    cornerRadius = 14.dp,
                    iconSize = 21.dp,
                    containerColor = colors.primaryContainer.copy(alpha = 0.74f),
                    contentColor = colors.onPrimaryContainer
                )
                Spacer(Modifier.width(12.dp))
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        stringResource(R.string.hub_entry_count, items.size),
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant
                    )
                }
                Surface(
                    shape = CircleShape,
                    color = colors.surfaceContainerHigh.copy(alpha = 0.72f),
                    contentColor = colors.onSurfaceVariant,
                    modifier = Modifier.size(32.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            // 预计算 URL，避免每次重组都调用 URLEncoder
            val resolvedUrls = remember(items) {
                items.map { [display, page] ->
                    display to if (page.startsWith("http")) page
                    else "$WIKI_BASE${page.wikiPathEncode()}"
                }
            }

            AnimatedVisibility(
                visible = expanded,
                enter = fadeIn(tween(220)) + expandVertically(tween(250, easing = FastOutSlowInEasing)),
                exit = fadeOut(tween(180)) + shrinkVertically(tween(220, easing = FastOutSlowInEasing))
            ) {
                FlowRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    resolvedUrls.forEach { [display, url] ->
                        val nativeAction = nativePages[display]
                        FilledTonalButton(
                            onClick = nativeAction ?: { onOpenWikiUrl(url) },
                            shape = AppShapes.capsule,
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = colors.secondaryContainer.copy(alpha = 0.84f),
                                contentColor = colors.onSecondaryContainer
                            ),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 9.dp)
                        ) {
                            Text(
                                display,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Medium,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            }
        }
    }
}

// ────────────────────────────────────────────
//  动作卡片（聚合二级页直达入口）
// ────────────────────────────────────────────

@Composable
internal fun ActionCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    onClick: () -> Unit,
    backdrop: Backdrop
) {
    val actionCardShape = AppShapes.card
    val colors = MaterialTheme.colorScheme
    val material = rememberHubPanelMaterial(0.26f)
    Surface(
        onClick = onClick,
        shape = actionCardShape,
        color = material.containerColor,
        contentColor = colors.onSurface,
        modifier = Modifier
            .fillMaxWidth()
            .hubPanelGlass(backdrop, actionCardShape, material)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 15.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            HubIconBadge(
                icon = icon,
                size = 42.dp,
                cornerRadius = 14.dp,
                iconSize = 22.dp,
                containerColor = colors.primaryContainer.copy(alpha = 0.74f),
                contentColor = colors.onPrimaryContainer
            )
            Spacer(Modifier.width(14.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onSurface
                )
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(8.dp))
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                tint = colors.onSurfaceVariant.copy(alpha = 0.56f)
            )
        }
    }
}
