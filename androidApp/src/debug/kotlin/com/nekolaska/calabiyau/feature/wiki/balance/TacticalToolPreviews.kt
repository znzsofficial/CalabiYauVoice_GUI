package com.nekolaska.calabiyau.feature.wiki.balance

import android.content.res.Configuration
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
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
import com.nekolaska.calabiyau.feature.wiki.gamesettings.PcSettingsListHeader
import com.nekolaska.calabiyau.feature.wiki.gamesettings.model.PcSettingField
import com.nekolaska.calabiyau.feature.wiki.gamesettings.model.PcSettingsBlock
import com.nekolaska.calabiyau.feature.wiki.gamesettings.model.PcSettingsSection
import com.nekolaska.calabiyau.feature.wiki.gamesettings.model.PcSettingsView
import com.nekolaska.calabiyau.feature.wiki.gamesettings.pcSettingsItems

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
        simulateMissingSeason = true
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun BalanceTrendTacticalPreview(
    seedColor: Color,
    isDark: Boolean,
    isAmoled: Boolean = false,
    simulateMissingSeason: Boolean = false,
    initialSelection: BalanceTrendSelection = BalanceTrendSelection(
        listOf(BalanceTrendHero(101, "米雪儿"), BalanceTrendHero(104, "明"), null, null)
    )
) {
    val seasons = listOf("虚想龙歌", "猎夜呢喃", "长廊追迹", "虚弦暗变", "暗帷迷踪", "错季花园")
        .mapIndexed { index, name -> FilterOption((index + 13).toString(), name) }
    val values = listOf(49.06, 47.75, 48.04, 47.97, 43.41, 46.81)
    val comparison = listOf(49.68, 49.11, 50.03, 48.97, 48.72, 49.84)
    val results = seasons.mapIndexed { index, season ->
        val result = BalanceResult(
            attackers = emptyList(),
            defenders = listOf(
                HeroBalanceData(101, "米雪儿", values[index], 44.0, 0.95, 277.0, 240.0),
                HeroBalanceData(104, "明", comparison[index], 18.0, 1.08, 283.0, 244.0)
            )
        ).takeUnless { simulateMissingSeason && season.code == "16" }
        season.code to BalanceTrendSeason(result, failed = result == null)
    }.toMap()
    DynamicMaterialExpressiveTheme(
        seedColor = seedColor,
        motionScheme = MotionScheme.expressive(),
        isDark = isDark,
        isAmoled = isAmoled,
        style = PaletteStyle.TonalSpot,
        contrastLevel = Contrast.Default.value,
        specVersion = ColorSpec.SpecVersion.SPEC_2025,
        animate = false
    ) {
        val palette = rememberBalanceTrendPalette()
        Surface(Modifier.fillMaxSize(), color = palette.page, contentColor = MaterialTheme.colorScheme.onSurface) {
            Column {
                BalanceDataTopBar(onBack = {}, onRefresh = {}, refreshEnabled = true, containerColor = palette.page)
                BalanceDataTabs(showTrend = true, palette = palette, onShowTrend = {})
                BalanceTrendPanel(
                    seasons = seasons,
                    results = results,
                    isLoading = false,
                    scopeLabels = listOf("排位爆破", "全地图", "全段位"),
                    onOpenScope = {},
                    showAttackers = false,
                    onSideToggle = {},
                    characterMap = emptyMap(),
                    palette = palette,
                    onRetry = {},
                    initialSelection = initialSelection
                )
            }
        }
    }
}

@Preview(name = "320dp · 大字号", widthDp = 320, heightDp = 760, fontScale = 1.5f, locale = "zh-rCN")
@Preview(name = "480dp · 深色", widthDp = 480, heightDp = 720, uiMode = Configuration.UI_MODE_NIGHT_YES, locale = "zh-rCN")
@Composable
internal fun BalanceTacticalLayoutPreview() {
    val current1 = HeroBalanceData(101, "米雪儿·李", 52.84, 18.40, 1.24, 3420.0, 108.5)
    val base1 = HeroBalanceData(101, "米雪儿·李", 51.40, 16.90, 1.18, 3290.0, 104.2)
    val current2 = HeroBalanceData(104, "明", 0.0, 22.15, null, 3680.0, 112.0)
    val base2 = HeroBalanceData(104, "明", 0.0, 21.80, 1.29, 3610.0, 110.8)
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize()) {
                FilterSummaryBar(
                    mode = "排位爆破",
                    season = "第9赛季",
                    map = "全部地图",
                    rankNames = listOf("无限超弦", "奇点"),
                    compareSeason = "第8赛季",
                    onOpen = {}
                )
                SideAndSortBar(
                    showAttackers = true,
                    sortField = BalanceMetric.WIN_RATE,
                    sortOrder = BalanceSortOrder.DESC,
                    scoreAvailable = true,
                    onSideToggle = {},
                    onSortChange = {}
                )
                LazyColumn(
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    item {
                        BalanceHeroCard(
                            rank = 1,
                            hero = current1,
                            compareHero = base1,
                            meta = CharacterMeta("101", "米雪儿·李", "守护", 1, ""),
                            positionName = "守护",
                            highlightField = BalanceMetric.WIN_RATE,
                            seasonCode = "9",
                            compareSeasonCode = "8"
                        )
                    }
                    item {
                        BalanceHeroCard(
                            rank = 4,
                            hero = current2,
                            compareHero = base2,
                            meta = CharacterMeta("104", "明", "决斗", 2, ""),
                            positionName = "决斗",
                            highlightField = BalanceMetric.WIN_RATE,
                            seasonCode = "9",
                            compareSeasonCode = "8"
                        )
                    }
                }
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
