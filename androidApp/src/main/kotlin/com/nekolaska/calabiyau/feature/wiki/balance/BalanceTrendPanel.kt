package com.nekolaska.calabiyau.feature.wiki.balance

import androidx.compose.ui.platform.LocalResources
import com.nekolaska.calabiyau.core.i18n.gameName
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.core.i18n.gameTerms
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SelectableDropdownMenuItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nekolaska.calabiyau.core.ui.SearchBar
import com.nekolaska.calabiyau.core.ui.ShimmerBox
import com.nekolaska.calabiyau.core.ui.ShimmerGroup
import com.nekolaska.calabiyau.core.ui.AppDropdownMenu
import com.nekolaska.calabiyau.core.ui.TacticalBadge
import com.nekolaska.calabiyau.core.ui.TacticalCard
import com.nekolaska.calabiyau.core.ui.TacticalEmptyResults
import com.nekolaska.calabiyau.core.ui.TacticalSelectionRow
import com.nekolaska.calabiyau.core.ui.TacticalStyle
import com.nekolaska.calabiyau.core.ui.WikiErrorCard
import com.nekolaska.calabiyau.core.ui.WikiSheetFrame
import com.nekolaska.calabiyau.core.ui.tacticalTabular
import com.nekolaska.calabiyau.core.usage.BalanceTrendLoadOutcome
import com.nekolaska.calabiyau.feature.wiki.balance.model.BalanceMetric
import com.nekolaska.calabiyau.feature.wiki.balance.model.FilterOption
import data.ApiResult

internal val BalanceTrendSelectionSaver = listSaver<BalanceTrendSelection, Any>(
    save = { it.savedValues() },
    restore = { BalanceTrendSelection.restore(it) }
)

@Composable
internal fun BalanceTrendPanel(
    projection: BalanceTrendProjection,
    onMetricChange: (BalanceMetric) -> Unit,
    onSelectionChange: (BalanceTrendSelection) -> Unit,
    isLoading: Boolean,
    scopeLabels: List<String>,
    onOpenScope: (() -> Unit)?,
    onSideToggle: (Boolean) -> Unit,
    onRetry: (retrySettings: Boolean, retryFailedSeasons: Boolean) -> Unit,
    onLoadOutcome: ((BalanceTrendLoadOutcome) -> Unit)? = null,
    settingsError: ApiResult.Error? = null,
    initialSeasonCode: String? = null
) {
    val strings = LocalResources.current
    var selectedSeason by rememberSaveable { mutableStateOf(initialSeasonCode) }
    var showPicker by rememberSaveable { mutableStateOf(false) }
    var pickerDraft by rememberSaveable(stateSaver = BalanceTrendSelectionSaver) {
        mutableStateOf(BalanceTrendSelection())
    }
    val colors = MaterialTheme.colorScheme
    val palette = rememberBalanceTrendPalette()
    val scopeLoading = onOpenScope == null
    val seasons = projection.seasons
    val results = projection.results
    val showAttackers = projection.showAttackers
    val scoreAvailable = projection.scoreAvailable
    val chartMetric = projection.chartMetric
    val selection = projection.selection
    val selectedHeroes = projection.heroes
    val candidateNames = projection.candidateNames
    val selectionCleared = projection.selectionCleared
    val unmatched = projection.unmatched
    val series = remember(projection, palette.series) {
        selection.slots.mapIndexedNotNull { slot, hero ->
            if (hero == null) return@mapIndexedNotNull null
            BalanceTrendSeries(hero.name, palette.series[slot], slot, projection.readings.getValue(hero.id))
        }
    }
    val scale = projection.scale
    if (onLoadOutcome != null) {
        val outcome = balanceTrendLoadOutcome(
            seasons, results, isLoading || scopeLoading,
            hasChart = scale != null, selectionCleared = selectionCleared
        )
        LaunchedEffect(outcome, onLoadOutcome) { outcome?.let(onLoadOutcome) }
    }
    val selectedIndex = seasons.indexOfFirst { it.code == selectedSeason }.takeIf { it >= 0 }
        ?: seasons.indexOfLast { results[it.code]?.data != null }.takeIf { it >= 0 }
        ?: seasons.lastIndex
    val failures = seasons.filter { results[it.code]?.failed == true }
    val allSeasonsUnavailable = failures.isNotEmpty() && failures.size == seasons.size &&
        failures.none { results[it.code]?.data != null }
    val awaitingSeasonResults = projection.awaitingResults
    val showChartSkeleton = scopeLoading || (scale == null && !selectionCleared && unmatched == null && awaitingSeasonResults)

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).navigationBarsPadding()
            .padding(start = BalancePageGutter, end = BalancePageGutter, top = 8.dp, bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        BalanceScopePanel(summary = listOfNotNull(trendSeasonRangeLabel(seasons)) + scopeLabels, onOpen = onOpenScope)
        BalanceSideToggle(showAttackers, onSideToggle, enabled = !scopeLoading)
        FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            TrendMenuFilter(
                selected = chartMetric,
                actionLabel = strings.getString(R.string.page_trend_metric, chartMetric.displayName(strings)),
                highlighted = true,
                enabled = !scopeLoading,
                options = BalanceMetric.entries.filter { it != BalanceMetric.SCORE || scoreAvailable },
                optionLabel = { it.displayName(strings) },
                onPick = onMetricChange
            )
            TrendFilterButton(
                label = strings.getString(R.string.page_choose_count, selectedHeroes.size, MAX_TREND_HEROES),
                enabled = !scopeLoading && candidateNames.isNotEmpty(),
                onClick = { showPicker = true },
                actionLabel = strings.getString(R.string.page_choose_desc, selectedHeroes.size, MAX_TREND_HEROES)
            )
        }

        if (seasons.isEmpty() && !scopeLoading) {
            TacticalEmptyResults(message = strings.getString(R.string.page_no_seasons))
        } else if (!allSeasonsUnavailable && !showChartSkeleton && scale == null) {
            TacticalEmptyResults(message = when {
                unmatched != null -> strings.getString(R.string.page_unknown_agent, strings.gameName(unmatched))
                selectionCleared -> strings.getString(R.string.page_select_trend)
                series.isEmpty() -> strings.getString(R.string.page_no_metric, chartMetric.displayName(strings))
                else -> strings.getString(R.string.page_no_selected, chartMetric.displayName(strings))
            })
        } else if (!allSeasonsUnavailable) {
            val baseline = chartMetric.referenceBaseline?.takeIf { ref ->
                scale != null && ref >= scale.ticks.last() && ref <= scale.ticks.first()
            }
            val currentSeason = seasons.getOrNull(selectedIndex)
            val previousIndex = (selectedIndex - 1).takeIf {
                currentSeason != null && seasons.getOrNull(it)?.code?.toIntOrNull() == currentSeason.code.toInt() - 1
            }
            val showBoardProgress = isLoading && !showChartSkeleton
            val readoutLoading = showChartSkeleton || (currentSeason != null && currentSeason.code !in results)
            TacticalCard(
                compact = true,
                accentColor = colors.primary.takeUnless { showBoardProgress },
                containerColor = palette.board
            ) {
                if (showBoardProgress) LinearProgressIndicator(Modifier.fillMaxWidth().height(TacticalStyle.accentBarHeight))
                val boardContent: @Composable () -> Unit = {
                    Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        FlowRow(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.Start),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            if (currentSeason == null) {
                                Box(Modifier.heightIn(min = 48.dp), contentAlignment = Alignment.CenterStart) {
                                    BalanceSkeletonLabel(86.dp, MaterialTheme.typography.labelMedium)
                                }
                                BalanceSkeletonLabel(70.dp, MaterialTheme.typography.labelSmall, Modifier.align(Alignment.CenterVertically))
                            } else {
                                val seasonName = currentSeason.trendSeasonLabel()
                                TrendMenuFilter(
                                    selected = currentSeason,
                                    actionLabel = strings.getString(R.string.page_season_select, seasonName),
                                    options = seasons.asReversed(),
                                    optionLabel = FilterOption::trendSeasonLabel,
                                    onPick = { selectedSeason = it.code }
                                )
                                Text(
                                    baseline?.let { strings.getString(R.string.page_baseline_value, chartMetric.format(it)) } ?: strings.getString(R.string.page_season_count, seasons.size),
                                    Modifier.align(Alignment.CenterVertically),
                                    style = MaterialTheme.typography.labelSmall.tacticalTabular(),
                                    color = colors.onSurfaceVariant
                                )
                            }
                        }

                        if (showChartSkeleton) {
                            BalanceTrendChartSkeleton(chartMetric, seasons.size, palette)
                        } else if (scale != null) {
                            BalanceTrendChart(
                                seasons = seasons,
                                series = series,
                                scale = scale,
                                baseline = baseline,
                                metric = chartMetric,
                                selected = selectedIndex,
                                failures = failures,
                                palette = palette,
                                onSelect = { selectedSeason = it }
                            )
                        }

                        HorizontalDivider(color = TacticalStyle.dividerColor())
                        TrendReadout(
                            series = series,
                            metric = chartMetric,
                            selected = selectedIndex,
                            previous = previousIndex,
                            loading = readoutLoading,
                            announceLoading = !showChartSkeleton,
                            showDifference = scopeLoading || previousIndex != null
                        )
                    }
                }
                if (readoutLoading) ShimmerGroup(boardContent) else boardContent()
            }
        }
        if (settingsError != null || failures.isNotEmpty()) {
            TrendLoadNotice(settingsError, failures, results, isLoading, onRetry)
        }
    }

    if (showPicker && !scopeLoading) {
        fun closePicker() {
            showPicker = false
            pickerDraft = BalanceTrendSelection()
        }
        WikiSheetFrame(onDismiss = ::closePicker) {
            BalanceTrendHeroPickerContent(
                candidateNames = candidateNames,
                selection = pickerDraft.takeIf { it.slots.isNotEmpty() } ?: selection,
                onSelectionChange = { pickerDraft = it },
                onCancel = ::closePicker,
                onDone = {
                    if (pickerDraft.slots.isNotEmpty()) onSelectionChange(pickerDraft)
                    closePicker()
                }
            )
        }
    }
}

@Composable
internal fun BalanceTrendHeroPickerContent(
    candidateNames: Map<Int, String>,
    selection: BalanceTrendSelection,
    onSelectionChange: (BalanceTrendSelection) -> Unit,
    onCancel: () -> Unit,
    onDone: () -> Unit
) {
    val strings = LocalResources.current
    var search by rememberSaveable { mutableStateOf("") }
    val names = remember(candidateNames, selection) { selection.candidateNames(candidateNames) }
    val query = search.trim()
    val candidates = remember(names, query) { names.entries.filter { [_, name] -> gameTerms.matches(name, query) } }
    val selectedCount = selection.slots.count { it != null }
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().heightIn(max = 560.dp)) {
        LazyColumn(
            Modifier.fillMaxWidth().weight(1f, fill = false),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item(key = "picker-header") {
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            strings.getString(R.string.page_select_agents), Modifier.weight(1f),
                            style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold
                        )
                        IconButton(onClick = onCancel) { Icon(Icons.Outlined.Close, contentDescription = strings.getString(R.string.page_cancel_select)) }
                    }
                    SearchBar(
                        keyword = search,
                        onKeywordChange = { search = it },
                        onClear = { search = "" },
                        isSearching = false,
                        placeholder = strings.getString(R.string.page_search_agent)
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        TacticalBadge(strings.getString(R.string.page_selected_count, selectedCount, MAX_TREND_HEROES), highlighted = selectedCount > 0, tabular = true)
                        Text(
                            strings.getString(R.string.page_agent_count, candidates.size),
                            Modifier.align(Alignment.CenterVertically),
                            style = MaterialTheme.typography.bodySmall.tacticalTabular(),
                            color = colors.onSurfaceVariant
                        )
                    }
                }
            }
            if (candidates.isEmpty()) {
                item(key = "empty") {
                    TacticalEmptyResults(
                        message = strings.getString(R.string.page_no_agent),
                        actionLabel = strings.getString(R.string.clear_search),
                        onClear = if (search.isEmpty()) null else ({ search = "" })
                    )
                }
            }
            items(candidates, key = { it.key }) { [id, name] ->
                val slot = selection.slots.indexOfFirst { it?.id == id }
                val selected = slot >= 0
                TacticalSelectionRow(
                    title = gameName(name),
                    selected = selected,
                    onClick = { onSelectionChange(selection.toggle(BalanceTrendHero(id, name))) },
                    enabled = selected || selectedCount < MAX_TREND_HEROES,
                    multiple = true,
                    leading = {
                        if (selected) TrendLegendMarker(slot, colors.onPrimaryContainer)
                        else Box(Modifier.size(10.dp))
                    }
                )
            }
        }
        HorizontalDivider(color = TacticalStyle.dividerColor())
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedButton(
                onClick = { onSelectionChange(BalanceTrendSelection(List(MAX_TREND_HEROES) { null })) },
                enabled = selectedCount > 0,
                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                shape = TacticalStyle.tileShape,
                border = TacticalStyle.tileBorder()
            ) { Text(strings.getString(R.string.page_clear_selected)) }
            FilledTonalButton(
                onClick = onDone,
                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                shape = TacticalStyle.tileShape
            ) { Text(strings.getString(R.string.page_done)) }
        }
    }
}

@Composable
private fun TrendLoadNotice(
    settingsError: ApiResult.Error?,
    failures: List<FilterOption>,
    results: Map<String, BalanceTrendSeason>,
    isLoading: Boolean,
    onRetry: (Boolean, Boolean) -> Unit
) {
    val strings = LocalResources.current
    val retrySettings = settingsError != null
    val retrySeasons = failures.isNotEmpty()
    val [retained, unavailable] = failures.partition { results[it.code]?.data != null }
    val summary = listOfNotNull(
        strings.getString(R.string.page_stale_options).takeIf { retrySettings },
        retained.takeIf { it.isNotEmpty() }?.joinToString(strings.getString(R.string.wiki_list_separator)) { "S${it.code}" }
            ?.let { strings.getString(R.string.page_old_result, it) },
        unavailable.takeIf { it.isNotEmpty() }?.joinToString(strings.getString(R.string.wiki_list_separator)) { "S${it.code}" }
            ?.let { strings.getString(R.string.page_no_result, it) }
    )
    WikiErrorCard(
        title = when {
            retrySettings && retrySeasons -> strings.getString(R.string.page_failed_both)
            retrySettings -> strings.getString(R.string.page_failed_settings)
            else -> strings.getString(R.string.page_failed_seasons)
        },
        supportingText = summary.joinToString("\n"),
        message = buildList {
            if (settingsError != null) add(strings.getString(R.string.page_settings_error,
                settingsError.message
            ))
            failures.forEach { add("S${it.code}：${results[it.code]?.error?.message.orEmpty()}") }
        }.joinToString("\n"),
        loading = isLoading,
        retryLabel = when {
            retrySettings && retrySeasons -> strings.getString(R.string.page_retry_both)
            retrySettings -> strings.getString(R.string.page_retry_options)
            else -> strings.getString(R.string.page_retry_seasons)
        },
        tactical = true,
        onRetry = { onRetry(retrySettings, retrySeasons) }
    )
}

@Composable
private fun <T> TrendMenuFilter(
    selected: T,
    actionLabel: String,
    options: List<T>,
    optionLabel: (T) -> String,
    onPick: (T) -> Unit,
    highlighted: Boolean = false,
    enabled: Boolean = true
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        TrendFilterButton(optionLabel(selected), highlighted = highlighted, hasMenu = true, enabled = enabled,
            actionLabel = actionLabel, onClick = { expanded = true })
        AppDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            shape = TacticalStyle.tileShape,
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            border = TacticalStyle.tileBorder()
        ) {
            options.forEach { item ->
                SelectableDropdownMenuItem(
                    selected = item == selected,
                    text = { Text(optionLabel(item), style = MaterialTheme.typography.bodyMedium.tacticalTabular()) },
                    shapes = MenuDefaults.itemShapes(),
                    onClick = {
                        onPick(item)
                        expanded = false
                    }
                )
            }
        }
    }
}

@Composable
private fun TrendFilterButton(
    label: String,
    onClick: () -> Unit,
    highlighted: Boolean = false,
    hasMenu: Boolean = false,
    enabled: Boolean = true,
    actionLabel: String
) {
    val colors = MaterialTheme.colorScheme
    val active = highlighted && enabled
    Surface(
        onClick = onClick,
        modifier = Modifier.heightIn(min = 48.dp).semantics { role = Role.Button },
        enabled = enabled,
        shape = TacticalStyle.tileShape,
        color = if (active) colors.primaryContainer else colors.surfaceContainerLow,
        contentColor = when {
            !enabled -> colors.onSurface.copy(alpha = 0.38f)
            active -> colors.onPrimaryContainer
            else -> colors.onSurface
        },
        border = TacticalStyle.tileBorder(highlighted = active)
    ) {
        Row(
            Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                label,
                modifier = Modifier.clearAndSetSemantics { contentDescription = actionLabel },
                style = MaterialTheme.typography.labelMedium.tacticalTabular(),
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (hasMenu) Icon(Icons.Outlined.ExpandMore, contentDescription = null, modifier = Modifier.size(14.dp))
        }
    }
}

@Composable
private fun TrendReadout(
    series: List<BalanceTrendSeries>,
    metric: BalanceMetric,
    selected: Int,
    previous: Int?,
    loading: Boolean,
    announceLoading: Boolean,
    showDifference: Boolean
) {
    val strings = LocalResources.current
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val nameStyle = type.bodyMedium.copy(fontWeight = FontWeight.SemiBold)
    val valueStyle = type.bodyMedium.tacticalTabular().copy(fontWeight = FontWeight.Bold)
    val deltaStyle = type.labelMedium.tacticalTabular().copy(fontWeight = FontWeight.SemiBold)
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val readings = remember(series, selected, previous, metric) {
        series.map { line ->
            val current = line.values.getOrNull(selected)
            metric.format(current) to metric.difference(current, previous?.let { line.values.getOrNull(it) }).localizedDelta(strings)
        }
    }
    val [valueWidth, deltaWidth] = remember(readings, valueStyle, deltaStyle, measurer, density) {
        fun columnWidth(samples: List<String>, style: TextStyle, reservedWidth: Int) = with(density) {
            val widest = samples.maxOfOrNull { measurer.measure(it, style, maxLines = 1, softWrap = false).size.width }
            maxOf(reservedWidth.dp * fontScale, (widest ?: 0).toDp() + 1.dp)
        }
        val values = readings.map { it.first }
        val changes = readings.mapNotNull { it.second?.removeSuffix(" pp") }
        columnWidth(values, valueStyle, 48) to columnWidth(changes, deltaStyle, 36)
    }
    val loadingSemantics = if (loading) {
        Modifier.clearAndSetSemantics {
            if (announceLoading) {
                contentDescription = strings.getString(R.string.page_loading_current)
                liveRegion = LiveRegionMode.Polite
            }
        }
    } else Modifier
    BoxWithConstraints(Modifier.fillMaxWidth().then(loadingSemantics)) {
        // Decide row structure independently of the selected point, so a pending value cannot shrink it.
        val stackNumbers = maxWidth < 192.dp * density.fontScale
        val maxNumberWidth = maxWidth * (if (showDifference && !stackNumbers) 0.32f else 0.5f)
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (showDifference) {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                    if (loading) {
                        BalanceSkeletonLabel(if (metric.isPercent) 88.dp else 38.dp, type.labelSmall)
                    } else {
                        Text(
                            if (metric.isPercent) strings.getString(R.string.page_prev_pp) else strings.getString(R.string.page_prev),
                            color = colors.onSurfaceVariant,
                            style = type.labelSmall,
                            textAlign = TextAlign.End
                        )
                    }
                }
            }
            repeat(series.size.coerceAtLeast(1)) { index ->
                val line = series.getOrNull(index)
                val displayName = gameName(line?.name.orEmpty())
                val [value, difference] = readings.getOrNull(index) ?: ("—" to null)
                val valueContent: @Composable (Modifier) -> Unit = { modifier ->
                    if (loading) BalanceSkeletonLabel(43.dp, valueStyle, modifier)
                    else Text(value, modifier, style = valueStyle, textAlign = TextAlign.End)
                }
                val change: @Composable (Modifier) -> Unit = { modifier ->
                    if (loading) BalanceSkeletonLabel(34.dp, deltaStyle, modifier)
                    else Text(difference?.removeSuffix(" pp") ?: "—", modifier,
                        color = balanceDeltaColor(difference), style = deltaStyle, textAlign = TextAlign.End)
                }
                val rowSemantics = if (loading) Modifier else Modifier.clearAndSetSemantics {
                    contentDescription = buildString {
                        append(strings.getString(R.string.page_trend_read, displayName, metric.displayName(strings), value.asBalanceReading(strings)))
                        if (difference != null) append(strings.getString(R.string.page_change_read, difference.asBalanceReading(strings)))
                        else if (showDifference) append(strings.getString(R.string.page_no_previous))
                    }
                }
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 1.dp).then(rowSemantics),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (line != null) {
                        TrendLegendMarker(line.marker, colors.onSurfaceVariant)
                        Text(displayName, Modifier.weight(1f), style = nameStyle)
                    } else {
                        ShimmerBox(Modifier.size(10.dp), shape = TacticalStyle.pillShape)
                        Box(Modifier.weight(1f)) { BalanceSkeletonLabel(62.dp, nameStyle) }
                    }
                    if (showDifference && stackNumbers) {
                        Column(Modifier.widthIn(max = maxNumberWidth), horizontalAlignment = Alignment.End) {
                            valueContent(Modifier)
                            change(Modifier)
                        }
                    } else {
                        Box(Modifier.width(valueWidth.coerceAtMost(maxNumberWidth)), contentAlignment = Alignment.CenterEnd) {
                            valueContent(Modifier)
                        }
                        if (showDifference) {
                            Box(Modifier.width(deltaWidth.coerceAtMost(maxNumberWidth)), contentAlignment = Alignment.CenterEnd) {
                                change(Modifier)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TrendLegendMarker(slot: Int, color: Color) {
    Canvas(Modifier.size(10.dp)) { drawBalanceTrendMarker(slot, color, center, 3.5.dp.toPx()) }
}
