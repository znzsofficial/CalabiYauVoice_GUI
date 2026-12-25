package com.nekolaska.calabiyau.core.ui

import androidx.compose.ui.res.stringResource
import com.nekolaska.calabiyau.R
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.contentColorFor
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 语域 B · 战术情报（Tactical Precision）共享 Compose 样式与组件原语。
 *
 * 适用于设置页、弦溯战线（搜打撤）、平衡数据、PC 游戏设置等以参数比对、
 * 开关控制、规格速查为核心任务的页面，也可作为图文详情页内部的数值规格表原语。
 */
object TacticalStyle {
    val cardRadius = AppShapes.sectionIconRadius
    val compactCardRadius = AppShapes.chipRadius
    val tileRadius = AppShapes.tileRadius
    val iconFrameRadius = AppShapes.tileRadius
    val badgeRadius = AppShapes.badgeRadius
    val pillRadius = AppShapes.pillRadius
    val accentBarHeight = 2.dp
    val iconFrameSize = AppSizes.iconFrame
    val compactIconFrameSize = 32.dp

    val cardShape: Shape
        @Composable get() = AppShapes.sectionIcon

    val compactCardShape: Shape
        @Composable get() = AppShapes.chip

    val tileShape: Shape
        @Composable get() = AppShapes.tile

    val iconFrameShape: Shape
        @Composable get() = AppShapes.tile

    val badgeShape: Shape
        @Composable get() = AppShapes.badge

    val pillShape: Shape
        @Composable get() = AppShapes.pill

    @Composable
    fun cardBorder(
        highlighted: Boolean = false,
        accentColor: Color = MaterialTheme.colorScheme.primary
    ): BorderStroke = BorderStroke(
        width = 1.dp,
        color = if (highlighted) {
            accentColor.copy(alpha = 0.45f)
        } else {
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
        }
    )

    @Composable
    fun tileBorder(
        highlighted: Boolean = false,
        accentColor: Color = MaterialTheme.colorScheme.primary
    ): BorderStroke = BorderStroke(
        width = 1.dp,
        color = if (highlighted) {
            accentColor.copy(alpha = 0.45f)
        } else {
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
        }
    )

    @Composable
    fun dividerColor(): Color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.38f)
}

/**
 * 轻量化几何精工数字字体（Space Grotesk 静态字重，内置 `tnum`），仅覆盖拉丁与数字，
 * 中文字符自动回退系统字体，兼顾 B 语域精工读数辨识度与全版本兼容性。
 */
val TacticalNumericFontFamily: FontFamily = FontFamily(
    Font(R.font.space_grotesk_regular, FontWeight.Normal),
    Font(R.font.space_grotesk_medium, FontWeight.Medium),
    Font(R.font.space_grotesk_medium, FontWeight.SemiBold),
    Font(R.font.space_grotesk_bold, FontWeight.Bold)
)

/** 为数值文本启用等宽数字（`tnum`），保证列表与规格表纵向对齐。 */
fun TextStyle.tacticalTabular(): TextStyle = copy(fontFeatureSettings = "tnum")

/** 为核心指标读数、排行徽标与数值卡片启用几何精工数字字体与等宽数字（`tnum`）。 */
fun TextStyle.tacticalNumeric(): TextStyle = copy(
    fontFamily = TacticalNumericFontFamily,
    fontFeatureSettings = "tnum"
)

/**
 * 战术情报卡片：支持 `12dp/14dp` 连续圆角、`1dp` 克制细框与可选 `2dp` 顶部强调色线。
 */
@Composable
fun TacticalCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    compact: Boolean = false,
    highlighted: Boolean = false,
    accentColor: Color? = null,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    contentColor: Color = contentColorFor(containerColor),
    border: BorderStroke = TacticalStyle.cardBorder(
        highlighted = highlighted,
        accentColor = accentColor ?: MaterialTheme.colorScheme.primary
    ),
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = if (compact) TacticalStyle.compactCardShape else TacticalStyle.cardShape
    val body: @Composable () -> Unit = {
        Column(Modifier.fillMaxWidth()) {
            if (accentColor != null) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(TacticalStyle.accentBarHeight)
                        .background(accentColor)
                )
            }
            content()
        }
    }
    if (onClick != null) {
        Surface(
            onClick = onClick,
            modifier = modifier.fillMaxWidth(),
            shape = shape,
            color = containerColor,
            contentColor = contentColor,
            border = border,
            content = body
        )
    } else {
        Surface(
            modifier = modifier.fillMaxWidth(),
            shape = shape,
            color = containerColor,
            contentColor = contentColor,
            border = border,
            content = body
        )
    }
}

/**
 * 战术精框图标槽：默认 `36dp` 外框、`10dp` 圆角、`1dp` 细线边框与 `19dp` 图标。
 */
@Composable
fun TacticalFramedIcon(
    icon: ImageVector,
    modifier: Modifier = Modifier,
    size: Dp = TacticalStyle.iconFrameSize,
    iconSize: Dp = 19.dp,
    highlighted: Boolean = false,
    containerColor: Color = if (highlighted) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainerHigh
    },
    borderColor: Color = if (highlighted) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.40f)
    } else {
        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
    },
    iconTint: Color = if (highlighted) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.primary
    }
) {
    Surface(
        modifier = modifier.size(size),
        shape = TacticalStyle.iconFrameShape,
        color = containerColor,
        border = BorderStroke(1.dp, borderColor)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(iconSize)
            )
        }
    }
}

/**
 * 战术状态／数值胶囊：带 `1dp` 细框，可选前置色点、主色高亮与 `tnum` 等宽数字。
 */
@Composable
fun TacticalBadge(
    text: String,
    modifier: Modifier = Modifier,
    highlighted: Boolean = false,
    tabular: Boolean = false,
    dotColor: Color? = null,
    containerColor: Color = if (highlighted) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainerHigh
    },
    contentColor: Color = if (highlighted) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    },
    borderColor: Color = if (highlighted) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
    } else {
        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
    }
) {
    val labelStyle = MaterialTheme.typography.labelSmall.copy(
        fontWeight = if (highlighted) FontWeight.SemiBold else FontWeight.Medium
    )
    Surface(
        modifier = modifier,
        shape = TacticalStyle.badgeShape,
        color = containerColor,
        border = BorderStroke(1.dp, borderColor)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            if (dotColor != null) TacticalDot(dotColor)
            Text(
                text = text,
                style = if (tabular) labelStyle.tacticalNumeric() else labelStyle,
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
internal fun TacticalDot(color: Color) {
    AccentDot(color)
}

@Composable
internal fun TacticalFilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    colorDot: Color? = null
) {
    val colors = MaterialTheme.colorScheme
    val borderColor = if (selected && enabled) colors.primary else colors.outlineVariant
    FilterChip(
        selected = selected,
        onClick = onClick,
        modifier = modifier.minimumInteractiveComponentSize(),
        enabled = enabled,
        shape = TacticalStyle.badgeShape,
        border = BorderStroke(1.dp, borderColor.copy(alpha = if (enabled) 0.55f else 0.30f)),
        colors = FilterChipDefaults.filterChipColors(
            containerColor = colors.surfaceContainerLow,
            labelColor = colors.onSurface,
            selectedContainerColor = colors.primaryContainer,
            selectedLabelColor = colors.onPrimaryContainer
        ),
        leadingIcon = colorDot?.let { color ->
            { TacticalDot(if (enabled) color else color.copy(alpha = 0.45f)) }
        },
        label = { Text(label, style = MaterialTheme.typography.labelMedium.tacticalTabular()) }
    )
}

/** The row is the only click target; its radio or checkbox is a passive indicator. */
@Composable
internal fun TacticalSelectionRow(
    title: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    enabled: Boolean = true,
    multiple: Boolean = false,
    colorDot: Color? = null,
    leading: (@Composable () -> Unit)? = null
) {
    val colors = MaterialTheme.colorScheme
    val baseTextColor = if (selected) colors.onPrimaryContainer else colors.onSurface
    val textColor = if (enabled || selected) baseTextColor else baseTextColor.copy(alpha = 0.38f)
    val subtitleColor = when {
        selected -> textColor
        enabled -> colors.onSurfaceVariant
        else -> colors.onSurfaceVariant.copy(alpha = 0.38f)
    }
    val rowBorder = if (!enabled && !selected) {
        BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.25f))
    } else {
        TacticalStyle.cardBorder(highlighted = selected)
    }
    val selection = if (multiple) {
        Modifier.toggleable(value = selected, enabled = enabled, role = Role.Checkbox, onValueChange = { onClick() })
    } else {
        Modifier.selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onClick)
    }
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = TacticalStyle.compactCardShape,
        color = if (selected) colors.primaryContainer else colors.surfaceContainerLow,
        contentColor = textColor,
        border = rowBorder
    ) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).then(selection)
                .padding(horizontal = AppSpacing.large, vertical = AppSpacing.medium),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.medium)
        ) {
            leading?.invoke()
            if (colorDot != null) TacticalDot(if (enabled || selected) colorDot else colorDot.copy(alpha = 0.38f))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(AppSpacing.tiny)) {
                Text(title, style = MaterialTheme.typography.bodyMedium.tacticalTabular(),
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.labelMedium.tacticalTabular(),
                        color = subtitleColor
                    )
                }
            }
            if (multiple) {
                Checkbox(
                    checked = selected,
                    enabled = enabled,
                    onCheckedChange = null,
                    colors = CheckboxDefaults.colors(
                        checkedColor = colors.onPrimaryContainer,
                        checkmarkColor = colors.primaryContainer
                    )
                )
            } else {
                RadioButton(
                    selected = selected,
                    enabled = enabled,
                    onClick = null,
                    colors = RadioButtonDefaults.colors(
                        selectedColor = colors.onPrimaryContainer
                    )
                )
            }
        }
    }
}

@Composable
internal fun TacticalEmptyResults(
    message: String,
    modifier: Modifier = Modifier,
    actionLabel: String = stringResource(R.string.core_ui_clear_filters),
    icon: ImageVector = Icons.Outlined.SearchOff,
    onClear: (() -> Unit)? = null
) {
    TacticalCard(modifier, compact = true) {
        Row(
            Modifier.fillMaxWidth().padding(AppSpacing.xLarge),
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.large)
        ) {
            TacticalFramedIcon(icon, size = TacticalStyle.compactIconFrameSize, iconSize = 17.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(AppSpacing.xSmall)) {
                Text(
                    message,
                    Modifier.padding(top = AppSpacing.xSmall),
                    style = MaterialTheme.typography.bodyMedium.tacticalTabular()
                )
                if (onClear != null) {
                    FilledTonalButton(
                        onClick = onClear,
                        modifier = Modifier.minimumInteractiveComponentSize(),
                        shape = TacticalStyle.tileShape
                    ) { Text(actionLabel) }
                }
            }
        }
    }
}

/**
 * 战术分区标题行：使用 `6dp` 圆角方点标记取代左侧粗竖条，支持右侧计数胶囊或自定义动作。
 */
@Composable
fun TacticalSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    countText: String? = null,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    trailing: (@Composable () -> Unit)? = null
) {
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(AppSpacing.small),
        itemVerticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.medium),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TacticalDot(accentColor)
            Text(title, modifier = Modifier.semantics { heading() }, style = AppTextStyles.sectionTitle)
        }
        if (countText != null || trailing != null) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(AppSpacing.medium),
                verticalArrangement = Arrangement.spacedBy(AppSpacing.xSmall),
                itemVerticalAlignment = Alignment.CenterVertically
            ) {
                if (countText != null) TacticalBadge(text = countText, tabular = true)
                trailing?.invoke()
            }
        }
    }
}

/**
 * 战术指标／规格瓦片：用于展示单项参数、平衡指标或参考表字段，数值默认开启 `tnum` 对齐。
 */
@Composable
fun TacticalSpecTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    highlighted: Boolean = false,
    tabular: Boolean = true,
    supportingText: String? = null,
    deltaText: String? = null,
    deltaColor: Color = if (highlighted) MaterialTheme.colorScheme.onPrimaryContainer
        else MaterialTheme.colorScheme.onSurfaceVariant
) {
    val colors = MaterialTheme.colorScheme
    val labelColor = if (highlighted) colors.onPrimaryContainer else colors.onSurfaceVariant
    val valueStyle = MaterialTheme.typography.titleSmall.let {
        if (tabular) it.tacticalNumeric() else it
    }
    val subStyle = MaterialTheme.typography.labelSmall.let {
        if (tabular) it.tacticalNumeric() else it
    }
    TacticalSpecTileFrame(modifier, highlighted) {
        Text(
            text = label,
            style = subStyle,
            color = labelColor,
            fontWeight = if (highlighted) FontWeight.SemiBold else FontWeight.Normal
        )
        Text(
            text = value,
            style = valueStyle,
            fontWeight = if (highlighted) FontWeight.Bold else FontWeight.SemiBold,
            color = if (highlighted) colors.onPrimaryContainer else colors.onSurface
        )
        if (supportingText != null) {
            Text(
                text = supportingText,
                style = subStyle,
                color = labelColor
            )
        }
        if (deltaText != null) {
            Text(
                text = deltaText,
                style = subStyle,
                fontWeight = FontWeight.SemiBold,
                color = deltaColor
            )
        }
    }
}

@Composable
internal fun TacticalSpecTileFrame(
    modifier: Modifier,
    highlighted: Boolean,
    content: @Composable ColumnScope.() -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier,
        shape = TacticalStyle.tileShape,
        color = if (highlighted) colors.primaryContainer else colors.surfaceContainer,
        contentColor = if (highlighted) colors.onPrimaryContainer else colors.onSurface,
        border = TacticalStyle.tileBorder(highlighted = highlighted)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
            content = content
        )
    }
}
