package com.nekolaska.calabiyau.feature.character.detail

import androidx.compose.animation.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.core.i18n.gameName
import com.nekolaska.calabiyau.core.ui.AppShapes
import com.nekolaska.calabiyau.core.ui.SectionTitle
import com.nekolaska.calabiyau.core.ui.smoothCornerShape
import com.nekolaska.calabiyau.core.ui.tacticalTabular
import com.nekolaska.calabiyau.feature.character.detail.CharacterDetailApi.SkillInfo

internal val SkillInfo.readingKey: String get() = "$slot:$name"

internal data class SkillStart(val firstItem: Int, val expanded: List<String>)

internal fun skillStart(skills: List<SkillInfo>, initialSkill: String?, hasQuote: Boolean): SkillStart {
    val index = skills.indexOfFirst { it.readingKey == initialSkill }
    if (index < 0) return SkillStart(0, emptyList())
    // Header and section heading always precede the cards; the quote is optional.
    return SkillStart(index + if (hasQuote) 3 else 2, listOf(skills[index].readingKey))
}

internal fun List<String>.toggleSkill(key: String): List<String> = if (key in this) this - key else this + key

internal fun LazyListScope.characterSkills(
    skills: List<SkillInfo>,
    expandedSkills: List<String>,
    onToggle: (String) -> Unit,
    onNeedIcons: () -> Unit,
    onOpenVideoError: () -> Unit
) {
    if (skills.isEmpty()) return
    item(key = "skills_heading", contentType = "section-heading") {
        Box(Modifier.padding(horizontal = 20.dp, vertical = 4.dp)) {
            SectionTitle(icon = Icons.Outlined.AutoAwesome, title = LocalResources.current.getString(R.string.page_skills))
        }
    }
    items(skills, key = { "skill:${it.readingKey}" }, contentType = { "skill" }) { skill ->
        LaunchedEffect(Unit) { onNeedIcons() }
        Card(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            shape = characterCardShape(),
            colors = characterCardColors()
        ) {
            Box(Modifier.padding(horizontal = 18.dp, vertical = 16.dp)) {
                SkillItem(
                    skill = skill,
                    expanded = skill.readingKey in expandedSkills,
                    onToggle = { onToggle(skill.readingKey) },
                    onOpenVideoError = onOpenVideoError
                )
            }
        }
    }
}

@Composable
private fun SkillItem(
    skill: SkillInfo,
    expanded: Boolean,
    onToggle: () -> Unit,
    onOpenVideoError: () -> Unit
) {
    val strings = LocalResources.current
    val uriHandler = LocalUriHandler.current

    Column {
        // 技能标题行
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .clip(smoothCornerShape(12.dp))
                .semantics { stateDescription = if (expanded) strings.getString(R.string.page_expanded) else strings.getString(R.string.page_collapsed) }
                .clickable(onClick = onToggle)
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // 技能图标（有图片则显示图片，否则显示槽位字母）
            if (skill.iconUrl != null) {
                AsyncImage(
                    model = skill.iconUrl,
                    contentDescription = null,
                    modifier = Modifier
                        .size(44.dp)
                        .clip(smoothCornerShape(12.dp)),
                    contentScale = ContentScale.Crop
                )
            } else {
                Surface(
                    shape = smoothCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.size(44.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            skill.slot,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        skill.slot,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.align(Alignment.CenterVertically)
                    )
                    if (!expanded && skill.valueGroups.isNotEmpty()) {
                        SkillHintTag(strings.getString(R.string.page_has_stats))
                    }
                    if (!expanded && skill.videoUrl != null) {
                        SkillHintTag(strings.getString(R.string.page_has_video))
                    }
                }
                Text(gameName(skill.name), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            }
            Icon(
                if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
        }

        // 技能描述（可展开）
        AnimatedVisibility(
            visible = expanded,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically()
        ) {
            Column(
                modifier = Modifier.padding(top = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    skill.description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (skill.videoUrl != null) {
                    FilledTonalButton(
                        onClick = {
                            runCatching { uriHandler.openUri(skill.videoUrl) }
                                .onFailure { onOpenVideoError() }
                        },
                        shape = smoothCornerShape(14.dp)
                    ) {
                        Icon(Icons.Outlined.PlayCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(strings.getString(R.string.page_video))
                    }
                }
                if (skill.valueGroups.isNotEmpty()) {
                    SkillValuesSection(groups = skill.valueGroups)
                }
            }
        }

        // 折叠时显示预览
        if (!expanded) {
            Text(
                skill.description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 8.dp)
            )
        }
    }
}

@Composable
private fun SkillHintTag(label: String) {
    Surface(
        shape = AppShapes.capsule,
        color = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
        )
    }
}

@Composable
private fun SkillValuesSection(groups: List<CharacterDetailApi.SkillValueGroup>) {
    val strings = LocalResources.current
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            strings.getString(R.string.page_skill_stats),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary
        )
        groups.forEach { group ->
            Surface(
                shape = smoothCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        gameName(group.mode),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    BoxWithConstraints(Modifier.fillMaxWidth()) {
                        val stackValues = maxWidth / LocalDensity.current.fontScale.coerceAtLeast(1f) < 240.dp
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            group.values.forEach { item ->
                                if (stackValues) {
                                    Column(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Text(
                                            item.label,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            item.value,
                                            style = MaterialTheme.typography.bodySmall.tacticalTabular(),
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                } else {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        verticalAlignment = Alignment.Top
                                    ) {
                                        Text(
                                            item.label,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.widthIn(min = 84.dp, max = 132.dp)
                                        )
                                        Text(
                                            item.value,
                                            style = MaterialTheme.typography.bodySmall.tacticalTabular(),
                                            color = MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
