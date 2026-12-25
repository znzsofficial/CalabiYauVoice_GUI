package com.nekolaska.calabiyau.feature.wiki.balance

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SelectableDropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.core.i18n.gameName
import com.nekolaska.calabiyau.core.ui.TacticalCard
import com.nekolaska.calabiyau.core.ui.TacticalFilterChip
import com.nekolaska.calabiyau.core.ui.TacticalStyle
import com.nekolaska.calabiyau.core.ui.WikiSheetFrame
import com.nekolaska.calabiyau.core.ui.tacticalTabular
import com.nekolaska.calabiyau.feature.wiki.balance.model.BalanceSettings
import com.nekolaska.calabiyau.feature.wiki.balance.model.FilterOption

@Composable
internal fun BalanceFilterSheet(
    settings: BalanceSettings,
    draft: BalanceFilterCodes,
    showSeasonFilters: Boolean,
    trendSeasonOptions: List<FilterOption>,
    onDraftChange: (BalanceFilterCodes) -> Unit,
    onReset: () -> Unit,
    onApply: () -> Unit,
    onDismiss: () -> Unit
) {
    val strings = LocalResources.current
    val selectedMode = settings.modes.find { it.code == draft.mode }
    val selectedSeason = settings.seasons.find { it.code == draft.season }
    val selectedSeason2 = settings.seasons.find { it.code == draft.compareSeason }
    WikiSheetFrame(onDismiss = onDismiss) {
        Column(Modifier.fillMaxWidth().heightIn(max = 680.dp)) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        strings.getString(R.string.page_filters),
                        Modifier.weight(1f),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold
                    )
                    IconButton(onClick = onDismiss) { Icon(Icons.Outlined.Close, contentDescription = strings.getString(R.string.page_cancel_filters)) }
                }
                BalanceFilterGroup(label = if (showSeasonFilters) strings.getString(R.string.page_matches) else strings.getString(R.string.page_match_scope)) {
                    FilterDropdown(
                        label = strings.getString(R.string.page_mode),
                        options = settings.modes,
                        selected = selectedMode,
                        onSelect = { onDraftChange(draft.copy(mode = it.code)) }
                    )
                    if (showSeasonFilters) {
                        FilterDropdown(
                            label = strings.getString(R.string.page_season),
                            options = settings.seasons,
                            selected = selectedSeason,
                            onSelect = { onDraftChange(draft.copy(season = it.code)) }
                        )
                        FilterDropdown(
                            label = strings.getString(R.string.page_vs_season),
                            options = settings.seasons.filter { it.code != selectedSeason?.code },
                            selected = selectedSeason2,
                            onSelect = { onDraftChange(draft.copy(compareSeason = it.code)) },
                            onClearSelection = { onDraftChange(draft.copy(compareSeason = null)) },
                            clearLabel = strings.getString(R.string.page_no_vs)
                        )
                    }
                }
                if (!showSeasonFilters && trendSeasonOptions.isNotEmpty()) {
                    TrendSeasonRangeFields(trendSeasonOptions, draft.trendSeasonRange) { range ->
                        onDraftChange(draft.copy(trendSeasonRange = range))
                    }
                }
                FilterChipGroup(
                    label = strings.getString(R.string.page_map),
                    options = settings.maps,
                    isSelected = { draft.map == it.code },
                    onClick = { onDraftChange(draft.copy(map = if (draft.map == it.code) null else it.code)) },
                    allSelected = draft.map == null,
                    onSelectAll = { onDraftChange(draft.copy(map = null)) }
                )
                FilterChipGroup(
                    label = strings.getString(R.string.page_rank),
                    hint = strings.getString(R.string.page_multiple),
                    options = settings.ranks,
                    isSelected = { it.code in draft.ranks },
                    onClick = { rank ->
                        onDraftChange(
                            draft.copy(ranks = if (rank.code in draft.ranks) draft.ranks - rank.code else draft.ranks + rank.code)
                        )
                    },
                    allSelected = draft.ranks.isEmpty(),
                    onSelectAll = { onDraftChange(draft.copy(ranks = emptyList())) }
                )
            }
            HorizontalDivider(color = TacticalStyle.dividerColor())
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = onReset,
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    shape = TacticalStyle.tileShape,
                    border = TacticalStyle.tileBorder()
                ) { Text(strings.getString(R.string.page_reset)) }
                FilledTonalButton(
                    onClick = onApply,
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    enabled = draft.mode != null && draft.season != null,
                    shape = TacticalStyle.tileShape
                ) { Text(strings.getString(R.string.page_apply)) }
            }
        }
    }
}

@Composable
private fun TrendSeasonRangeFields(
    options: List<FilterOption>,
    range: IntRange?,
    onRangeChange: (IntRange?) -> Unit
) {
    val strings = LocalResources.current
    val seasons = selectTrendSeasons(options, range)
    val first = seasons.firstOrNull()
    val last = seasons.lastOrNull()
    BalanceFilterGroup(
        label = strings.getString(R.string.page_period),
        action = {
            TextButton(
                onClick = { onRangeChange(null) },
                enabled = range != null,
                modifier = Modifier.heightIn(min = 48.dp),
                shape = TacticalStyle.tileShape
            ) { Text(strings.getString(R.string.page_recent)) }
        }
    ) {
        FilterDropdown(
            label = strings.getString(R.string.page_from),
            options = options,
            selected = first,
            optionLabel = FilterOption::trendSeasonLabel,
            onSelect = {
                val start = it.code.toInt()
                val end = last?.code?.toInt() ?: start
                onRangeChange(start..maxOf(start, end))
            }
        )
        FilterDropdown(
            label = strings.getString(R.string.page_to),
            options = options,
            selected = last,
            optionLabel = FilterOption::trendSeasonLabel,
            onSelect = {
                val end = it.code.toInt()
                val start = first?.code?.toInt() ?: end
                onRangeChange(minOf(start, end)..end)
            }
        )
    }
}

@Composable
private fun FilterChipGroup(
    label: String,
    options: List<FilterOption>,
    isSelected: (FilterOption) -> Boolean,
    onClick: (FilterOption) -> Unit,
    allSelected: Boolean,
    onSelectAll: () -> Unit,
    hint: String? = null
) {
    val strings = LocalResources.current
    BalanceFilterGroup(label, hint) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            TacticalFilterChip(label = strings.getString(R.string.page_all), selected = allSelected, onClick = onSelectAll)
            options.forEach { option ->
                TacticalFilterChip(
                    label = gameName(option.name),
                    selected = isSelected(option),
                    onClick = { onClick(option) }
                )
            }
        }
    }
}

@Composable
private fun BalanceFilterGroup(
    label: String,
    hint: String? = null,
    action: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    TacticalCard(compact = true, containerColor = colors.surfaceContainer, border = TacticalStyle.tileBorder()) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(4.dp),
                itemVerticalAlignment = Alignment.CenterVertically
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    itemVerticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        label,
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.onSurface,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (hint != null) {
                        Text(
                            hint,
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onSurfaceVariant
                        )
                    }
                }
                action?.invoke()
            }
            content()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FilterDropdown(
    label: String,
    options: List<FilterOption>,
    selected: FilterOption?,
    onSelect: (FilterOption) -> Unit,
    onClearSelection: (() -> Unit)? = null,
    clearLabel: String? = null,
    optionLabel: (FilterOption) -> String = FilterOption::name
) {
    var expanded by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val valueStyle = MaterialTheme.typography.bodyMedium.tacticalTabular()
    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = it },
        modifier = Modifier.fillMaxWidth()
    ) {
        OutlinedTextField(
            value = selected?.let { gameName(optionLabel(it)) } ?: clearLabel.orEmpty(),
            onValueChange = {},
            readOnly = true,
            label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
            modifier = Modifier
                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                .fillMaxWidth(),
            shape = TacticalStyle.tileShape,
            colors = OutlinedTextFieldDefaults.colors(unfocusedBorderColor = colors.outlineVariant),
            textStyle = valueStyle
        )
        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            shape = TacticalStyle.tileShape,
            containerColor = colors.surfaceContainerHigh,
            border = TacticalStyle.tileBorder()
        ) {
            if (onClearSelection != null && clearLabel != null) {
                SelectableDropdownMenuItem(
                    selected = selected == null,
                    text = { Text(clearLabel, style = valueStyle) },
                    shapes = MenuDefaults.itemShapes(),
                    onClick = {
                        onClearSelection()
                        expanded = false
                    },
                    contentPadding = ExposedDropdownMenuDefaults.ItemContentPadding
                )
            }
            options.forEach { option ->
                SelectableDropdownMenuItem(
                    selected = option.code == selected?.code,
                    text = { Text(gameName(optionLabel(option)), style = valueStyle) },
                    shapes = MenuDefaults.itemShapes(),
                    onClick = {
                        onSelect(option)
                        expanded = false
                    },
                    contentPadding = ExposedDropdownMenuDefaults.ItemContentPadding
                )
            }
        }
    }
}
