package com.nekolaska.calabiyau.feature.weapon.skin

import android.content.res.Configuration
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.nekolaska.calabiyau.feature.weapon.components.WeaponSelectorOption
import com.nekolaska.calabiyau.feature.weapon.list.WeaponListApi.WeaponCategory
import com.nekolaska.calabiyau.feature.weapon.skin.WeaponSkinFilterApi.Quality

@Preview(name = "武器外观筛选 · 浅色", widthDp = 390, heightDp = 150, locale = "zh-rCN")
@Preview(name = "武器外观筛选 · 窄屏大字号", widthDp = 320, heightDp = 165, fontScale = 1.5f,
    uiMode = Configuration.UI_MODE_NIGHT_YES, locale = "zh-rCN")
@Composable
internal fun WeaponSkinFilterPreview() {
    val options = remember {
        listOf(
            WeaponSelectorOption(WeaponCategory.PRIMARY.displayName, "霰弹枪", "自由意志", 12),
            WeaponSelectorOption(WeaponCategory.PRIMARY.displayName, "自动步枪", "警探", 8),
            WeaponSelectorOption(WeaponCategory.SECONDARY.displayName, "副武器", "焚焰者", 5)
        )
    }
    var searchQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf<String?>(options.first().category) }
    var selectedWeapon by remember { mutableStateOf<String?>(options.first().weapon) }
    var selectedQuality by remember { mutableStateOf<Quality?>(Quality.COLLECTION) }
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                WeaponSkinFilterBar(
                    searchQuery = searchQuery,
                    onSearchQueryChange = { searchQuery = it },
                    weaponOptions = options,
                    selectedWeaponCategory = selectedCategory,
                    selectedWeapon = selectedWeapon,
                    onWeaponSelected = { category, weapon ->
                        selectedCategory = category
                        selectedWeapon = weapon
                    },
                    selectedQuality = selectedQuality,
                    onQualitySelected = { selectedQuality = it }
                )
            }
        }
    }
}
