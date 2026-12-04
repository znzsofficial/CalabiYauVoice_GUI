package com.nekolaska.calabiyau.feature.wiki.extraction

import android.content.res.Configuration
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import com.nekolaska.calabiyau.core.ui.rememberLoadState
import com.nekolaska.calabiyau.feature.wiki.extraction.model.DropDifficulty
import com.nekolaska.calabiyau.feature.wiki.extraction.model.DropRate
import com.nekolaska.calabiyau.feature.wiki.extraction.model.DropTask
import data.ApiResult
import java.math.BigDecimal

// December 4 升变 fixture: an exact decimal, a long stage name and two different source types.
private val sampleRates = listOf(
    DropRate("晶骸核心（阶段 6·升变）", "Boss阶段", 3, "升变", BigDecimal("1.7537273964925453")),
    DropRate("战车", "野怪掉落容器", 3, "升变", BigDecimal("1.0512725968461822")),
    DropRate("战车", "晶源体", 3, "升变", BigDecimal("1.0512725968461822"))
)

@Preview(widthDp = 320, heightDp = 650, fontScale = 1.5f, locale = "zh-rCN")
@Preview(widthDp = 480, heightDp = 650, uiMode = Configuration.UI_MODE_NIGHT_YES, locale = "zh-rCN")
@Composable
internal fun DropRateLayoutPreview() {
    val rates = rememberLoadState(sampleRates, enabled = false, initiallyLoaded = true,
        cachedFetch = { ApiResult.Success(sampleRates) }, fetch = { ApiResult.Success(sampleRates) })
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()) {
        Surface(Modifier.fillMaxSize()) {
            Column {
                DropScopeControls(DropDifficulty.RISE, showLegacy = true, selectedTask = DropTask.ITEMS,
                    onSelectTask = {}, onSelectDifficulty = {})
                Box(Modifier.weight(1f)) {
                    ExtractionDropLookupList(emptyMap(), "切割器", "Q3 卓越", {}, {}, rates = rates, onShowRates = {})
                }
            }
        }
    }
}
