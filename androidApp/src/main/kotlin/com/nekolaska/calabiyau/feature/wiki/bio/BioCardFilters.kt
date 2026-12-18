package com.nekolaska.calabiyau.feature.wiki.bio

import androidx.compose.ui.platform.LocalResources
import com.nekolaska.calabiyau.core.i18n.gameName
import com.nekolaska.calabiyau.feature.wiki.bio.model.BioCatalogTab
import com.nekolaska.calabiyau.R
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nekolaska.calabiyau.core.ui.AppSpacing
import com.nekolaska.calabiyau.core.ui.TacticalCard
import com.nekolaska.calabiyau.core.ui.TacticalFilterChip
import com.nekolaska.calabiyau.core.ui.TacticalSectionHeader
import com.nekolaska.calabiyau.core.ui.TacticalStyle
import com.nekolaska.calabiyau.core.ui.WikiSheetFrame
import com.nekolaska.calabiyau.core.ui.tacticalTabular

@Composable
internal fun BioFilterStatusRow(
    summary: String,
    hasActiveFilter: Boolean,
    onReset: () -> Unit,
    modifier: Modifier = Modifier
) {
    val texts = LocalResources.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 40.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AppSpacing.medium)
    ) {
        Box(Modifier.weight(1f)) {
            TacticalCard(compact = true, border = TacticalStyle.tileBorder()) {
                Text(
                    text = summary,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    style = MaterialTheme.typography.labelMedium.tacticalTabular(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.Medium
                )
            }
        }
        if (hasActiveFilter) {
            TextButton(onClick = onReset) {
                Text(texts.getString(R.string.combat_reset))
            }
        }
    }
}

@Composable
internal fun BioCardFilterSheet(
    factions: List<String>,
    categories: List<String>,
    selectedFaction: String,
    selectedCategory: String,
    selectedRarity: Int,
    onFactionChange: (String) -> Unit,
    onCategoryChange: (String) -> Unit,
    onRarityChange: (Int) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit
) {
    val texts = LocalResources.current
    val hasFilter = selectedFaction != "全部阵营" || selectedCategory != "全部分类" || selectedRarity != 0
    BioFilterSheetScaffold(
        title = texts.getString(R.string.combat_filter_cards),
        hasFilter = hasFilter,
        onReset = onReset,
        onDismiss = onDismiss
    ) {
        if (factions.size > 1) {
            FilterSection(title = texts.getString(R.string.combat_faction)) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(AppSpacing.medium),
                    verticalArrangement = Arrangement.spacedBy(AppSpacing.small)
                ) {
                    factions.forEach { faction ->
                        TacticalFilterChip(
                            label = if (faction == BioCatalogTab.PC.allFactions) texts.getString(R.string.combat_bio_all_factions) else texts.bioFactionName(faction),
                            selected = faction == selectedFaction,
                            onClick = { onFactionChange(faction) },
                            colorDot = if (faction == "全部阵营") null else bioFactionColor(faction)
                        )
                    }
                }
            }
        }

        if (categories.size > 1) {
            FilterSection(title = texts.getString(R.string.ui_category_tab)) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(AppSpacing.medium),
                    verticalArrangement = Arrangement.spacedBy(AppSpacing.small)
                ) {
                    categories.forEach { category ->
                        TacticalFilterChip(
                            label = if (category == ALL_CATEGORIES) texts.getString(R.string.combat_all_categories) else bioCategoryName(category),
                            selected = category == selectedCategory,
                            onClick = { onCategoryChange(category) }
                        )
                    }
                }
            }
        }

        FilterSection(title = texts.getString(R.string.combat_rarity)) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(AppSpacing.medium),
                verticalArrangement = Arrangement.spacedBy(AppSpacing.small)
            ) {
                listOf(0, 2, 3, 4).forEach { level ->
                    TacticalFilterChip(
                        label = if (level == 0) texts.getString(R.string.ui_rarity) else bioRarityName(level),
                        selected = selectedRarity == level,
                        onClick = { onRarityChange(if (level != 0 && selectedRarity == level) 0 else level) },
                        colorDot = if (level == 0) null else bioRarityColor(level)
                    )
                }
            }
        }
    }
}

@Composable
internal fun BioDeckFilterSheet(
    factions: List<String>,
    selectedFaction: String,
    onFactionChange: (String) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit
) {
    val texts = LocalResources.current
    val hasFilter = selectedFaction != "全部卡组"
    BioFilterSheetScaffold(
        title = texts.getString(R.string.combat_filter_decks),
        hasFilter = hasFilter,
        onReset = onReset,
        onDismiss = onDismiss
    ) {
        FilterSection(title = texts.getString(R.string.combat_faction)) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(AppSpacing.medium),
                verticalArrangement = Arrangement.spacedBy(AppSpacing.small)
            ) {
                factions.forEach { faction ->
                    TacticalFilterChip(
                        label = if (faction == BioCatalogTab.DECK.allFactions) texts.getString(R.string.combat_bio_all_decks) else texts.bioFactionName(faction),
                        selected = faction == selectedFaction,
                        onClick = { onFactionChange(faction) },
                        colorDot = if (faction == "全部卡组") null else bioFactionColor(faction)
                    )
                }
            }
        }
    }
}

@Composable
private fun BioFilterSheetScaffold(
    title: String,
    hasFilter: Boolean,
    onReset: () -> Unit,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    val texts = LocalResources.current
    WikiSheetFrame(onDismiss = onDismiss) {
        Column(Modifier.fillMaxWidth().heightIn(max = 680.dp)) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = AppSpacing.cardContent, vertical = AppSpacing.large),
                verticalArrangement = Arrangement.spacedBy(AppSpacing.xLarge)
            ) {
                Text(
                    text = title,
                    modifier = Modifier.semantics { heading() },
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                content()
            }
            HorizontalDivider(color = TacticalStyle.dividerColor())
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = AppSpacing.cardContent, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(AppSpacing.medium),
                itemVerticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    onClick = onReset,
                    enabled = hasFilter,
                    modifier = Modifier.heightIn(min = 48.dp),
                    shape = TacticalStyle.tileShape
                ) { Text(texts.getString(R.string.combat_reset)) }
                FilledTonalButton(
                    onClick = onDismiss,
                    modifier = Modifier.heightIn(min = 48.dp),
                    shape = TacticalStyle.tileShape
                ) { Text(texts.getString(R.string.page_done)) }
            }
        }
    }
}

@Composable
private fun FilterSection(title: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.medium)) {
        TacticalSectionHeader(title)
        content()
    }
}

@Composable
internal fun bioRarityColor(rarity: Int): Color {
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    return when (rarity) {
        4 -> if (dark) Color(0xFFFBBF24) else Color(0xFF9E5600)
        3 -> if (dark) Color(0xFFCE93D8) else Color(0xFF7B1FA2)
        2 -> if (dark) Color(0xFF64B5F6) else Color(0xFF1565C0)
        else -> MaterialTheme.colorScheme.primary
    }
}

@Composable
internal fun bioFilterSummary(tab: BioCatalogTab, query: BioQuery, count: Int): String {
    val texts = LocalResources.current
    val faction = query.faction?.let { texts.bioFactionName(it) }
    if (tab == BioCatalogTab.DECK) {
        return texts.getString(R.string.combat_bio_deck_summary, faction ?: texts.getString(R.string.combat_bio_all_decks), count)
    }
    val filters = listOfNotNull(faction, query.category?.let { bioCategoryName(it) }, bioRarityName(query.rarity).ifBlank { null })
    val prefix = filters.joinToString(texts.getString(R.string.combat_bio_separator)).ifBlank { texts.getString(R.string.combat_bio_all_cards) }
    return texts.getString(R.string.combat_bio_card_summary, prefix, count)
}

@Composable
private fun bioCategoryName(category: String): String = when (category) {
    "进攻" -> LocalResources.current.getString(R.string.combat_bio_attack)
    "防御" -> LocalResources.current.getString(R.string.combat_bio_defense)
    "天赋" -> LocalResources.current.getString(R.string.combat_bio_talent)
    "辅助" -> LocalResources.current.getString(R.string.combat_bio_support)
    else -> gameName(category)
}

@Composable
private fun bioRarityName(level: Int): String = when (level) {
    2 -> LocalResources.current.getString(R.string.extras_rare)
    3 -> LocalResources.current.getString(R.string.extras_epic)
    4 -> LocalResources.current.getString(R.string.extras_perfect)
    else -> ""
}

internal fun bioRarityLabel(rarity: Int): String = when (rarity) {
    2 -> "精致"
    3 -> "卓越"
    4 -> "完美"
    else -> ""
}

@Composable
internal fun bioFactionColor(faction: String): Color {
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    return when {
        faction.contains("晶源体") -> if (dark) Color(0xFFFF8A80) else Color(0xFFC62828)
        faction.contains("超弦体") -> if (dark) Color(0xFFA78BFA) else Color(0xFF6D28D9)
        else -> MaterialTheme.colorScheme.primary
    }
}
