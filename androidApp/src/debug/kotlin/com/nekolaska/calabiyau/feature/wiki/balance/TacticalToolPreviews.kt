package com.nekolaska.calabiyau.feature.wiki.balance

import android.content.res.Configuration
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.materialkolor.Contrast
import com.materialkolor.DynamicMaterialExpressiveTheme
import com.materialkolor.PaletteStyle
import com.materialkolor.dynamiccolor.ColorSpec
import com.nekolaska.calabiyau.feature.wiki.balance.model.BalanceMetric
import com.nekolaska.calabiyau.feature.wiki.balance.model.BalanceResult
import com.nekolaska.calabiyau.feature.wiki.balance.model.CharacterMeta
import com.nekolaska.calabiyau.feature.wiki.balance.model.FilterOption
import com.nekolaska.calabiyau.feature.wiki.balance.model.HeroBalanceData
import com.nekolaska.calabiyau.feature.wiki.balance.model.PositionMeta
import com.nekolaska.calabiyau.feature.wiki.gamesettings.PcSettingsListHeader
import com.nekolaska.calabiyau.feature.wiki.gamesettings.model.PcSettingField
import com.nekolaska.calabiyau.feature.wiki.gamesettings.model.PcSettingsBlock
import com.nekolaska.calabiyau.feature.wiki.gamesettings.model.PcSettingsSection
import com.nekolaska.calabiyau.feature.wiki.gamesettings.model.PcSettingsView
import com.nekolaska.calabiyau.feature.wiki.gamesettings.pcSettingsItems
import data.ApiResult
import data.ErrorKind

// 种子取自外观设置的预设色，配色风格、对比度和色彩规范沿用应用默认设置。
@Preview(
    name = "趋势 · 360dp 暖粉浅色",
    widthDp = 360,
    heightDp = 650,
    uiMode = Configuration.UI_MODE_NIGHT_NO,
    locale = "zh-rCN"
)
@Composable
internal fun BalanceTrendWarmThemePreview() {
    BalanceTrendTacticalPreview(seedColor = Color(0xFFE91E63), isDark = false)
}

@Preview(name = "趋势 · 移除第一条曲线", widthDp = 360, heightDp = 650, locale = "zh-rCN")
@Composable
internal fun BalanceTrendRemainingSeriesPreview() {
    BalanceTrendTacticalPreview(
        seedColor = Color(0xFFE91E63),
        isDark = false,
        initialSelection = BalanceTrendSelection(listOf(null, BalanceTrendHero(104, "明"), null, null))
    )
}

@Preview(
    name = "趋势 · 360dp 绿色深色",
    widthDp = 360,
    heightDp = 650,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    locale = "zh-rCN"
)
@Composable
internal fun BalanceTrendGreenDarkPreview() {
    BalanceTrendTacticalPreview(seedColor = Color(0xFF0F9D58), isDark = true)
}

@Preview(
    name = "趋势 · 320dp 紫色 AMOLED 大字号",
    widthDp = 320,
    heightDp = 800,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
    fontScale = 1.5f,
    locale = "zh-rCN"
)
@Composable
internal fun BalanceTrendAmoledPreview() {
    BalanceTrendTacticalPreview(
        seedColor = Color(0xFF9C27B0),
        isDark = true,
        isAmoled = true,
        simulateMissingSeason = true,
        settingsFailed = true
    )
}

@Preview(name = "趋势 · 首次加载", widthDp = 360, heightDp = 650, locale = "zh-rCN")
@Composable
internal fun BalanceTrendLoadingPreview() {
    BalanceTrendTacticalPreview(seedColor = Color(0xFFE91E63), isDark = false, loading = true, scopeLoading = true)
}

@Preview(name = "趋势 · 加载赛季 · 大字号深色", widthDp = 320, heightDp = 800, fontScale = 1.5f,
    uiMode = Configuration.UI_MODE_NIGHT_YES, locale = "zh-rCN")
@Composable
internal fun BalanceTrendSeasonLoadingPreview() {
    BalanceTrendTacticalPreview(
        seedColor = Color(0xFF9C27B0), isDark = true, isAmoled = true, loading = true, pendingSeasonCode = "18"
    )
}

private val trendPreviewHeroes = mapOf(
    101 to "米雪儿", 104 to "明", 105 to "奥黛丽", 106 to "拉薇", 107 to "玛德蕾娜", 108 to "星绘",
    109 to "加拉蒂亚", 110 to "白墨", 111 to "令", 112 to "梅瑞狄斯"
)

@Preview(name = "趋势选人 · 320dp 大字号", widthDp = 320, heightDp = 650, fontScale = 1.5f, locale = "zh-rCN")
@Composable
internal fun BalanceTrendHeroPickerPreview() {
    var selection by remember {
        mutableStateOf(BalanceTrendSelection(listOf(null, BalanceTrendHero(104, "明"), null, null)))
    }
    BalanceTrendPreviewTheme(seedColor = Color(0xFFE91E63), isDark = false, isAmoled = false) {
        Surface(
            Modifier.fillMaxWidth(),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            contentColor = MaterialTheme.colorScheme.onSurface
        ) {
            BalanceTrendHeroPickerContent(
                candidateNames = trendPreviewHeroes,
                selection = selection,
                onSelectionChange = { selection = it },
                onCancel = {},
                onDone = {}
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun BalanceTrendPreviewTheme(
    seedColor: Color, isDark: Boolean, isAmoled: Boolean, content: @Composable () -> Unit
) {
    DynamicMaterialExpressiveTheme(
        seedColor = seedColor,
        motionScheme = MotionScheme.expressive(),
        isDark = isDark,
        isAmoled = isAmoled,
        style = PaletteStyle.TonalSpot,
        contrastLevel = Contrast.Default.value,
        specVersion = ColorSpec.SpecVersion.SPEC_2025,
        animate = false,
        content = content
    )
}

@Composable
private fun BalanceTrendTacticalPreview(
    seedColor: Color,
    isDark: Boolean,
    isAmoled: Boolean = false,
    simulateMissingSeason: Boolean = false,
    settingsFailed: Boolean = false,
    loading: Boolean = false,
    scopeLoading: Boolean = false,
    pendingSeasonCode: String? = null,
    initialSelection: BalanceTrendSelection = BalanceTrendSelection(
        listOf(BalanceTrendHero(101, "米雪儿"), BalanceTrendHero(104, "明"), null, null)
    )
) {
    val seasons = listOf("虚想龙歌", "猎夜呢喃", "长廊追迹", "虚弦暗变", "暗帷迷踪", "错季花园")
        .mapIndexed { index, name -> FilterOption((index + 13).toString(), name) }
    val values = listOf(49.06, 47.75, 48.04, 47.97, 43.41, 46.81)
    val comparison = listOf(49.68, 49.11, 50.03, 48.97, 48.72, 49.84)
    val results = seasons.mapIndexedNotNull { index, season ->
        if (scopeLoading || season.code == pendingSeasonCode) return@mapIndexedNotNull null
        val result = BalanceResult(
            attackers = emptyList(),
            defenders = listOf(
                HeroBalanceData(101, "米雪儿", values[index], 44.0, 0.95, 277.0, 240.0),
                HeroBalanceData(104, "明", comparison[index], 18.0, 1.08, 283.0, 244.0)
            )
        ).takeUnless { simulateMissingSeason && season.code == "16" }
        val error = if (simulateMissingSeason && season.code in listOf("16", "17")) {
            ApiResult.Error("请求超时", ErrorKind.TIMEOUT)
        } else null
        season.code to BalanceTrendSeason(result, error)
    }.toMap()
    BalanceTrendPreviewTheme(seedColor, isDark, isAmoled) {
        Surface(
            Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background,
            contentColor = MaterialTheme.colorScheme.onSurface
        ) {
            Column {
                BalanceDataTopBar(onBack = {}, onRefresh = {}, refreshEnabled = !loading)
                BalanceDataTabs(showTrend = true, onShowTrend = {})
                BalanceTrendPanel(
                    projection = BalanceTrendProjection(
                        seasons = if (scopeLoading) emptyList() else seasons,
                        results = results,
                        showAttackers = false,
                        characters = trendPreviewHeroes.mapValues { (id, name) -> CharacterMeta(id.toString(), name, "", id, "") },
                        metric = BalanceMetric.WIN_RATE,
                        savedSelection = if (scopeLoading) BalanceTrendSelection() else initialSelection
                    ),
                    onMetricChange = {},
                    onSelectionChange = {},
                    isLoading = loading,
                    scopeLabels = listOf("排位爆破", "全地图", "全段位"),
                    onOpenScope = if (scopeLoading) null else fun() {},
                    onSideToggle = {},
                    onRetry = { _, _ -> },
                    initialSeasonCode = pendingSeasonCode,
                    settingsError = if (settingsFailed) ApiResult.Error("未能读取最新设置", ErrorKind.NETWORK) else null
                )
            }
        }
    }
}

@Preview(name = "320dp · 大字号", widthDp = 320, heightDp = 760, fontScale = 1.5f, locale = "zh-rCN")
@Preview(name = "480dp · 深色", widthDp = 480, heightDp = 720, uiMode = Configuration.UI_MODE_NIGHT_YES, locale = "zh-rCN")
@Composable
internal fun BalanceTacticalLayoutPreview() = BalanceRankingPreview(loading = false)

@Preview(name = "排名骨架 · 320dp 大字号", widthDp = 320, heightDp = 760, fontScale = 1.5f, locale = "zh-rCN")
@Preview(name = "排名骨架 · 480dp 深色", widthDp = 480, heightDp = 720, uiMode = Configuration.UI_MODE_NIGHT_YES, locale = "zh-rCN")
@Composable
internal fun BalanceRankingLoadingPreview() = BalanceRankingPreview(loading = true)

@Preview(name = "排名 · 对比刷新失败 · 大字号", widthDp = 320, heightDp = 800, fontScale = 1.5f, locale = "zh-rCN")
@Composable
internal fun BalanceRankingComparisonErrorPreview() = BalanceRankingPreview(loading = false, comparisonMalformed = true)

@Preview(name = "排名 · 无数据 · 大字号", widthDp = 320, heightDp = 700, fontScale = 1.5f, locale = "zh-rCN")
@Composable
internal fun BalanceRankingEmptyPreview() = BalanceRankingPreview(loading = false, empty = true)

@Composable
private fun BalanceRankingPreview(loading: Boolean, comparisonMalformed: Boolean = false, empty: Boolean = false) {
    val sortField = if (comparisonMalformed) BalanceMetric.SELECT_RATE else BalanceMetric.WIN_RATE
    val current1 = HeroBalanceData(101, "米雪儿·李", 52.84, 24.40, 1.24, 3420.0, 108.5)
    val base1 = HeroBalanceData(101, "米雪儿·李", 51.40, 26.90, 1.18, 3290.0, 104.2)
    val current2 = HeroBalanceData(104, "明", 0.0, 22.15, null, 3680.0, 112.0)
    val base2 = HeroBalanceData(104, "明", 0.0, 21.80, 1.29, 3610.0, 110.8)
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()) {
        Surface(
            Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background,
            contentColor = MaterialTheme.colorScheme.onSurface
        ) {
            Column(Modifier.fillMaxSize()) {
                BalanceDataTopBar(onBack = {}, onRefresh = {}, refreshEnabled = !loading)
                BalanceDataTabs(showTrend = false, onShowTrend = {})
                FilterSummaryBar(
                    mode = "排位爆破",
                    season = "第9赛季",
                    map = "全部地图",
                    rankNames = listOf("无限超弦", "奇点"),
                    compareSeason = "第8赛季",
                    onOpen = if (loading) null else fun() {}
                )
                SideAndSortBar(
                    showAttackers = true,
                    sortField = sortField,
                    sortOrder = BalanceSortOrder.DESC,
                    scoreAvailable = true,
                    onSideToggle = {},
                    onSortChange = {},
                    enabled = !loading
                )
                if (loading) {
                    BalanceHeroListSkeleton(hasComparison = true, showScoreNote = false, highlightField = sortField)
                    return@Column
                }
                HeroBalanceList(
                    list = if (empty) emptyList() else listOf(current1, current2),
                    listKey = "preview",
                    characterMap = mapOf(
                        101 to CharacterMeta("101", "米雪儿·李", "守护", 1, ""),
                        104 to CharacterMeta("104", "明", "决斗", 2, "")
                    ),
                    positionMap = mapOf(
                        "守护" to PositionMeta("守护", "守护", ""),
                        "决斗" to PositionMeta("决斗", "决斗", "")
                    ),
                    sortField = sortField,
                    compareMap = mapOf(101 to base1, 104 to base2),
                    seasonCode = "9",
                    compareSeasonCode = "8",
                    comparisonMalformed = comparisonMalformed,
                    showScoreNote = false,
                    onRetry = {}
                )
            }
        }
    }
}

@Preview(name = "320dp · 大字号", widthDp = 320, heightDp = 760, fontScale = 1.5f, locale = "zh-rCN")
@Preview(name = "480dp · 深色", widthDp = 480, heightDp = 720, uiMode = Configuration.UI_MODE_NIGHT_YES, locale = "zh-rCN")
@Composable
internal fun PcGameSettingsTacticalLayoutPreview() {
    val sections = listOf(
        PcSettingsSection(
            id = "graphics",
            title = "画面与渲染",
            view = PcSettingsView.RECOMMENDATIONS,
            blocks = listOf(
                PcSettingsBlock.Setting(
                    id = "s1",
                    subsection = "竞技帧率优先",
                    name = "抗锯齿与超分辨率",
                    fields = listOf(
                        PcSettingField("推荐", "DLSS 质量 / TSR 高（渲染比例 85%）"),
                        PcSettingField("说明", "兼顾远距离轮廓清晰度与团战帧率稳定性")
                    ),
                    recommendationCategory = "竞技帧率优先",
                    isQuickReference = true
                ),
                PcSettingsBlock.Setting(
                    id = "s2",
                    subsection = "竞技帧率优先",
                    name = "阴影质量",
                    fields = listOf(
                        PcSettingField("默认", "高"),
                        PcSettingField("作用", "调为低可显著降低 GPU 负载，不影响人物模型判定")
                    )
                ),
                PcSettingsBlock.Reference(
                    id = "r1",
                    subsection = "渲染比例对照",
                    nameLabel = "超分档位",
                    name = "DLSS / FSR 质量档",
                    fields = listOf(
                        PcSettingField("内部渲染比例", "66.7%"),
                        PcSettingField("1080p 实际基底", "1280 × 720")
                    )
                )
            )
        )
    )
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()) {
        Surface(Modifier.fillMaxSize()) {
            LazyColumn(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item {
                    PcSettingsListHeader(
                        view = PcSettingsView.RECOMMENDATIONS,
                        category = "画面与渲染",
                        countLabel = "2 个设置",
                        onReset = {}
                    )
                }
                pcSettingsItems(sections, query = "", onSelect = {})
            }
        }
    }
}
