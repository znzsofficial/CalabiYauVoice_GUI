package com.nekolaska.calabiyau.feature.wiki.achievement

import androidx.compose.ui.res.stringResource
import com.nekolaska.calabiyau.R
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nekolaska.calabiyau.core.ui.AppShapes
import com.nekolaska.calabiyau.core.ui.AppSizes
import com.nekolaska.calabiyau.core.ui.AppSpacing
import com.nekolaska.calabiyau.core.ui.SearchBar
import com.nekolaska.calabiyau.core.ui.ShimmerBox
import com.nekolaska.calabiyau.core.ui.WikiSheetFrame
import com.nekolaska.calabiyau.core.ui.shimmerEffect
import com.nekolaska.calabiyau.core.ui.tacticalTabular

internal const val ALL_CATEGORIES = "全部分类"
internal const val ALL_LEVELS = "全部等级"

@Composable
internal fun AchievementControls(
    resultCount: Int?,
    compact: Boolean,
    keyword: String = "",
    category: String = ALL_CATEGORIES,
    level: String = ALL_LEVELS,
    hasUnavailableFilter: Boolean = false,
    onKeywordChange: (String) -> Unit = {},
    onOpenFilters: () -> Unit = {},
    onReset: (() -> Unit)? = null
) {
    val loading = resultCount == null
    val placeholder = if (compact) stringResource(R.string.catalog_ui_search_achievements) else stringResource(R.string.catalog_ui_achievement_hint)
    val active = category != ALL_CATEGORIES || level != ALL_LEVELS
    val colors = MaterialTheme.colorScheme
    Column(
        Modifier.fillMaxWidth().padding(horizontal = AppSpacing.screen, vertical = AppSpacing.xSmall),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.xSmall)
    ) {
        Row(
            Modifier.fillMaxWidth().padding(top = AppSpacing.xSmall),
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.medium),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val field = Modifier.weight(1f)
            val filterButton = Modifier.size(AppSizes.searchMinHeight)
            if (loading) {
                AchievementSearchSkeleton(field, placeholder)
                ShimmerBox(filterButton, shape = AppShapes.compactCard)
            } else {
                val searchDescription = stringResource(R.string.catalog_ui_achievement_search_desc)
                SearchBar(
                    modifier = field.semantics { contentDescription = searchDescription },
                    keyword = keyword,
                    onKeywordChange = onKeywordChange,
                    onClear = { onKeywordChange("") },
                    isSearching = false,
                    placeholder = placeholder
                )
                FilledTonalIconButton(
                    onClick = onOpenFilters,
                    modifier = filterButton,
                    shape = AppShapes.compactCard,
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = if (active) colors.primaryContainer else colors.surfaceContainerHigh,
                        contentColor = if (active) colors.onPrimaryContainer else colors.onSurfaceVariant
                    )
                ) {
                    BadgedBox(badge = { if (active) Badge(containerColor = colors.onPrimaryContainer) }) {
                        Icon(Icons.Outlined.Tune, contentDescription = stringResource(R.string.catalog_ui_achievement_filters))
                    }
                }
            }
        }
        // Reserve the height of the reset action so that typing doesn't shift the list down.
        Box(Modifier.fillMaxWidth().heightIn(min = 48.dp), contentAlignment = Alignment.CenterStart) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(AppSpacing.medium),
                verticalArrangement = Arrangement.spacedBy(AppSpacing.xSmall),
                itemVerticalAlignment = Alignment.CenterVertically
            ) {
                AchievementSummaryLabel(stringResource(R.string.catalog_ui_achievement_total, resultCount?.toString() ?: "000"), loading)
                if (category != ALL_CATEGORIES) AchievementSummaryLabel(category)
                if (level != ALL_LEVELS) AchievementLevelBadge(level)
                if (hasUnavailableFilter) {
                    Text(stringResource(R.string.catalog_ui_limited_filters), style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
                }
                if (onReset != null) {
                    TextButton(onClick = onReset, shape = AppShapes.capsule) { Text(stringResource(R.string.catalog_ui_reset)) }
                }
            }
        }
    }
}

@Composable
private fun AchievementSummaryLabel(label: String, loading: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    Surface(shape = AppShapes.capsule, color = if (loading) Color.Transparent else colors.surfaceContainerHigh) {
        val shimmer = if (loading) Modifier.shimmerEffect() else Modifier
        Text(
            label,
            modifier = shimmer.padding(horizontal = AppSpacing.medium, vertical = AppSpacing.xSmall),
            style = MaterialTheme.typography.labelMedium.tacticalTabular(),
            color = if (loading) Color.Transparent else colors.onSurfaceVariant
        )
    }
}

@Composable
private fun AchievementSearchSkeleton(modifier: Modifier, placeholder: String) {
    val shape = AppShapes.sheet
    // Keep the native field's measurement when the user's font scale changes.
    TextField(
        value = "",
        onValueChange = {},
        enabled = false,
        modifier = modifier.fillMaxWidth().heightIn(min = AppSizes.searchMinHeight).clip(shape).shimmerEffect(),
        singleLine = true,
        shape = shape,
        colors = TextFieldDefaults.colors(
            disabledContainerColor = Color.Transparent,
            disabledIndicatorColor = Color.Transparent
        ),
        placeholder = {
            Text(placeholder, color = Color.Transparent, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
        },
        leadingIcon = { Spacer(Modifier.size(AppSizes.iconLarge)) }
    )
}

@Composable
internal fun AchievementFilterSheet(
    categories: List<String>,
    levels: List<String>,
    category: String,
    level: String,
    hasUnavailableFilter: Boolean,
    onCategory: (String) -> Unit,
    onLevel: (String) -> Unit,
    onReset: (() -> Unit)?,
    onDismiss: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    WikiSheetFrame(onDismiss = onDismiss) {
        Column(Modifier.fillMaxWidth().heightIn(max = 680.dp)) {
            LazyColumn(
                Modifier.fillMaxWidth().weight(1f, fill = false),
                contentPadding = PaddingValues(horizontal = AppSpacing.screen, vertical = AppSpacing.large),
                verticalArrangement = Arrangement.spacedBy(AppSpacing.sectionGap)
            ) {
                item("title") {
                    Text(
                        stringResource(R.string.catalog_ui_achievement_filters),
                        Modifier.semantics { heading() },
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold
                    )
                }
                if (hasUnavailableFilter) item("unavailable") {
                    Text(
                        stringResource(R.string.catalog_ui_filters_saved),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant
                    )
                }
                item("category") {
                    AchievementFilterOptions(stringResource(R.string.catalog_ui_category), categories, category, onCategory)
                }
                if (levels.size > 1) item("level") {
                    AchievementFilterOptions(stringResource(R.string.catalog_ui_level), levels, level, onLevel, showLevelDots = true)
                } else item("no-levels") {
                    Text(
                        stringResource(R.string.catalog_ui_no_levels),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant
                    )
                }
            }
            HorizontalDivider(color = colors.outlineVariant)
            FlowRow(
                Modifier.fillMaxWidth().padding(horizontal = AppSpacing.screen, vertical = AppSpacing.medium),
                horizontalArrangement = Arrangement.SpaceBetween,
                itemVerticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = { onReset?.invoke() }, enabled = onReset != null, shape = AppShapes.capsule) {
                    Text(stringResource(R.string.catalog_ui_reset_filters))
                }
                FilledTonalButton(onClick = onDismiss, shape = AppShapes.capsule) { Text(stringResource(R.string.catalog_ui_done)) }
            }
        }
    }
}

@Composable
private fun AchievementFilterOptions(
    title: String,
    options: List<String>,
    selected: String,
    onSelect: (String) -> Unit,
    showLevelDots: Boolean = false
) {
    val colors = MaterialTheme.colorScheme
    val chipColors = FilterChipDefaults.filterChipColors(
        containerColor = colors.surfaceContainer,
        labelColor = colors.onSurface,
        selectedContainerColor = colors.primaryContainer,
        selectedLabelColor = colors.onPrimaryContainer,
        selectedLeadingIconColor = colors.onPrimaryContainer
    )
    Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.xSmall)) {
        Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        FlowRow(
            modifier = Modifier.selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.medium),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.xSmall)
        ) {
            options.forEach { option ->
                val isSelected = option == selected
                FilterChip(
                    selected = isSelected,
                    onClick = { onSelect(option) },
                    shape = AppShapes.chip,
                    colors = chipColors,
                    border = null,
                    label = { Text(achievementLabel(option), style = MaterialTheme.typography.labelLarge.tacticalTabular()) },
                    leadingIcon = when {
                        isSelected -> {
                            { Icon(Icons.Outlined.Check, contentDescription = null, modifier = Modifier.size(AppSizes.iconXSmall)) }
                        }
                        showLevelDots && option != ALL_LEVELS -> {
                            { AchievementLevelDot(achievementLevelColor(option)) }
                        }
                        else -> null
                    }
                )
            }
        }
    }
}

@Composable
internal fun achievementLabel(value: String): String = when (value) {
    ALL_LEVELS -> stringResource(R.string.catalog_ui_levels)
    ALL_CATEGORIES -> stringResource(R.string.catalog_ui_categories)
    "等级1成就", "等级2成就", "等级3成就", "等级4成就" -> stringResource(R.string.catalog_ui_achievement_tier, value[2].toString())
    else -> value
}
