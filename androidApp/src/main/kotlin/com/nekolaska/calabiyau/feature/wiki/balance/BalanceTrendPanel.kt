package com.nekolaska.calabiyau.feature.wiki.balance

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.nekolaska.calabiyau.core.ui.TacticalCard
import com.nekolaska.calabiyau.core.ui.TacticalStyle
import com.nekolaska.calabiyau.core.ui.WikiSheetFrame
import com.nekolaska.calabiyau.core.ui.tacticalTabular
import com.nekolaska.calabiyau.core.usage.BalanceTrendLoadOutcome
import com.nekolaska.calabiyau.feature.wiki.balance.model.BalanceMetric
import com.nekolaska.calabiyau.feature.wiki.balance.model.CharacterMeta
import com.nekolaska.calabiyau.feature.wiki.balance.model.FilterOption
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
    onOpenScope: () -> Unit,
    showAttackers: Boolean,
    onSideToggle: (Boolean) -> Unit,
    characterMap: Map<Int, CharacterMeta>,
    palette: BalanceTrendPalette,
    onRetry: () -> Unit,
    initialHeroId: Int? = null,
    unmatchedCharacterName: String? = null,
    initialSelection: BalanceTrendSelection = BalanceTrendSelection(),
    onLoadOutcome: ((BalanceTrendLoadOutcome) -> Unit)? = null
) {
    var metric by rememberSaveable { mutableStateOf(BalanceMetric.WIN_RATE) }
    var selectedSeason by rememberSaveable { mutableStateOf<String?>(null) }
    var showPicker by rememberSaveable { mutableStateOf(false) }
    var savedSelection by rememberSaveable(stateSaver = BalanceTrendSelectionSaver) {
        mutableStateOf(initialSelection)
    }
    val colors = MaterialTheme.colorScheme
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
    val availableHeroIds = remember(bySeason, seasons) {
        seasons.indices.reversed().flatMap { index ->
            val seasonCode = seasons[index].code
            bySeason[index].values.filter { hero ->
                hero.id != 0 && hero.valueFor(BalanceMetric.WIN_RATE, seasonCode) != null
            }.map { it.id }
        }.distinct()
    }
    val defaultHeroId = when {
        unmatchedCharacterName != null -> null
        initialHeroId != null -> initialHeroId
        else -> availableHeroIds.firstOrNull { it in heroNames }
            ?: heroNames.keys.firstOrNull().takeIf { !isLoading && results.isNotEmpty() }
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
    val scoreAvailable = seasons.any { BalanceSeasons.supportsScore(it.code) }
    val chartMetric = if (metric == BalanceMetric.SCORE && !scoreAvailable) {
        BalanceMetric.WIN_RATE
    } else metric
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
            seasons, results, isLoading,
            hasChart = scale != null,
            selectionCleared = savedSelection.slots.isNotEmpty() && selectedHeroes.isEmpty()
        )
        LaunchedEffect(outcome, onLoadOutcome) { outcome?.let(onLoadOutcome) }
    }
    val selectedIndex = seasons.indexOfFirst { it.code == selectedSeason }.takeIf { it >= 0 }
        ?: seasons.indexOfLast { results[it.code]?.data != null }.takeIf { it >= 0 }
        ?: seasons.lastIndex
    val failures = seasons.filter { results[it.code]?.failed == true }
    val rangeLabel = when {
        seasons.isEmpty() -> "赛季"
        seasons.size == 1 -> "S${seasons.first().code}"
        else -> "S${seasons.first().code}–S${seasons.last().code}"
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).navigationBarsPadding()
            .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Column {
            Column(
                Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    .clip(TacticalStyle.pillShape)
                    .clickable(role = Role.Button, onClickLabel = "筛选统计范围", onClick = onOpenScope)
                    .padding(bottom = 8.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    "$rangeLabel ${chartMetric.label}走势",
                    style = MaterialTheme.typography.titleLarge.tacticalTabular(),
                    fontWeight = FontWeight.Bold,
                    color = colors.onSurface
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("统计范围", style = MaterialTheme.typography.bodySmall, color = colors.primary)
                        Icon(Icons.Outlined.ExpandMore, contentDescription = null,
                            modifier = Modifier.padding(start = 2.dp).size(14.dp), tint = colors.primary)
                    }
                    scopeLabels.forEach { label ->
                        Text("· $label", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                    }
                }
            }
            HorizontalDivider(color = palette.grid)
        }

        FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            TrendMenuPill(
                label = chartMetric.label,
                highlighted = true,
                palette = palette,
                options = BalanceMetric.entries.filter { it != BalanceMetric.SCORE || scoreAvailable },
                optionLabel = BalanceMetric::label,
                onPick = { metric = it }
            )
            TrendMenuPill(
                label = if (showAttackers) "进攻方" else "防守方",
                highlighted = false,
                palette = palette,
                options = listOf(false, true),
                optionLabel = { if (it) "进攻方" else "防守方" },
                onPick = onSideToggle
            )
            TrendPill(
                label = "选择角色 ${selectedHeroes.size}/$MAX_TREND_HEROES",
                palette = palette,
                enabled = candidateNames.isNotEmpty(),
                onClick = { showPicker = true },
                actionLabel = "选择角色，已选 ${selectedHeroes.size} 名，最多 $MAX_TREND_HEROES 名"
            )
        }

        if (unmatchedCharacterName != null && selectedHeroes.isEmpty()) {
            Text(
                "官网平衡数据中未找到「$unmatchedCharacterName」。可手动选择对比角色，或切换到「排名」。",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant
            )
            return@Column
        }

        if (isLoading) {
            LinearProgressIndicator(Modifier.fillMaxWidth().height(2.dp))
        }

        if (seasons.isEmpty()) {
            Text("暂无可查询的赛季", style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            return@Column
        }

        val baseline = chartMetric.referenceBaseline?.takeIf { ref ->
            scale != null && ref >= scale.ticks.last() && ref <= scale.ticks.first()
        }
        val currentSeason = seasons[selectedIndex]
        val previousIndex = (selectedIndex - 1).takeIf {
            seasons.getOrNull(it)?.code?.toIntOrNull() == currentSeason.code.toInt() - 1
        }

        TacticalCard(
            compact = true,
            accentColor = colors.primary,
            border = BorderStroke(1.dp, palette.outline),
            containerColor = palette.board
        ) {
            Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                FlowRow(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        baseline?.let { "基准线 ${chartMetric.format(it)}" } ?: "${seasons.size} 个赛季",
                        style = MaterialTheme.typography.labelSmall.tacticalTabular(),
                        color = colors.onSurfaceVariant
                    )
                    if (seasons.size > DEFAULT_TREND_SEASON_COUNT) {
                        // Not every label fits on a long axis; keep exact season selection available.
                        TrendMenuPill(
                            label = currentSeason.trendSeasonLabel(),
                            highlighted = false,
                            palette = palette,
                            options = seasons.asReversed(),
                            optionLabel = FilterOption::trendSeasonLabel,
                            onPick = { selectedSeason = it.code }
                        )
                    } else {
                        Text(
                            currentSeason.trendSeasonLabel(),
                            style = MaterialTheme.typography.labelSmall.tacticalTabular(),
                            fontWeight = FontWeight.SemiBold,
                            color = colors.primary
                        )
                    }
                }

                if (scale != null) {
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
                } else {
                    Box(Modifier.fillMaxWidth().heightIn(min = 148.dp), contentAlignment = Alignment.Center) {
                        Text(
                            when {
                                isLoading || results.isEmpty() -> "正在加载赛季数据…"
                                failures.size == seasons.size -> "赛季数据加载失败"
                                series.isEmpty() -> "未选择对比角色"
                                else -> "所选角色暂无该指标的数据"
                            },
                            color = colors.onSurfaceVariant,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                    BalanceTrendSeasonLabels(seasons, selectedIndex, failures) { selectedSeason = it }
                }

                HorizontalDivider(color = palette.grid)
                TrendReadout(series, chartMetric, selectedIndex, previousIndex, results[currentSeason.code])

                if (failures.isNotEmpty()) {
                    FlowRow(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            "加载失败：${failures.joinToString("、") { "S${it.code}" }}",
                            Modifier.align(Alignment.CenterVertically),
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.error
                        )
                        TextButton(onClick = onRetry, enabled = !isLoading) {
                            Text("重试失败赛季")
                        }
                    }
                }
            }
        }
    }

    if (showPicker) {
        var search by rememberSaveable { mutableStateOf("") }
        val candidates = candidateNames.entries.filter { (_, name) -> name.contains(search.trim(), ignoreCase = true) }
        WikiSheetFrame(onDismiss = { showPicker = false }) {
            Column(
                Modifier.fillMaxWidth().heightIn(max = 560.dp).padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("选择对比角色", style = MaterialTheme.typography.titleLarge)
                Text("最多可选 $MAX_TREND_HEROES 名角色。", style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(search, { search = it }, Modifier.fillMaxWidth(), label = { Text("搜索角色") }, singleLine = true)
                if (candidates.isEmpty()) Text("没有匹配的角色", style = MaterialTheme.typography.bodyMedium)
                LazyColumn(Modifier.weight(1f, fill = false)) {
                    items(candidates, key = { it.key }) { (id, name) ->
                        val selected = selectedHeroes.any { it.id == id }
                        val canToggle = selected || selectedHeroes.size < MAX_TREND_HEROES
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                .toggleable(value = selected, enabled = canToggle, role = Role.Checkbox) {
                                    savedSelection = savedSelection.withDefault(defaultHero).toggle(BalanceTrendHero(id, name))
                                }.padding(horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Checkbox(checked = selected, onCheckedChange = null, enabled = canToggle)
                            Text(name, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
                TextButton(onClick = { showPicker = false }, modifier = Modifier.align(Alignment.End)) { Text("完成") }
            }
        }
    }
}

@Composable
private fun <T> TrendMenuPill(
    label: String,
    highlighted: Boolean,
    palette: BalanceTrendPalette,
    options: List<T>,
    optionLabel: (T) -> String,
    onPick: (T) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        TrendPill(label, palette, highlighted = highlighted, hasMenu = true, onClick = { expanded = true })
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { item ->
                DropdownMenuItem(text = { Text(optionLabel(item)) }, onClick = {
                    onPick(item)
                    expanded = false
                })
            }
        }
    }
}

@Composable
private fun TrendPill(
    label: String,
    palette: BalanceTrendPalette,
    onClick: () -> Unit,
    highlighted: Boolean = false,
    hasMenu: Boolean = false,
    enabled: Boolean = true,
    actionLabel: String? = null
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        modifier = Modifier.semantics { if (actionLabel != null) contentDescription = actionLabel },
        enabled = enabled,
        shape = CircleShape,
        color = if (highlighted) colors.primary else colors.surfaceContainer,
        contentColor = when {
            highlighted -> colors.onPrimary
            enabled -> colors.onSurface
            else -> colors.onSurface.copy(alpha = 0.38f)
        },
        border = if (highlighted) null else BorderStroke(1.dp, palette.outline)
    ) {
        Row(
            Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(label, style = MaterialTheme.typography.labelMedium.tacticalTabular(), fontWeight = FontWeight.SemiBold)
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
    result: BalanceTrendSeason?
) {
    val colors = MaterialTheme.colorScheme
    val status = when {
        result == null -> "等待加载"
        result.failed && result.data != null -> "更新失败，显示上次加载的数据"
        result.failed -> "本赛季加载失败"
        else -> null
    }
    if (status != null) Text(status, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
    val values = series.map { metric.format(it.values[selected]) }
    val differences = series.map { line ->
        metric.difference(line.values[selected], previous?.let { line.values[it] })?.removeSuffix(" pp")
    }
    val showDifference = differences.any { it != null }
    val valueStyle = MaterialTheme.typography.bodyMedium.tacticalTabular().copy(fontWeight = FontWeight.Bold)
    val deltaStyle = MaterialTheme.typography.labelMedium.tacticalTabular().copy(fontWeight = FontWeight.SemiBold)
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val valueWidth = with(density) {
        (values.maxOfOrNull { measurer.measure(it, valueStyle, maxLines = 1).size.width } ?: 0).toDp()
    }
    val deltaWidth = with(density) {
        (differences.filterNotNull().maxOfOrNull { measurer.measure(it, deltaStyle, maxLines = 1).size.width } ?: 0).toDp()
    }
    if (showDifference) {
        Text(
            if (metric.isPercent) "较上季 · 百分点" else "较上季",
            Modifier.fillMaxWidth(),
            color = colors.onSurfaceVariant,
            style = MaterialTheme.typography.labelSmall,
            textAlign = TextAlign.End
        )
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        // Align the two numeric columns, and stack them only if they would crowd out the names.
        val stackNumbers = showDifference && maxWidth < valueWidth + deltaWidth + 96.dp
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            series.forEachIndexed { index, line ->
                val difference = differences[index]
                val deltaColor = balanceDeltaColor(difference)
                val change: @Composable (Modifier) -> Unit = { modifier ->
                    Text(
                        difference ?: "—",
                        modifier.clearAndSetSemantics {
                            contentDescription = when {
                                difference == null -> "无上一季对比"
                                difference == "持平" -> "与上一季持平"
                                metric.isPercent -> "较上一季 $difference 个百分点"
                                else -> "较上一季 $difference"
                            }
                        },
                        color = deltaColor,
                        style = deltaStyle,
                        textAlign = TextAlign.End
                    )
                }
                Row(Modifier.fillMaxWidth().padding(vertical = 1.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Canvas(Modifier.size(10.dp)) { drawBalanceTrendMarker(line.marker, colors.onSurfaceVariant, center, 3.5.dp.toPx()) }
                    Text(line.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                    if (stackNumbers) {
                        Column(horizontalAlignment = Alignment.End) {
                            Text(values[index], style = valueStyle)
                            change(Modifier)
                        }
                    } else {
                        Text(values[index], Modifier.width(valueWidth + 1.dp), style = valueStyle, textAlign = TextAlign.End)
                        if (showDifference) change(Modifier.width(deltaWidth + 1.dp))
                    }
                }
            }
        }
    }
}
