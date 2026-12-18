package com.nekolaska.calabiyau.feature.wiki.bio

import androidx.compose.ui.platform.LocalResources
import com.nekolaska.calabiyau.R
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material3.Icon
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.nekolaska.calabiyau.core.ui.AppSpacing
import com.nekolaska.calabiyau.core.ui.TacticalCard
import com.nekolaska.calabiyau.core.ui.TacticalEmptyResults
import com.nekolaska.calabiyau.core.ui.TacticalStyle
import com.nekolaska.calabiyau.core.ui.WikiSelectionSheet
import com.nekolaska.calabiyau.core.ui.catalogKeys
import com.nekolaska.calabiyau.feature.wiki.bio.model.DeckCardOption

@Composable
internal fun BioDeckCardSelectorSheet(
    cards: List<DeckCardOption>,
    selectedIds: List<String>,
    images: Map<String, String?>,
    rarityCounts: Map<String, Int>,
    minimums: Map<String, Int>,
    onDismiss: () -> Unit,
    onToggle: (DeckCardOption) -> Unit
) {
    val texts = LocalResources.current
    var query by rememberSaveable { mutableStateOf("") }
    val uniqueKeyedCards = remember(cards) {
        val keys = catalogKeys(cards) { "${it.cardId}#${it.index}#${it.name}" }
        cards.zip(keys)
    }
    val qualities = remember(cards) { cards.map { it.normalizedQuality }.distinct() }
    val qualityLabels = qualities.associateWith { texts.bioQualityName(it) }
    val filteredCards = remember(uniqueKeyedCards, query, qualityLabels) {
        val term = query.trim()
        if (term.isEmpty()) uniqueKeyedCards
        else uniqueKeyedCards.filter { [card, _] ->
            card.name.contains(term, ignoreCase = true) ||
                card.normalizedQuality.contains(term, ignoreCase = true) ||
                qualityLabels.getValue(card.normalizedQuality).contains(term, ignoreCase = true)
        }
    }

    WikiSelectionSheet(
        title = texts.getString(R.string.combat_choose_cards_selected, selectedIds.size),
        onDismiss = onDismiss,
        query = query,
        onQueryChange = { query = it },
        searchPlaceholder = texts.getString(R.string.combat_search_card_names_or_rarities)
    ) {
        item(key = "quality-summary") { BioDeckQualitySummary(rarityCounts, minimums) }
        if (filteredCards.isEmpty()) {
            item(key = "empty") {
                TacticalEmptyResults(
                    message = if (cards.isEmpty()) texts.getString(R.string.combat_no_cards_available_for_this_faction) else texts.getString(R.string.combat_no_matching_cards)
                )
            }
        }
        items(filteredCards, key = { [_, uniqueKey] -> uniqueKey }, contentType = { "deck-card-option" }) { [card, _] ->
            val quality = qualityLabels.getValue(card.normalizedQuality)
            val rarityLevel = bioQualityLevel(card.normalizedQuality)
            val qualityColor = bioRarityColor(rarityLevel)
            val imageUrl = images[card.cardId]
            val isSelected = card.cardId in selectedIds
            TacticalCard(
                compact = true,
                highlighted = isSelected
            ) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .toggleable(
                            value = isSelected,
                            role = Role.Checkbox,
                            onValueChange = { onToggle(card) }
                        )
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(AppSpacing.medium)
                ) {
                        Surface(
                            modifier = Modifier.size(48.dp),
                            shape = TacticalStyle.iconFrameShape,
                            color = qualityColor.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, qualityColor.copy(alpha = 0.35f))
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                if (!imageUrl.isNullOrBlank()) {
                                    AsyncImage(
                                        model = imageUrl,
                                        contentDescription = null,
                                        modifier = Modifier.fillMaxSize(),
                                        contentScale = ContentScale.Crop
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Outlined.AutoAwesome,
                                        contentDescription = null,
                                        tint = qualityColor,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(AppSpacing.xSmall)) {
                        Text(card.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        if (quality.isNotBlank()) BioColorBadge(quality, qualityColor)
                        if (card.index < 0) {
                            Text(
                                text = texts.getString(R.string.combat_can_be_added_but_share_codes_are),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Checkbox(checked = isSelected, onCheckedChange = null)
                }
            }
        }
    }
}
