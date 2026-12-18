package com.nekolaska.calabiyau.feature.weapon.detail

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.core.ui.AppShapes
import com.nekolaska.calabiyau.core.ui.AppSizes
import com.nekolaska.calabiyau.core.ui.AppSpacing
import com.nekolaska.calabiyau.core.ui.ShimmerBox
import com.nekolaska.calabiyau.core.ui.ShimmerGroup
import com.nekolaska.calabiyau.core.ui.SkeletonChipRow
import com.nekolaska.calabiyau.core.ui.SkeletonTextLine

@Composable
internal fun WeaponDetailSkeleton(
    modifier: Modifier = Modifier,
    imageUrl: String? = null,
    weaponName: String = "",
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
    loadedArtwork: MutableState<Painter?> = remember(weaponName) { mutableStateOf(null) }
) = ShimmerGroup {
    val texts = LocalResources.current
    val cardShape = weaponCardShape()
    val cardColors = weaponCardColors()
    val stageShape = weaponMediaShape()
    val density = LocalDensity.current
    val typography = MaterialTheme.typography
    val descriptionLine = with(density) { typography.bodyLarge.lineHeight.toDp() }
    val sectionLine = with(density) { typography.titleMedium.lineHeight.toDp() }
    Column(
        modifier = modifier
            .fillMaxSize()
            .navigationBarsPadding()
            .clearAndSetSemantics { contentDescription = texts.getString(R.string.combat_loading_weapon_details) }
    ) {
        // Reserve the shared tab strip without guessing how many sections the article has.
        Box(Modifier.fillMaxWidth().height(48.dp), contentAlignment = Alignment.Center) {
            ShimmerBox(Modifier.fillMaxWidth(0.24f).height(with(density) { typography.labelLarge.lineHeight.toDp() }), AppShapes.capsule)
        }
        Box(Modifier.padding(start = WeaponDetailSidePadding, end = WeaponDetailSidePadding, top = WeaponDetailTopPadding)) {
            Card(shape = cardShape, colors = cardColors, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(WeaponHeaderInset)) {
                    Box(
                        modifier = Modifier.weaponArtworkStage(),
                        contentAlignment = Alignment.Center
                    ) {
                        val artwork = loadedArtwork.value
                        if (artwork != null) {
                            WeaponArtworkImage(artwork, weaponName, sharedTransitionScope, animatedVisibilityScope)
                        } else {
                            ShimmerBox(
                                modifier = Modifier.fillMaxSize(),
                                shape = stageShape
                            )
                            if (imageUrl != null) {
                                key(imageUrl) {
                                    LoadWeaponArtwork(imageUrl) { painter ->
                                        if (loadedArtwork.value == null) loadedArtwork.value = painter
                                    }
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    SkeletonChipRow(count = 2)
                    Spacer(Modifier.height(12.dp))
                    SkeletonTextLine(widthFraction = 0.9f, height = descriptionLine)
                    Spacer(Modifier.height(4.dp))
                    SkeletonTextLine(widthFraction = 0.62f, height = descriptionLine)
                }
            }
        }
        // Overview initially shows the published mechanics, not the off-screen data table.
        Box(Modifier.padding(start = WeaponDetailSidePadding, end = WeaponDetailSidePadding, top = 14.dp)) {
            Card(shape = cardShape, colors = cardColors, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(AppSpacing.cardContent), verticalArrangement = Arrangement.spacedBy(AppSpacing.itemGap)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(AppSpacing.iconGap)
                    ) {
                        ShimmerBox(Modifier.size(AppSizes.iconMedium + AppSpacing.medium * 2), AppShapes.sectionIcon)
                        SkeletonTextLine(widthFraction = 0.5f, height = sectionLine)
                    }
                    repeat(2) { SkeletonTextLine(widthFraction = 0.8f, height = descriptionLine) }
                }
            }
        }
    }
}
