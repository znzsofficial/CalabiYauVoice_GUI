package com.nekolaska.calabiyau.feature.weapon.detail

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.Article
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.FlashOn
import androidx.compose.material.icons.outlined.GpsFixed
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.RecordVoiceOver
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.core.i18n.gameName
import com.nekolaska.calabiyau.core.ui.AppShapes
import com.nekolaska.calabiyau.core.ui.AppTextColors
import com.nekolaska.calabiyau.core.ui.AppTextStyles
import com.nekolaska.calabiyau.core.ui.InfoChip
import com.nekolaska.calabiyau.core.ui.SectionTitle
import com.nekolaska.calabiyau.core.ui.smoothCornerShape
import com.nekolaska.calabiyau.feature.weapon.detail.WeaponDetailApi.WeaponDetail

internal fun LazyListScope.weaponOverviewItems(
    detail: WeaponDetail, media: WeaponMedia,
    sharedTransitionScope: SharedTransitionScope?, animatedVisibilityScope: AnimatedVisibilityScope?,
    onOpenCharacter: ((String) -> Unit)?, canOpenCharacter: (String) -> Boolean,
    onOpenWikiUrl: (String) -> Unit, onOpenRanking: (() -> Unit)?, onOpenSkins: ((String) -> Unit)?
) {
    item("header") {
        WeaponHeaderCard(detail, media, onOpenCharacter, canOpenCharacter, sharedTransitionScope, animatedVisibilityScope)
    }
    if (detail.itemEffect.isNotBlank()) item("item_effect") { WeaponDescriptionCard(detail.itemEffect, stringResource(R.string.combat_item_effect)) }
    if (detail.mechanics.isNotEmpty() || detail.diagrams.isNotEmpty()) item("weapon_mechanics") {
        WeaponSupplementaryCard(if (detail.itemEffect.isNotBlank()) stringResource(R.string.combat_item_stats) else stringResource(R.string.combat_weapon_mechanics), detail.mechanics,
            diagramCount = detail.diagrams.size, initiallyExpanded = true) {
            detail.diagrams.forEach { diagram -> WeaponDiagramPreview(diagram) { media.preview.value = it } }
        }
    }
    detail.artworkGallery?.let { gallery ->
        item("artwork_gallery") { WeaponArtworkGalleryEntry(gallery, onOpenWikiUrl) }
    }
    if (onOpenRanking != null) item("ranking") {
        WeaponDetailAction(Icons.Outlined.BarChart, stringResource(R.string.weapon_title), onOpenRanking)
    }
    if (onOpenSkins != null) item("skins") {
        WeaponDetailAction(Icons.Outlined.Palette, stringResource(R.string.combat_view_weapon_skins)) { onOpenSkins(detail.name) }
    }
    if (detail.subPages.isNotEmpty()) item("sub_pages") { WeaponSubPagesCard(detail.subPages, onOpenWikiUrl) }
}

@Composable
private fun WeaponHeaderCard(
    detail: WeaponDetail,
    media: WeaponMedia,
    onOpenCharacter: ((String) -> Unit)?,
    canOpenCharacter: (String) -> Boolean,
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
) {
    val texts = LocalResources.current
    val hasArtwork = media.images.isNotEmpty() || media.loadedArtwork.value != null || detail.mainImageFiles.isNotEmpty()
    Card(
        shape = weaponCardShape(),
        colors = weaponCardColors(),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(WeaponHeaderInset)) {
            if (hasArtwork) WeaponMediaStage(detail, media, sharedTransitionScope, animatedVisibilityScope)

            val hasChips = detail.type.isNotBlank() || detail.fireMode.isNotBlank()
            if (hasChips) {
                if (hasArtwork) Spacer(Modifier.height(14.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (detail.type.isNotBlank()) {
                        InfoChip(
                            gameName(detail.type), Icons.Outlined.Category,
                            MaterialTheme.colorScheme.secondaryContainer,
                            MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                    if (detail.fireMode.isNotBlank()) {
                        InfoChip(
                            gameName(detail.fireMode), Icons.Outlined.FlashOn,
                            MaterialTheme.colorScheme.tertiaryContainer,
                            MaterialTheme.colorScheme.onTertiaryContainer
                        )
                    }
                }
            }
            if (detail.description.isNotBlank()) {
                Spacer(Modifier.height(12.dp))
                Text(detail.description, style = MaterialTheme.typography.bodyLarge)
            }
            if (detail.obtainMethod.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(texts.getString(R.string.combat_how_to_obtain, detail.obtainMethod), style = MaterialTheme.typography.bodyMedium, color = AppTextColors.muted)
            }
            if (detail.users.isNotEmpty()) {
                Spacer(Modifier.height(14.dp))
                Text(texts.getString(R.string.combat_users), style = AppTextStyles.statLabel, color = AppTextColors.muted)
                Spacer(Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    detail.users.forEach { name ->
                        if (onOpenCharacter != null && canOpenCharacter(name)) {
                            AssistChip(
                                onClick = { onOpenCharacter(name) },
                                shape = AppShapes.capsule,
                                label = { Text(gameName(name)) },
                                trailingIcon = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(16.dp)) }
                            )
                        } else {
                            Box(Modifier.align(Alignment.CenterVertically).padding(vertical = 2.dp)) {
                                InfoChip(gameName(name), Icons.Outlined.Person, MaterialTheme.colorScheme.surfaceContainerHigh,
                                    MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WeaponSubPagesCard(
    subPages: List<WeaponDetailApi.SubPage>,
    onOpenWikiUrl: (String) -> Unit
) {
    val texts = LocalResources.current
    Card(
        shape = weaponCardShape(),
        colors = weaponCardColors(),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(20.dp)) {
            SectionTitle(Icons.AutoMirrored.Outlined.Article, texts.getString(R.string.page_more))
            Spacer(Modifier.height(8.dp))

            subPages.forEachIndexed { index, page ->
                if (index > 0) {
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f)
                    )
                }
                Surface(
                    onClick = { onOpenWikiUrl(page.wikiUrl) },
                    shape = smoothCornerShape(14.dp),
                    color = Color.Transparent
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val icon = when {
                            page.displayName.contains("武器") -> Icons.Outlined.GpsFixed
                            page.displayName.contains("语音") -> Icons.Outlined.RecordVoiceOver
                            page.displayName.contains("画廊") -> Icons.Outlined.PhotoLibrary
                            else -> Icons.AutoMirrored.Outlined.Article
                        }
                        Surface(
                            modifier = Modifier.size(34.dp),
                            shape = smoothCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    icon,
                                    null,
                                    Modifier.size(18.dp)
                                )
                            }
                        }
                        Spacer(Modifier.width(12.dp))
                        Text(
                            weaponPageName(page.displayName),
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.weight(1f)
                        )
                        Icon(
                            Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun weaponPageName(raw: String): String = when (raw) {
    "画廊" -> stringResource(R.string.wd_gallery)
    "档案" -> stringResource(R.string.wd_profile)
    "技能" -> stringResource(R.string.wd_skills)
    "故事" -> stringResource(R.string.wd_story)
    else -> gameName(raw)
}
