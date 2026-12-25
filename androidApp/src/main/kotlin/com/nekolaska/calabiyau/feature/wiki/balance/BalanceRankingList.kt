package com.nekolaska.calabiyau.feature.wiki.balance

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.FlashOn
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SelectableDropdownMenuItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.core.ui.AppDropdownMenu
import com.nekolaska.calabiyau.core.ui.ShimmerGroup
import com.nekolaska.calabiyau.core.ui.TacticalEmptyResults
import com.nekolaska.calabiyau.core.ui.TacticalStyle
import com.nekolaska.calabiyau.core.ui.WikiListGroupError
import com.nekolaska.calabiyau.core.ui.tacticalTabular
import com.nekolaska.calabiyau.feature.wiki.balance.model.CharacterMeta
import com.nekolaska.calabiyau.feature.wiki.balance.model.HeroBalanceData
import com.nekolaska.calabiyau.feature.wiki.balance.model.PositionMeta
import data.ApiResult
import com.nekolaska.calabiyau.feature.wiki.balance.BalanceSortOrder as SortOrder
import com.nekolaska.calabiyau.feature.wiki.balance.model.BalanceMetric as SortField

@Composable
internal fun BalanceSideToggle(
    showAttackers: Boolean,
    onSideToggle: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier,
        shape = TacticalStyle.tileShape,
        color = colors.surfaceContainerLow,
        border = TacticalStyle.tileBorder()
    ) {
        Row(
            Modifier.fillMaxWidth().height(IntrinsicSize.Min).padding(1.dp).selectableGroup(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SideOption(
                attack = false, selected = !showAttackers, enabled = enabled,
                modifier = Modifier.weight(1f).fillMaxHeight(), onSelect = { onSideToggle(false) }
            )
            VerticalDivider(Modifier.fillMaxHeight(), color = TacticalStyle.dividerColor())
            SideOption(
                attack = true, selected = showAttackers, enabled = enabled,
                modifier = Modifier.weight(1f).fillMaxHeight(), onSelect = { onSideToggle(true) }
            )
        }
    }
}

@Composable
private fun SideOption(attack: Boolean, selected: Boolean, enabled: Boolean, modifier: Modifier, onSelect: () -> Unit) {
    val strings = LocalResources.current
    val colors = MaterialTheme.colorScheme
    val active = enabled && selected
    val contentColor = when {
        !enabled -> colors.onSurfaceVariant.copy(alpha = 0.48f)
        active -> colors.onPrimaryContainer
        else -> colors.onSurfaceVariant
    }
    Row(
        modifier.heightIn(min = 48.dp)
            .background(if (active) colors.primaryContainer else colors.surfaceContainerLow)
            .selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = {
                if (!selected) onSelect()
            })
            .padding(horizontal = 8.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            if (attack) Icons.Outlined.FlashOn else Icons.Outlined.Shield,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
            tint = contentColor
        )
        Text(
            if (attack) strings.getString(R.string.page_attack) else strings.getString(R.string.page_defense),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = contentColor
        )
    }
}

@Composable
internal fun SideAndSortBar(
    showAttackers: Boolean,
    sortField: SortField,
    sortOrder: SortOrder,
    scoreAvailable: Boolean,
    onSideToggle: (Boolean) -> Unit,
    onSortChange: (SortField) -> Unit,
    enabled: Boolean = true
) {
    val strings = LocalResources.current
    var sortMenuOpen by remember { mutableStateOf(false) }
    Column(
        Modifier.fillMaxWidth().padding(start = BalancePageGutter, end = BalancePageGutter, top = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        BalanceSideToggle(showAttackers, onSideToggle, modifier = Modifier.fillMaxWidth(), enabled = enabled)
        FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Box {
                OutlinedButton(
                    onClick = { sortMenuOpen = true }, modifier = Modifier.heightIn(min = 48.dp),
                    enabled = enabled, shape = TacticalStyle.tileShape,
                    border = TacticalStyle.tileBorder(), contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Text(strings.getString(R.string.page_sort, sortField.displayName(strings)), modifier = Modifier.padding(end = 4.dp))
                    Icon(Icons.Outlined.ExpandMore, contentDescription = null, modifier = Modifier.size(18.dp))
                }
                AppDropdownMenu(
                    expanded = sortMenuOpen,
                    onDismissRequest = { sortMenuOpen = false },
                    shape = TacticalStyle.tileShape,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = TacticalStyle.tileBorder()
                ) {
                    SortField.entries.forEach { field ->
                        SelectableDropdownMenuItem(
                            selected = field == sortField,
                            enabled = field != SortField.SCORE || scoreAvailable,
                            text = { Text(field.displayName(strings)) },
                            shapes = MenuDefaults.itemShapes(),
                            onClick = {
                                sortMenuOpen = false
                                if (field != sortField) onSortChange(field)
                            }
                        )
                    }
                }
            }
            FilledTonalButton(
                onClick = { onSortChange(sortField) }, modifier = Modifier.heightIn(min = 48.dp),
                enabled = enabled, shape = TacticalStyle.tileShape,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
            ) {
                val descending = sortOrder == SortOrder.DESC
                Text(
                    if (descending) strings.getString(R.string.page_desc) else strings.getString(R.string.page_asc),
                    Modifier.clearAndSetSemantics {
                        contentDescription = if (descending) strings.getString(R.string.page_toggle_asc) else strings.getString(R.string.page_toggle_desc)
                    }
                )
            }
        }
    }
}

private val rankingListPadding = PaddingValues(horizontal = BalancePageGutter, vertical = 8.dp)
private val rankingListSpacing = Arrangement.spacedBy(8.dp)

@Composable
internal fun HeroBalanceList(
    list: List<HeroBalanceData>,
    listKey: String,
    characterMap: Map<Int, CharacterMeta>,
    positionMap: Map<String, PositionMeta>,
    sortField: SortField,
    compareMap: Map<Int, HeroBalanceData>?,
    seasonCode: String,
    compareSeasonCode: String?,
    comparisonMalformed: Boolean,
    showScoreNote: Boolean,
    settingsError: ApiResult.Error? = null,
    dataError: ApiResult.Error? = null,
    isRefreshing: Boolean = false,
    onRetry: () -> Unit
) {
    val strings = LocalResources.current
    val hasComparisonValues = remember(compareMap, compareSeasonCode, list) {
        compareSeasonCode != null && list.any { hero ->
            compareMap?.get(hero.id)?.let { baseline ->
                SortField.entries.any { baseline.valueFor(it, compareSeasonCode) != null }
            } == true
        }
    }
    val comparisonLegend = when {
        hasComparisonValues -> strings.getString(R.string.page_pp)
        compareSeasonCode != null && !comparisonMalformed -> strings.getString(R.string.page_no_comparison)
        else -> null
    }
    val comparisonWarning = when {
        !comparisonMalformed -> null
        hasComparisonValues -> strings.getString(R.string.page_old_comparison)
        else -> strings.getString(R.string.page_missing_compare)
    }
    val warnings = listOfNotNull(
        settingsError?.let { strings.getString(R.string.page_old_settings) },
        dataError?.let { strings.getString(R.string.page_old_ranking) },
        comparisonWarning
    )
    key(listKey) {
        val listState = rememberLazyListState()

        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = rankingListPadding,
            verticalArrangement = rankingListSpacing
        ) {
            if (warnings.isNotEmpty()) item(key = "refresh-error") {
                val warningTitle = when {
                    warnings.size > 1 -> strings.getString(R.string.page_partial)
                    settingsError != null -> strings.getString(R.string.page_failed_settings)
                    dataError != null -> strings.getString(R.string.page_failed_rank)
                    comparisonMalformed && hasComparisonValues -> strings.getString(R.string.page_failed_compare)
                    else -> strings.getString(R.string.page_missing_compare)
                }
                val warningSupporting = when {
                    warnings.size > 1 -> warnings.joinToString("\n")
                    settingsError != null -> strings.getString(R.string.page_keep_filters)
                    dataError != null -> strings.getString(R.string.page_keep_rank)
                    comparisonMalformed && hasComparisonValues -> strings.getString(R.string.page_keep_compare)
                    else -> null
                }
                WikiListGroupError(
                    message = listOfNotNull(
                        settingsError?.let { strings.getString(R.string.page_settings_error, it.message) },
                        dataError?.let { strings.getString(R.string.page_ranking_error, it.message) },
                        strings.getString(R.string.page_malformed).takeIf { comparisonMalformed }
                    ).joinToString("\n"),
                    loading = isRefreshing,
                    title = warningTitle,
                    supportingText = warningSupporting,
                    tactical = true,
                    modifier = Modifier,
                    onRetry = onRetry
                )
            }
            if (list.isEmpty()) {
                item(key = "empty") { TacticalEmptyResults(message = strings.getString(R.string.page_no_rank)) }
            }
            if (list.isNotEmpty() && comparisonLegend != null) {
                item(key = "comparison-legend") {
                    Text(
                        comparisonLegend,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (list.isNotEmpty() && showScoreNote) {
                item(key = "score-availability") {
                    Text(
                        strings.getString(R.string.page_score_help),
                        style = MaterialTheme.typography.labelSmall.tacticalTabular(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            itemsIndexed(list, key = { _, item -> item.id }) { index, hero ->
                val meta = characterMap[hero.id]
                val position = meta?.let { positionMap[it.positionCode] }

                BalanceHeroCard(
                    rank = index + 1,
                    hero = hero,
                    compareHero = compareMap?.get(hero.id),
                    meta = meta,
                    positionName = position?.name.orEmpty(),
                    highlightField = sortField,
                    seasonCode = seasonCode,
                    compareSeasonCode = compareSeasonCode.takeIf { hasComparisonValues }
                )
            }
            item(key = "bottom-nav-spacer") {
                Spacer(Modifier.navigationBarsPadding())
            }
        }
    }
}

@Composable
internal fun BalanceHeroListSkeleton(hasComparison: Boolean, showScoreNote: Boolean, highlightField: SortField) = ShimmerGroup {
    val strings = LocalResources.current
    LazyColumn(
        modifier = Modifier.fillMaxSize().clearAndSetSemantics {
            contentDescription = strings.getString(R.string.page_loading_rank)
            liveRegion = LiveRegionMode.Polite
        },
        userScrollEnabled = false,
        contentPadding = rankingListPadding,
        verticalArrangement = rankingListSpacing
    ) {
        if (hasComparison) {
            item { BalanceSkeletonLabel(78.dp, MaterialTheme.typography.labelSmall) }
        }
        if (showScoreNote) {
            item { BalanceSkeletonLabel(132.dp, MaterialTheme.typography.labelSmall) }
        }
        items(5) { index ->
            BalanceHeroCardSkeleton(topRank = index < 3, hasComparison = hasComparison, highlightField = highlightField)
        }
        item { Spacer(Modifier.navigationBarsPadding()) }
    }
}
