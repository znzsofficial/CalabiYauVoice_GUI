package com.nekolaska.calabiyau.feature.wiki.balance

import androidx.compose.ui.platform.LocalResources
import com.nekolaska.calabiyau.core.i18n.gameName
import com.nekolaska.calabiyau.R
import android.content.res.Resources
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.nekolaska.calabiyau.core.ui.ShimmerBox
import com.nekolaska.calabiyau.core.ui.TacticalBadge
import com.nekolaska.calabiyau.core.ui.TacticalCard
import com.nekolaska.calabiyau.core.ui.TacticalSpecTile
import com.nekolaska.calabiyau.core.ui.TacticalSpecTileFrame
import com.nekolaska.calabiyau.core.ui.TacticalStyle
import com.nekolaska.calabiyau.core.ui.tacticalTabular
import com.nekolaska.calabiyau.feature.wiki.balance.model.BalanceMetric
import com.nekolaska.calabiyau.feature.wiki.balance.model.CharacterMeta
import com.nekolaska.calabiyau.feature.wiki.balance.model.HeroBalanceData

private val rankedMetrics = listOf(BalanceMetric.SELECT_RATE, BalanceMetric.KD, BalanceMetric.DAMAGE, BalanceMetric.SCORE)

/** Mobile-first reading order: identity + win rate, followed by four labelled tactical metric tiles. */
@Composable
internal fun BalanceHeroCard(
    modifier: Modifier = Modifier,
    rank: Int,
    hero: HeroBalanceData,
    compareHero: HeroBalanceData?,
    meta: CharacterMeta?,
    positionName: String,
    highlightField: BalanceMetric,
    seasonCode: String,
    compareSeasonCode: String?
) {
    val strings = LocalResources.current
    fun baselineValue(metric: BalanceMetric): Double? =
        compareSeasonCode?.let { compareHero?.valueFor(metric, it) }

    val hasCompare = compareSeasonCode != null
    val topRank = rank <= 3
    BalanceHeroCardLayout(
        modifier = modifier.semantics { isTraversalGroup = true },
        topRank = topRank,
        hasComparison = hasCompare,
        identity = { HeroIdentity(rank, hero, meta, positionName, topRank, it) },
        primary = { alignment ->
            BalancePrimaryMetric(
                field = BalanceMetric.WIN_RATE,
                current = hero.valueFor(BalanceMetric.WIN_RATE, seasonCode),
                baseline = baselineValue(BalanceMetric.WIN_RATE),
                hasCompare = hasCompare,
                isHighlight = highlightField == BalanceMetric.WIN_RATE,
                alignment = alignment
            )
        }
    ) { metric, tileModifier ->
        val current = hero.valueFor(metric, seasonCode)
        val previous = baselineValue(metric)
        val difference = metric.difference(current, previous).localizedDelta(strings)
        val value = metric.format(current)
        val baseline = metric.format(previous).takeIf { hasCompare }
        val highlighted = highlightField == metric
        TacticalSpecTile(
            modifier = tileModifier.clearAndSetSemantics {
                contentDescription = balanceMetricReading(strings, metric, value, baseline, difference)
            },
            label = metric.displayName(strings),
            value = value,
            highlighted = highlighted,
            tabular = true,
            supportingText = baseline?.let { strings.getString(R.string.page_vs, it) },
            deltaText = difference?.replace(" pp", "\u00A0pp"),
            deltaColor = balanceDeltaColor(difference, highlightedTile = highlighted)
        )
    }
}

@Composable
private fun BalanceHeroCardLayout(
    topRank: Boolean,
    hasComparison: Boolean,
    modifier: Modifier = Modifier,
    identity: @Composable (Modifier) -> Unit,
    primary: @Composable (Alignment.Horizontal) -> Unit,
    metricTile: @Composable (BalanceMetric, Modifier) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    TacticalCard(
        modifier = modifier.fillMaxWidth(),
        compact = true,
        highlighted = topRank,
        accentColor = colors.primary.takeIf { topRank }
    ) {
        BoxWithConstraints(Modifier.padding(14.dp)) {
            val fontScale = LocalDensity.current.fontScale
            val compact = maxWidth < (280 * fontScale).dp
            val tileGap = 6.dp
            // Leave space for “对比 100.00%” and signed percentage points at large font sizes.
            val tileTextWidth = if (hasComparison) 72.dp else 50.dp
            val tileWidth = 20.dp + tileTextWidth * fontScale
            val tileColumns = when {
                !compact && maxWidth >= tileWidth * 4 + tileGap * 3 -> 4
                maxWidth >= tileWidth * 2 + tileGap -> 2
                else -> 1
            }
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (compact) {
                    identity(Modifier)
                    primary(Alignment.Start)
                } else {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        identity(Modifier.weight(1f))
                        primary(Alignment.End)
                    }
                }

                HorizontalDivider(color = TacticalStyle.dividerColor())

                rankedMetrics.chunked(tileColumns).forEach { row ->
                    Row(
                        Modifier.fillMaxWidth().height(IntrinsicSize.Max),
                        horizontalArrangement = Arrangement.spacedBy(tileGap)
                    ) {
                        row.forEach { metric ->
                            metricTile(metric, Modifier.weight(1f).fillMaxHeight())
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun BalanceHeroCardSkeleton(topRank: Boolean, hasComparison: Boolean, highlightField: BalanceMetric) {
    val type = MaterialTheme.typography
    val badgeHeight = with(LocalDensity.current) { type.labelSmall.lineHeight.toDp() } + 6.dp
    BalanceHeroCardLayout(
        topRank = topRank,
        hasComparison = hasComparison,
        identity = { modifier ->
            HeroIdentityLayout(
                modifier,
                portrait = { ShimmerBox(Modifier.size(48.dp), shape = TacticalStyle.iconFrameShape) }
            ) {
                BalanceSkeletonLabel(68.dp, type.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    ShimmerBox(Modifier.width(34.dp).height(badgeHeight), shape = TacticalStyle.badgeShape)
                    ShimmerBox(Modifier.width(50.dp).height(badgeHeight), shape = TacticalStyle.badgeShape)
                }
            }
        },
        primary = { alignment ->
            Column(horizontalAlignment = alignment, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                BalanceSkeletonLabel(24.dp, type.labelSmall)
                BalanceSkeletonLabel(76.dp, type.headlineSmall)
                if (hasComparison) {
                    BalancePrimaryComparisonRow(alignment) {
                        BalanceSkeletonLabel(63.dp, type.labelSmall)
                        BalanceSkeletonLabel(45.dp, type.labelSmall)
                    }
                }
            }
        }
    ) { metric, modifier ->
        TacticalSpecTileFrame(modifier, highlightField == metric) {
            BalanceSkeletonLabel(32.dp, type.labelSmall)
            BalanceSkeletonLabel(if (metric == BalanceMetric.KD) 28.dp else 44.dp, type.titleSmall)
            if (hasComparison) {
                BalanceSkeletonLabel(64.dp, type.labelSmall)
                BalanceSkeletonLabel(44.dp, type.labelSmall)
            }
        }
    }
}

/** Match the text slot's height with a decorative bar; there is no placeholder text node. */
@Composable
internal fun BalanceSkeletonLabel(width: Dp, style: TextStyle, modifier: Modifier = Modifier) {
    val density = LocalDensity.current
    ShimmerBox(
        modifier.width(width * density.fontScale).height(with(density) { style.lineHeight.toDp() }).padding(vertical = 3.dp),
        shape = TacticalStyle.pillShape
    )
}

@Composable
private fun HeroIdentity(
    rank: Int,
    hero: HeroBalanceData,
    meta: CharacterMeta?,
    positionName: String,
    topRank: Boolean,
    modifier: Modifier = Modifier
) {
    val strings = LocalResources.current
    val colors = MaterialTheme.colorScheme
    val frameShape = TacticalStyle.iconFrameShape
    val frameBorder = BorderStroke(
        1.dp,
        if (topRank) colors.primary.copy(alpha = 0.45f) else colors.outlineVariant.copy(alpha = 0.50f)
    )
    HeroIdentityLayout(modifier, portrait = {
        Box(
            Modifier
                .size(48.dp)
                .clip(frameShape)
                .background(colors.surfaceContainerHigh)
                .border(frameBorder, frameShape),
            contentAlignment = Alignment.Center
        ) {
            // Always visible under Coil while a portrait loads or if its CDN fails.
            Text(
                gameName(hero.heroName).take(1),
                modifier = Modifier.clearAndSetSemantics {},
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = colors.onSurfaceVariant
            )
            if (!meta?.imageUrl.isNullOrBlank()) {
                AsyncImage(
                    model = meta.imageUrl,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )
            }
        }
    }) {
        Text(
            gameName(meta?.name ?: hero.heroName),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            TacticalBadge(
                text = "#$rank",
                modifier = Modifier.clearAndSetSemantics { contentDescription = strings.getString(R.string.page_rank_num, rank) },
                highlighted = topRank,
                tabular = true
            )
            TacticalBadge(text = gameName(positionName).ifBlank { strings.getString(R.string.page_agent) })
        }
    }
}

@Composable
private fun HeroIdentityLayout(
    modifier: Modifier,
    portrait: @Composable () -> Unit,
    labels: @Composable ColumnScope.() -> Unit
) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        portrait()
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp), content = labels)
    }
}

@Composable
private fun BalancePrimaryMetric(
    field: BalanceMetric,
    current: Double?,
    baseline: Double?,
    hasCompare: Boolean,
    isHighlight: Boolean,
    alignment: Alignment.Horizontal
) {
    val strings = LocalResources.current
    val colors = MaterialTheme.colorScheme
    val difference = field.difference(current, baseline).localizedDelta(strings)
    val value = field.format(current)
    val compareValue = field.format(baseline).takeIf { hasCompare }
    Column(
        Modifier.clearAndSetSemantics { contentDescription = balanceMetricReading(strings, field, value, compareValue, difference) },
        horizontalAlignment = alignment,
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Text(
            field.displayName(strings),
            style = MaterialTheme.typography.labelSmall,
            color = if (isHighlight) colors.primary else colors.onSurfaceVariant,
            fontWeight = if (isHighlight) FontWeight.SemiBold else FontWeight.Normal
        )
        Text(
            value,
            style = MaterialTheme.typography.headlineSmall.tacticalTabular(),
            fontWeight = FontWeight.Bold,
            color = if (isHighlight) colors.primary else colors.onSurface
        )
        if (compareValue != null) {
            BalancePrimaryComparisonRow(alignment) {
                Text(
                    strings.getString(R.string.page_vs, compareValue),
                    style = MaterialTheme.typography.labelSmall.tacticalTabular(),
                    color = colors.onSurfaceVariant
                )
                if (difference != null) {
                    Text(
                        difference.replace(" pp", "\u00A0pp"),
                        style = MaterialTheme.typography.labelSmall.tacticalTabular(),
                        fontWeight = FontWeight.SemiBold,
                        color = balanceDeltaColor(difference)
                    )
                }
            }
        }
    }
}

@Composable
private fun BalancePrimaryComparisonRow(alignment: Alignment.Horizontal, content: @Composable () -> Unit) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp, alignment),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) { content() }
}

private fun balanceMetricReading(strings: Resources, metric: BalanceMetric, value: String, baseline: String?, difference: String?): String = buildString {
    append(strings.getString(R.string.page_rank_read, metric.displayName(strings), value.asBalanceReading(strings)))
    if (baseline != null) append(strings.getString(R.string.page_previous_read, baseline.asBalanceReading(strings)))
    if (difference != null) append(strings.getString(R.string.page_delta_read, difference.asBalanceReading(strings)))
}

internal fun String?.localizedDelta(strings: Resources): String? =
    if (this == "持平") strings.getString(R.string.page_unchanged) else this

internal fun String.asBalanceReading(strings: Resources): String = if (this == "—") strings.getString(R.string.page_missing) else replace(" pp", strings.getString(R.string.page_points))

@Composable
internal fun balanceDeltaColor(difference: String?, highlightedTile: Boolean = false): Color {
    val colors = MaterialTheme.colorScheme
    val neutral = if (highlightedTile) colors.onPrimaryContainer else colors.onSurfaceVariant
    val tint = when (difference?.firstOrNull()) {
        '+' -> colors.tertiary
        '−' -> colors.error
        else -> return neutral
    }
    if (!highlightedTile) return tint
    val fill = colors.primaryContainer.luminance()
    val ink = tint.luminance()
    val contrast = (maxOf(fill, ink) + 0.05f) / (minOf(fill, ink) + 0.05f)
    return if (contrast >= 4.5f) tint else neutral
}
