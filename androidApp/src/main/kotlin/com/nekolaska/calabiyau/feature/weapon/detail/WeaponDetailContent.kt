package com.nekolaska.calabiyau.feature.weapon.detail

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.core.ui.AppSizes
import com.nekolaska.calabiyau.core.ui.AppSpacing
import com.nekolaska.calabiyau.core.ui.SectionTitle
import com.nekolaska.calabiyau.core.ui.WikiErrorCard
import com.nekolaska.calabiyau.core.ui.WikiListTabs
import com.nekolaska.calabiyau.core.ui.tacticalTabular
import com.nekolaska.calabiyau.feature.weapon.detail.WeaponDetailApi.WeaponDetail
import com.nekolaska.calabiyau.core.ui.AppShapes

private val WeaponCardRadius = AppShapes.detailCardRadius
private val WeaponMediaRadius = AppShapes.showcaseCardRadius
internal val WeaponHeaderInset = 20.dp
internal val WeaponDetailSidePadding = 16.dp
internal val WeaponDetailTopPadding = 14.dp

@Composable
internal fun weaponCardShape() = AppShapes.detailCard

@Composable
internal fun weaponMediaShape() = AppShapes.showcaseCard

@Composable
internal fun weaponCardColors() = CardDefaults.cardColors(
    containerColor = MaterialTheme.colorScheme.surfaceContainerLow
)

@Composable
internal fun WeaponDetailContent(
    detail: WeaponDetail,
    onOpenWikiUrl: (String) -> Unit,
    onOpenSkins: ((String) -> Unit)? = null,
    onOpenCharacter: ((String) -> Unit)? = null,
    canOpenCharacter: (String) -> Boolean = { false },
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
    listImageUrl: String? = null,
    imageRetry: Int = 0,
    loadedArtwork: MutableState<Painter?> = remember(detail.name) { mutableStateOf(null) },
    initialSection: WeaponSection = WeaponSection.OVERVIEW,
    detailRefreshing: Boolean = false,
    onRetryDetail: (() -> Unit)? = null,
    resolvedMainImage: String? = null,
    onOpenRanking: (() -> Unit)? = null
) {
    val texts = LocalResources.current
    val media = rememberWeaponMedia(detail, listImageUrl, resolvedMainImage, imageRetry, loadedArtwork)
    val data = remember(detail) { WeaponDetailData(detail) }
    var selected by rememberSaveable(detail.name) { mutableStateOf(initialSection) }
    val current = data.current(selected)
    val pages = rememberSaveableStateHolder()
    Column(Modifier.fillMaxSize()) {
        // Even an overview-only weapon keeps the first row so a cold load cannot shift the image.
        WikiListTabs(
            labels = data.sections.map { stringResource(it.label) },
            selected = data.sections.indexOf(current),
            containerColor = MaterialTheme.colorScheme.surface
        ) { selected = data.sections[it] }
        pages.SaveableStateProvider("${detail.name}:${current.name}") {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = WeaponDetailSidePadding, end = WeaponDetailSidePadding, top = WeaponDetailTopPadding, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                if (detail.detailWarning != null && onRetryDetail != null) {
                    item("detail_warning") {
                        WikiErrorCard(
                            message = detail.detailWarning,
                            loading = detailRefreshing,
                            title = if (detail.showingPreviousDetail) texts.getString(R.string.combat_incomplete_update_showing_previous_data) else texts.getString(R.string.combat_some_weapon_data_is_unavailable),
                            onRetry = onRetryDetail
                        )
                    }
                }
                when (current) {
                    WeaponSection.OVERVIEW -> weaponOverviewItems(
                        detail, media, sharedTransitionScope, animatedVisibilityScope,
                        onOpenCharacter, canOpenCharacter, onOpenWikiUrl, onOpenRanking, onOpenSkins
                    )
                    WeaponSection.DATA -> weaponDataItems(detail, data)
                    WeaponSection.EXTRACTION -> detail.extraction?.let { weaponExtractionItems(it, onOpenWikiUrl) }
                    WeaponSection.UPGRADES -> weaponUpgradeItems(detail)
                }
                item("bottom_nav_spacer") { Spacer(Modifier.navigationBarsPadding()) }
            }
        }
    }
    WeaponMediaPreview(media)
}

@Composable
internal fun WeaponDetailAction(icon: ImageVector, label: String, onClick: () -> Unit) {
    FilledTonalButton(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        shape = weaponMediaShape()
    ) {
        Icon(icon, null, Modifier.size(AppSizes.iconSmall))
        Spacer(Modifier.width(AppSpacing.itemGap))
        Text(label, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
internal fun WeaponDescriptionCard(description: String, title: String = stringResource(R.string.combat_weapon_overview)) {
    Card(
        shape = weaponCardShape(),
        colors = weaponCardColors(),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(20.dp)) {
            SectionTitle(Icons.Outlined.Description, title)
            Spacer(Modifier.height(10.dp))
            Text(
                description,
                style = MaterialTheme.typography.bodyLarge.tacticalTabular(),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
