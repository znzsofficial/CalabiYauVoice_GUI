package com.nekolaska.calabiyau.feature.character.detail

import android.content.res.Configuration
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp

@Preview(name = "角色趋势入口 · 浅色", widthDp = 360, heightDp = 120, locale = "zh-rCN")
@Preview(name = "角色趋势入口 · 大字号深色", widthDp = 320, heightDp = 140, fontScale = 1.5f,
    uiMode = Configuration.UI_MODE_NIGHT_YES, locale = "zh-rCN")
@Composable
internal fun CharacterBalanceTrendEntryPreview() {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()) {
        Surface(Modifier.fillMaxWidth()) {
            Box(Modifier.padding(vertical = 12.dp)) {
                BalanceTrendEntry(onClick = {})
            }
        }
    }
}
