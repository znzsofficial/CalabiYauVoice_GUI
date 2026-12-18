package com.nekolaska.calabiyau.feature.wiki.extraction

import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import com.nekolaska.calabiyau.R
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ZoomIn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nekolaska.calabiyau.core.ui.SearchBar
import com.nekolaska.calabiyau.core.ui.TacticalCard
import com.nekolaska.calabiyau.core.ui.TacticalSpecTile
import com.nekolaska.calabiyau.core.ui.TacticalStyle
import com.nekolaska.calabiyau.core.ui.WikiSheetFrame
import com.nekolaska.calabiyau.core.ui.smoothCornerShape
import com.nekolaska.calabiyau.core.ui.tacticalTabular
import com.nekolaska.calabiyau.feature.wiki.extraction.model.ExtractionField

// These are marks, not label colors. Keep the authored quality name visible next to the mark.
private val lightAndDarkQualityMarks = mapOf(
    1 to (Color(0xFF526174) to Color(0xFFB9C3D1)),
    2 to (Color(0xFF235A9C) to Color(0xFF9AC8FF)),
    3 to (Color(0xFF75409E) to Color(0xFFD5B4FF)),
    4 to (Color(0xFF805313) to Color(0xFFF5CC82)),
    5 to (Color(0xFFA13734) to Color(0xFFFFB4AD)),
    8 to (Color(0xFF934820) to Color(0xFFFFBC95))
)

@Composable
internal fun extractionQualityMark(code: Int?, background: Color): Color {
    val colors = MaterialTheme.colorScheme
    val backgroundLuminance = background.luminance()
    fun contrast(mark: Color): Float {
        val luminance = mark.luminance()
        return (maxOf(luminance, backgroundLuminance) + 0.05f) / (minOf(luminance, backgroundLuminance) + 0.05f)
    }
    code?.let { lightAndDarkQualityMarks[it] }?.let { [onLight, onDark] ->
        val lightContrast = contrast(onLight)
        val darkContrast = contrast(onDark)
        if (lightContrast >= 3f && lightContrast >= darkContrast) return onLight
        if (darkContrast >= 3f) return onDark
    }
    // Unknown codes (including unnamed qualities from other catalogs) keep a neutral mark.
    return listOf(colors.onSurfaceVariant, colors.onSurface, colors.inverseOnSurface).maxBy { contrast(it) }
}

internal fun qualityVisualSlot(code: Int?, label: String? = null): Int? {
    val normalized = label?.trim().orEmpty()
    return when {
        code in 1..5 -> code
        code == 8 -> 8
        normalized == "臻藏" || normalized.endsWith(" 臻藏") -> 8
        normalized == "传说" || normalized.endsWith(" 传说") -> 5
        else -> null
    }
}

@Composable
internal fun catalogQualityMark(code: Int?, background: Color, label: String? = null): Color =
    extractionQualityMark(qualityVisualSlot(code, label), background)

@Composable
internal fun ExtractionQualityDot(color: Color) {
    Box(Modifier.size(6.dp).background(color, smoothCornerShape(2.dp)))
}

internal data class ExtractionFilterCondition(val label: String, val onRemove: () -> Unit)

/** Deferred callbacks from an outgoing dialog cannot update a new instance after a Wiki overlay. */
@Composable
internal fun rememberActiveExtractionCallbacks(isActive: () -> Boolean): () -> Boolean {
    val latest by rememberUpdatedState(isActive)
    val mounted = remember { mutableStateOf(true) }
    DisposableEffect(Unit) { onDispose { mounted.value = false } }
    return remember { { mounted.value && latest() } }
}

@Composable
internal fun ExtractionBrowseControls(
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String,
    summary: String,
    conditions: List<ExtractionFilterCondition>,
    onOpenFilters: () -> Unit,
    filtersEnabled: Boolean = true,
) {
    val texts = LocalResources.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SearchBar(keyword = query, onKeywordChange = onQueryChange, onClear = { onQueryChange("") },
            isSearching = false, placeholder = placeholder)
        DropFilterBar(
            summary = summary,
            label = texts.getString(R.string.combat_filter_and_sort),
            onClick = onOpenFilters,
            enabled = filtersEnabled,
            conditions = conditions
        )
    }
}

@Composable
internal fun ExtractionActiveFilter(label: String, onRemove: () -> Unit) {
    val texts = LocalResources.current
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onRemove,
        modifier = Modifier.minimumInteractiveComponentSize().semantics {
            role = Role.Button
            onClick(label = texts.getString(R.string.combat_remove_filter, label), action = null)
        },
        shape = TacticalStyle.badgeShape,
        color = colors.primaryContainer,
        contentColor = colors.onPrimaryContainer,
        border = TacticalStyle.tileBorder(highlighted = true)
    ) {
        Row(
            Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(label, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.labelMedium.tacticalTabular())
            Icon(Icons.Outlined.Close, null, Modifier.size(16.dp))
        }
    }
}

/** Only the contents scroll; the actions stay reachable on short screens and at large text sizes. */
@Composable
internal fun ExtractionSheetBody(footer: @Composable () -> Unit, content: LazyListScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().heightIn(max = 680.dp)) {
        LazyColumn(
            modifier = Modifier.fillMaxWidth().weight(1f, fill = false),
            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 4.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            content = content
        )
        footer()
    }
}

@Composable
internal fun ExtractionFixedSheet(
    onDismiss: () -> Unit,
    footer: @Composable () -> Unit,
    content: LazyListScope.() -> Unit
) {
    WikiSheetFrame(onDismiss) { ExtractionSheetBody(footer, content) }
}

@Composable
internal fun ExtractionSheetFooter(
    label: String,
    onClick: () -> Unit,
    secondary: (@Composable () -> Unit)? = null
) {
    HorizontalDivider(color = TacticalStyle.dividerColor())
    FlowRow(
        Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        secondary?.invoke()
        FilledTonalButton(onClick, Modifier.heightIn(min = 48.dp), shape = TacticalStyle.tileShape) { Text(label) }
    }
}

@Composable
internal fun ExtractionOriginalButton(onClick: () -> Unit, label: String = stringResource(R.string.combat_chinese_wiki)) {
    OutlinedButton(
        onClick = onClick,
        modifier = Modifier.heightIn(min = 48.dp),
        shape = TacticalStyle.tileShape,
        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
        border = TacticalStyle.cardBorder()
    ) {
        Icon(Icons.AutoMirrored.Outlined.OpenInNew, null, Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(label)
    }
}

@Composable
internal fun ExtractionDetailHeader(
    title: String,
    accent: Color,
    artwork: (@Composable (Modifier) -> Unit)? = null,
    metadata: @Composable ColumnScope.() -> Unit = {},
) {
    TacticalCard(compact = true, accentColor = accent) {
        val renderTitle: @Composable () -> Unit = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge.tacticalTabular(),
                    fontWeight = FontWeight.Bold)
                metadata()
            }
        }
        BoxWithConstraints(Modifier.fillMaxWidth().padding(12.dp)) {
            if (artwork == null) {
                renderTitle()
            } else if (maxWidth / LocalDensity.current.fontScale.coerceAtLeast(1f) >= 260.dp) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    artwork(Modifier.size(width = 88.dp, height = 70.dp))
                    Box(Modifier.weight(1f)) { renderTitle() }
                }
            } else {
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    renderTitle()
                    artwork(Modifier.fillMaxWidth().height(84.dp))
                }
            }
        }
    }
}

@Composable
internal fun ExtractionArtworkFrame(
    modifier: Modifier,
    previewLabel: String? = null,
    onPreview: (() -> Unit)? = null,
    showZoom: Boolean = onPreview != null,
    content: @Composable BoxScope.() -> Unit
) {
    val texts = LocalResources.current
    val colors = MaterialTheme.colorScheme
    val preview = if (onPreview == null) Modifier else Modifier.clickable(
        role = Role.Button, onClickLabel = previewLabel ?: texts.getString(R.string.combat_view_original), onClick = onPreview
    )
    Surface(modifier, shape = TacticalStyle.badgeShape, color = colors.surfaceContainerHigh,
        border = TacticalStyle.tileBorder()) {
        Box(Modifier.fillMaxSize().then(preview), contentAlignment = Alignment.Center) {
            content()
            if (showZoom) Surface(
                modifier = Modifier.align(Alignment.BottomEnd).padding(4.dp),
                shape = TacticalStyle.pillShape,
                color = colors.surfaceContainerLow,
                contentColor = colors.onSurface,
                border = TacticalStyle.tileBorder()
            ) {
                Icon(Icons.Outlined.ZoomIn, null, Modifier.padding(4.dp).size(14.dp))
            }
        }
    }
}

@Composable
internal fun ExtractionSpecGrid(fields: List<ExtractionField>) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val gap = 8.dp
        val cellWidth = 120.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
        val columns = ((maxWidth + gap) / (cellWidth + gap)).toInt().coerceIn(1, 3)
        Column(verticalArrangement = Arrangement.spacedBy(gap)) {
            fields.chunked(columns).forEach { row ->
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(gap)) {
                    row.forEach { field ->
                        TacticalSpecTile(LocalResources.current.extractionLabel(field.label), LocalResources.current.extractionValue(field.value), Modifier.weight(1f).fillMaxHeight()
                            .semantics(mergeDescendants = true) {})
                    }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
internal fun ExtractionDetailField(label: String, value: String, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(LocalResources.current.extractionLabel(label), style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant, fontWeight = FontWeight.SemiBold)
        Text(LocalResources.current.extractionFieldValue(label, value), style = MaterialTheme.typography.bodyMedium.tacticalTabular(), color = colors.onSurface)
    }
}
