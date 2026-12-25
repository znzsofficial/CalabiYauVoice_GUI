package com.nekolaska.calabiyau.feature.settings

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AppShortcut
import androidx.compose.material.icons.outlined.BlurOn
import androidx.compose.material.icons.outlined.ColorLens
import androidx.compose.material.icons.outlined.Contrast
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.core.launcher.LauncherIconTheme
import com.nekolaska.calabiyau.core.preferences.AppPrefs
import com.nekolaska.calabiyau.core.ui.AppShapes
import com.nekolaska.calabiyau.core.ui.AppSpacing
import com.nekolaska.calabiyau.core.ui.AppTextStyles
import com.nekolaska.calabiyau.core.ui.LocalAmoledDark
import com.nekolaska.calabiyau.core.ui.LocalHighReadabilityDrawer
import com.nekolaska.calabiyau.core.ui.LocalLiquidGlassEnabled
import com.nekolaska.calabiyau.core.ui.LocalSeedColor
import com.nekolaska.calabiyau.core.ui.LocalThemeMode

@Composable
internal fun themeModeLabel(mode: Int): String = when (mode) {
    AppPrefs.THEME_LIGHT -> stringResource(R.string.theme_light)
    AppPrefs.THEME_DARK -> stringResource(R.string.theme_dark)
    else -> stringResource(R.string.language_system)
}

@Composable
internal fun AppearanceSettingsSection(onOpenColors: () -> Unit) {
    val strings = LocalResources.current
    var themeMode by LocalThemeMode.current
    var amoledDark by LocalAmoledDark.current
    var liquidGlassEnabled by LocalLiquidGlassEnabled.current
    var highReadabilityDrawer by LocalHighReadabilityDrawer.current
    var launcherIconTheme by remember { mutableIntStateOf(AppPrefs.launcherIconTheme) }

    SettingsGroupHeader(strings.getString(R.string.ui_theme), topPadding = AppSpacing.small)
    SettingsCard {
        var showThemeDialog by remember { mutableStateOf(false) }
        SettingsItem(
            icon = Icons.Outlined.Contrast,
            title = strings.getString(R.string.ui_theme_mode),
            value = themeModeLabel(themeMode)
        ) { showThemeDialog = true }
        if (showThemeDialog) {
            SettingsSingleChoiceDialog(
                title = strings.getString(R.string.ui_theme_mode),
                options = listOf(AppPrefs.THEME_SYSTEM, AppPrefs.THEME_LIGHT, AppPrefs.THEME_DARK)
                    .map { it to themeModeLabel(it) },
                selectedValue = themeMode,
                onSelect = { themeMode = it; AppPrefs.themeMode = it; showThemeDialog = false },
                onDismissRequest = { showThemeDialog = false }
            )
        }
        SettingsDivider()
        SettingsToggleItem(
            icon = Icons.Outlined.DarkMode,
            title = strings.getString(R.string.ui_pure_black),
            subtitle = strings.getString(R.string.ui_use_a_black_background_in_dark_mode),
            checked = amoledDark
        ) {
            amoledDark = it
            AppPrefs.amoledDark = it
        }
        SettingsDivider()
        SettingsItem(
            icon = Icons.Outlined.ColorLens,
            title = SettingsPage.COLORS.title,
            value = strings.getString(themeColorName(LocalSeedColor.current.intValue)),
            onClick = onOpenColors
        )
    }

    SettingsGroupHeader(strings.getString(R.string.ui_visual_effects))
    SettingsCard {
        var showLauncherIconDialog by remember { mutableStateOf(false) }
        val launcherIconName = when (launcherIconTheme) {
            AppPrefs.LAUNCHER_ICON_SYSTEM -> strings.getString(R.string.ui_system_accent)
            else -> strings.getString(R.string.ui_dark_brand_icon)
        }
        SettingsItem(
            icon = Icons.Outlined.AppShortcut,
            title = strings.getString(R.string.ui_launcher_icon),
            value = launcherIconName,
            onClick = { showLauncherIconDialog = true }
        )
        if (showLauncherIconDialog) {
            val context = LocalContext.current
            SettingsDialog(
                onDismissRequest = { showLauncherIconDialog = false },
                title = { Text(strings.getString(R.string.ui_launcher_icon)) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.medium)) {
                        Text(
                            strings.getString(R.string.ui_the_launcher_may_take_a_moment_to),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Column(
                            modifier = Modifier.selectableGroup(),
                            verticalArrangement = Arrangement.spacedBy(AppSpacing.xSmall)
                        ) {
                            listOf(
                                AppPrefs.LAUNCHER_ICON_BRAND to strings.getString(R.string.ui_dark_brand_icon),
                                AppPrefs.LAUNCHER_ICON_SYSTEM to strings.getString(R.string.ui_system_accent)
                            ).forEach { [theme, label] ->
                                val selected = launcherIconTheme == theme
                                val colors = MaterialTheme.colorScheme
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(SettingsIconFrameShape)
                                        .border(
                                            width = if (selected) 1.5.dp else 1.dp,
                                            color = if (selected) colors.primary else colors.outlineVariant.copy(alpha = 0.35f),
                                            shape = SettingsIconFrameShape
                                        )
                                        .selectable(
                                            selected = selected,
                                            role = Role.RadioButton,
                                            onClick = {
                                                launcherIconTheme = theme
                                                AppPrefs.launcherIconTheme = theme
                                                LauncherIconTheme.apply(context, theme)
                                                showLauncherIconDialog = false
                                            }
                                        )
                                        .minimumInteractiveComponentSize()
                                        .padding(horizontal = AppSpacing.large, vertical = AppSpacing.medium),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(AppSpacing.iconGap)
                                ) {
                                    RadioButton(selected = selected, onClick = null)
                                    Text(
                                        text = label,
                                        style = AppTextStyles.settingsItemTitle,
                                        color = if (selected) colors.primary else colors.onSurface
                                    )
                                }
                            }
                        }
                    }
                },
                shape = AppShapes.dialog,
                confirmButton = {
                    TextButton(onClick = { showLauncherIconDialog = false }) { Text(strings.getString(R.string.core_ui_close)) }
                }
            )
        }

        SettingsDivider()
        SettingsToggleItem(
            icon = Icons.Outlined.BlurOn,
            title = strings.getString(R.string.ui_liquid_glass),
            subtitle = strings.getString(R.string.ui_requires_android_12_or_newer),
            checked = liquidGlassEnabled,
            onCheckedChange = {
                liquidGlassEnabled = it
                AppPrefs.liquidGlassEnabled = it
            }
        )

        SettingsDivider()
        SettingsToggleItem(
            icon = Icons.Outlined.Visibility,
            title = strings.getString(R.string.ui_increase_drawer_contrast),
            subtitle = strings.getString(R.string.ui_make_text_easier_to_read_on_glass),
            checked = highReadabilityDrawer,
            onCheckedChange = {
                highReadabilityDrawer = it
                AppPrefs.highReadabilityDrawer = it
            }
        )
    }
}
