package ui.screens

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.rememberWindowState
import data.BalanceDataApi
import data.BalanceDataApi.ApiResult
import data.BalanceQueryKey
import data.ImageLoader
import io.github.composefluent.ExperimentalFluentApi
import io.github.composefluent.FluentTheme
import io.github.composefluent.component.*
import io.github.composefluent.icons.Icons
import io.github.composefluent.icons.regular.*
import io.github.composefluent.surface.Card
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import ui.components.ComboBox
import ui.components.StyledWindow

// ════════════════════════════════════════════════════════
//  平衡数据窗口（Desktop / Fluent UI）
// ════════════════════════════════════════════════════════

@OptIn(ExperimentalFluentApi::class)
@Composable
fun BalanceDataWindow(onCloseRequest: () -> Unit) {
    val windowState = rememberWindowState(
        width = 960.dp,
        height = 760.dp,
        position = WindowPosition(Alignment.Center)
    )

    StyledWindow(
        title = "平衡数据",
        onCloseRequest = onCloseRequest,
        state = windowState,
        onKeyEvent = { keyEvent ->
            if (keyEvent.key == Key.Escape && keyEvent.type == KeyEventType.KeyDown) {
                onCloseRequest(); true
            } else false
        },
    ) { insetModifier ->
        BalanceDataContent(modifier = insetModifier)
    }
}

// ────────────────────────────────────────────
//  排序
// ────────────────────────────────────────────

internal enum class SortField(
    val label: String,
    val value: (BalanceDataApi.HeroBalanceData) -> Double?
) {
    WIN_RATE("胜率", BalanceDataApi.HeroBalanceData::winRate),
    SELECT_RATE("选取率", BalanceDataApi.HeroBalanceData::selectRate),
    KD("KD", BalanceDataApi.HeroBalanceData::kd),
    DAMAGE("场均伤害", BalanceDataApi.HeroBalanceData::damageAve),
    SCORE("场均得分", BalanceDataApi.HeroBalanceData::score)
}

internal enum class SortOrder { ASC, DESC }

internal fun sortBalanceHeroes(
    heroes: List<BalanceDataApi.HeroBalanceData>,
    field: SortField,
    order: SortOrder,
    scoreAvailable: Boolean
): List<BalanceDataApi.HeroBalanceData> {
    val values = if (order == SortOrder.DESC) reverseOrder<Double>() else naturalOrder<Double>()
    return heroes.filter { it.hasStats(scoreAvailable) }.sortedWith(
        compareBy<BalanceDataApi.HeroBalanceData, Double?>(nullsLast(values), field.value)
    )
}

private data class BalanceDataRequest(
    val settingsVersion: Int,
    val filterVersion: Int,
    val query: BalanceQueryKey
)

internal data class BalanceWindowFilters(
    val mode: String? = null,
    val season: String? = null,
    val map: String? = null,
    val ranks: Set<String> = emptySet()
) {
    fun reconcile(settings: BalanceDataApi.BalanceSettings): BalanceWindowFilters = copy(
        mode = mode?.takeIf { code -> settings.modes.any { it.code == code } }
            ?: (settings.modes.firstOrNull { it.name == "排位爆破" } ?: settings.modes.firstOrNull())?.code,
        season = season?.takeIf { code -> settings.seasons.any { it.code == code } }
            ?: settings.seasons.firstOrNull()?.code,
        map = map?.takeIf { code -> settings.maps.any { it.code == code } },
        ranks = ranks.intersect(settings.ranks.map { it.code }.toSet())
    )

    // A click may have been queued from the previous catalog. Ignore it if its code disappeared.
    fun acceptChange(next: BalanceWindowFilters, settings: BalanceDataApi.BalanceSettings): BalanceWindowFilters =
        if (next.reconcile(settings) == next) next else this

    fun queryOrNull(): BalanceQueryKey? {
        return BalanceQueryKey.of(mode ?: return null, map.orEmpty(), ranks.toList(), season ?: return null)
    }
}

// ────────────────────────────────────────────
//  主内容
// ────────────────────────────────────────────

@OptIn(ExperimentalFluentApi::class)
@Composable
private fun BalanceDataContent(modifier: Modifier = Modifier) {
    // ── 状态 ──
    var isLoadingSettings by remember { mutableStateOf(true) }
    var isLoadingData by remember { mutableStateOf(false) }
    var settingsError by remember { mutableStateOf<String?>(null) }
    var dataError by remember { mutableStateOf<Pair<BalanceDataRequest, String>?>(null) }
    var settings by remember { mutableStateOf<BalanceDataApi.BalanceSettings?>(null) }
    var loadedData by remember { mutableStateOf<Pair<BalanceQueryKey, BalanceDataApi.BalanceResult>?>(null) }
    var settingsVersion by remember { mutableIntStateOf(0) }
    var filterVersion by remember { mutableIntStateOf(0) }
    var pendingDataRefresh by remember { mutableStateOf(false) }

    // 筛选
    var filters by remember { mutableStateOf(BalanceWindowFilters()) }

    // 显示
    var showAttackers by remember { mutableStateOf(false) }
    var sortField by remember { mutableStateOf(SortField.WIN_RATE) }
    var sortOrder by remember { mutableStateOf(SortOrder.DESC) }

    // 元信息映射
    val characterMap = remember(settings) {
        settings?.characters?.associateBy { it.code.toIntOrNull() ?: 0 } ?: emptyMap()
    }
    val positionMap = remember(settings) {
        settings?.positions?.associateBy { it.code } ?: emptyMap()
    }

    // 地图选项（前面加"全选"）
    val mapOptions = remember(settings) {
        listOf("全选") + (settings?.maps?.map { it.name } ?: emptyList())
    }

    fun reloadSettings() {
        settingsVersion++
        isLoadingSettings = true
        isLoadingData = false
        settingsError = null
        dataError = null
        pendingDataRefresh = true
    }

    fun changeFilters(proposed: BalanceWindowFilters) {
        val next = filters.acceptChange(proposed, settings ?: return)
        if (next == filters) return
        filters = next
        pendingDataRefresh = false
        filterVersion++
    }

    // ── 加载设置 ──
    val requestVersion = settingsVersion
    LaunchedEffect(requestVersion) {
        if (requestVersion != settingsVersion) return@LaunchedEffect
        try {
            when (val result = BalanceDataApi.fetchSettings(forceRefresh = requestVersion > 0)) {
                is ApiResult.Success -> {
                    currentCoroutineContext().ensureActive()
                    if (requestVersion != settingsVersion) return@LaunchedEffect
                    val s = result.data
                    filters = filters.reconcile(s)
                    filterVersion++
                    settings = s
                    if (result.isOffline) settingsError = "未能读取最新设置，仍使用上次加载的筛选选项。"
                }
                is ApiResult.Error -> {
                    currentCoroutineContext().ensureActive()
                    if (requestVersion == settingsVersion) {
                        settingsError = if (settings == null) result.message
                            else "筛选设置刷新失败，仍使用上次加载的选项：${result.message}"
                    }
                }
            }
        } finally {
            if (requestVersion == settingsVersion) isLoadingSettings = false
        }
    }

    fun currentDataRequest(): BalanceDataRequest? {
        if (isLoadingSettings) return null
        return BalanceDataRequest(
            settingsVersion = settingsVersion,
            filterVersion = filterVersion,
            query = filters.queryOrNull() ?: return null
        )
    }
    val dataRequest = currentDataRequest()
    val balanceResult = loadedData?.takeIf { it.first == filters.queryOrNull() }?.second
    val errorMessage = listOfNotNull(settingsError, dataError?.takeIf { it.first == dataRequest }?.second)
        .joinToString("\n").ifEmpty { null }
    val scoreAvailable = data.BalanceSeasons.supportsScore(filters.season.orEmpty())

    // ── 加载数据 ──
    LaunchedEffect(dataRequest) {
        val request = dataRequest
        if (request != currentDataRequest()) return@LaunchedEffect
        if (request == null) {
            isLoadingData = false
            if (!isLoadingSettings) {
                loadedData = null
                pendingDataRefresh = false
            }
            return@LaunchedEffect
        }
        val forceRefresh = pendingDataRefresh
        pendingDataRefresh = false
        val query = request.query

        isLoadingData = true
        dataError = null
        if (loadedData?.first != query) loadedData = null
        if (sortField == SortField.SCORE && !data.BalanceSeasons.supportsScore(query.season)) {
            sortField = SortField.WIN_RATE
            sortOrder = SortOrder.DESC
        }
        try {
            when (val result = BalanceDataApi.fetchBalanceData(
                modeCode = query.mode,
                mapCode = query.map,
                rankCodes = query.ranks,
                season1Code = query.season,
                forceRefresh = forceRefresh
            )) {
                is ApiResult.Success -> {
                    currentCoroutineContext().ensureActive()
                    if (request != currentDataRequest()) return@LaunchedEffect
                    loadedData = query to result.data
                    if (result.isOffline) dataError = request to "未能读取最新排名，仍显示上次加载的数据。"
                }
                is ApiResult.Error -> {
                    currentCoroutineContext().ensureActive()
                    if (request == currentDataRequest()) dataError = request to result.message
                }
            }
        } finally {
            if (request == currentDataRequest()) isLoadingData = false
        }
    }

    // 排序
    val sortedList = remember(balanceResult, showAttackers, sortField, sortOrder, scoreAvailable) {
        val list = if (showAttackers) balanceResult?.attackers else balanceResult?.defenders
        sortBalanceHeroes(list.orEmpty(), sortField, sortOrder, scoreAvailable)
    }

    Column(modifier.fillMaxSize()) {
        // ── 顶部工具栏 ──
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Regular.DataBarVertical, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text("平衡数据", fontWeight = FontWeight.Bold, fontSize = 16.sp)
            Spacer(Modifier.width(8.dp))
            Text(
                "数据来源：卡拉彼丘官网",
                fontSize = 11.sp,
                color = FluentTheme.colors.text.text.secondary
            )
            Spacer(Modifier.weight(1f))
            Button(
                onClick = { reloadSettings() },
                disabled = isLoadingSettings || isLoadingData
            ) {
                Icon(Icons.Regular.ArrowSync, contentDescription = null, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(4.dp))
                Text("刷新", fontSize = 12.sp)
            }
        }

        // ── 内容区 ──
        when {
            isLoadingSettings && settings == null -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        ProgressRing()
                        Text("正在加载…", fontSize = 13.sp, color = FluentTheme.colors.text.text.secondary)
                    }
                }
            }
            errorMessage != null && settings == null -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.padding(32.dp)
                    ) {
                        Icon(
                            Icons.Regular.ErrorCircle,
                            contentDescription = null,
                            modifier = Modifier.size(40.dp),
                            tint = Color(0xFFE57373)
                        )
                        Text(
                            errorMessage,
                            fontSize = 13.sp,
                            textAlign = TextAlign.Center,
                            color = FluentTheme.colors.text.text.secondary
                        )
                        Spacer(Modifier.height(4.dp))
                        Button(onClick = { reloadSettings() }) { Text("重试") }
                    }
                }
            }
            settings != null -> {
                val s = settings!!

                // ── 筛选区（Card）──
                Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
                    Column(
                        Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        // 第一行：模式 + 赛季 + 地图
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            ComboBox(
                                header = "模式",
                                items = s.modes.map { it.name },
                                selected = s.modes.indexOfFirst { it.code == filters.mode }.takeIf { it >= 0 },
                                onSelectionChange = { idx, _ ->
                                    s.modes.getOrNull(idx)?.let { changeFilters(filters.copy(mode = it.code)) }
                                }
                            )
                            ComboBox(
                                header = "赛季",
                                items = s.seasons.map { it.name },
                                selected = s.seasons.indexOfFirst { it.code == filters.season }.takeIf { it >= 0 },
                                onSelectionChange = { idx, _ ->
                                    s.seasons.getOrNull(idx)?.let { changeFilters(filters.copy(season = it.code)) }
                                }
                            )
                            ComboBox(
                                header = "地图",
                                items = mapOptions,
                                selected = s.maps.indexOfFirst { it.code == filters.map } + 1,
                                onSelectionChange = { idx, _ ->
                                    if (idx == 0 || idx - 1 in s.maps.indices) {
                                        changeFilters(filters.copy(map = s.maps.getOrNull(idx - 1)?.code))
                                    }
                                }
                            )
                        }

                        // 第二行：段位多选
                        Column {
                            Text("段位", fontSize = 12.sp, color = FluentTheme.colors.text.text.secondary)
                            Spacer(Modifier.height(4.dp))
                            Row(
                                Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                // 全选按钮
                                ToggleButton(
                                    checked = filters.ranks.isEmpty(),
                                    onCheckedChanged = { changeFilters(filters.copy(ranks = emptySet())) }
                                ) {
                                    Text("全选", fontSize = 11.sp)
                                }
                                s.ranks.forEach { rank ->
                                    ToggleButton(
                                        checked = rank.code in filters.ranks,
                                        onCheckedChanged = {
                                            val ranks = filters.ranks
                                            val next = if (rank.code in ranks) ranks - rank.code else ranks + rank.code
                                            changeFilters(filters.copy(ranks = next))
                                        }
                                    ) {
                                        Text(rank.name, fontSize = 11.sp)
                                    }
                                }
                            }
                        }
                    }
                }

                // ── 进攻/防守切换 ──
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ToggleButton(
                        checked = !showAttackers,
                        onCheckedChanged = { showAttackers = false }
                    ) {
                        Icon(Icons.Regular.Shield, contentDescription = null, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("防守方", fontSize = 12.sp)
                    }
                    ToggleButton(
                        checked = showAttackers,
                        onCheckedChanged = { showAttackers = true }
                    ) {
                        Icon(Icons.Regular.Flash, contentDescription = null, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("进攻方", fontSize = 12.sp)
                    }

                    Spacer(Modifier.weight(1f))

                    if (isLoadingSettings || isLoadingData) {
                        ProgressRing(Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("加载中…", fontSize = 11.sp, color = FluentTheme.colors.text.text.secondary)
                    }
                }

                // ── 表格区（Card）──
                Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).weight(1f)) {
                    Column(Modifier.fillMaxSize()) {
                        // 表头
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "#",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.width(28.dp),
                                textAlign = TextAlign.Center
                            )
                            Text(
                                "角色",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.width(140.dp)
                            )
                            SortField.entries.forEach { field ->
                                SortableHeaderCell(
                                    label = field.label,
                                    isActive = sortField == field,
                                    order = if (sortField == field) sortOrder else null,
                                    onClick = {
                                        if (sortField == field) {
                                            sortOrder = if (sortOrder == SortOrder.DESC) SortOrder.ASC else SortOrder.DESC
                                        } else {
                                            sortField = field
                                            sortOrder = SortOrder.DESC
                                        }
                                    },
                                    modifier = Modifier.weight(1f),
                                    enabled = field != SortField.SCORE || scoreAvailable
                                )
                            }
                        }
                        Divider(Modifier.padding(horizontal = 12.dp))

                        // 数据列表
                        if (sortedList.isEmpty() && !isLoadingSettings && !isLoadingData) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Text(
                                    errorMessage ?: "当前赛季、筛选条件及攻防方暂无有效数据，请切换赛季或筛选条件。",
                                    fontSize = 13.sp,
                                    color = if (errorMessage != null) Color(0xFFE57373) else FluentTheme.colors.text.text.secondary,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.padding(24.dp)
                                )
                            }
                        } else {
                            Column(Modifier.fillMaxSize()) {
                                if (errorMessage != null) {
                                    Text(
                                        errorMessage,
                                        color = Color(0xFFE57373),
                                        fontSize = 12.sp,
                                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                                        textAlign = TextAlign.Center
                                    )
                                }
                                LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
                                itemsIndexed(sortedList, key = { _, item -> item.id }) { index, hero ->
                                    val meta = characterMap[hero.id]
                                    val position = meta?.let { positionMap[it.positionCode] }

                                    HeroRow(
                                        rank = index + 1,
                                        hero = hero,
                                        meta = meta,
                                        positionName = position?.name ?: "",
                                        highlightField = sortField,
                                        scoreAvailable = scoreAvailable
                                    )

                                    if (index < sortedList.lastIndex) {
                                        Divider(Modifier.padding(horizontal = 16.dp))
                                    }
                                }
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(4.dp))
            }
        }
    }
}

// ────────────────────────────────────────────
//  排序表头单元格
// ────────────────────────────────────────────

@OptIn(ExperimentalFluentApi::class)
@Composable
private fun SortableHeaderCell(
    label: String,
    isActive: Boolean,
    order: SortOrder?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    Row(
        modifier
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            label,
            fontSize = 12.sp,
            fontWeight = if (isActive) FontWeight.Bold else FontWeight.Normal,
            color = if (isActive) FluentTheme.colors.fillAccent.default
            else FluentTheme.colors.text.text.secondary
        )
        if (isActive && order != null) {
            Spacer(Modifier.width(2.dp))
            Icon(
                if (order == SortOrder.DESC) Icons.Regular.ChevronDown else Icons.Regular.ChevronUp,
                contentDescription = null,
                modifier = Modifier.size(12.dp),
                tint = FluentTheme.colors.fillAccent.default
            )
        }
    }
}

// ────────────────────────────────────────────
//  角色数据行
// ────────────────────────────────────────────

private fun winRateColor(rate: Double): Color = when {
    rate >= 52.0 -> Color(0xFF4CAF50)
    rate >= 50.0 -> Color(0xFF8BC34A)
    rate >= 48.0 -> Color(0xFFFF9800)
    else -> Color(0xFFF44336)
}

@OptIn(ExperimentalFluentApi::class)
@Composable
private fun HeroRow(
    rank: Int,
    hero: BalanceDataApi.HeroBalanceData,
    meta: BalanceDataApi.CharacterMeta?,
    positionName: String,
    highlightField: SortField,
    scoreAvailable: Boolean
) {
    // 角色头像
    var avatarBitmap by remember(meta?.imageUrl) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(meta?.imageUrl) {
        val url = meta?.imageUrl ?: return@LaunchedEffect
        avatarBitmap = ImageLoader.loadNetworkImage(BalanceDataApi.client, url)
    }

    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // 排名
        Text(
            "$rank",
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            color = when (rank) {
                1 -> Color(0xFFFFD700)
                2 -> Color(0xFFC0C0C0)
                3 -> Color(0xFFCD7F32)
                else -> FluentTheme.colors.text.text.secondary
            },
            modifier = Modifier.width(28.dp),
            textAlign = TextAlign.Center
        )

        // 头像
        Box(
            Modifier
                .size(28.dp)
                .clip(CircleShape)
                .background(FluentTheme.colors.control.secondary),
            contentAlignment = Alignment.Center
        ) {
            if (avatarBitmap != null) {
                Image(
                    bitmap = avatarBitmap!!,
                    contentDescription = hero.heroName,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )
            } else {
                Icon(
                    Icons.Regular.Person,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = FluentTheme.colors.text.text.secondary
                )
            }
        }

        Spacer(Modifier.width(8.dp))

        // 名字 + 职业
        Column(Modifier.width(100.dp)) {
            Text(
                hero.heroName,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (positionName.isNotEmpty()) {
                Text(
                    positionName,
                    fontSize = 10.sp,
                    color = FluentTheme.colors.text.text.secondary
                )
            }
        }

        // 数据列
        DataCell(
            value = hero.winRate.formatBalanceValue("%.1f%%"),
            isHighlight = highlightField == SortField.WIN_RATE,
            color = hero.winRate?.let(::winRateColor),
            modifier = Modifier.weight(1f)
        )
        DataCell(
            value = hero.selectRate.formatBalanceValue("%.1f%%"),
            isHighlight = highlightField == SortField.SELECT_RATE,
            modifier = Modifier.weight(1f)
        )
        DataCell(
            value = hero.kd.formatBalanceValue("%.2f"),
            isHighlight = highlightField == SortField.KD,
            color = hero.kd?.let { if (it >= 1.0) Color(0xFF4CAF50) else Color(0xFFF44336) },
            modifier = Modifier.weight(1f)
        )
        DataCell(
            value = hero.damageAve.formatBalanceValue("%.0f"),
            isHighlight = highlightField == SortField.DAMAGE,
            modifier = Modifier.weight(1f)
        )
        DataCell(
            value = hero.score.takeIf { scoreAvailable }.formatBalanceValue("%.0f"),
            isHighlight = highlightField == SortField.SCORE,
            modifier = Modifier.weight(1f)
        )
    }
}

internal fun Double?.formatBalanceValue(format: String): String = this?.let { format.format(it) } ?: "—"

@OptIn(ExperimentalFluentApi::class)
@Composable
private fun DataCell(
    value: String,
    isHighlight: Boolean,
    color: Color? = null,
    modifier: Modifier = Modifier
) {
    Text(
        text = value,
        fontSize = 13.sp,
        fontWeight = if (isHighlight) FontWeight.Bold else FontWeight.Normal,
        color = color ?: if (isHighlight) FluentTheme.colors.fillAccent.default
        else FluentTheme.colors.text.text.primary,
        textAlign = TextAlign.Center,
        maxLines = 1,
        modifier = modifier
    )
}

// ────────────────────────────────────────────
//  Divider（Fluent 风格分隔线）
// ────────────────────────────────────────────

@OptIn(ExperimentalFluentApi::class)
@Composable
private fun Divider(modifier: Modifier = Modifier) {
    Box(
        modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(FluentTheme.colors.stroke.card.default.copy(alpha = 0.3f))
    )
}
