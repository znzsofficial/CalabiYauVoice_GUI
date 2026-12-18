package com.nekolaska.calabiyau.feature.wiki.tips

import androidx.compose.ui.platform.LocalResources
import com.nekolaska.calabiyau.R
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.FormatQuote
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nekolaska.calabiyau.core.ui.AppShapes
import com.nekolaska.calabiyau.core.ui.AppSpacing
import com.nekolaska.calabiyau.core.ui.ShimmerBox
import com.nekolaska.calabiyau.core.ui.SkeletonTextLine
import com.nekolaska.calabiyau.core.ui.catalogKeys
import com.nekolaska.calabiyau.core.ui.tacticalTabular

@Composable
internal fun QuoteReaderList(
    modifier: Modifier = Modifier,
    loadingDescription: String? = null,
    content: LazyListScope.() -> Unit
) {
    LazyColumn(
        modifier = modifier.fillMaxSize().semantics {
            if (loadingDescription != null) contentDescription = loadingDescription
        },
        contentPadding = PaddingValues(start = AppSpacing.screen, end = AppSpacing.screen, top = 10.dp, bottom = 34.dp),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.large),
        userScrollEnabled = loadingDescription == null,
        content = content
    )
}

@Composable
internal fun RandomQuoteCard(
    title: String,
    quote: String? = null,
    refreshLabel: String = LocalResources.current.getString(R.string.extras_another_tip),
    onRefresh: () -> Unit = {},
    onCopy: () -> Unit = {}
) {
    val strings = LocalResources.current
    val colors = MaterialTheme.colorScheme
    val style = MaterialTheme.typography.titleMedium
    val density = LocalDensity.current
    val lineHeight = with(density) { style.lineHeight.toDp() }
    Surface(shape = AppShapes.card, color = colors.primaryContainer, contentColor = colors.onPrimaryContainer) {
        Column(Modifier.fillMaxWidth().padding(AppSpacing.xLarge), verticalArrangement = Arrangement.spacedBy(AppSpacing.medium)) {
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                // Keep both 48dp actions together. The decorative icon yields before the title wraps.
                val showIcon = maxWidth >= 160.dp + 108.dp * density.fontScale
                FlowRow(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    itemVerticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppSpacing.large)) {
                        if (showIcon) {
                            if (quote == null) ShimmerBox(Modifier.size(40.dp), AppShapes.sectionIcon)
                            else Surface(shape = AppShapes.sectionIcon, color = colors.primary, contentColor = colors.onPrimary) {
                                Icon(Icons.Outlined.FormatQuote, null, Modifier.padding(8.dp).size(24.dp))
                            }
                        }
                        if (quote == null) {
                            ShimmerBox(Modifier.width(96.dp * density.fontScale).height(lineHeight))
                        } else {
                            Text(title, style = style, fontWeight = FontWeight.Bold)
                        }
                    }
                    Row {
                        if (quote == null) {
                            repeat(2) { ShimmerBox(Modifier.padding(4.dp).size(40.dp), AppShapes.capsule) }
                        } else {
                            val buttonColors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = colors.surface.copy(alpha = 0.72f), contentColor = colors.onSurface
                            )
                            FilledTonalIconButton(onClick = onCopy, colors = buttonColors) {
                                Icon(Icons.Outlined.ContentCopy, contentDescription = strings.getString(R.string.extras_copy))
                            }
                            FilledTonalIconButton(onClick = onRefresh, colors = buttonColors) {
                                Icon(Icons.Outlined.Refresh, contentDescription = refreshLabel)
                            }
                        }
                    }
                }
            }
            if (quote == null) {
                ShimmerBox(Modifier.fillMaxWidth().height(lineHeight * 2 + 28.dp), AppShapes.compactCard)
            } else {
                Text(
                    quote, style = style, fontWeight = FontWeight.Bold, color = colors.onSurface,
                    modifier = Modifier.fillMaxWidth().background(colors.surface.copy(alpha = 0.58f), AppShapes.compactCard)
                        .padding(14.dp)
                )
            }
        }
    }
}

@Composable
internal fun QuoteSectionHeader(title: String, count: Int, icon: ImageVector?) {
    val strings = LocalResources.current
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val density = LocalDensity.current
    Surface(shape = AppShapes.card, color = colors.surfaceContainerLow) {
        Row(
            Modifier.fillMaxWidth().padding(AppSpacing.xLarge),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.large)
        ) {
            if (icon == null) {
                ShimmerBox(Modifier.size(48.dp), AppShapes.compactCard)
                Column(Modifier.weight(1f)) {
                    SkeletonTextLine(widthFraction = 0.65f, height = with(density) { type.titleLarge.lineHeight.toDp() })
                    SkeletonTextLine(widthFraction = 0.4f, height = with(density) { type.bodySmall.lineHeight.toDp() })
                }
            } else {
                Surface(shape = AppShapes.compactCard, color = colors.primaryContainer, contentColor = colors.onPrimaryContainer) {
                    Icon(icon, null, Modifier.padding(12.dp).size(24.dp))
                }
                Column(Modifier.weight(1f)) {
                    Text(title, style = type.titleLarge, fontWeight = FontWeight.Bold)
                    Text(strings.getString(R.string.extras_lines, count), style = type.bodySmall.tacticalTabular(), color = colors.onSurfaceVariant)
                }
            }
        }
    }
}

internal fun LazyListScope.quoteLines(key: String, lines: List<String>, onCopy: ((String) -> Unit)? = null) {
    val keys = catalogKeys(lines) { it }
    items(lines.size, key = { "line:$key:${keys[it]}" }) { index ->
        QuoteLine(lines[index], bullet = onCopy != null, onCopy = onCopy)
    }
}

@Composable
internal fun QuoteLine(text: String? = null, bullet: Boolean = true, onCopy: ((String) -> Unit)? = null) {
    val strings = LocalResources.current
    val style = MaterialTheme.typography.bodyMedium
    val lineHeight = with(LocalDensity.current) { style.lineHeight.toDp() }
    val copy = if (text != null && onCopy != null) Modifier.combinedClickable(
        onClick = {}, onLongClickLabel = strings.getString(R.string.extras_copy), onLongClick = { onCopy(text) }
    ) else Modifier
    Row(Modifier.fillMaxWidth().then(copy), horizontalArrangement = Arrangement.spacedBy(AppSpacing.medium)) {
        if (bullet) {
            Box(Modifier.height(lineHeight), contentAlignment = Alignment.Center) {
                if (text == null) ShimmerBox(Modifier.size(5.dp), CircleShape)
                else Spacer(Modifier.size(5.dp).background(MaterialTheme.colorScheme.primary, CircleShape))
            }
        }
        if (text == null) {
            Column(Modifier.weight(1f)) {
                SkeletonTextLine(widthFraction = 0.95f, height = lineHeight)
                SkeletonTextLine(widthFraction = 0.6f, height = lineHeight)
            }
        } else {
            Text(text, Modifier.weight(1f), style = style, color = MaterialTheme.colorScheme.onSurface)
        }
    }
}
