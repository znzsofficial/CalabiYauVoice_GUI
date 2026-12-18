package com.nekolaska.calabiyau.feature.wiki.bio

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ZoomIn
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RichTooltip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.core.ui.AppSpacing
import com.nekolaska.calabiyau.core.ui.DetailField
import com.nekolaska.calabiyau.core.ui.ImagePreviewDialog
import com.nekolaska.calabiyau.core.ui.PreviewImage
import com.nekolaska.calabiyau.core.ui.TacticalCard
import com.nekolaska.calabiyau.core.ui.TacticalDot
import com.nekolaska.calabiyau.core.ui.TacticalSpecTile
import com.nekolaska.calabiyau.core.ui.TacticalStyle
import com.nekolaska.calabiyau.core.ui.WikiScrollableSheet
import com.nekolaska.calabiyau.core.ui.tacticalTabular
import com.nekolaska.calabiyau.feature.wiki.bio.model.BioCard
import com.nekolaska.calabiyau.feature.wiki.bio.model.BioCatalogItem
import com.nekolaska.calabiyau.feature.wiki.bio.model.CardRefreshProbability
import com.nekolaska.calabiyau.feature.wiki.bio.model.PcCard
import com.nekolaska.calabiyau.feature.wiki.bio.model.SharedDeck

@Composable
internal fun BioDetails(item: BioCatalogItem, onDismiss: () -> Unit, onCopy: (String) -> Unit) {
    var previewImage by remember(item) { mutableStateOf<PreviewImage?>(null) }
    when (item) {
        is BioCard -> BioCardDetails(item, onPreviewImage = { previewImage = it }, onDismiss = onDismiss)
        is SharedDeck -> DeckDetailSheet(item, onDismiss, onCopyShareId = { onCopy(item.shareId) })
    }
    previewImage?.let { preview ->
        ImagePreviewDialog(
            model = preview.url,
            contentDescription = preview.title,
            onDismiss = { previewImage = null }
        )
    }
}

@Composable
private fun BioCardDetails(
    card: BioCard,
    onPreviewImage: (PreviewImage) -> Unit,
    onDismiss: () -> Unit
) {
    val texts = LocalResources.current
    val isTalent = card.category.contains("天赋")
    val badge = if (isTalent) bioCategoryName(card.category) else texts.bioRarityName(card.rarity)
    val badgeColor = if (isTalent) bioFactionColor(card.faction) else bioRarityColor(card.rarity)

    CardDetailSheet(
        title = card.name,
        subtitle = listOf(texts.bioFactionName(card.faction), bioCategoryName(card.category), texts.bioRarityName(card.rarity)).filter { it.isNotBlank() }.joinToString(texts.getString(R.string.combat_bio_separator)),
        imageUrl = card.imageUrl,
        badge = badge,
        badgeColor = badgeColor,
        onPreviewImage = onPreviewImage,
        onDismiss = onDismiss
    ) {
        DetailLine(texts.getString(R.string.combat_max_level_alt), card.maxLevel)
        DetailLine(texts.getString(R.string.combat_effect), card.effect)
        if (card is PcCard) {
            card.refreshProbability?.let { probability ->
                ProbabilitySection(probability)
            }
            if (card.roles.isNotEmpty()) ChipSection(texts.getString(R.string.combat_characters), card.roles)
            val tags = listOfNotNull(
                texts.bioDefaultTag(card.defaultTag).takeIf { it.isNotBlank() },
                texts.bioAcquisition(card.acquireType).takeIf { it.isNotBlank() },
                card.releaseDate.takeIf { it.isNotBlank() }
            )
            if (tags.isNotEmpty()) ChipSection(texts.getString(R.string.combat_tags), tags)
        }
    }
}

@Composable
private fun ProbabilitySection(probability: CardRefreshProbability) {
    val texts = LocalResources.current
    Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.medium)) {
        Text(
            texts.getString(R.string.combat_refresh_chance),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.SemiBold
        )
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                maxItemsInEachRow = if (maxWidth >= 240.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)) 2 else 1,
                horizontalArrangement = Arrangement.spacedBy(AppSpacing.medium),
                verticalArrangement = Arrangement.spacedBy(AppSpacing.medium)
            ) {
                listOf(probability.stage1, probability.stage2, probability.stage3, probability.stage4).forEachIndexed { index, value ->
                    TacticalSpecTile(label = texts.getString(R.string.combat_stage, index + 1), value = value, modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DeckDetailSheet(
    deck: SharedDeck,
    onDismiss: () -> Unit,
    onCopyShareId: () -> Unit
) {
    val texts = LocalResources.current
    val tooltipState = rememberTooltipState(isPersistent = true)

    CardDetailSheet(
        title = deck.title,
        subtitle = listOfNotNull(texts.bioFactionName(deck.faction).takeIf { it.isNotBlank() }, deck.author.takeIf { it.isNotBlank() }).joinToString(texts.getString(R.string.combat_bio_separator)),
        imageUrl = null,
        badge = texts.getString(R.string.combat_deck),
        badgeColor = bioFactionColor(deck.faction),
        onDismiss = onDismiss,
        heroIcon = null
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.large)
        ) {
            if (deck.author.isNotBlank()) DetailLine(texts.getString(R.string.combat_author_alt), deck.author)
            if (deck.shareId.isNotBlank()) {
                TooltipBox(
                    positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
                    tooltip = {
                        RichTooltip {
                            Text(
                                deck.shareId,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 6,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    },
                    state = tooltipState
                ) {
                    Surface(
                        shape = TacticalStyle.compactCardShape,
                        color = MaterialTheme.colorScheme.tertiaryContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(TacticalStyle.compactCardShape)
                            .clickable(onClick = onCopyShareId)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = AppSpacing.xLarge, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Surface(
                                shape = TacticalStyle.iconFrameShape,
                                color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.12f),
                                modifier = Modifier.size(36.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        Icons.Outlined.ContentCopy,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                            Column(Modifier.weight(1f)) {
                                Text(
                                    texts.getString(R.string.combat_share_code),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    texts.getString(R.string.combat_tap_to_copy_hold_to_expand),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.8f)
                                )
                            }
                        }
                    }
                }
            }
            if (deck.intro.isNotBlank()) DetailLine(texts.getString(R.string.combat_description), deck.intro)
            if (deck.cardNames.isNotEmpty()) ChipSection(texts.getString(R.string.combat_cards_alt, deck.cardNames.size), deck.cardNames)
        }
    }
}

@Composable
private fun CardDetailSheet(
    title: String,
    subtitle: String,
    imageUrl: String?,
    badge: String,
    badgeColor: Color,
    onPreviewImage: ((PreviewImage) -> Unit)? = null,
    onDismiss: () -> Unit,
    heroIcon: ImageVector? = Icons.Outlined.AutoAwesome,
    content: @Composable ColumnScope.() -> Unit
) {
    val texts = LocalResources.current
    val hasHero = !imageUrl.isNullOrBlank() || heroIcon != null

    WikiScrollableSheet(onDismiss = onDismiss) {
        Column(
            modifier = Modifier.fillMaxWidth()
        ) {
            if (hasHero) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(260.dp)
                        .let { mod ->
                            if (!imageUrl.isNullOrBlank() && onPreviewImage != null) {
                                mod.clickable { onPreviewImage(PreviewImage(imageUrl, title)) }
                            } else mod
                        }
                ) {
                    if (!imageUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = imageUrl,
                            contentDescription = title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .height(100.dp)
                                .background(
                                    Brush.verticalGradient(
                                        colors = listOf(Color.Transparent, MaterialTheme.colorScheme.surfaceContainerLow)
                                    )
                                )
                        )
                        if (onPreviewImage != null) {
                            Surface(
                                shape = TacticalStyle.badgeShape,
                                color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.88f),
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(12.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        Icons.Outlined.ZoomIn,
                                        contentDescription = null,
                                        modifier = Modifier.size(14.dp),
                                        tint = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        texts.getString(R.string.page_view),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    } else if (heroIcon != null) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(heroIcon, contentDescription = null, tint = badgeColor, modifier = Modifier.size(56.dp))
                        }
                    }

                    if (badge.isNotBlank()) {
                        DetailBadge(
                            text = badge,
                            color = badgeColor,
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(12.dp)
                        )
                    }
                }
            }

            Column(Modifier.padding(horizontal = AppSpacing.cardContent, vertical = if (hasHero) 0.dp else 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        title,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f)
                    )
                    if (!hasHero && badge.isNotBlank()) {
                        Spacer(Modifier.width(10.dp))
                        DetailBadge(text = badge, color = badgeColor)
                    }
                }
                if (subtitle.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            Spacer(Modifier.height(AppSpacing.xLarge))

            TacticalCard(
                modifier = Modifier.padding(horizontal = AppSpacing.screen),
                compact = true
            ) {
                Column(
                    modifier = Modifier.padding(AppSpacing.cardContent),
                    verticalArrangement = Arrangement.spacedBy(AppSpacing.large),
                    content = content
                )
            }
        }
    }
}

@Composable
private fun DetailBadge(text: String, color: Color, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = TacticalStyle.badgeShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.92f),
        border = BorderStroke(1.dp, color.copy(alpha = 0.45f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            TacticalDot(color)
            Text(
                text,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun DetailLine(label: String, value: String) {
    DetailField(label = label, value = value)
}

@Composable
private fun ChipSection(title: String, items: List<String>) {
    Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.medium)) {
        Text(
            title,
            style = MaterialTheme.typography.labelLarge.tacticalTabular(),
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.SemiBold
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.medium),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.medium)
        ) {
            items.forEach { item ->
                Surface(
                    shape = TacticalStyle.badgeShape,
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.75f),
                    border = BorderStroke(
                        1.dp,
                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                    )
                ) {
                    Text(
                        item,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        style = MaterialTheme.typography.labelLarge.tacticalTabular(),
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}
