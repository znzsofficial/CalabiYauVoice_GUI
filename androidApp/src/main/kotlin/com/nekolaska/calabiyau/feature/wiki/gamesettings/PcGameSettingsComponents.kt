package com.nekolaska.calabiyau.feature.wiki.gamesettings

import androidx.compose.ui.res.stringResource
import com.nekolaska.calabiyau.R
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nekolaska.calabiyau.core.ui.DetailField
import com.nekolaska.calabiyau.core.ui.SkeletonTextLine
import com.nekolaska.calabiyau.core.ui.TacticalBadge
import com.nekolaska.calabiyau.core.ui.TacticalCard
import com.nekolaska.calabiyau.core.ui.TacticalDot
import com.nekolaska.calabiyau.core.ui.TacticalSectionHeader
import com.nekolaska.calabiyau.core.ui.TacticalSpecTile
import com.nekolaska.calabiyau.core.ui.TacticalStyle
import com.nekolaska.calabiyau.core.ui.WikiContentSheet
import com.nekolaska.calabiyau.core.ui.tacticalTabular
import com.nekolaska.calabiyau.feature.wiki.gamesettings.model.PcSettingsBlock
import com.nekolaska.calabiyau.feature.wiki.gamesettings.model.PcSettingsSection
import com.nekolaska.calabiyau.feature.wiki.gamesettings.model.PcSettingsView
import com.nekolaska.calabiyau.feature.wiki.gamesettings.model.pcSettingsSearchTerms

@Composable
internal fun PcSettingsListHeader(view: PcSettingsView, category: String, countLabel: String, onReset: (() -> Unit)?) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().heightIn(min = 32.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = "$category，$countLabel",
                style = MaterialTheme.typography.labelMedium.tacticalTabular(),
                color = colors.onSurfaceVariant
            )
            if (view == PcSettingsView.RECOMMENDATIONS) {
                Text(
                    stringResource(R.string.catalog_ui_graphics_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant
                )
            }
        }
        if (onReset != null) TextButton(onClick = onReset) { Text(stringResource(R.string.catalog_ui_reset)) }
    }
}

internal fun LazyListScope.pcSettingsItems(
    sections: List<PcSettingsSection>, query: String, onSelect: (PcSettingsBlock.Setting) -> Unit
) {
    val terms = pcSettingsSearchTerms(query)
    sections.forEach { section ->
        item(key = "heading:${section.id}", contentType = "section") {
            val count = if (section.view == PcSettingsView.KNOWLEDGE) section.blocks.size
                else section.blocks.count { it is PcSettingsBlock.Setting }
            TacticalSectionHeader(
                title = section.title,
                countText = count.takeIf { it > 0 }?.toString(),
                modifier = Modifier.padding(top = 12.dp, bottom = 4.dp)
            )
        }
        var previousGroup = ""
        section.blocks.forEach { block ->
            val group = block.subsection.ifBlank {
                (block as? PcSettingsBlock.Setting)?.recommendationCategory.orEmpty()
            }
            if (group.isNotEmpty() && group != previousGroup) {
                item(key = "group:${block.id}", contentType = "subsection") {
                    Text(
                        group,
                        Modifier.padding(top = 6.dp, bottom = 2.dp).semantics { heading() },
                        style = MaterialTheme.typography.labelLarge.copy(letterSpacing = 0.4.sp),
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
            previousGroup = group
            item(key = block.id, contentType = when (block) {
                is PcSettingsBlock.Setting -> "setting"
                is PcSettingsBlock.Reference -> "reference"
                is PcSettingsBlock.Text -> "text"
            }) {
                val motion = Modifier.animateItem(
                    fadeInSpec = tween(150), placementSpec = tween(180), fadeOutSpec = tween(100)
                )
                when (block) {
                    is PcSettingsBlock.Setting -> PcSettingRow(motion, block, terms) { onSelect(block) }
                    is PcSettingsBlock.Text -> PcSettingsParagraph(motion, block)
                    is PcSettingsBlock.Reference -> PcSettingsReferenceRow(motion, block)
                }
            }
        }
    }
}

@Composable
private fun PcSettingsReferenceRow(modifier: Modifier, block: PcSettingsBlock.Reference) {
    TacticalCard(
        modifier = modifier,
        compact = true,
        accentColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
    ) {
        SelectionContainer {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        block.nameLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        block.name,
                        style = MaterialTheme.typography.titleMedium.tacticalTabular(),
                        fontWeight = FontWeight.SemiBold
                    )
                }
                if (block.fields.isNotEmpty()) {
                    HorizontalDivider(color = TacticalStyle.dividerColor())
                    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth()) {
                        val twoColumns = maxWidth >= 260.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (twoColumns) {
                                block.fields.chunked(2).forEach { pair ->
                                    Row(
                                        Modifier.fillMaxWidth().height(androidx.compose.foundation.layout.IntrinsicSize.Max),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        pair.forEach { field ->
                                            TacticalSpecTile(
                                                modifier = Modifier.weight(1f).fillMaxHeight(),
                                                label = field.label,
                                                value = field.value.ifBlank { stringResource(R.string.catalog_ui_unspecified) },
                                                tabular = true
                                            )
                                        }
                                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                                    }
                                }
                            } else {
                                block.fields.forEach { field ->
                                    TacticalSpecTile(
                                        modifier = Modifier.fillMaxWidth(),
                                        label = field.label,
                                        value = field.value.ifBlank { stringResource(R.string.catalog_ui_unspecified) },
                                        tabular = true
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PcSettingRow(modifier: Modifier, setting: PcSettingsBlock.Setting, terms: List<String>, onClick: () -> Unit) {
    TacticalCard(
        onClick = onClick,
        modifier = modifier,
        compact = true,
        highlighted = setting.isQuickReference,
        accentColor = if (setting.isQuickReference) MaterialTheme.colorScheme.primary else null
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    setting.name,
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                Icon(
                    Icons.Outlined.ChevronRight,
                    contentDescription = stringResource(R.string.catalog_ui_setting_detail),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                    modifier = Modifier.size(18.dp)
                )
            }
            val primaryLabel = if (setting.isQuickReference) "推荐" else "默认"
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                TacticalBadge(
                    text = if (setting.isQuickReference) stringResource(R.string.catalog_ui_suggestion) else stringResource(R.string.catalog_ui_default),
                    modifier = Modifier.padding(top = 2.dp),
                    highlighted = setting.isQuickReference
                )
                Text(
                    setting.field(primaryLabel)?.takeIf(String::isNotBlank) ?: stringResource(R.string.catalog_ui_unspecified),
                    style = MaterialTheme.typography.bodyLarge.tacticalTabular(),
                    fontWeight = FontWeight.SemiBold,
                    color = if (setting.isQuickReference) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis
                )
            }
            val evidence = setting.fields.firstOrNull { field ->
                field.label != primaryLabel && terms.isNotEmpty() && terms.any { field.value.contains(it, ignoreCase = true) }
            } ?: setting.fields.firstOrNull { it.label in setOf("作用", "说明", "可选值或说明", "可选值") }
            if (evidence != null && evidence.value.isNotBlank()) {
                Text(
                    "${fieldLabel(evidence.label)}：${evidence.value}",
                    style = MaterialTheme.typography.bodySmall.tacticalTabular(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun PcSettingsParagraph(modifier: Modifier = Modifier, block: PcSettingsBlock.Text) {
    val bodyStyle = MaterialTheme.typography.bodyMedium.tacticalTabular()
    SelectionContainer {
        if (block.listDepth > 0) {
            Row(
                modifier = modifier.fillMaxWidth()
                    .padding(start = ((block.listDepth - 1).coerceIn(0, 3) * 14).dp, bottom = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.Top
            ) {
                Box(
                    Modifier.width(6.dp).height(with(LocalDensity.current) { bodyStyle.lineHeight.toDp() }),
                    contentAlignment = Alignment.Center
                ) {
                    TacticalDot(MaterialTheme.colorScheme.primary)
                }
                Text(
                    text = block.text,
                    modifier = Modifier.weight(1f),
                    style = bodyStyle
                )
            }
        } else {
            Text(
                text = block.text,
                modifier = modifier.fillMaxWidth().padding(bottom = 2.dp),
                style = bodyStyle
            )
        }
    }
}

@Composable
internal fun fieldLabel(label: String): String = when (label) {
    "默认" -> stringResource(R.string.catalog_ui_factory)
    "推荐" -> stringResource(R.string.catalog_ui_suggestion)
    else -> label
}

@Composable
internal fun PcSettingsDetailSheet(setting: PcSettingsBlock.Setting, section: PcSettingsSection, onDismiss: () -> Unit) {
    val tags = remember(section.title, setting.subsection, setting.recommendationCategory) {
        listOf(section.title, setting.subsection, setting.recommendationCategory)
            .filter(String::isNotBlank)
            .distinct()
    }
    val primaryLabel = if (setting.isQuickReference) "推荐" else "默认"
    val extraFields = remember(setting.fields, primaryLabel) {
        setting.fields.filterNot { it.label == primaryLabel }
    }
    val notes = remember(section.blocks, setting.subsection) {
        section.blocks.filterIsInstance<PcSettingsBlock.Text>()
            .filter { it.subsection.isBlank() || it.subsection == setting.subsection }
    }

    WikiContentSheet(onDismiss = onDismiss) {
        item(key = "title") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(setting.name, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                if (tags.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        tags.forEach { tag ->
                            TacticalBadge(text = tag)
                        }
                    }
                }
            }
        }
        setting.field(primaryLabel)?.let { value ->
            item(key = "primary-value") {
                val labelColor = if (setting.isQuickReference) MaterialTheme.colorScheme.onPrimaryContainer
                    else MaterialTheme.colorScheme.primary
                TacticalCard(
                    compact = true,
                    highlighted = setting.isQuickReference,
                    accentColor = MaterialTheme.colorScheme.primary,
                    containerColor = if (setting.isQuickReference) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainer
                    }
                ) {
                    SelectionContainer {
                        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    if (setting.isQuickReference) Icons.Outlined.AutoAwesome else Icons.Outlined.Tune,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                    tint = labelColor
                                )
                                Text(
                                    fieldLabel(primaryLabel),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = labelColor
                                )
                            }
                            Text(
                                value.ifBlank { stringResource(R.string.catalog_ui_unspecified) },
                                style = MaterialTheme.typography.titleMedium.tacticalTabular(),
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }
        if (setting.isQuickReference || setting.field("推荐") != null) item(key = "advice-note") {
            TacticalCard(
                compact = true,
                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                border = TacticalStyle.tileBorder()
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        Icons.Outlined.Info,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        stringResource(R.string.catalog_ui_settings_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        if (extraFields.isNotEmpty()) {
            item(key = "fields-card") {
                TacticalCard(
                    compact = true,
                    containerColor = MaterialTheme.colorScheme.surfaceContainer,
                    border = TacticalStyle.tileBorder()
                ) {
                    SelectionContainer {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            extraFields.forEachIndexed { index, field ->
                                if (index > 0) {
                                    HorizontalDivider(color = TacticalStyle.dividerColor())
                                }
                                DetailField(
                                    label = fieldLabel(field.label),
                                    value = field.value.ifBlank { stringResource(R.string.catalog_ui_unspecified) }
                                )
                            }
                        }
                    }
                }
            }
        }
        if (notes.isNotEmpty()) {
            item(key = "notes-title") {
                TacticalSectionHeader(
                    title = stringResource(R.string.catalog_ui_notes),
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
            item(key = "notes-card") {
                TacticalCard(
                    compact = true,
                    containerColor = MaterialTheme.colorScheme.surfaceContainer,
                    border = TacticalStyle.tileBorder()
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        notes.forEach { PcSettingsParagraph(block = it) }
                    }
                }
            }
        }
    }
}

/** Same geometry as the actual rows; search and filters are already mounted above it. */
@Composable
internal fun PcSettingsSkeleton(modifier: Modifier = Modifier, knowledge: Boolean, header: @Composable () -> Unit) {
    val typography = MaterialTheme.typography
    val headingHeight = with(LocalDensity.current) { typography.titleMedium.lineHeight.toDp() }
    val titleHeight = with(LocalDensity.current) { typography.titleSmall.lineHeight.toDp() }
    val valueHeight = with(LocalDensity.current) { typography.bodyLarge.lineHeight.toDp() }
    val bodyHeight = with(LocalDensity.current) { typography.bodySmall.lineHeight.toDp() }
    val paragraphHeight = with(LocalDensity.current) { typography.bodyMedium.lineHeight.toDp() }
    val loadingLabel = stringResource(R.string.catalog_ui_loading_settings)
    LazyColumn(
        modifier = modifier.fillMaxSize().semantics { contentDescription = loadingLabel },
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        userScrollEnabled = false
    ) {
        item("source-note") { header() }
        item("heading") {
            SkeletonTextLine(Modifier.padding(top = 12.dp, bottom = 4.dp), widthFraction = .4f, height = headingHeight)
        }
        if (!knowledge) item("subheading") {
            SkeletonTextLine(Modifier.padding(top = 6.dp, bottom = 2.dp), widthFraction = .25f, height = bodyHeight)
        }
        items(5, key = { "skeleton:$it" }) {
            if (knowledge) {
                Column(Modifier.padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SkeletonTextLine(widthFraction = .96f, height = paragraphHeight)
                    SkeletonTextLine(widthFraction = .9f, height = paragraphHeight)
                    SkeletonTextLine(widthFraction = .65f, height = paragraphHeight)
                }
            } else TacticalCard(compact = true) {
                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        SkeletonTextLine(Modifier.weight(1f), widthFraction = .65f, height = titleHeight)
                        Spacer(Modifier.size(18.dp))
                    }
                    SkeletonTextLine(widthFraction = .5f, height = valueHeight)
                    SkeletonTextLine(widthFraction = .9f, height = bodyHeight)
                }
            }
        }
    }
}
