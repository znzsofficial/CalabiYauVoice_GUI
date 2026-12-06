package com.nekolaska.calabiyau.feature.weapon.detail

import android.content.res.Configuration
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview

@Preview(name = "弦溯 · 浅色", widthDp = 390, heightDp = 920, locale = "zh-rCN")
@Preview(name = "弦溯 · 窄屏大字号", widthDp = 320, heightDp = 1450, fontScale = 1.5f, locale = "zh-rCN")
@Preview(name = "弦溯 · 深色", widthDp = 420, heightDp = 920, uiMode = Configuration.UI_MODE_NIGHT_YES, locale = "zh-rCN")
@Composable
internal fun WeaponExtractionPreview() {
    val detail = remember {
        checkNotNull(WeaponDetailApi.parseWeaponWikitext("警探", """
            == 常规模式 ==
            === 武器数据 ===
            {{武器|类型=自动步枪|射速=695|弹匣容量=30}}
            == 弦溯战线模式 ==
            === 武器数据 ===
            {{弦溯战线武器
            |弹种=轻型弹药
            |弹匣=25
            |槽位=8
            |耐久消耗=3
            |射速=800
            |枪口初速=720
            |散射控制=50
            |后坐力控制=55
            |弦化伤害倍率=85
            |搜索时间=1.00s
            |伤害优秀=15
            |价值优秀=20466
            |售价优秀=10233
            |伤害臻藏=31.1
            |价值臻藏=522921
            |售价臻藏=261460
            |伤害传说=37.3
            |售价传说=254520
            |瞄具配件=1.25倍快速瞄具、1.25倍稳定瞄具、1.25-2倍快速瞄具
            |枪械增幅器配件=超压导气、超载核心【警探】
            }}
            === 武器改造预览 ===
            {{#widget:弦溯战线武器改装预览|page={{PAGENAME}}}}
        """.trimIndent()))
    }
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()) {
        Surface(Modifier.fillMaxSize()) {
            WeaponDetailContent(detail, onOpenWikiUrl = {}, initialSection = WeaponSection.EXTRACTION)
        }
    }
}
