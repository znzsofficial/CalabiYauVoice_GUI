package com.nekolaska.calabiyau.feature.character.detail

import androidx.compose.animation.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.core.i18n.gameName
import com.nekolaska.calabiyau.core.ui.AppShapes
import com.nekolaska.calabiyau.core.ui.SectionTitle
import com.nekolaska.calabiyau.core.ui.smoothCornerShape
import com.nekolaska.calabiyau.core.ui.tacticalTabular

@Composable
internal fun AugmentationNetworkCard(modes: List<CharacterDetailApi.AugmentationMode>) {
    val strings = LocalResources.current
    var selectedMode by rememberSaveable(modes) { mutableStateOf(modes.firstOrNull()?.mode.orEmpty()) }
    val selected = modes.firstOrNull { it.mode == selectedMode } ?: modes.first()
    val groupedEntries = selected.entries.groupBy { it.group }
    var expandedGroup by rememberSaveable(selected.mode) { mutableStateOf(groupedEntries.keys.firstOrNull().orEmpty()) }

    Card(
        shape = characterCardShape(),
        colors = characterCardColors(),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            SectionTitle(
                icon = Icons.Outlined.Tune,
                title = strings.getString(R.string.page_network)
            )

            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(modes, key = { it.mode }) { mode ->
                    FilterChip(
                        selected = mode.mode == selected.mode,
                        onClick = { selectedMode = mode.mode },
                        shape = AppShapes.capsule,
                        label = { Text(gameName(mode.mode)) }
                    )
                }
            }

            groupedEntries.forEach { [group, entries] ->
                AugmentationGroup(
                    group = group,
                    entries = entries,
                    expanded = expandedGroup == group,
                    onToggle = { expandedGroup = if (expandedGroup == group) "" else group }
                )
            }
        }
    }
}

@Composable
private fun AugmentationGroup(
    group: String,
    entries: List<CharacterDetailApi.AugmentationEntry>,
    expanded: Boolean,
    onToggle: () -> Unit
) {
    Surface(
        shape = smoothCornerShape(16.dp),
        color = if (expanded) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.24f)
        else MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(smoothCornerShape(16.dp))
                .clickable(onClick = onToggle)
                .animateContentSize()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.Top
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        gameName(group),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (!expanded) {
                        Text(
                            augmentationPreview(entries),
                            style = MaterialTheme.typography.bodySmall.tacticalTabular(),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Icon(
                    if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }

            if (expanded) {
                entries.forEachIndexed { index, entry ->
                    if (index > 0) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            entry.option,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            entry.value,
                            style = MaterialTheme.typography.bodySmall.tacticalTabular(),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

private fun augmentationPreview(entries: List<CharacterDetailApi.AugmentationEntry>): String {
    return entries.joinToString(" / ") { entry ->
        val firstLine = entry.value.lineSequence().firstOrNull().orEmpty()
        "${entry.option}: $firstLine"
    }
}
