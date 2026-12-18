package com.nekolaska.calabiyau.feature.wiki.extraction

import com.nekolaska.calabiyau.core.ui.wikiDiagnostic
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalResources
import com.nekolaska.calabiyau.R
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nekolaska.calabiyau.core.ui.LoadState
import com.nekolaska.calabiyau.core.ui.OfflineBanner
import com.nekolaska.calabiyau.core.ui.ShimmerBox
import com.nekolaska.calabiyau.core.ui.SkeletonTextLine
import com.nekolaska.calabiyau.core.ui.TacticalCard
import com.nekolaska.calabiyau.core.ui.TacticalEmptyResults
import com.nekolaska.calabiyau.core.ui.TacticalFilterChip
import com.nekolaska.calabiyau.core.ui.TacticalStyle
import com.nekolaska.calabiyau.core.ui.WikiListGroupError
import com.nekolaska.calabiyau.core.ui.isWikiListPending
import com.nekolaska.calabiyau.core.ui.tacticalTabular
import com.nekolaska.calabiyau.feature.wiki.extraction.model.DropRate
import com.nekolaska.calabiyau.feature.wiki.extraction.model.DropRateSelection

internal fun LazyListScope.dropRateItems(
    state: LoadState<List<DropRate>>, selection: DropRateSelection, showAll: Boolean,
    onRefresh: (() -> Unit)?, qualityLabel: String, unresolvedQuality: Boolean = false, onShowAll: (Boolean) -> Unit
) {
    val pending = state.isWikiListPending
    item("rate-info") {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(R.string.combat_chance_per_draw_shown_to_three_decimal),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            val error = state.error.takeUnless { pending }
            val usingOfflineData = state.isOffline && !state.isShowingCachedPrefetch
            if (usingOfflineData) OfflineBanner(ageMs = state.cacheAgeMs)
            when {
                onRefresh != null && error != null -> WikiListGroupError(
                    message = error.wikiDiagnostic(LocalResources.current),
                    loading = false,
                    title = if (selection.rows.isEmpty()) stringResource(R.string.combat_per_draw_chances_unavailable) else LocalResources.current.extractionRefreshError(error.kind),
                    modifier = Modifier,
                    retryLabel = stringResource(R.string.combat_retry_per_draw_chances),
                    tactical = true,
                    onRetry = { if (state.error === error) onRefresh() }
                )
                onRefresh == null && error != null && state.data.isEmpty() -> {
                    Text(stringResource(R.string.combat_no_per_draw_chances_in_the_legacy), style = MaterialTheme.typography.bodyMedium)
                }
                onRefresh != null && usingOfflineData && !pending -> {
                    TextButton(onClick = { if (state.isOffline && !state.isWikiListPending) onRefresh() },
                        modifier = Modifier.heightIn(min = 48.dp),
                        shape = TacticalStyle.tileShape) { Text(stringResource(R.string.combat_refresh_chances)) }
                }
            }
            if (selection.total > 0) {
                val summary = when {
                    selection.allBelowThreshold && !showAll -> stringResource(R.string.combat_all_below_0_005_showing_the_first, selection.rows.size)
                    selection.rows.size < selection.total -> stringResource(R.string.combat_source_records_rates_below_0_005_hidden, selection.rows.size)
                    else -> stringResource(R.string.combat_source_records, selection.total)
                }
                val canToggleAll = showAll || selection.rows.size < selection.total
                FlowRow(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    itemVerticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        summary,
                        modifier = Modifier.then(if (canToggleAll) Modifier.padding(end = 8.dp) else Modifier),
                        style = MaterialTheme.typography.labelMedium.tacticalTabular(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (canToggleAll) {
                        TacticalFilterChip(
                            label = stringResource(R.string.combat_show_all_alt, selection.total),
                            selected = showAll,
                            onClick = { onShowAll(!showAll) }
                        )
                    }
                }
                if (selection.rows.any { it.rate.percent.signum() == 0 }) {
                    Text(stringResource(R.string.combat_the_wiki_may_round_small_rates_to),
                        style = MaterialTheme.typography.bodySmall.tacticalTabular(), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else if (!pending && error == null) {
                TacticalEmptyResults(when {
                    unresolvedQuality && state.data.isNotEmpty() -> stringResource(R.string.combat_cannot_verify_per_draw_chances_for_this)
                    state.isOffline -> stringResource(R.string.combat_no_cached_per_draw_chances_for_this)
                    else -> stringResource(R.string.combat_the_wiki_lists_no_per_draw_chances)
                })
            }
        }
    }
    if (pending && selection.rows.isEmpty()) item("rate-skeleton") {
        DropRateLoadingSkeleton()
    }
    items(selection.rows, key = { "rate:${it.key}" }, contentType = { "drop-rate" }) { (_, rate) ->
        val colors = MaterialTheme.colorScheme
        DropRateCard(Modifier.dropItemMotion(this).semantics(mergeDescendants = true) {}) {
            DropRateReadout(
                source = {
                    Text(rate.source, style = MaterialTheme.typography.titleMedium.tacticalTabular(),
                        fontWeight = FontWeight.SemiBold)
                },
                percent = {
                    Text(rate.displayPercent, style = MaterialTheme.typography.titleMedium.tacticalTabular(),
                        fontWeight = FontWeight.SemiBold, color = colors.primary, softWrap = false)
                }
            )
            val grade = qualityLabel.takeIf { rate.quality != null && it.isNotBlank() } ?: stringResource(R.string.combat_unknown_rarity)
            val texts = LocalResources.current
            Text(listOfNotNull(rate.type, rate.pool, grade, rate.exclusiveLabel).joinToString(texts.getString(R.string.extraction_separator)) { texts.extractionLabel(it) },
                style = MaterialTheme.typography.bodySmall.tacticalTabular(), color = colors.onSurfaceVariant)
        }
    }
}

@Composable
private fun DropRateCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    TacticalCard(modifier, compact = true) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp), content = content)
    }
}

@Composable
private fun DropRateLoadingSkeleton() = com.nekolaska.calabiyau.core.ui.ShimmerGroup {
    val density = LocalDensity.current
    val fontScale = density.fontScale.coerceAtLeast(1f)
    val labelHeight = with(density) { MaterialTheme.typography.labelMedium.lineHeight.toDp() }
    Column(verticalArrangement = Arrangement.spacedBy(dropResultGap)) {
        FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(4.dp),
            itemVerticalAlignment = Alignment.CenterVertically
        ) {
            ShimmerBox(Modifier.width(136.dp * fontScale).height(labelHeight))
            Box(Modifier.heightIn(min = 48.dp), contentAlignment = Alignment.Center) {
                ShimmerBox(
                    Modifier.width(96.dp * fontScale).height(maxOf(32.dp, labelHeight + 12.dp)),
                    TacticalStyle.badgeShape
                )
            }
        }
        DropLoadingRows(stringResource(R.string.combat_loading_per_draw_chances)) { DropRateCardSkeleton() }
    }
}

@Composable
private fun DropRateCardSkeleton() {
    val typography = MaterialTheme.typography
    val titleHeight = with(LocalDensity.current) { typography.titleMedium.lineHeight.toDp() }
    val bodyHeight = with(LocalDensity.current) { typography.bodySmall.lineHeight.toDp() }
    DropRateCard {
        DropRateReadout(
            source = { SkeletonTextLine(widthFraction = 0.55f, height = titleHeight) },
            percent = { ShimmerBox(Modifier.width(58.dp).height(titleHeight)) }
        )
        SkeletonTextLine(widthFraction = 0.48f, height = bodyHeight)
    }
}

/** Measure the name at full width; the readout stays whole and trailing even on its own line. */
@Composable
private fun DropRateReadout(source: @Composable () -> Unit, percent: @Composable () -> Unit) {
    Layout(content = { source(); percent() }, modifier = Modifier.fillMaxWidth()) { measurables, constraints ->
        val childConstraints = constraints.copy(minWidth = 0, minHeight = 0)
        val name = measurables[0].measure(childConstraints)
        val readout = measurables[1].measure(childConstraints)
        val width = constraints.maxWidth
        val fits = name.width + 12.dp.roundToPx() + readout.width <= width
        val readoutTop = if (fits) (name.height - readout.height).coerceAtLeast(0) / 2 else name.height + 4.dp.roundToPx()
        val nameTop = if (fits) (readout.height - name.height).coerceAtLeast(0) / 2 else 0
        layout(width, maxOf(nameTop + name.height, readoutTop + readout.height)) {
            name.placeRelative(0, nameTop)
            readout.placeRelative(width - readout.width, readoutTop)
        }
    }
}
