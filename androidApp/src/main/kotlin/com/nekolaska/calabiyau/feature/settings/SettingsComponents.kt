package com.nekolaska.calabiyau.feature.settings

import androidx.compose.ui.platform.LocalResources
import com.nekolaska.calabiyau.R
import androidx.compose.ui.res.stringResource
import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nekolaska.calabiyau.SettingsTestCrash
import com.nekolaska.calabiyau.core.preferences.AppPrefs
import com.nekolaska.calabiyau.core.ui.AppShapes
import com.nekolaska.calabiyau.core.ui.AppSizes
import com.nekolaska.calabiyau.core.ui.AppSpacing
import com.nekolaska.calabiyau.core.ui.AppTextStyles
import com.nekolaska.calabiyau.core.ui.TacticalBadge
import com.nekolaska.calabiyau.core.ui.TacticalCard
import com.nekolaska.calabiyau.core.ui.TacticalFramedIcon
import com.nekolaska.calabiyau.core.ui.TacticalStyle
import com.nekolaska.calabiyau.core.ui.rememberPlainTextClipboardCopier
import com.nekolaska.calabiyau.core.ui.tacticalTabular

// ════════════════════════════════════════════════════════
//  Direction B · Tactical Precision Design Tokens
// ════════════════════════════════════════════════════════

internal val SettingsCardRadius = TacticalStyle.cardRadius
internal val SettingsIconFrameRadius = TacticalStyle.iconFrameRadius
internal val SettingsBadgeRadius = TacticalStyle.badgeRadius
internal val SettingsAccentBarHeight = TacticalStyle.accentBarHeight
internal val SettingsIconFrameSize = TacticalStyle.iconFrameSize
internal val SettingsRowHorizontalPadding = AppSpacing.screen
internal val SettingsRowIconGap = 14.dp
internal val SettingsDividerStartIndent = SettingsRowHorizontalPadding + SettingsIconFrameSize + SettingsRowIconGap

internal val SettingsCardShape: Shape
    @Composable get() = TacticalStyle.cardShape

internal val SettingsIconFrameShape: Shape
    @Composable get() = TacticalStyle.iconFrameShape

internal val SettingsBadgeShape: Shape
    @Composable get() = TacticalStyle.badgeShape

@Composable
internal fun settingsCardBorder(highlighted: Boolean = false): BorderStroke =
    TacticalStyle.cardBorder(highlighted = highlighted)

@Composable
internal fun settingsDividerColor(): Color = TacticalStyle.dividerColor()

@Composable
internal fun SettingsFramedIcon(
    icon: ImageVector,
    modifier: Modifier = Modifier,
    size: Dp = SettingsIconFrameSize,
    iconSize: Dp = 19.dp,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    borderColor: Color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
    iconTint: Color = MaterialTheme.colorScheme.primary
) {
    TacticalFramedIcon(
        icon = icon,
        modifier = modifier,
        size = size,
        iconSize = iconSize,
        containerColor = containerColor,
        borderColor = borderColor,
        iconTint = iconTint
    )
}

@Composable
internal fun SettingsValueBadge(
    text: String,
    modifier: Modifier = Modifier,
    highlighted: Boolean = false,
    tabular: Boolean = false
) {
    TacticalBadge(
        text = text,
        modifier = modifier,
        highlighted = highlighted,
        tabular = tabular
    )
}

@Composable
internal fun SettingsNavigationChevron(modifier: Modifier = Modifier) {
    Icon(
        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
        modifier = modifier.size(AppSizes.iconSmall)
    )
}

/** No weighted body: even the title and actions remain reachable on a short dialog window. */
@Composable
internal fun SettingsDialog(
    onDismissRequest: () -> Unit,
    title: @Composable () -> Unit,
    text: @Composable () -> Unit,
    confirmButton: @Composable () -> Unit,
    dismissButton: (@Composable () -> Unit)? = null,
    icon: (@Composable () -> Unit)? = null,
    shape: Shape = AppShapes.dialog
) {
    BasicAlertDialog(onDismissRequest = onDismissRequest) {
        Surface(
            shape = shape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(AppSpacing.dialogContent),
                verticalArrangement = Arrangement.spacedBy(AppSpacing.sectionGap)
            ) {
                icon?.let {
                    Box(Modifier.align(Alignment.CenterHorizontally)) { it() }
                }
                ProvideTextStyle(AppTextStyles.dialogTitle, content = title)
                CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurfaceVariant) {
                    ProvideTextStyle(MaterialTheme.typography.bodyMedium, content = text)
                }
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(AppSpacing.itemGap, Alignment.End),
                    verticalArrangement = Arrangement.spacedBy(AppSpacing.xSmall)
                ) {
                    dismissButton?.invoke()
                    confirmButton()
                }
            }
        }
    }
}

/** Choices apply immediately; the title, choices and close action share one scroll owner. */
@Composable
internal fun SettingsSingleChoiceDialog(
    title: String,
    options: List<Pair<Int, String>>,
    selectedValue: Int,
    onSelect: (Int) -> Unit,
    onDismissRequest: () -> Unit
) {
    SettingsDialog(
        onDismissRequest = onDismissRequest,
        title = { Text(title, style = AppTextStyles.dialogTitle) },
        text = {
            Column(
                modifier = Modifier.selectableGroup(),
                verticalArrangement = Arrangement.spacedBy(AppSpacing.xSmall)
            ) {
                options.forEach { [value, label] ->
                    val selected = selectedValue == value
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
                                onClick = { onSelect(value) }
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
        },
        shape = AppShapes.dialog,
        confirmButton = {
            TextButton(onClick = onDismissRequest) { Text(stringResource(R.string.core_ui_close)) }
        }
    )
}

@Composable
internal fun SettingsCard(
    modifier: Modifier = Modifier,
    insetHorizontal: Boolean = true,
    highlighted: Boolean = false,
    accentTopBar: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    val cardModifier = if (insetHorizontal) {
        modifier
            .fillMaxWidth()
            .padding(horizontal = AppSpacing.screen)
    } else {
        modifier.fillMaxWidth()
    }
    TacticalCard(
        modifier = cardModifier,
        highlighted = highlighted,
        accentColor = if (accentTopBar) MaterialTheme.colorScheme.primary else null,
        content = content
    )
}

@Composable
internal fun SettingsDivider(
    startIndent: Dp = SettingsDividerStartIndent,
    endIndent: Dp = SettingsRowHorizontalPadding
) {
    HorizontalDivider(
        modifier = Modifier.padding(start = startIndent, end = endIndent),
        thickness = 1.dp,
        color = settingsDividerColor()
    )
}

@Composable
internal fun SettingsGroupHeader(
    title: String,
    modifier: Modifier = Modifier,
    insetHorizontal: Boolean = true,
    topPadding: Dp = AppSpacing.xxLarge
) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelMedium.copy(
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.6.sp
        ),
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier
            .padding(
                start = if (insetHorizontal) AppSpacing.screen else 0.dp,
                end = if (insetHorizontal) AppSpacing.screen else 0.dp,
                top = topPadding,
                bottom = AppSpacing.medium
            )
            .semantics { heading() }
    )
}

@Composable
internal fun SettingsItem(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    value: String? = null,
    compactSubtitle: String? = null,
    tabularSubtitle: Boolean = false,
    tabularValue: Boolean = false,
    enabled: Boolean = true,
    showChevron: Boolean = true,
    iconTint: Color = MaterialTheme.colorScheme.primary,
    trailing: (@Composable () -> Unit)? = null,
    onClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val titleStyle = AppTextStyles.settingsItemTitle
    val titleColor = if (enabled) colors.onSurface else colors.onSurface.copy(alpha = 0.55f)
    val secondaryColor = if (enabled) colors.onSurfaceVariant else colors.onSurfaceVariant.copy(alpha = 0.55f)
    val subtitleStyle = MaterialTheme.typography.bodySmall.let { base ->
        if (tabularSubtitle) base.tacticalTabular() else base
    }
    val valueStyle = MaterialTheme.typography.bodySmall
        .copy(fontWeight = FontWeight.Medium)
        .let { base -> if (tabularValue) base.tacticalTabular() else base }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .heightIn(min = 56.dp)
            .padding(horizontal = SettingsRowHorizontalPadding, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SettingsFramedIcon(
            icon = icon,
            iconTint = if (enabled) iconTint else iconTint.copy(alpha = 0.45f)
        )
        Spacer(Modifier.width(SettingsRowIconGap))

        when {
            subtitle != null -> {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(AppSpacing.tiny)
                ) {
                    Text(
                        text = title,
                        style = titleStyle,
                        color = titleColor
                    )
                    if (compactSubtitle == null) {
                        Text(
                            text = subtitle,
                            style = subtitleStyle,
                            color = secondaryColor,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    } else {
                        BoxWithConstraints {
                            val width = rememberTextMeasurer()
                                .measure(subtitle, subtitleStyle, softWrap = false, maxLines = 1)
                                .size.width
                            Text(
                                text = if (width <= constraints.maxWidth) subtitle else compactSubtitle,
                                modifier = Modifier.clearAndSetSemantics { text = AnnotatedString(subtitle) },
                                style = subtitleStyle,
                                color = secondaryColor,
                                maxLines = 1,
                                overflow = TextOverflow.StartEllipsis
                            )
                        }
                    }
                }
                if (value != null) {
                    Spacer(Modifier.width(AppSpacing.large))
                    Text(
                        text = value,
                        style = valueStyle,
                        color = secondaryColor,
                        textAlign = TextAlign.End,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            value != null -> {
                BoxWithConstraints(Modifier.weight(1f)) {
                    val measurer = rememberTextMeasurer()
                    val gapPx = with(LocalDensity.current) { AppSpacing.large.roundToPx() }
                    val titleWidth = measurer.measure(title, titleStyle, softWrap = false, maxLines = 1).size.width
                    val valueWidth = measurer.measure(value, valueStyle, softWrap = false, maxLines = 1).size.width
                    if (titleWidth + gapPx + valueWidth <= constraints.maxWidth) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = title,
                                style = titleStyle,
                                color = titleColor,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(Modifier.width(AppSpacing.large))
                            Text(
                                text = value,
                                style = valueStyle,
                                color = secondaryColor,
                                textAlign = TextAlign.End,
                                maxLines = 1
                            )
                        }
                    } else {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(AppSpacing.tiny)
                        ) {
                            Text(
                                text = title,
                                style = titleStyle,
                                color = titleColor
                            )
                            Text(
                                text = value,
                                style = valueStyle,
                                color = secondaryColor,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            else -> {
                Text(
                    text = title,
                    style = titleStyle,
                    color = titleColor,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        if (trailing != null) {
            Spacer(Modifier.width(AppSpacing.medium))
            trailing()
        } else if (showChevron) {
            Spacer(Modifier.width(AppSpacing.small))
            SettingsNavigationChevron()
        }
    }
}

@Composable
internal fun SettingsToggleItem(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    tabularSubtitle: Boolean = false,
    onCheckedChange: (Boolean) -> Unit
) {
    val subtitleStyle = MaterialTheme.typography.bodySmall.let { base ->
        if (tabularSubtitle) base.tacticalTabular() else base
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange)
            .heightIn(min = 56.dp)
            .padding(horizontal = SettingsRowHorizontalPadding, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SettingsFramedIcon(icon = icon)
        Spacer(Modifier.width(SettingsRowIconGap))
        BoxWithConstraints(Modifier.weight(1f)) {
            // Measure the space left after the icon, including the inline switch and its gap.
            val stackSwitch = maxWidth / LocalDensity.current.fontScale < 180.dp
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(AppSpacing.tiny)
                ) {
                    Text(
                        text = title,
                        style = AppTextStyles.settingsItemTitle,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = subtitle,
                        style = subtitleStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (stackSwitch) {
                        Switch(checked, onCheckedChange = null, modifier = Modifier.align(Alignment.End))
                    }
                }
                if (!stackSwitch) {
                    Spacer(Modifier.width(AppSpacing.medium))
                    Switch(checked, onCheckedChange = null)
                }
            }
        }
    }
}

@Composable
internal fun SettingsDebugItem(
    currentVersion: String,
    showSnack: (String) -> Unit
) {
    var showDebugMenu by remember { mutableStateOf(false) }
    val strings = LocalResources.current
    val copyText = rememberPlainTextClipboardCopier { showSnack(strings.getString(R.string.debug_copied)) }
    SettingsItem(
        icon = Icons.Outlined.BugReport,
        title = strings.getString(R.string.debug_info),
        subtitle = strings.getString(R.string.debug_version, currentVersion),
        tabularSubtitle = true,
        onClick = { showDebugMenu = true }
    )

    if (!showDebugMenu) return

    var showCrashConfirm by remember { mutableStateOf(false) }
    SettingsDialog(
        onDismissRequest = { showDebugMenu = false },
        icon = { Icon(Icons.Outlined.BugReport, null) },
        title = { Text(strings.getString(R.string.debug_menu)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.xSmall)) {
                Surface(
                    shape = SettingsIconFrameShape,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = settingsCardBorder(),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        buildString {
                            appendLine(strings.getString(R.string.debug_version, currentVersion) + " (${Build.VERSION.SDK_INT})")
                            appendLine(strings.getString(R.string.debug_device, Build.MANUFACTURER, Build.MODEL))
                            appendLine(strings.getString(R.string.debug_os, Build.VERSION.RELEASE))
                            append(strings.getString(R.string.debug_path, AppPrefs.savePath))
                        },
                        style = AppTextStyles.codeBlock,
                        modifier = Modifier.padding(AppSpacing.large)
                    )
                }

                OutlinedButton(
                    onClick = {
                        val info = buildString {
                            appendLine(strings.getString(R.string.debug_version, currentVersion))
                            appendLine(strings.getString(R.string.debug_device, Build.MANUFACTURER, Build.MODEL))
                            appendLine(strings.getString(R.string.debug_os, Build.VERSION.RELEASE) + " (API ${Build.VERSION.SDK_INT})")
                            append(strings.getString(R.string.debug_path, AppPrefs.savePath))
                        }
                        copyText(strings.getString(R.string.debug_name), info)
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Outlined.ContentCopy, null, Modifier.size(AppSizes.iconSmall))
                    Spacer(Modifier.width(AppSpacing.itemGap))
                    Text(strings.getString(R.string.debug_copy))
                }

                FilledTonalButton(
                    onClick = { showCrashConfirm = true },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer
                    )
                ) {
                    Icon(Icons.Outlined.Warning, null, Modifier.size(AppSizes.iconSmall))
                    Spacer(Modifier.width(AppSpacing.itemGap))
                    Text(strings.getString(R.string.debug_test))
                }
            }
        },
        shape = AppShapes.dialog,
        confirmButton = {
            TextButton(onClick = { showDebugMenu = false }) { Text(stringResource(R.string.core_ui_close)) }
        }
    )

    if (showCrashConfirm) {
        SettingsDialog(
            onDismissRequest = { showCrashConfirm = false },
            icon = {
                Icon(
                    Icons.Outlined.Warning,
                    null,
                    tint = MaterialTheme.colorScheme.error
                )
            },
            title = { Text(strings.getString(R.string.debug_confirm)) },
            text = { Text(strings.getString(R.string.debug_note)) },
            shape = AppShapes.dialog,
            confirmButton = {
                FilledTonalButton(
                    onClick = { throw SettingsTestCrash() },
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer
                    )
                ) { Text(strings.getString(R.string.debug_ok)) }
            },
            dismissButton = {
                TextButton(onClick = { showCrashConfirm = false }) { Text(strings.getString(R.string.core_ui_cancel)) }
            }
        )
    }
}
