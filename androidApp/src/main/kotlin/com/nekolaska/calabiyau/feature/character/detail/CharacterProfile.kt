package com.nekolaska.calabiyau.feature.character.detail

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.automirrored.outlined.TrendingUp
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.core.i18n.gameName
import com.nekolaska.calabiyau.core.ui.AppSpacing
import com.nekolaska.calabiyau.core.ui.SectionTitle
import com.nekolaska.calabiyau.core.ui.TacticalSpecTile
import com.nekolaska.calabiyau.core.ui.smoothCapsuleShape
import com.nekolaska.calabiyau.core.ui.smoothCornerShape
import com.nekolaska.calabiyau.core.ui.tacticalTabular
import com.nekolaska.calabiyau.feature.character.detail.CharacterDetailApi.CharacterDetail

internal fun LazyListScope.characterProfile(
    detail: CharacterDetail,
    onNeedIcons: () -> Unit,
    onOpenWikiUrl: (String) -> Unit
) {
    if (detail.description.isNotBlank() || detail.summary.isNotBlank()) {
        item(key = "description") {
            LaunchedEffect(Unit) { onNeedIcons() }
            Box(Modifier.padding(horizontal = 16.dp)) {
                DescriptionCard(
                    avatarUrl = detail.avatarUrl,
                    summary = detail.summary,
                    description = detail.description
                )
            }
        }
    }

    if (detail.positionDuty.isNotBlank()) {
        item(key = "position_detail") {
            Box(Modifier.padding(horizontal = 16.dp)) {
                PositionInfoCard(
                    positionName = detail.positionName.ifBlank { detail.role },
                    positionDuty = detail.positionDuty
                )
            }
        }
    }

    // ── 详细属性 ──
    item(key = "attributes") {
        Box(Modifier.padding(horizontal = 16.dp)) {
            AttributesCard(detail = detail, onOpenWikiUrl = onOpenWikiUrl)
        }
    }

    // ── 晶源体数值（独立卡片，局部借用 TacticalSpecTile） ──
    val crystalCombat = detail.crystalDossier?.combatValues.orEmpty()
    if (crystalCombat.isNotEmpty()) {
        item(key = "crystal_stats") {
            Box(Modifier.padding(horizontal = 16.dp)) {
                CrystalStatsCard(values = crystalCombat)
            }
        }
    }
}

@Composable
private fun DescriptionCard(
    avatarUrl: String? = null,
    summary: String,
    description: String
) {
    val strings = LocalResources.current
    Card(
        shape = characterCardShape(),
        colors = characterCardColors(),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(20.dp)) {
            SectionTitle(icon = Icons.Outlined.Person, title = strings.getString(R.string.page_bio))
            Spacer(Modifier.height(12.dp))

            // 头像 + 简介文本
            Row {
                if (avatarUrl != null) {
                    AsyncImage(
                        model = avatarUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(64.dp)
                            .clip(CircleShape)
                    )
                    Spacer(Modifier.width(14.dp))
                }
                Column(Modifier.weight(1f)) {
                    if (summary.isNotBlank()) {
                        Text(
                            summary,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            if (description.isNotBlank()) {
                Spacer(Modifier.height(12.dp))
                Text(
                    description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun PositionInfoCard(
    positionName: String,
    positionDuty: String
) {
    val strings = LocalResources.current
    Card(
        shape = characterCardShape(),
        colors = characterCardColors(),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(20.dp)) {
            SectionTitle(
                icon = Icons.Outlined.Explore,
                title = strings.getString(R.string.page_role)
            )
            Spacer(Modifier.height(12.dp))

            if (positionName.isNotBlank()) {
                Surface(
                    shape = smoothCapsuleShape(),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Outlined.WorkOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(gameName(positionName), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                    }
                }
                Spacer(Modifier.height(10.dp))
            }

            Text(
                positionDuty,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

private data class AttributeField(val label: String, val value: String, val articleUrl: String?)

@Composable
private fun AttributesCard(detail: CharacterDetail, onOpenWikiUrl: (String) -> Unit) {
    val strings = LocalResources.current
    val dossier = detail.crystalDossier
    val region = gameName(detail.activeArea)
    val attributes = buildList<AttributeField> {
        fun field(label: String, value: String?, articleUrl: String? = null) {
            if (!value.isNullOrBlank()) add(AttributeField(label, value, articleUrl))
        }
        field(strings.getString(R.string.page_id), dossier?.id?.let { "#$it" })
        field(strings.getString(R.string.page_gender), detail.gender)
        field(strings.getString(R.string.page_age), detail.age)
        field(strings.getString(R.string.page_height), detail.height)
        field(strings.getString(R.string.page_weight), detail.weight)
        field(strings.getString(R.string.page_birthday), detail.birthday)
        field(strings.getString(R.string.page_zodiac), dossier?.zodiac)
        field(strings.getString(R.string.page_region), region)
        field(strings.getString(R.string.page_cn_voice), detail.cnVoiceActor, dossier?.cnVoiceActorUrl)
        field(strings.getString(R.string.page_jp_voice), detail.jpVoiceActor, dossier?.jpVoiceActorUrl)
    }
    if (attributes.isEmpty()) return

    Card(
        shape = characterCardShape(),
        colors = characterCardColors(),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(20.dp)) {
            SectionTitle(icon = Icons.Outlined.Info, title = strings.getString(R.string.page_info))
            Spacer(Modifier.height(14.dp))
            CharacterAttributeRows(attributes, onOpenWikiUrl)
        }
    }
}

@Composable
private fun CharacterAttributeRows(fields: List<AttributeField>, onOpenWikiUrl: (String) -> Unit) {
    val strings = LocalResources.current
    val valueStyle = MaterialTheme.typography.bodyMedium.tacticalTabular().copy(fontWeight = FontWeight.Medium)
    val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns = if (maxWidth / fontScale >= 240.dp) 2 else 1
        Column {
            fields.chunked(columns).forEachIndexed { index, row ->
                if (index > 0) {
                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 10.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                    )
                }
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    row.forEach { (label, value, articleUrl) ->
                        if (articleUrl == null) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(Modifier.height(3.dp))
                                Text(value, style = valueStyle)
                            }
                        } else {
                            Column(
                                Modifier
                                    .weight(1f)
                                    .clip(smoothCornerShape(10.dp))
                                    .clickable(
                                        role = Role.Button,
                                        onClickLabel = strings.getString(R.string.page_open_article, value)
                                    ) { onOpenWikiUrl(articleUrl) }
                                    .heightIn(min = 48.dp)
                                    .padding(vertical = 4.dp),
                                verticalArrangement = Arrangement.Center
                            ) {
                                Text(
                                    label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(Modifier.height(3.dp))
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        value,
                                        modifier = Modifier.weight(1f, fill = false),
                                        style = valueStyle,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                        }
                    }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun CrystalStatsCard(values: List<CharacterDetailApi.InfoPair>) {
    val strings = LocalResources.current
    val [rules, stats] = values.partition { it.label == "每提升1级" }
    val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    Card(
        shape = characterCardShape(),
        colors = characterCardColors(),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.medium)
        ) {
            SectionTitle(icon = Icons.Outlined.BarChart, title = strings.getString(R.string.page_crystal_stats))
            if (stats.isNotEmpty()) {
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val columns = if (maxWidth / fontScale >= 240.dp) 2 else 1
                    Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.itemGap)) {
                        stats.chunked(columns).forEach { row ->
                            Row(
                                Modifier.fillMaxWidth().height(IntrinsicSize.Max),
                                horizontalArrangement = Arrangement.spacedBy(AppSpacing.itemGap)
                            ) {
                                row.forEach { stat ->
                                    TacticalSpecTile(
                                        label = stat.label,
                                        value = stat.value,
                                        modifier = Modifier.weight(1f).fillMaxHeight()
                                    )
                                }
                                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                    }
                }
            }
            rules.forEach { rule ->
                Surface(
                    shape = smoothCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.TrendingUp,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                rule.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                rule.value,
                                style = MaterialTheme.typography.bodyMedium.tacticalTabular(),
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
            }
        }
    }
}
