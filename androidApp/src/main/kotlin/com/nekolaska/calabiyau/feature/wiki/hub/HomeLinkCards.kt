package com.nekolaska.calabiyau.feature.wiki.hub

import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.AccountTree
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.Campaign
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.GpsFixed
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Style
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.core.ui.AccentDot
import com.nekolaska.calabiyau.core.ui.AppShapes
import com.nekolaska.calabiyau.core.ui.AppSpacing
import com.nekolaska.calabiyau.core.ui.expressivePressScale
import com.nekolaska.calabiyau.core.ui.smoothCornerShape

// ────────────────────────────────────────────
//  柔光画册基础原子与视觉层级
// ────────────────────────────────────────────

private enum class HubBadgeTone { Primary, Secondary, Tertiary, Neutral }

@Composable
private fun HubBadgeTone.resolveColors(alpha: Float = 0.74f): Pair<Color, Color> {
    val scheme = MaterialTheme.colorScheme
    return when (this) {
        HubBadgeTone.Primary -> scheme.primaryContainer.copy(alpha = alpha) to scheme.onPrimaryContainer
        HubBadgeTone.Secondary -> scheme.secondaryContainer.copy(alpha = alpha) to scheme.onSecondaryContainer
        HubBadgeTone.Tertiary -> scheme.tertiaryContainer.copy(alpha = alpha) to scheme.onTertiaryContainer
        HubBadgeTone.Neutral -> scheme.surfaceContainerHigh.copy(alpha = alpha) to scheme.onSurface
    }
}

@Composable
internal fun HubIconBadge(
    icon: ImageVector,
    size: Dp = 38.dp,
    cornerRadius: Dp = 13.dp,
    iconSize: Dp = 20.dp,
    containerColor: Color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.70f),
    contentColor: Color = MaterialTheme.colorScheme.onPrimaryContainer
) {
    Surface(
        shape = smoothCornerShape(cornerRadius),
        color = containerColor,
        contentColor = contentColor,
        modifier = Modifier.size(size)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                icon,
                contentDescription = null,
                modifier = Modifier.size(iconSize)
            )
        }
    }
}

@Composable
internal fun HomeSectionTitle(title: String, modifier: Modifier = Modifier) {
    Text(
        title,
        modifier.semantics { heading() },
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold
    )
}

@Composable
internal fun HomeFloatingSectionTitle(title: String, modifier: Modifier = Modifier) {
    val hasWallpaper = LocalHasWallpaper.current
    val tone = MaterialTheme.colorScheme.surface
    val ink = MaterialTheme.colorScheme.onSurface
    val pillModifier = if (hasWallpaper) {
        val backing = remember(tone, ink) { hubReadableTint(tone, ink, 0.72f) }
        modifier
            .background(backing, AppShapes.capsule)
            .padding(horizontal = 12.dp, vertical = 4.dp)
    } else {
        modifier.padding(horizontal = 4.dp)
    }
    Row(
        modifier = pillModifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        AccentDot(MaterialTheme.colorScheme.primary)
        HomeSectionTitle(title)
    }
}

// ────────────────────────────────────────────
//  旗舰「弦溯战线」Spotlight Hero 卡
// ────────────────────────────────────────────

@Composable
internal fun ExtractionSpotlightCard(
    onClick: () -> Unit,
    backdrop: Backdrop,
) {
    val shape = AppShapes.card
    val colors = MaterialTheme.colorScheme
    val hasWallpaper = LocalHasWallpaper.current
    val material = rememberHubPanelMaterial(
        glassAlpha = 0.44f,
        tone = colors.primaryContainer,
        ink = colors.onPrimaryContainer,
        supportingInk = colors.onPrimaryContainer,
        tintPlainGlass = true
    )
    val subtitleColor = if (hasWallpaper) {
        colors.onPrimaryContainer
    } else {
        colors.onPrimaryContainer.copy(alpha = 0.82f)
    }
    val interactionSource = remember { MutableInteractionSource() }
    Surface(
        onClick = onClick,
        interactionSource = interactionSource,
        shape = shape,
        color = material.containerColor,
        contentColor = colors.onPrimaryContainer,
        modifier = Modifier
            .fillMaxWidth()
            .hubPanelGlass(backdrop, shape, material)
            .expressivePressScale(interactionSource)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(AppSpacing.screen),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.large)
        ) {
            val badgeSurface = remember(colors.surface, colors.primary, hasWallpaper) {
                if (hasWallpaper) hubReadableTint(colors.surface, colors.primary, 0.88f)
                else colors.surface.copy(alpha = 0.88f)
            }
            HubIconBadge(
                icon = Icons.Outlined.Explore,
                size = 42.dp,
                cornerRadius = 14.dp,
                iconSize = 22.dp,
                containerColor = badgeSurface,
                contentColor = colors.primary
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(stringResource(R.string.extraction), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(stringResource(R.string.extraction_hint), style = MaterialTheme.typography.bodySmall, color = subtitleColor)
            }
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                tint = subtitleColor
            )
        }
    }
}

// ────────────────────────────────────────────
//  首页分区与目录
// ────────────────────────────────────────────

private data class HomeLink(
    val title: Int,
    val subtitle: Int,
    val icon: ImageVector,
    val route: WikiRoute,
    val tone: HubBadgeTone = HubBadgeTone.Primary
)

private val dataLinks = listOf(
    HomeLink(R.string.home_balance, R.string.home_balance_hint, Icons.Outlined.BarChart, WikiRoute.BalanceData, HubBadgeTone.Primary),
    HomeLink(R.string.home_weapons, R.string.home_weapons_hint, Icons.Outlined.GpsFixed, WikiRoute.Weapons, HubBadgeTone.Secondary)
)
private val categoryLinks = listOf(
    HomeLink(R.string.home_modes, R.string.home_modes_hint, Icons.Outlined.Extension, WikiRoute.GameplayHub, HubBadgeTone.Primary),
    HomeLink(R.string.home_cosmetics, R.string.home_cosmetics_hint, Icons.Outlined.Inventory2, WikiRoute.CatalogHub, HubBadgeTone.Secondary),
    HomeLink(R.string.home_profile, R.string.home_profile_hint, Icons.Outlined.Palette, WikiRoute.DecorationHub, HubBadgeTone.Tertiary),
    HomeLink(R.string.home_more, R.string.home_more_hint, Icons.Outlined.MoreHoriz, WikiRoute.ExtensionHub, HubBadgeTone.Primary)
)
private val directLinks = listOf(
    HomeLink(R.string.home_cards, R.string.home_cards_hint, Icons.Outlined.Style, WikiRoute.BioCards, HubBadgeTone.Primary),
    HomeLink(R.string.home_events, R.string.home_events_hint, Icons.Outlined.Event, WikiRoute.Activities, HubBadgeTone.Secondary),
    HomeLink(R.string.home_news, R.string.home_news_hint, Icons.Outlined.Campaign, WikiRoute.Announcements, HubBadgeTone.Tertiary),
    HomeLink(R.string.home_directory, R.string.home_directory_hint, Icons.Outlined.AccountTree, WikiRoute.Navigation, HubBadgeTone.Neutral)
)

@Composable
internal fun HomeDataLinks(onNavigateTo: (WikiRoute) -> Unit, backdrop: Backdrop, columns: Int) =
    HomeLinkGrid(dataLinks, onNavigateTo, backdrop, columns)

@Composable
internal fun HomeDirectLinks(onNavigateTo: (WikiRoute) -> Unit, backdrop: Backdrop, columns: Int) {
    val shape = AppShapes.card
    val colors = MaterialTheme.colorScheme
    val hasWallpaper = LocalHasWallpaper.current
    val material = rememberHubPanelMaterial(glassAlpha = 0.28f)
    val tileSurfaceColor = if (hasWallpaper) {
        colors.surface.copy(alpha = 0.24f)
    } else {
        colors.surfaceContainer
    }
    Surface(
        shape = shape,
        color = material.containerColor,
        contentColor = colors.onSurface,
        modifier = Modifier
            .fillMaxWidth()
            .hubPanelGlass(backdrop, shape, material)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (columns == 1) {
                directLinks.forEach { link ->
                    CompactDirectLinkTile(link, tileSurfaceColor, { onNavigateTo(link.route) }, Modifier.fillMaxWidth())
                }
            } else {
                remember(columns) { directLinks.chunked(columns) }.forEach { row ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Max),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        row.forEach { link ->
                            CompactDirectLinkTile(
                                link = link,
                                containerColor = tileSurfaceColor,
                                onClick = { onNavigateTo(link.route) },
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                            )
                        }
                        repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun CompactDirectLinkTile(
    link: HomeLink,
    containerColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val [badgeBg, badgeFg] = link.tone.resolveColors(alpha = 0.80f)
    val interactionSource = remember { MutableInteractionSource() }
    Surface(
        onClick = onClick,
        interactionSource = interactionSource,
        shape = AppShapes.compactCard,
        color = containerColor,
        contentColor = colors.onSurface,
        modifier = modifier.expressivePressScale(interactionSource)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .padding(horizontal = 11.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            HubIconBadge(
                icon = link.icon,
                size = 34.dp,
                cornerRadius = 11.dp,
                iconSize = 18.dp,
                containerColor = badgeBg,
                contentColor = badgeFg
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(1.dp)
            ) {
                Text(
                    stringResource(link.title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    stringResource(link.subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun HomeLinkGrid(
    links: List<HomeLink>,
    onNavigateTo: (WikiRoute) -> Unit,
    backdrop: Backdrop,
    columns: Int,
) {
    HomeLinkRows(links, columns) { link, tile ->
        val [badgeBg, badgeFg] = link.tone.resolveColors(alpha = 0.72f)
        DirectEntryTile(stringResource(link.title), stringResource(link.subtitle), link.icon, { onNavigateTo(link.route) }, tile, backdrop,
            compactHorizontal = columns == 1, badgeContainerColor = badgeBg, badgeContentColor = badgeFg)
    }
}

internal fun homeLinkColumns(contentWidth: Dp, fontScale: Float) = if (contentWidth >= 308.dp * fontScale.coerceAtLeast(1f)) 2 else 1

@Composable
internal fun HomeCategoryDirectory(onNavigateTo: (WikiRoute) -> Unit, backdrop: Backdrop, columns: Int) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        HomeFloatingSectionTitle(stringResource(R.string.more_pages))
        HomeLinkRows(categoryLinks, columns) { link, tile ->
            HomeCategoryBentoCard(link, columns == 1, { onNavigateTo(link.route) }, backdrop, tile)
        }
    }
}

@Composable
private fun HomeLinkRows(links: List<HomeLink>, columns: Int, tile: @Composable (HomeLink, Modifier) -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (columns == 1) {
            links.forEach { tile(it, Modifier.fillMaxWidth()) }
        } else {
            remember(links, columns) { links.chunked(columns) }.forEach { row ->
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEach { tile(it, Modifier.weight(1f).fillMaxHeight()) }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun HomeCategoryBentoCard(
    link: HomeLink,
    useHorizontalRow: Boolean,
    onClick: () -> Unit,
    backdrop: Backdrop,
    modifier: Modifier = Modifier
) {
    val shape = AppShapes.card
    val colors = MaterialTheme.colorScheme
    val material = rememberHubPanelMaterial(glassAlpha = 0.28f)
    val [badgeBg, badgeFg] = link.tone.resolveColors(alpha = 0.78f)
    val interactionSource = remember { MutableInteractionSource() }
    Surface(
        onClick = onClick,
        interactionSource = interactionSource,
        shape = shape,
        color = material.containerColor,
        contentColor = colors.onSurface,
        modifier = modifier
            .fillMaxWidth()
            .hubPanelGlass(backdrop, shape, material)
            .expressivePressScale(interactionSource)
    ) {
        if (useHorizontalRow) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 68.dp)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                HubIconBadge(
                    icon = link.icon,
                    size = 40.dp,
                    cornerRadius = 14.dp,
                    iconSize = 21.dp,
                    containerColor = badgeBg,
                    contentColor = badgeFg
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        stringResource(link.title),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = colors.onSurface
                    )
                    Text(
                        stringResource(link.subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant
                    )
                }
                Icon(
                    Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = colors.onSurfaceVariant.copy(alpha = 0.52f)
                )
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(14.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    HubIconBadge(
                        icon = link.icon,
                        size = 40.dp,
                        cornerRadius = 14.dp,
                        iconSize = 21.dp,
                        containerColor = badgeBg,
                        contentColor = badgeFg
                    )
                    Icon(
                        Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = colors.onSurfaceVariant.copy(alpha = 0.50f)
                    )
                }
                Spacer(Modifier.height(12.dp))
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        stringResource(link.title),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = colors.onSurface
                    )
                    Text(
                        stringResource(link.subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun DirectEntryTile(
    title: String,
    subtitle: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    backdrop: Backdrop,
    compactHorizontal: Boolean = false,
    badgeContainerColor: Color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.70f),
    badgeContentColor: Color = MaterialTheme.colorScheme.onPrimaryContainer
) {
    val tileShape = AppShapes.card
    val colors = MaterialTheme.colorScheme
    val material = rememberHubPanelMaterial(glassAlpha = 0.26f)
    val interactionSource = remember { MutableInteractionSource() }
    Surface(
        onClick = onClick,
        interactionSource = interactionSource,
        shape = tileShape,
        color = material.containerColor,
        contentColor = colors.onSurface,
        modifier = modifier
            .fillMaxWidth()
            .hubPanelGlass(backdrop, tileShape, material)
            .expressivePressScale(interactionSource)
    ) {
        if (compactHorizontal) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 64.dp)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                HubIconBadge(
                    icon = icon,
                    size = 38.dp,
                    cornerRadius = 13.dp,
                    iconSize = 20.dp,
                    containerColor = badgeContainerColor,
                    contentColor = badgeContentColor
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onSurface
                    )
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant
                    )
                }
                Icon(
                    Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = colors.onSurfaceVariant.copy(alpha = 0.48f)
                )
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 14.dp, vertical = 13.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    HubIconBadge(
                        icon = icon,
                        size = 38.dp,
                        cornerRadius = 13.dp,
                        iconSize = 20.dp,
                        containerColor = badgeContainerColor,
                        contentColor = badgeContentColor
                    )
                    Icon(
                        Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = colors.onSurfaceVariant.copy(alpha = 0.48f)
                    )
                }
                Spacer(Modifier.height(10.dp))
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        title,
                        style = MaterialTheme.typography.titleSmall,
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
            }
        }
    }
}
