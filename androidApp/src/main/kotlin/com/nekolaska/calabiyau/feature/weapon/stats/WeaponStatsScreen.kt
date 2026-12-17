package com.nekolaska.calabiyau.feature.weapon.stats

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nekolaska.calabiyau.core.export.CsvExporter
import com.nekolaska.calabiyau.core.export.rememberCsvExporter
import com.nekolaska.calabiyau.core.export.CsvExportOption
import com.nekolaska.calabiyau.core.export.CsvExportSheet
import com.nekolaska.calabiyau.core.ui.*
import com.nekolaska.calabiyau.core.ui.SearchBar
import data.WeaponMetric
import data.WeaponSample
import data.WeaponStats
import data.isUnlistedWeapon
import kotlinx.coroutines.CancellationException

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun WeaponStatsScreen(onBack: () -> Unit) {
    val context = LocalContext.current.applicationContext
    var table by remember { mutableStateOf<WeaponStats?>(null) }
    var failed by remember { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    LaunchedEffect(context, attempt) {
        failed = false
        try {
            val local = WeaponStatsRepository.local(context)
            table = local
            WeaponStatsRepository.updated(local)?.let { table = it }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            failed = table == null
        }
    }
    val exporter = rememberCsvExporter()
    var exporting by rememberSaveable { mutableStateOf(false) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    val stopSearch = { searching = false; query = "" }
    BackHandler(enabled = searching, onBack = stopSearch)
    val background = MaterialTheme.colorScheme.background
    Scaffold(
        containerColor = background,
        contentWindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top),
        topBar = {
            TopAppBar(
                title = {
                    if (searching) {
                        val focus = remember { FocusRequester() }
                        SearchBar(Modifier.focusRequester(focus), query, { query = it }, onClear = { query = "" },
                            isSearching = false, placeholder = "搜索角色或状态")
                        LaunchedEffect(Unit) { focus.requestFocus() }
                    } else {
                        val largeText = LocalDensity.current.fontScale > 1.15f
                        Text(if (largeText) "武器理论排行" else "主武器理论排行", fontWeight = FontWeight.Bold,
                            style = if (largeText) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleLarge)
                    }
                },
                navigationIcon = { BackNavButton(onClick = if (searching) stopSearch else onBack) },
                actions = {
                    IconButton(enabled = table != null || searching,
                        onClick = { if (searching) stopSearch() else searching = true }) {
                        if (searching) Icon(Icons.Outlined.Close, "结束搜索")
                        else Icon(Icons.Outlined.Search, "搜索角色或状态")
                    }
                    IconButton(enabled = table != null, onClick = { exporting = true }) {
                        Icon(Icons.Outlined.Download, "导出 CSV")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = background, scrolledContainerColor = background)
            )
        }
    ) { padding ->
        Box(Modifier.padding(padding).consumeWindowInsets(padding).fillMaxSize().navigationBarsPadding().imePadding(),
            contentAlignment = Alignment.TopCenter) {
            val current = table
            when {
                current != null -> WeaponTable(current, exporter, query, { query = "" }, exporting) { exporting = false }
                failed -> ErrorState(Modifier.fillMaxSize(), "暂时无法读取主武器理论数据", onRetry = { attempt++ })
                else -> ShimmerGroup {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        repeat(6) { ShimmerBox(Modifier.fillMaxWidth().height(64.dp), TacticalStyle.cardShape) }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun WeaponTable(table: WeaponStats, exporter: CsvExporter, query: String, clearQuery: () -> Unit,
                        exporting: Boolean, closeExport: () -> Unit) {
    var metric by rememberSaveable { mutableStateOf(WeaponMetric.DPS) }
    var distance by rememberSaveable { mutableIntStateOf(10) }
    var base by rememberSaveable { mutableStateOf(true) }
    var baselineKey by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedKey by rememberSaveable { mutableStateOf<String?>(null) }
    var compareTargetKey by rememberSaveable { mutableStateOf<String?>(null) }
    val distances = remember(table) { table.rows.flatMap { it.meters }.distinct().sorted() }
    val ranking = remember(table, metric, distance, base, query) { table.ranking(metric, distance, base, query) }
    val baselineRow = remember(table, baselineKey) { table.rows.find { it.key == baselineKey } }
    val baseline = baselineRow?.sampleAt(distance)
    val leader = ranking.firstOrNull()?.value(metric) ?: 0
    val tied = ranking.getOrNull(1)?.rank == 1
    val focus = LocalFocusManager.current
    val state = rememberLazyListState()
    // Preserve scroll through recreation, but never follow the old leader down a newly sorted list.
    val filter = listOf(metric.name, distance.toString(), base.toString(), query)
    var previousFilter by rememberSaveable { mutableStateOf(filter) }
    LaunchedEffect(filter) {
        if (previousFilter != filter) state.scrollToItem(0)
        previousFilter = filter
    }
    val controls: @Composable () -> Unit = {
        WeaponRankingControls(metric, distance, distances, base, ranking.size,
            { metric = it }, { distance = it }, { base = it })
        AnimatedVisibility(visible = baselineRow != null) {
            baselineRow?.let { row ->
                WeaponBaselineStrip(row, metric, distance, { distance = it },
                    { focus.clearFocus(); compareTargetKey = row.key }, { baselineKey = null })
            }
        }
    }
    BoxWithConstraints(Modifier.widthIn(max = 720.dp).fillMaxSize().padding(horizontal = 12.dp)) {
        // On landscape screens and when the IME is visible the list must remain reachable.
        val scrollFilters = maxHeight < if (baselineRow == null) 300.dp else 390.dp
        Column {
            if (!scrollFilters) controls()
            LazyColumn(state = state, contentPadding = PaddingValues(vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (scrollFilters) item("controls") { Column { controls() } }
                table.distanceNotice(distance, base)?.let { notice ->
                    item("notice") {
                        Text(notice, Modifier.padding(vertical = 4.dp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall.tacticalTabular())
                    }
                }
                if (ranking.isEmpty()) item("empty") {
                    val next = table.alternative(distance, base, query)
                    if (next != null) {
                        val changeScope = base && !next.baseOnly
                        val changeDistance = distance != next.distance
                        val message = when {
                            !changeDistance -> "匹配的状态不在基础排行中"
                            changeScope -> "匹配的强化或技能在 $distance 米处没有数据"
                            else -> "匹配的武器没有 $distance 米数据"
                        }
                        val action = when {
                            !changeDistance -> "含强化与技能"
                            changeScope -> "查看 ${next.distance} 米全部状态"
                            else -> "查看 ${next.distance} 米"
                        }
                        TacticalEmptyResults(message, actionLabel = action) {
                            base = next.baseOnly
                            distance = next.distance
                        }
                    } else {
                        TacticalEmptyResults(
                            if (isUnlistedWeapon(query)) "原表未收录这把主武器" else "未找到匹配的角色或状态",
                            actionLabel = "清空搜索", onClear = clearQuery)
                    }
                }
                items(ranking, key = { it.row.key }) { sample ->
                    WeaponRankingCard(sample, metric, base, leader, tied, baseline, sample.row.name in table.notes,
                        Modifier.animateItem(placementSpec = MaterialTheme.motionScheme.defaultSpatialSpec())) {
                        focus.clearFocus()
                        selectedKey = sample.row.key
                    }
                }
                item("source") { WeaponCredit(table) }
            }
        }
    }
    ranking.firstOrNull { it.row.key == selectedKey }?.let { sample ->
        WeaponDetailSheet(table = table, sample = sample, metric = metric, baseOnly = base,
            filtered = query.isNotBlank(), baselineKey = baselineKey,
            onBaseline = { baselineKey = it; selectedKey = null },
            onCompare = { selectedKey = null; compareTargetKey = it },
            onDismiss = { selectedKey = null })
    }
    compareTargetKey?.let { key ->
        WeaponCompareSheet(table = table, initialKey = baselineRow?.key ?: key, metric = metric,
            initialOtherKey = key.takeUnless { it == baselineRow?.key }, onDismiss = { compareTargetKey = null })
    }
    if (exporting) WeaponExportSheet(table, exporter, ranking, metric, distance, base, query, closeExport)
}

@Composable
private fun WeaponExportSheet(table: WeaponStats, exporter: CsvExporter, ranking: List<WeaponSample>, metric: WeaponMetric,
                              distance: Int, base: Boolean, query: String, close: () -> Unit) {
    val scope = if (base) "仅基础状态" else "含强化与技能"
    val summary = listOfNotNull("$distance 米", scope, "按 ${metric.label} 排序",
        query.trim().takeIf { it.isNotEmpty() }?.let { "搜索「$it」" })
    CsvExportSheet(
        exporter = exporter,
        title = "导出表格（CSV）",
        options = listOf(
            CsvExportOption("当前筛选排行", ranking.size, 30, summary, "主武器-${metric.label}-$distance-$scope",
                "保存当前排行 CSV") { table.exportCsv(ranking, metric) },
            CsvExportOption("完整理论数据表", table.rows.sumOf { it.meters.size }, 30,
                listOf("全部角色和状态", "所有已收录距离"), "主武器-${table.version}", "保存完整表格 CSV") { table.exportCsv() }
        ),
        fieldGroups = listOf(
            "排行与版本" to "版本、赛季、排行指标、排名、名称、状态、距离。完整表的指标和排名留空。",
            "武器与身体伤害" to "伤害、载弹、射速、DPS、210 血与 230 血身体 TTK、射击间隔、清空时间。",
            "10 米爆头与击杀弹数" to "爆头和头伤强化伤害、两种血量的爆头与头伤强化 TTK、身体与两种爆头的 BTK。未收录的数值留空。",
            "来源" to "备注、整理者、来源链接。"
        ),
        onDismiss = close,
        source = { WeaponAttribution(table) },
        sourceAction = { OriginalTableButton() }
    )
}

@Composable
private fun OriginalTableButton() {
    val uri = LocalUriHandler.current
    OutlinedButton(
        onClick = { uri.openUri("https://wiki.biligame.com/klbq/主武器理论数据表") },
        shape = TacticalStyle.tileShape,
        border = TacticalStyle.tileBorder(),
        modifier = Modifier.heightIn(min = 40.dp),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
    ) { Text("Wiki 原表 ↗", style = MaterialTheme.typography.labelMedium) }
}

@Composable
private fun WeaponAttribution(table: WeaponStats) {
    val type = MaterialTheme.typography
    val colors = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text("数据由${table.author}整理", style = type.titleSmall, fontWeight = FontWeight.SemiBold)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("适用 ${table.seasons}", style = type.labelMedium.tacticalTabular(), color = colors.onSurfaceVariant)
            Text("更新 ${table.version}", style = type.labelMedium.tacticalTabular(), color = colors.onSurfaceVariant)
        }
    }
}

@Composable
private fun WeaponCredit(table: WeaponStats) {
    TacticalCard(compact = true) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(6.dp),
                itemVerticalAlignment = Alignment.CenterVertically
            ) {
                WeaponAttribution(table)
                OriginalTableButton()
            }
            Text(
                "DPS 按打空弹匣计算，不含换弹；TTK 从首发命中身体开始计时。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
