package com.nekolaska.calabiyau.feature.character.detail

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.core.i18n.gameName
import com.nekolaska.calabiyau.core.ui.PreviewImage
import com.nekolaska.calabiyau.core.ui.SectionTitle
import com.nekolaska.calabiyau.core.ui.smoothCornerShape
import com.nekolaska.calabiyau.feature.character.detail.CharacterDetailApi.CharacterDetail

internal fun LazyListScope.characterEquipment(
    detail: CharacterDetail,
    refreshId: Int,
    onPreviewImage: (PreviewImage) -> Unit,
    onOpenWeaponDetail: ((String) -> Unit)?,
    onOpenCostumes: ((String) -> Unit)?,
    onOpenWeaponSkins: ((String) -> Unit)?
) {
    if (detail.weaponName.isNotBlank()) {
        item(key = "weapon") {
            Box(Modifier.padding(horizontal = 16.dp)) {
                WeaponInfoCard(
                    detail = detail,
                    refreshId = refreshId,
                    onPreviewImage = onPreviewImage,
                    onClick = if (onOpenWeaponDetail != null) {
                        { onOpenWeaponDetail(detail.weaponName) }
                    } else null
                )
            }
        }
    }

    // ── 外观跳转 ──
    val showCostumes = onOpenCostumes != null
    val showWeaponSkins = onOpenWeaponSkins != null && detail.weaponName.isNotBlank()
    if (showCostumes || showWeaponSkins) {
        item(key = "skin_nav") {
            val strings = LocalResources.current
            val bothShown = showCostumes && showWeaponSkins
            BoxWithConstraints(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
            ) {
                val stackButtons = !bothShown || maxWidth / LocalDensity.current.fontScale.coerceAtLeast(1f) < 260.dp
                val costumeButton: @Composable (Modifier) -> Unit = { buttonModifier ->
                    FilledTonalButton(
                        onClick = { onOpenCostumes?.invoke(detail.name) },
                        modifier = buttonModifier.heightIn(min = 50.dp),
                        shape = smoothCornerShape(18.dp),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.82f),
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    ) {
                        Icon(Icons.Outlined.Checkroom, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(strings.getString(R.string.page_outfits), fontWeight = FontWeight.SemiBold)
                    }
                }
                val weaponSkinButton: @Composable (Modifier) -> Unit = { buttonModifier ->
                    FilledTonalButton(
                        onClick = { onOpenWeaponSkins?.invoke(detail.weaponName) },
                        modifier = buttonModifier.heightIn(min = 50.dp),
                        shape = smoothCornerShape(18.dp),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.85f),
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    ) {
                        Icon(Icons.Outlined.Palette, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(strings.getString(R.string.page_skins), fontWeight = FontWeight.SemiBold)
                    }
                }
                if (stackButtons) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        if (showCostumes) costumeButton(Modifier.fillMaxWidth())
                        if (showWeaponSkins) weaponSkinButton(Modifier.fillMaxWidth())
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        costumeButton(Modifier.weight(1f))
                        weaponSkinButton(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun WeaponInfoCard(
    detail: CharacterDetail,
    refreshId: Int,
    onPreviewImage: ((PreviewImage) -> Unit)? = null,
    onClick: (() -> Unit)? = null
) {
    val strings = LocalResources.current
    val weaponName = gameName(detail.weaponName)
    val artwork = rememberWeaponArtwork(detail, refreshId)
    var imageFailed by remember(detail.name, detail.weaponName, artwork, refreshId) { mutableStateOf(false) }
    val thumbUrl = artwork?.takeUnless { imageFailed }

    val cardContent: @Composable () -> Unit = {
        Column(Modifier.padding(20.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.weight(1f)) {
                    SectionTitle(
                        icon = Icons.Outlined.GpsFixed,
                        title = strings.getString(R.string.page_weapon)
                    )
                }
                if (onClick != null) {
                    Text(
                        text = strings.getString(R.string.page_details),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
            Spacer(Modifier.height(14.dp))

            // 武器立绘 + 名称 + 类型
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(64.dp)
                        .clip(smoothCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainer)
                        .let { mod ->
                            if (thumbUrl != null && onPreviewImage != null) {
                                mod.clickable(onClickLabel = strings.getString(R.string.page_view)) {
                                    onPreviewImage(PreviewImage(thumbUrl, weaponName))
                                }
                            } else mod
                        },
                    contentAlignment = Alignment.Center
                ) {
                    if (thumbUrl != null) {
                        AsyncImage(
                            model = thumbUrl,
                            contentDescription = weaponName,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize().padding(6.dp),
                            onError = { imageFailed = true }
                        )
                        if (onPreviewImage != null) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.9f),
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(3.dp)
                                    .size(18.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        Icons.Outlined.ZoomIn,
                                        contentDescription = null,
                                        modifier = Modifier.size(11.dp),
                                        tint = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    } else {
                        Surface(
                            shape = smoothCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
                            modifier = Modifier.size(44.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.Outlined.GpsFixed,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        weaponName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (detail.weaponType.isNotBlank()) {
                        Text(
                            gameName(detail.weaponType),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (onClick != null) {
                    Icon(
                        Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
                    )
                }
            }

            // 武器介绍
            if (detail.weaponIntro.isNotBlank()) {
                Spacer(Modifier.height(14.dp))
                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    detail.weaponIntro,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }

    if (onClick != null) {
        Card(
            onClick = onClick,
            shape = characterCardShape(),
            colors = characterCardColors(),
            modifier = Modifier.fillMaxWidth()
        ) { cardContent() }
    } else {
        Card(
            shape = characterCardShape(),
            colors = characterCardColors(),
            modifier = Modifier.fillMaxWidth()
        ) { cardContent() }
    }
}
