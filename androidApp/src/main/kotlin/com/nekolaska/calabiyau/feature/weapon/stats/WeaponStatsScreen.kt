package com.nekolaska.calabiyau.feature.weapon.stats

import com.nekolaska.calabiyau.core.i18n.gameName
import com.nekolaska.calabiyau.core.i18n.isEnglishUi
import com.nekolaska.calabiyau.core.i18n.gameTerms
import androidx.compose.ui.res.stringResource
import com.nekolaska.calabiyau.R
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
import kotlinx.coroutines.CancellationException

@Composable
internal fun WeaponStatsScreen(onBack: () -> Unit, initialWeapon: String? = null) {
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
    // A linked filter follows the display language until the player starts editing it.
    var linkedWeapon by rememberSaveable { mutableStateOf(initialWeapon) }
    var typedQuery by rememberSaveable { mutableStateOf<String?>(null) }
    val editing = typedQuery != null
    val query = typedQuery ?: linkedWeapon?.let {
        if (isEnglishUi()) table?.weapon(it)?.en ?: gameName(it) else it
    }.orEmpty()
    val stopSearch = { linkedWeapon = null; typedQuery = null }
    BackHandler(enabled = editing, onBack = stopSearch)
    val background = MaterialTheme.colorScheme.background
    Scaffold(
        containerColor = background,
        contentWindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top),
        topBar = {
            TopAppBar(
                title = {
                    if (editing) {
                        val focus = remember { FocusRequester() }
                        SearchBar(Modifier.focusRequester(focus), query, { typedQuery = it }, onClear = { typedQuery = "" },
                            isSearching = false, placeholder = stringResource(R.string.weapon_search))
                        LaunchedEffect(Unit) { focus.requestFocus() }
                    } else {
                        val largeText = LocalDensity.current.fontScale > 1.15f
                        val title = stringResource(if (largeText) R.string.weapon_title_short else R.string.weapon_title)
                        Text(query.ifEmpty { title }, fontWeight = FontWeight.Bold,
                            style = if (largeText) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleLarge)
                    }
                },
                navigationIcon = {
                    if (editing) IconButton(onClick = stopSearch) {
                        Icon(Icons.Outlined.Close, stringResource(R.string.stop_search))
                    } else BackNavButton(onClick = onBack)
                },
                actions = {
                    if (!editing) {
                        if (linkedWeapon != null) IconButton(onClick = stopSearch) {
                            Icon(Icons.Outlined.Close, stringResource(R.string.clear_search))
                        }
                        IconButton(enabled = table != null, onClick = { typedQuery = query }) {
                            Icon(Icons.Outlined.Search, stringResource(R.string.weapon_search))
                        }
                    }
                    IconButton(enabled = table != null, onClick = { exporting = true }) {
                        Icon(Icons.Outlined.Download, stringResource(R.string.export_csv))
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
                current != null -> WeaponTable(current, exporter, query, { typedQuery = "" }, exporting) { exporting = false }
                failed -> ErrorState(Modifier.fillMaxSize(), stringResource(R.string.weapon_load_error), onRetry = { attempt++ })
                else -> ShimmerGroup {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        repeat(6) { ShimmerBox(Modifier.fillMaxWidth().height(64.dp), TacticalStyle.cardShape) }
                    }
                }
            }
        }
    }
}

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
    val matches = remember(table, query) { gameTerms.weaponMatcher(table, query) }
    val ranking = remember(table, metric, distance, base, query) { table.ranking(metric, distance, base, matches) }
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
                        val message = when (notice) {
                            WeaponStats.RangeNotice.HIP_FIRE_ONLY -> R.string.range_hip
                            WeaponStats.RangeNotice.NO_HIP_FIRE -> R.string.range_no_hip
                            WeaponStats.RangeNotice.ADS_AND_SLUGS -> R.string.range_ads
                        }
                        Text(stringResource(message, distance), Modifier.padding(vertical = 4.dp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall.tacticalTabular())
                    }
                }
                if (ranking.isEmpty()) item("empty") {
                    val next = table.alternative(distance, base, matches)
                    if (next != null) {
                        val changeScope = base && !next.baseOnly
                        val changeDistance = distance != next.distance
                        val message = when {
                            !changeDistance -> stringResource(R.string.weapon_no_base)
                            changeScope -> stringResource(R.string.weapon_build_missing, distance)
                            else -> stringResource(R.string.weapon_range_missing, distance)
                        }
                        val action = when {
                            !changeDistance -> stringResource(R.string.all_builds)
                            changeScope -> stringResource(R.string.weapon_show_all, next.distance)
                            else -> stringResource(R.string.weapon_show_range, next.distance)
                        }
                        TacticalEmptyResults(message, actionLabel = action) {
                            base = next.baseOnly
                            distance = next.distance
                        }
                    } else {
                        TacticalEmptyResults(
                            if (gameTerms.isUnlistedWeapon(table, query)) stringResource(R.string.weapon_absent) else stringResource(R.string.no_match),
                            actionLabel = stringResource(R.string.clear_search), onClear = clearQuery)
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
    val fileScope = if (base) "仅基础状态" else "含强化与技能"
    val scope = if (base) stringResource(R.string.csv_base) else stringResource(R.string.all_builds)
    val summary = listOfNotNull(stringResource(R.string.range_meters, distance), scope, stringResource(R.string.csv_sort, metric.displayLabel()),
        query.trim().takeIf { it.isNotEmpty() }?.let { stringResource(R.string.csv_query, it) })
    CsvExportSheet(
        exporter = exporter,
        title = stringResource(R.string.csv_title),
        options = listOf(
            CsvExportOption(stringResource(R.string.csv_filtered), ranking.size, 30, summary, "主武器-${metric.label}-$distance-$fileScope",
                stringResource(R.string.csv_save)) { table.exportCsv(ranking, metric) },
            CsvExportOption(stringResource(R.string.csv_all), table.rows.sumOf { it.meters.size }, 30,
                listOf(stringResource(R.string.csv_agents), stringResource(R.string.csv_ranges)), "主武器-${table.version}", stringResource(R.string.csv_save_all)) { table.exportCsv() }
        ),
        fieldGroups = listOf(
            stringResource(R.string.csv_version) to stringResource(R.string.csv_version_help),
            stringResource(R.string.csv_body) to stringResource(R.string.csv_body_help),
            stringResource(R.string.csv_hits) to stringResource(R.string.csv_hits_help),
            stringResource(R.string.csv_source) to stringResource(R.string.csv_source_help)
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
    ) { Text(stringResource(R.string.source_table), style = MaterialTheme.typography.labelMedium) }
}

@Composable
private fun WeaponAttribution(table: WeaponStats) {
    val type = MaterialTheme.typography
    val colors = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(stringResource(R.string.weapon_author, table.author), style = type.titleSmall, fontWeight = FontWeight.SemiBold)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(stringResource(R.string.weapon_season, table.seasons), style = type.labelMedium.tacticalTabular(), color = colors.onSurfaceVariant)
            Text(stringResource(R.string.weapon_updated, table.version), style = type.labelMedium.tacticalTabular(), color = colors.onSurfaceVariant)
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
                stringResource(R.string.weapon_calculation),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
