package com.nekolaska.calabiyau.feature.wiki.playerlevel

import android.content.res.Configuration
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.tooling.preview.Preview
import com.materialkolor.Contrast
import com.materialkolor.DynamicMaterialExpressiveTheme
import com.materialkolor.PaletteStyle
import com.materialkolor.dynamiccolor.ColorSpec
import com.nekolaska.calabiyau.core.ui.AppShapes
import com.nekolaska.calabiyau.feature.wiki.playerlevel.model.PlayerLevelEntry

@Preview(name = "经验表 · 浅色", widthDp = 360, heightDp = 620, uiMode = Configuration.UI_MODE_NIGHT_NO, locale = "zh-rCN")
@Preview(name = "经验表 · 深色", widthDp = 400, heightDp = 620, uiMode = Configuration.UI_MODE_NIGHT_YES, locale = "zh-rCN")
@Preview(name = "经验表 · 窄屏大字号", widthDp = 320, heightDp = 540, fontScale = 1.5f, locale = "zh-rCN")
@Composable
internal fun PlayerLevelExperienceSheetPreview() = ExperienceSheetPreview(amoled = false)

@Preview(name = "经验表 · AMOLED 大字号", widthDp = 320, heightDp = 540, fontScale = 1.5f,
    uiMode = Configuration.UI_MODE_NIGHT_YES, locale = "zh-rCN")
@Composable
internal fun PlayerLevelExperienceAmoledPreview() = ExperienceSheetPreview(amoled = true)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ExperienceSheetPreview(amoled: Boolean) {
    val entries = listOf(0, 1_200, null, 2_000_000_000, 8_000, 10_000, 12_000, 15_000).mapIndexed { index, exp ->
        PlayerLevelEntry(level = index + 1, requiredExp = exp, frameImageUrl = null, frameName = null)
    }
    DynamicMaterialExpressiveTheme(
        seedColor = Color(0xFF625B71),
        motionScheme = MotionScheme.expressive(),
        isDark = isSystemInDarkTheme(),
        isAmoled = amoled,
        style = PaletteStyle.TonalSpot,
        contrastLevel = Contrast.Default.value,
        specVersion = ColorSpec.SpecVersion.SPEC_2025,
        animate = false
    ) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
                // Preview the shared sheet content without a modal window.
                Surface(Modifier.fillMaxWidth(), shape = AppShapes.sheet, color = MaterialTheme.colorScheme.surfaceContainerLow) {
                    PlayerLevelExperienceSheetContent(entries, onDismiss = {})
                }
            }
        }
    }
}
