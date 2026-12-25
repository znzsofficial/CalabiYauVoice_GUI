package com.nekolaska.calabiyau.feature.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.ColorLens
import androidx.compose.material.icons.outlined.Contrast
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.core.preferences.AppPrefs
import com.nekolaska.calabiyau.core.preferences.encodeCustomSeed
import com.nekolaska.calabiyau.core.preferences.explicitSeedArgb
import com.nekolaska.calabiyau.core.ui.AppShapes
import com.nekolaska.calabiyau.core.ui.AppSpacing
import com.nekolaska.calabiyau.core.ui.LocalColorSpec2025
import com.nekolaska.calabiyau.core.ui.LocalContrastLevel
import com.nekolaska.calabiyau.core.ui.LocalPaletteStyle
import com.nekolaska.calabiyau.core.ui.LocalSeedColor
import com.nekolaska.calabiyau.core.ui.LocalWallpaperSeedColor
import com.nekolaska.calabiyau.core.ui.WallpaperSeedColor
import com.nekolaska.calabiyau.core.ui.tacticalTabular
import com.nekolaska.calabiyau.feature.tools.rememberSyncedSliderState

private data class ThemeColorSource(
    val value: Int,
    val labelRes: Int,
    val descriptionRes: Int
)

private val THEME_COLOR_SOURCES = listOf(
    ThemeColorSource(AppPrefs.SEED_WALLPAPER, R.string.ui_wallpaper, R.string.ui_use_colors_from_your_current_wallpaper),
    ThemeColorSource(0, R.string.drawer_system, R.string.ui_use_system_accent_color),
)

private val PRESET_SWATCHES = listOf(
    0xFF4285F4.toInt() to R.string.ui_blue,
    0xFF0F9D58.toInt() to R.string.ui_green,
    0xFFDB4437.toInt() to R.string.ui_red,
    0xFFF4B400.toInt() to R.string.ui_amber,
    0xFF9C27B0.toInt() to R.string.ui_purple,
    0xFF00BCD4.toInt() to R.string.ui_cyan,
    0xFFFF5722.toInt() to R.string.ui_orange,
    0xFF607D8B.toInt() to R.string.ui_blue_gray,
    0xFFE91E63.toInt() to R.string.ui_pink,
    0xFF3F51B5.toInt() to R.string.ui_indigo,
    0xFF009688.toInt() to R.string.ui_teal,
    0xFF795548.toInt() to R.string.ui_brown,
)

@Composable
internal fun ColorSettingsSection() {
    val strings = LocalResources.current
    var seedColor by LocalSeedColor.current
    var paletteStyle by LocalPaletteStyle.current
    var contrast by LocalContrastLevel.current
    var colorSpec2025 by LocalColorSpec2025.current

    SettingsGroupHeader(strings.getString(R.string.ui_color_settings), topPadding = AppSpacing.small)
    SettingsCard {
        ThemeColorPicker(seedColor) { seedColor = it; AppPrefs.customSeedColor = it }
        SettingsDivider()
        PaletteStylePicker(paletteStyle) { paletteStyle = it; AppPrefs.paletteStyle = it }
        SettingsDivider()
        ContrastLevelPicker(contrast) { contrast = it; AppPrefs.contrastLevel = it }
        SettingsDivider()
        SettingsToggleItem(
            icon = Icons.Outlined.AutoAwesome,
            title = strings.getString(R.string.ui_dynamic_colors),
            subtitle = if (colorSpec2025) strings.getString(R.string.ui_2025_style) else strings.getString(R.string.ui_2021_style),
            checked = colorSpec2025,
            tabularSubtitle = true
        ) {
            colorSpec2025 = it
            AppPrefs.colorSpec2025 = it
        }
    }
}

// ─────────────────────── 主题色选择器 ───────────────────────

internal fun themeColorName(color: Int): Int = THEME_COLOR_SOURCES.firstOrNull { it.value == color }?.labelRes
    ?: PRESET_SWATCHES.firstOrNull { it.first == color }?.second ?: R.string.ui_custom

// Choose the higher WCAG contrast of black and white on the opaque color swatch.
private fun swatchInk(background: Color) = if (background.luminance() > 0.179f) Color.Black else Color.White

@Composable
private fun ThemeColorPicker(
    currentSeedColor: Int,
    onColorSelected: (Int) -> Unit
) {
    val strings = LocalResources.current
    var showDialog by remember { mutableStateOf(false) }
    val wallpaperSeed = LocalWallpaperSeedColor.current
    val explicitArgb = explicitSeedArgb(currentSeedColor)
    val activeSwatch = when {
        explicitArgb != null -> Color(explicitArgb)
        currentSeedColor == AppPrefs.SEED_WALLPAPER && wallpaperSeed.intValue != 0 -> Color(wallpaperSeed.intValue)
        else -> MaterialTheme.colorScheme.primary
    }

    SettingsItem(
        icon = Icons.Outlined.ColorLens,
        title = strings.getString(R.string.ui_theme_color),
        value = strings.getString(themeColorName(currentSeedColor)),
        trailing = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(AppSpacing.small)
            ) {
                Box(
                    modifier = Modifier
                        .size(14.dp)
                        .clip(CircleShape)
                        .background(activeSwatch)
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
                )
                SettingsNavigationChevron()
            }
        },
        onClick = { showDialog = true }
    )

    if (showDialog) {
        // AppTheme owns the active wallpaper seed. Other themes only need this sample inside the chooser.
        val wallpaperSeedArgb = if (currentSeedColor == AppPrefs.SEED_WALLPAPER) wallpaperSeed.intValue else {
            val context = LocalContext.current
            val url by AppPrefs.wallpaperUrlState.collectAsState()
            var sample by remember(url) { mutableIntStateOf(WallpaperSeedColor.cachedColorFor(url)) }
            if (sample == 0 && !url.isNullOrBlank()) LaunchedEffect(context, url) {
                sample = WallpaperSeedColor.resolve(context, url)
            }
            sample
        }
        val initHsv = remember {
            FloatArray(3).also { hsv ->
                if (explicitArgb != null) {
                    android.graphics.Color.colorToHSV(explicitArgb, hsv)
                } else {
                    hsv[0] = 210f
                    hsv[1] = 0.7f
                    hsv[2] = 0.8f
                }
            }
        }
        var hue by remember { mutableFloatStateOf(initHsv[0]) }
        var saturation by remember { mutableFloatStateOf(initHsv[1]) }
        var value by remember { mutableFloatStateOf(initHsv[2]) }
        val isPresetSelected = PRESET_SWATCHES.any { it.first == currentSeedColor }
        var showCustomPicker by remember {
            mutableStateOf(explicitArgb != null && !isPresetSelected)
        }
        val customColor = Color(android.graphics.Color.HSVToColor(floatArrayOf(hue, saturation, value)))
        val hueColor = Color(android.graphics.Color.HSVToColor(floatArrayOf(hue, 1f, 1f)))

        SettingsDialog(
            onDismissRequest = { showDialog = false },
            title = { Text(strings.getString(R.string.ui_choose_theme_color)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    THEME_COLOR_SOURCES.forEach { source ->
                        val isSelected = source.value == currentSeedColor && !showCustomPicker
                        val swatch = when (source.value) {
                            AppPrefs.SEED_WALLPAPER -> if (wallpaperSeedArgb != 0) Color(wallpaperSeedArgb)
                            else MaterialTheme.colorScheme.primary
                            else -> MaterialTheme.colorScheme.primary
                        }
                        ThemeColorSourceRow(
                            label = strings.getString(source.labelRes),
                            description = strings.getString(source.descriptionRes),
                            swatch = swatch,
                            selected = isSelected,
                            onClick = {
                                showCustomPicker = false
                                if (source.value == AppPrefs.SEED_WALLPAPER && wallpaperSeedArgb != 0) {
                                    wallpaperSeed.intValue = wallpaperSeedArgb
                                }
                                onColorSelected(source.value)
                                showDialog = false
                            }
                        )
                    }

                    Text(
                        strings.getString(R.string.ui_presets),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    PRESET_SWATCHES.chunked(6).forEach { row ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            row.forEach { [argb, label] ->
                                val isSelected = argb == currentSeedColor && !showCustomPicker
                                val swatchColor = Color(argb)
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .aspectRatio(1f)
                                        .clip(CircleShape)
                                        .background(swatchColor)
                                        .then(
                                            if (isSelected) Modifier.border(
                                                2.dp,
                                                MaterialTheme.colorScheme.onSurface,
                                                CircleShape
                                            ) else Modifier.border(
                                                1.dp,
                                                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                                                CircleShape
                                            )
                                        )
                                        .clickable {
                                            showCustomPicker = false
                                            onColorSelected(argb)
                                            showDialog = false
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (isSelected) {
                                        Icon(
                                            Icons.Default.Check,
                                            contentDescription = strings.getString(label),
                                            tint = swatchInk(swatchColor),
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                            repeat(6 - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }

                    HorizontalDivider(thickness = 1.dp, color = settingsDividerColor())

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(SettingsIconFrameShape)
                            .clickable { showCustomPicker = !showCustomPicker }
                            .heightIn(min = 48.dp)
                            .padding(vertical = 6.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Outlined.Tune,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            strings.getString(R.string.ui_custom_color),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                        Icon(
                            if (showCustomPicker) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    if (showCustomPicker) {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .clip(SettingsIconFrameShape)
                                    .background(customColor)
                                    .border(
                                        1.dp,
                                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                                        SettingsIconFrameShape
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = String.format("#%06X", customColor.toArgb() and 0xFFFFFF),
                                    color = swatchInk(customColor),
                                    style = MaterialTheme.typography.labelLarge.tacticalTabular().copy(
                                        fontWeight = FontWeight.Bold
                                    )
                                )
                            }
                            ColorChannelSlider(
                                label = strings.getString(R.string.ui_hue),
                                value = hue,
                                valueRange = 0f..360f,
                                onValueChange = { hue = it },
                                trackBrush = Brush.horizontalGradient(
                                    listOf(
                                        Color.Red,
                                        Color.Yellow,
                                        Color.Green,
                                        Color.Cyan,
                                        Color.Blue,
                                        Color.Magenta,
                                        Color.Red
                                    )
                                )
                            )
                            ColorChannelSlider(
                                label = strings.getString(R.string.ui_saturation),
                                value = saturation,
                                valueRange = 0f..1f,
                                onValueChange = { saturation = it },
                                trackBrush = Brush.horizontalGradient(
                                    listOf(Color(0xFF9E9E9E), hueColor)
                                )
                            )
                            ColorChannelSlider(
                                label = strings.getString(R.string.ui_brightness),
                                value = value,
                                valueRange = 0f..1f,
                                onValueChange = { value = it },
                                trackBrush = Brush.horizontalGradient(
                                    listOf(Color.Black, hueColor)
                                )
                            )
                        }
                    }
                }
            },
            shape = AppShapes.dialog,
            confirmButton = {
                if (showCustomPicker) {
                    FilledTonalButton(onClick = {
                        onColorSelected(encodeCustomSeed(customColor.toArgb()))
                        showDialog = false
                    }) {
                        Text(strings.getString(R.string.ui_apply))
                    }
                } else {
                    TextButton(onClick = { showDialog = false }) {
                        Text(strings.getString(R.string.core_ui_close))
                    }
                }
            },
            dismissButton = if (showCustomPicker) {
                {
                    TextButton(onClick = { showDialog = false }) {
                        Text(stringResource(R.string.cancel))
                    }
                }
            } else null
        )
    }
}

@Composable
private fun ThemeColorSourceRow(
    label: String,
    description: String,
    swatch: Color,
    selected: Boolean,
    onClick: () -> Unit
) {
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
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(CircleShape)
                .background(swatch)
                .border(1.dp, colors.outlineVariant.copy(alpha = 0.45f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            if (selected) {
                Icon(
                    Icons.Default.Check,
                    contentDescription = null,
                    tint = swatchInk(swatch),
                    modifier = Modifier.size(16.dp)
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                label,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) colors.primary else colors.onSurface
            )
            Text(
                description,
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun ColorChannelSlider(
    label: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    trackBrush: Brush
) {
    // material3 alpha28 起自定义 track 需改用 SliderState 重载
    val sliderState = rememberSyncedSliderState(value, valueRange)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Slider(
            state = sliderState,
            onValueChange = onValueChange,
            modifier = Modifier.fillMaxWidth(),
            colors = SliderDefaults.colors(
                thumbColor = MaterialTheme.colorScheme.onSurface,
                activeTrackColor = Color.Transparent,
                inactiveTrackColor = Color.Transparent
            ),
            track = {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(16.dp)
                        .clip(CircleShape)
                        .background(trackBrush)
                )
            }
        )
    }
}

// ─────────────────────── 对比度与配色风格选择器 ───────────────────────

private data class PaletteStyleInfo(
    val index: Int,
    val labelRes: Int,
    val descriptionRes: Int
)

private data class ContrastLevelInfo(
    val index: Int,
    val labelRes: Int,
    val descriptionRes: Int
)

private val CONTRAST_LEVEL_OPTIONS = listOf(
    ContrastLevelInfo(AppPrefs.CONTRAST_DEFAULT, R.string.ui_default, R.string.ui_standard_contrast),
    ContrastLevelInfo(AppPrefs.CONTRAST_MEDIUM, R.string.ui_medium, R.string.ui_increase_contrast),
    ContrastLevelInfo(AppPrefs.CONTRAST_HIGH, R.string.ui_high, R.string.ui_maximum_contrast),
    ContrastLevelInfo(AppPrefs.CONTRAST_REDUCED, R.string.ui_reduced, R.string.ui_lower_contrast),
)

@Composable
private fun ContrastLevelPicker(
    currentIndex: Int,
    onSelected: (Int) -> Unit
) {
    val strings = LocalResources.current
    var showDialog by remember { mutableStateOf(false) }
    val currentInfo = CONTRAST_LEVEL_OPTIONS.firstOrNull { it.index == currentIndex }
        ?: CONTRAST_LEVEL_OPTIONS.first()

    SettingsItem(
        icon = Icons.Outlined.Contrast,
        title = strings.getString(R.string.ui_contrast),
        value = strings.getString(currentInfo.labelRes),
        onClick = { showDialog = true }
    )

    if (showDialog) {
        SettingsDialog(
            onDismissRequest = { showDialog = false },
            title = { Text(strings.getString(R.string.ui_choose_contrast)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.small)) {
                    CONTRAST_LEVEL_OPTIONS.forEach { info ->
                        val isSelected = info.index == currentIndex
                        val colors = MaterialTheme.colorScheme
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(SettingsIconFrameShape)
                                .border(
                                    width = if (isSelected) 1.5.dp else 1.dp,
                                    color = if (isSelected) colors.primary else colors.outlineVariant.copy(alpha = 0.35f),
                                    shape = SettingsIconFrameShape
                                )
                                .clickable {
                                    onSelected(info.index)
                                    showDialog = false
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                modifier = Modifier.size(30.dp),
                                shape = SettingsBadgeShape,
                                color = if (isSelected) colors.primaryContainer else colors.surfaceContainerLow,
                                border = BorderStroke(
                                    1.dp,
                                    if (isSelected) colors.primary.copy(alpha = 0.4f) else colors.outlineVariant.copy(alpha = 0.35f)
                                )
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    if (isSelected) {
                                        Icon(
                                            Icons.Default.Check,
                                            contentDescription = strings.getString(R.string.ui_selected),
                                            modifier = Modifier.size(16.dp),
                                            tint = colors.onPrimaryContainer
                                        )
                                    }
                                }
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    strings.getString(info.labelRes),
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isSelected) colors.primary else colors.onSurface
                                )
                                Text(
                                    strings.getString(info.descriptionRes),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            },
            shape = AppShapes.dialog,
            confirmButton = {
                TextButton(onClick = { showDialog = false }) {
                    Text(strings.getString(R.string.core_ui_close))
                }
            }
        )
    }
}

private val PALETTE_STYLE_OPTIONS = listOf(
    PaletteStyleInfo(0, R.string.ui_tonal_spot, R.string.ui_balanced_default_style),
    PaletteStyleInfo(1, R.string.ui_neutral, R.string.ui_less_saturated),
    PaletteStyleInfo(2, R.string.ui_vibrant, R.string.ui_more_saturated),
    PaletteStyleInfo(3, R.string.ui_expressive, R.string.ui_rich_color_combinations),
    PaletteStyleInfo(4, R.string.ui_rainbow, R.string.ui_multiple_hues),
    PaletteStyleInfo(5, R.string.ui_fruit_salad, R.string.ui_stronger_color_contrast),
    PaletteStyleInfo(6, R.string.ui_monochrome, R.string.ui_grayscale),
    PaletteStyleInfo(7, R.string.ui_fidelity, R.string.ui_closer_to_the_theme_color),
    PaletteStyleInfo(8, R.string.ui_content, R.string.ui_for_reading),
)

@Composable
private fun PaletteStylePicker(
    currentIndex: Int,
    onStyleSelected: (Int) -> Unit
) {
    val strings = LocalResources.current
    var showDialog by remember { mutableStateOf(false) }
    val currentInfo = PALETTE_STYLE_OPTIONS.getOrNull(currentIndex) ?: PALETTE_STYLE_OPTIONS[0]

    SettingsItem(
        icon = Icons.Outlined.Tune,
        title = strings.getString(R.string.ui_palette_style),
        value = strings.getString(currentInfo.labelRes),
        onClick = { showDialog = true }
    )

    if (showDialog) {
        SettingsDialog(
            onDismissRequest = { showDialog = false },
            title = { Text(strings.getString(R.string.ui_choose_palette_style)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.small)) {
                    Text(
                        strings.getString(R.string.ui_choose_how_the_theme_color_generates_your),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(AppSpacing.xSmall))

                    PALETTE_STYLE_OPTIONS.forEach { info ->
                        val isSelected = info.index == currentIndex
                        val colors = MaterialTheme.colorScheme
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(SettingsIconFrameShape)
                                .border(
                                    width = if (isSelected) 1.5.dp else 1.dp,
                                    color = if (isSelected) colors.primary else colors.outlineVariant.copy(alpha = 0.35f),
                                    shape = SettingsIconFrameShape
                                )
                                .clickable {
                                    onStyleSelected(info.index)
                                    showDialog = false
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                modifier = Modifier.size(30.dp),
                                shape = SettingsBadgeShape,
                                color = if (isSelected) colors.primaryContainer else colors.surfaceContainerLow,
                                border = BorderStroke(
                                    1.dp,
                                    if (isSelected) colors.primary.copy(alpha = 0.4f) else colors.outlineVariant.copy(alpha = 0.35f)
                                )
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    if (isSelected) {
                                        Icon(
                                            Icons.Default.Check,
                                            contentDescription = strings.getString(R.string.ui_selected),
                                            modifier = Modifier.size(16.dp),
                                            tint = colors.onPrimaryContainer
                                        )
                                    } else {
                                        Text(
                                            text = "${info.index}",
                                            style = MaterialTheme.typography.labelSmall.tacticalTabular(),
                                            color = colors.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    strings.getString(info.labelRes),
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isSelected) colors.primary else colors.onSurface
                                )
                                Text(
                                    strings.getString(info.descriptionRes),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            },
            shape = AppShapes.dialog,
            confirmButton = {
                TextButton(onClick = { showDialog = false }) {
                    Text(strings.getString(R.string.core_ui_close))
                }
            }
        )
    }
}
