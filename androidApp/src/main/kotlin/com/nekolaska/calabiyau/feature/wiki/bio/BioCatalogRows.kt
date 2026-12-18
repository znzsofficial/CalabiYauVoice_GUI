package com.nekolaska.calabiyau.feature.wiki.bio

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.SportsEsports
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.core.ui.AppSpacing
import com.nekolaska.calabiyau.core.ui.TacticalCard
import com.nekolaska.calabiyau.core.ui.TacticalStyle
import com.nekolaska.calabiyau.core.ui.tacticalTabular
import com.nekolaska.calabiyau.feature.wiki.bio.model.BioCard
import com.nekolaska.calabiyau.feature.wiki.bio.model.PcCard
import com.nekolaska.calabiyau.feature.wiki.bio.model.SharedDeck

@Composable
internal fun BioCatalogCard(card: BioCard, modifier: Modifier, onClick: () -> Unit) {
    val texts = LocalResources.current
    val isTalent = card.category.contains("天赋")
    val meta = listOfNotNull(
        texts.bioFactionName(card.faction).takeIf { it.isNotBlank() },
        bioCategoryName(card.category).takeIf { it.isNotBlank() && !isTalent },
        card.maxLevel.takeIf { it.isNotBlank() }?.let { texts.getString(R.string.combat_max_level, it) },
        (card as? PcCard)?.defaultTag?.let { texts.bioDefaultTag(it) }?.takeIf { it.isNotBlank() }
    ).joinToString(texts.getString(R.string.combat_bio_separator))
    BioCardItem(
        modifier = modifier,
        imageUrl = card.imageUrl,
        title = card.name,
        meta = meta,
        effect = card.effect,
        badge = if (isTalent) bioCategoryName(card.category) else texts.bioRarityName(card.rarity),
        accentColor = if (isTalent) bioFactionColor(card.faction) else bioRarityColor(card.rarity),
        fallbackIcon = if (card is PcCard) Icons.Outlined.SportsEsports else Icons.Outlined.PhoneAndroid,
        onClick = onClick
    )
}

@Composable
internal fun BioCardItem(
    modifier: Modifier = Modifier,
    imageUrl: String?,
    title: String,
    meta: String,
    effect: String,
    badge: String,
    accentColor: Color,
    fallbackIcon: ImageVector,
    onClick: () -> Unit
) {
    TacticalCard(
        onClick = onClick,
        compact = true,
        modifier = modifier,
        accentColor = accentColor,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.94f)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = AppSpacing.xLarge, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Surface(
                shape = TacticalStyle.iconFrameShape,
                color = accentColor.copy(alpha = 0.12f),
                border = BorderStroke(1.dp, accentColor.copy(alpha = 0.34f)),
                modifier = Modifier.size(84.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    if (!imageUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = imageUrl,
                            contentDescription = title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Icon(
                            fallbackIcon,
                            contentDescription = null,
                            tint = accentColor,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                }
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = title, style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis
                )
                if (badge.isNotBlank()) BioColorBadge(badge, accentColor)
                if (meta.isNotBlank()) {
                    Text(
                        text = meta,
                        style = MaterialTheme.typography.labelMedium.tacticalTabular(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (effect.isNotBlank()) {
                    Text(
                        text = effect,
                        style = MaterialTheme.typography.bodySmall.tacticalTabular(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
internal fun BioDeckItem(
    modifier: Modifier = Modifier,
    deck: SharedDeck,
    onClick: () -> Unit,
    onCopyShareId: () -> Unit
) {
    val texts = LocalResources.current
    val factionColor = bioFactionColor(deck.faction)
    val metaText = listOfNotNull(
        deck.author.takeIf { it.isNotBlank() },
        texts.getString(R.string.combat_cards, deck.cardNames.size).takeIf { deck.cardNames.isNotEmpty() }
    ).joinToString(texts.getString(R.string.combat_bio_separator))

    TacticalCard(
        onClick = onClick,
        compact = true,
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.94f)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = AppSpacing.xLarge, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.medium)
        ) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(AppSpacing.medium),
                verticalArrangement = Arrangement.spacedBy(AppSpacing.xSmall)
            ) {
                Text(
                    text = deck.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (deck.faction.isNotBlank()) {
                    BioColorBadge(texts.bioFactionName(deck.faction), factionColor)
                }
            }

            if (deck.intro.isNotBlank()) {
                Text(
                    text = deck.intro,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(AppSpacing.xSmall)
            ) {
                Text(
                    text = metaText.ifBlank { texts.getString(R.string.combat_deck_details) },
                    style = MaterialTheme.typography.labelMedium.tacticalTabular(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.align(Alignment.CenterVertically)
                )
                if (deck.shareId.isNotBlank()) {
                    Surface(
                        onClick = onCopyShareId,
                        shape = TacticalStyle.badgeShape,
                        color = MaterialTheme.colorScheme.tertiaryContainer
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                Icons.Outlined.ContentCopy,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = texts.getString(R.string.combat_copy_share_code),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                        }
                    }
                }
            }
        }
    }
}
