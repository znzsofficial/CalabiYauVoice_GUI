package com.nekolaska.calabiyau.feature.wiki.bio

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.core.ui.AppSpacing
import com.nekolaska.calabiyau.core.ui.ShimmerBox
import com.nekolaska.calabiyau.core.ui.ShimmerGroup
import com.nekolaska.calabiyau.core.ui.TacticalCard
import com.nekolaska.calabiyau.core.ui.TacticalStyle
import com.nekolaska.calabiyau.feature.wiki.bio.model.BioCatalogTab as BioCardTab

@Composable
internal fun BioCardSkeleton(tab: BioCardTab, modifier: Modifier = Modifier) = ShimmerGroup {
    val texts = LocalResources.current
    val typography = MaterialTheme.typography
    val density = LocalDensity.current
    LazyColumn(
        modifier = modifier.fillMaxSize().semantics {
            contentDescription = if (tab == BioCardTab.DECK) texts.getString(R.string.combat_loading_shared_decks) else texts.getString(R.string.combat_loading_infection_cards)
        },
        userScrollEnabled = false,
        contentPadding = PaddingValues(start = AppSpacing.screen, end = AppSpacing.screen, top = AppSpacing.small, bottom = AppSpacing.large),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (tab == BioCardTab.DECK) {
            item(key = "deck-composer-skeleton") {
                TacticalCard(
                    accentColor = MaterialTheme.colorScheme.outlineVariant
                ) {
                    Row(
                        modifier = Modifier.padding(AppSpacing.cardContent).padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(AppSpacing.large)
                    ) {
                        ShimmerBox(Modifier.size(TacticalStyle.iconFrameSize), shape = TacticalStyle.iconFrameShape)
                        Column(Modifier.weight(1f)) {
                            ShimmerBox(Modifier.fillMaxWidth(0.7f).height(with(density) { typography.titleMedium.lineHeight.toDp() }))
                            ShimmerBox(Modifier.fillMaxWidth().height(with(density) { typography.bodySmall.lineHeight.toDp() }))
                        }
                        ShimmerBox(Modifier.size(24.dp), shape = TacticalStyle.badgeShape)
                    }
                }
            }
            repeat(6) { index ->
                item(key = "bio-deck-skeleton-$index") {
                    BioDeckItemSkeleton()
                }
            }
        } else {
            repeat(6) { index ->
                item(key = "bio-card-skeleton-$index") {
                    BioCardItemSkeleton()
                }
            }
        }
    }
}

@Composable
private fun BioCardItemSkeleton() {
    val typography = MaterialTheme.typography
    val density = LocalDensity.current
    TacticalCard(
        compact = true,
        accentColor = MaterialTheme.colorScheme.outlineVariant
    ) {
        Row(
            modifier = Modifier.padding(horizontal = AppSpacing.xLarge, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            ShimmerBox(Modifier.size(84.dp), shape = TacticalStyle.iconFrameShape)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                ShimmerBox(Modifier.fillMaxWidth(0.55f).height(with(density) { typography.titleMedium.lineHeight.toDp() }))
                ShimmerBox(Modifier.width(56.dp).height(with(density) { typography.labelSmall.lineHeight.toDp() } + 6.dp), shape = TacticalStyle.badgeShape)
                ShimmerBox(Modifier.fillMaxWidth(0.85f).height(with(density) { typography.labelMedium.lineHeight.toDp() }))
                ShimmerBox(Modifier.fillMaxWidth(0.92f).height(with(density) { typography.bodySmall.lineHeight.toDp() } * 2))
            }
        }
    }
}

@Composable
private fun BioDeckItemSkeleton() {
    val typography = MaterialTheme.typography
    val density = LocalDensity.current
    TacticalCard(compact = true) {
        Column(
            modifier = Modifier.padding(horizontal = AppSpacing.xLarge, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.medium)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                ShimmerBox(Modifier.fillMaxWidth(0.58f).height(with(density) { typography.titleMedium.lineHeight.toDp() }))
                ShimmerBox(Modifier.width(56.dp).height(with(density) { typography.labelSmall.lineHeight.toDp() } + 6.dp), shape = TacticalStyle.badgeShape)
            }
            ShimmerBox(Modifier.fillMaxWidth(0.88f).height(with(density) { typography.bodySmall.lineHeight.toDp() }))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                ShimmerBox(Modifier.width(110.dp).height(with(density) { typography.labelMedium.lineHeight.toDp() }))
                ShimmerBox(Modifier.width(86.dp).height(with(density) { typography.labelSmall.lineHeight.toDp() } + 12.dp), shape = TacticalStyle.badgeShape)
            }
        }
    }
}
