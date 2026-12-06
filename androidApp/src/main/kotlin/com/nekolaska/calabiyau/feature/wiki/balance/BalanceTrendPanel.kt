package com.nekolaska.calabiyau.feature.wiki.balance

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
import com.nekolaska.calabiyau.feature.wiki.balance.model.CharacterMeta
import com.nekolaska.calabiyau.feature.wiki.balance.model.FilterOption
import data.ApiResult
import data.BalanceSeasons

private val BalanceTrendSelectionSaver = listSaver<BalanceTrendSelection, Any>(
    save = { it.savedValues() },
    restore = { BalanceTrendSelection.restore(it) }
)

@Composable
internal fun BalanceTrendPanel(
    seasons: List<FilterOption>,
    results: Map<String, BalanceTrendSeason>,
    isLoading: Boolean,
    scopeLabels: List<String>,
    onOpenScope: (() -> Unit)?,
    showAttackers: Boolean,
    onSideToggle: (Boolean) -> Unit,
    characterMap: Map<Int, CharacterMeta>,
    onRetry: (retrySettings: Boolean, retryFailedSeasons: Boolean) -> Unit,
    initialHeroId: Int? = null,
    unmatchedCharacterName: String? = null,
    initialSelection: BalanceTrendSelection = BalanceTrendSelection(),
    onLoadOutcome: ((BalanceTrendLoadOutcome) -> Unit)? = null,
    settingsError: ApiResult.Error? = null,
    initialSeasonCode: String? = null
) {
    var metric by rememberSaveable { mutableStateOf(BalanceMetric.WIN_RATE) }
    var selectedSeason by rememberSaveable { mutableStateOf(initialSeasonCode) }
    var showPicker by rememberSaveable { mutableStateOf(false) }
    var pickerDraft by rememberSaveable(stateSaver = BalanceTrendSelectionSaver) {
        mutableStateOf(BalanceTrendSelection())
    }
    var savedSelection by rememberSaveable(stateSaver = BalanceTrendSelectionSaver) {
        mutableStateOf(initialSelection)
    }
    val colors = MaterialTheme.colorScheme
    val palette = rememberBalanceTrendPalette()
    val scopeLoading = onOpenScope == null
    val scoreAvailable = seasons.any { BalanceSeasons.supportsScore(it.code) }
    val chartMetric = if (metric == BalanceMetric.SCORE && !scoreAvailable) BalanceMetric.WIN_RATE else metric
    val bySeason = remember(seasons, results, showAttackers) {
        seasons.map { season ->
            val result = results[season.code]?.data
            (if (showAttackers) result?.attackers else result?.defenders).orEmpty().associateBy { it.id }
        }
    }
    val heroNames = remember(characterMap, bySeason) {
        buildMap {
            characterMap.forEach { (id, hero) ->
                if (id != 0 && hero.name.isNotBlank()) put(id, hero.name.trim())
            }
            bySeason.forEach { heroes ->
                heroes.values.forEach { hero ->
                    if (hero.id != 0 && !hero.isPlaceholder && hero.heroName.isNotBlank()) {
                        putIfAbsent(hero.id, hero.heroName.trim())
                    }
                }
            }
        }
    }
    val availableHeroIds = remember(bySeason, seasons, chartMetric) {
        seasons.indices.reversed().flatMap { index ->
            val seasonCode = seasons[index].code
            bySeason[index].values.filter { hero ->
                hero.id != 0 && hero.valueFor(chartMetric, seasonCode) != null
            }.map { it.id }
        }.distinct()
    }
    val defaultHeroId = when {
        unmatchedCharacterName != null -> null
        initialHeroId != null -> initialHeroId
        else -> availableHeroIds.firstOrNull { it in heroNames }
    }
    val defaultHero = defaultHeroId?.let { id -> heroNames[id]?.let { BalanceTrendHero(id, it) } }
    val selection = savedSelection.withDefault(defaultHero)
    val selectedHeroes = selection.slots.filterNotNull()
    LaunchedEffect(selection, initialHeroId) {
        // Until the user edits the selection, a route's character is resolved from current metadata.
        if (initialHeroId == null && savedSelection.slots.isEmpty() && selection.slots.isNotEmpty()) {
            savedSelection = selection
        }
    }
    val candidateNames = remember(availableHeroIds, heroNames, selection) {
        val orderedNames = buildMap {
            availableHeroIds.forEach { id -> heroNames[id]?.let { put(id, it) } }
            putAll(heroNames)
        }
        selection.candidateNames(orderedNames)
    }
    val selectionCleared = savedSelection.slots.isNotEmpty() && selectedHeroes.isEmpty()
    val unmatched = unmatchedCharacterName.takeIf { savedSelection.slots.isEmpty() }
    val series = remember(selection, bySeason, seasons, chartMetric, palette.series) {
        selection.slots.mapIndexedNotNull { slot, hero ->
            if (hero == null) return@mapIndexedNotNull null
            val values = seasons.mapIndexed { seasonIndex, season ->
                bySeason[seasonIndex][hero.id]?.valueFor(chartMetric, season.code)
            }
            BalanceTrendSeries(hero.name, palette.series[slot], slot, values)
        }
    }
    val scale = remember(series, chartMetric) {
        val values = series.flatMap { it.values }.filterNotNull()
        if (values.isEmpty()) null else BalanceTrendScale.fromValues(values, chartMetric.displayStep)
    }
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
    val awaitingSeasonResults = seasons.any { it.code !in results }
    val showChartSkeleton = scopeLoading || (scale == null && !selectionCleared && unmatched == null && awaitingSeasonResults)
    val rangeLabel = when {
        seasons.isEmpty() -> null
        seasons.size == 1 -> "S${seasons.first().code}"
        else -> "S${seasons.first().code}–S${seasons.last().code}"
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).navigationBarsPadding()
            .padding(start = BalancePageGutter, end = BalancePageGutter, top = 8.dp, bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        BalanceScopePanel(summary = (listOfNotNull(rangeLabel) + scopeLabels).joinToString(" · "), onOpen = onOpenScope)
        BalanceSideToggle(showAttackers, onSideToggle, enabled = !scopeLoading)
        FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            TrendMenuFilter(
                selected = chartMetric,
                actionLabel = "趋势指标：${chartMetric.label}",
                highlighted = true,
                enabled = !scopeLoading,
                options = BalanceMetric.entries.filter { it != BalanceMetric.SCORE || scoreAvailable },
                optionLabel = BalanceMetric::label,
                onPick = { metric = it }
            )
            TrendFilterButton(
                label = "选择角色 ${selectedHeroes.size}/$MAX_TREND_HEROES",
                enabled = !scopeLoading && candidateNames.isNotEmpty(),
                onClick = { showPicker = true },
                actionLabel = "选择角色，已选 ${selectedHeroes.size} 名，最多 $MAX_TREND_HEROES 名"
            )
        }

        if (seasons.isEmpty() && !scopeLoading) {
            TacticalEmptyResults(message = "当前范围暂无可查询的赛季。")
        } else if (!allSeasonsUnavailable && !showChartSkeleton && scale == null) {
            TacticalEmptyResults(message = when {
                unmatched != null -> "官网平衡数据中未找到「$unmatched」，可手动选择角色。"
                selectionCleared -> "请选择角色查看趋势。"
                series.isEmpty() -> "当前范围暂无${chartMetric.label}数据。"
                else -> "所选角色暂无${chartMetric.label}数据。"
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
                                    actionLabel = "选择赛季，当前为 $seasonName",
                                    options = seasons.asReversed(),
                                    optionLabel = FilterOption::trendSeasonLabel,
                                    onPick = { selectedSeason = it.code }
                                )
                                Text(
                                    baseline?.let { "基准线 ${chartMetric.format(it)}" } ?: "${seasons.size} 个赛季",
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
                    if (pickerDraft.slots.isNotEmpty()) savedSelection = pickerDraft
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
    var search by rememberSaveable { mutableStateOf("") }
    val names = remember(candidateNames, selection) { selection.candidateNames(candidateNames) }
    val query = search.trim()
    val candidates = remember(names, query) { names.entries.filter { (_, name) -> name.contains(query, ignoreCase = true) } }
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
                            "选择对比角色", Modifier.weight(1f),
                            style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold
                        )
                        IconButton(onClick = onCancel) { Icon(Icons.Outlined.Close, contentDescription = "取消选择") }
                    }
                    SearchBar(
                        keyword = search,
                        onKeywordChange = { search = it },
                        onClear = { search = "" },
                        isSearching = false,
                        placeholder = "搜索角色"
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        TacticalBadge("已选 $selectedCount/$MAX_TREND_HEROES", highlighted = selectedCount > 0, tabular = true)
                        Text(
                            "${candidates.size} 名角色",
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
                        message = "没有匹配的角色",
                        actionLabel = "清空搜索",
                        onClear = if (search.isEmpty()) null else ({ search = "" })
                    )
                }
            }
            items(candidates, key = { it.key }) { (id, name) ->
                val slot = selection.slots.indexOfFirst { it?.id == id }
                val selected = slot >= 0
                TacticalSelectionRow(
                    title = name,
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
            ) { Text("清空已选") }
            FilledTonalButton(
                onClick = onDone,
                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                shape = TacticalStyle.tileShape
            ) { Text("完成") }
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
    val retrySettings = settingsError != null
    val retrySeasons = failures.isNotEmpty()
    val (retained, unavailable) = failures.partition { results[it.code]?.data != null }
    val summary = listOfNotNull(
        "筛选设置仍为上次加载的版本。".takeIf { retrySettings },
        retained.takeIf { it.isNotEmpty() }?.joinToString("、") { "S${it.code}" }
            ?.let { "$it 仍显示上次结果。" },
        unavailable.takeIf { it.isNotEmpty() }?.joinToString("、") { "S${it.code}" }
            ?.let { "$it 暂无结果。" }
    )
    WikiErrorCard(
        title = when {
            retrySettings && retrySeasons -> "筛选设置和赛季数据未能更新"
            retrySettings -> "筛选设置未能更新"
            else -> "赛季数据未能更新"
        },
        supportingText = summary.joinToString("\n"),
        message = buildList {
            if (settingsError != null) add("筛选设置：${settingsError.message}")
            failures.forEach { add("S${it.code}：${results[it.code]?.error?.message.orEmpty()}") }
        }.joinToString("\n"),
        loading = isLoading,
        retryLabel = when {
            retrySettings && retrySeasons -> "重试设置与赛季"
            retrySettings -> "重试设置"
            else -> "重试失败赛季"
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
        DropdownMenu(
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
            metric.format(current) to metric.difference(current, previous?.let { line.values.getOrNull(it) })
        }
    }
    val (valueWidth, deltaWidth) = remember(readings, valueStyle, deltaStyle, measurer, density) {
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
                contentDescription = "正在加载本赛季数据"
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
                            if (metric.isPercent) "较上季 · 百分点" else "较上季",
                            color = colors.onSurfaceVariant,
                            style = type.labelSmall,
                            textAlign = TextAlign.End
                        )
                    }
                }
            }
            repeat(series.size.coerceAtLeast(1)) { index ->
                val line = series.getOrNull(index)
                val (value, difference) = readings.getOrNull(index) ?: ("—" to null)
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
                        append("${line?.name.orEmpty()}，${metric.label} ${value.asBalanceReading()}")
                        if (difference != null) append("，较上一季 ${difference.asBalanceReading()}")
                        else if (showDifference) append("，无上一季对比")
                    }
                }
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 1.dp).then(rowSemantics),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (line != null) {
                        TrendLegendMarker(line.marker, colors.onSurfaceVariant)
                        Text(line.name, Modifier.weight(1f), style = nameStyle)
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
