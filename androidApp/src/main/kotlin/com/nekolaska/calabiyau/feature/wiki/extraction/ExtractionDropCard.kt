package com.nekolaska.calabiyau.feature.wiki.extraction

import androidx.compose.ui.platform.LocalResources
import com.nekolaska.calabiyau.R
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountTree
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nekolaska.calabiyau.core.ui.TacticalBadge
import com.nekolaska.calabiyau.core.ui.TacticalCard
import com.nekolaska.calabiyau.core.ui.TacticalFramedIcon
import com.nekolaska.calabiyau.core.ui.TacticalStyle
import com.nekolaska.calabiyau.core.ui.tacticalTabular
import com.nekolaska.calabiyau.feature.wiki.extraction.model.*

@Composable
internal fun ExtractionDropCard(
    modifier: Modifier = Modifier, entry: ExtractionEntry, query: String = "",
    isContainer: Boolean = false, sharedPool: ExtractionEntry? = null,
    artwork: DropArtworkIndex = DropArtworkIndex.Empty, supportingLabel: String? = null,
    identityLabel: String? = null, onClick: () -> Unit
) {
    val texts = LocalResources.current
    val colors = MaterialTheme.colorScheme
    val groups = sharedPool?.dropPoolGroups ?: entry.dropPoolGroups
    val evidence = remember(entry, query, groups) { extractionDropMatchEvidence(entry, query, groups) }
    val previewItem = remember(groups, evidence, artwork, query) {
        dropPreviewArtwork(query, evidence, groups, artwork)
    }
    val poolSummary = texts.dropCandidateSummary(entry, isContainer, sharedPool)
    val isZero = entry.dropCountState == DropCountState.ZERO
    TacticalCard(
        onClick = onClick,
        modifier = modifier.semantics {
            role = Role.Button
            this.onClick(label = texts.getString(R.string.combat_view_source_details), action = null)
        },
        compact = true,
        highlighted = isZero,
        border = TacticalStyle.cardBorder(highlighted = isZero, accentColor = colors.error)
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ExtractionDropSourceIconBox(entry)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    val titleParts = entry.name.dropLabelParts()
                    if (titleParts.size > 1) {
                        Text(titleParts.dropLast(1).joinToString(" ") { texts.extractionLabel(it) }, style = MaterialTheme.typography.labelMedium.tacticalTabular(),
                            color = colors.primary)
                    }
                    Text(
                        texts.dropHeading(entry, titleParts),
                        style = MaterialTheme.typography.titleMedium.tacticalTabular(),
                        fontWeight = FontWeight.SemiBold,
                        color = if (evidence?.isNameMatch == true) colors.primary else colors.onSurface
                    )
                    val metadata = (listOfNotNull(identityLabel, supportingLabel, poolSummary, entry.category) + entry.tags)
                        .flatMap { it.dropLabelParts() }.filterNot { it in titleParts }.distinct()
                    if (metadata.isNotEmpty()) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            metadata.forEach { label ->
                                Text(texts.extractionLabel(label), style = MaterialTheme.typography.bodySmall.tacticalTabular(),
                                    color = colors.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
                Icon(
                    Icons.Outlined.ChevronRight,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = colors.onSurfaceVariant
                )
            }
            if (isZero || (isContainer && entry.dropCountState == DropCountState.UNKNOWN)) DropCountStatus(entry)
            val preview = when {
                evidence != null -> evidence.displayCaption(texts, previewItem?.first)
                previewItem != null -> texts.getString(R.string.combat_possible_item, previewItem.first.name, texts.extractionLabel(previewItem.first.qualityLabel))
                !isContainer -> entry.fields.firstOrNull {
                    it.label in setOf("候选池", "阈值", "必掉物", "掉落材料（按权重抽）", "掉落材料（按概率抽）", "掉落件数")
                }?.let { texts.getString(R.string.extraction_field, texts.extractionLabel(it.label), texts.extractionFieldValue(it.label, it.value)) }
                else -> null
            }
            if (preview != null) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = TacticalStyle.badgeShape,
                    color = colors.surfaceContainerHigh.copy(alpha = 0.55f),
                    border = BorderStroke(
                        1.dp,
                        if (evidence != null) colors.primary.copy(alpha = 0.28f)
                        else colors.outlineVariant.copy(alpha = 0.35f)
                    )
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        previewItem?.let { [item, url] ->
                            ExtractionDropThumbnail(item.qualityCode ?: -1, url, Modifier.size(36.dp))
                        }
                        Text(
                            preview,
                            style = MaterialTheme.typography.bodySmall.tacticalTabular(),
                            color = if (evidence != null) colors.primary else colors.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun DropCountStatus(entry: ExtractionEntry) {
    val texts = LocalResources.current
    val colors = MaterialTheme.colorScheme
    val zero = entry.dropCountState == DropCountState.ZERO
    val unknown = entry.dropCountState == DropCountState.UNKNOWN
    val label = when (entry.dropCountState) {
        DropCountState.ZERO -> texts.getString(R.string.combat_zero_drops)
        DropCountState.UNKNOWN -> texts.getString(R.string.combat_unknown_drop_count)
        DropCountState.POSITIVE -> entry.fields.firstOrNull { it.label == "件数概率" }?.let { texts.getString(R.string.combat_count_probabilities, texts.extractionFieldValue(it.label, it.value)) } ?: return
    }
    TacticalBadge(
        text = label,
        tabular = true,
        containerColor = when {
            zero -> colors.errorContainer
            unknown -> colors.secondaryContainer
            else -> colors.surfaceContainerHigh
        },
        contentColor = when {
            zero -> colors.onErrorContainer
            unknown -> colors.onSecondaryContainer
            else -> colors.onSurfaceVariant
        },
        borderColor = when {
            zero -> colors.error.copy(alpha = 0.30f)
            unknown -> colors.outlineVariant.copy(alpha = 0.45f)
            else -> colors.outlineVariant.copy(alpha = 0.40f)
        }
    )
}

internal fun duplicateDropSourceNames(entries: List<ExtractionEntry>): Set<String> =
    entries.filter { it.containerId != null }.groupingBy { it.name }.eachCount().filterValues { it > 1 }.keys

/** Two same-name containers can have different pools. Show only an explicitly published ID. */
internal fun android.content.res.Resources.dropSourceIdentity(entry: ExtractionEntry, duplicateNames: Set<String>): String? =
    entry.containerId?.takeIf { entry.name in duplicateNames }?.substringAfterLast(':')?.let { getString(R.string.extraction_identity, it) }

/** An explicitly empty pool and an unpublished table row are different player-facing states. */
internal fun dropCandidateCount(entry: ExtractionEntry, isContainer: Boolean, sharedPool: ExtractionEntry? = null): Int? {
    val groups = sharedPool?.dropPoolGroups ?: entry.dropPoolGroups
    return when {
        isContainer && entry.containerId == null -> null
        groups.isNotEmpty() || isContainer || sharedPool != null -> groups.sumOf { it.items.size }
        else -> null
    }
}

internal fun android.content.res.Resources.dropCandidateSummary(
    entry: ExtractionEntry, isContainer: Boolean, sharedPool: ExtractionEntry? = null
): String? = dropCandidateCount(entry, isContainer, sharedPool)?.let { getString(R.string.combat_possible_items_alt, it) }
    ?: if (isContainer) getString(R.string.combat_possible_items_unpublished) else null

/** A source's semantic type is reliable; an item in its pool is not a portrait of that source. */
@Composable
internal fun ExtractionDropSourceIconBox(entry: ExtractionEntry, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val isZero = entry.dropCountState == DropCountState.ZERO
    TacticalFramedIcon(
        icon = dropSourceIcon(entry),
        modifier = modifier,
        size = 40.dp,
        iconSize = 20.dp,
        containerColor = if (isZero) colors.errorContainer else colors.surfaceContainerHigh,
        borderColor = if (isZero) colors.error.copy(alpha = 0.35f) else colors.outlineVariant.copy(alpha = 0.55f),
        iconTint = if (isZero) colors.onErrorContainer else colors.primary
    )
}

@Composable
internal fun ExtractionDropSourceIcon(
    entry: ExtractionEntry,
    tint: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.primary
) {
    Icon(
        dropSourceIcon(entry),
        contentDescription = null,
        modifier = Modifier.size(20.dp),
        tint = tint
    )
}

private fun dropSourceIcon(entry: ExtractionEntry) = when (entry.type) {
    ExtractionEntryType.DROP_STAGE -> Icons.Outlined.AccountTree
    ExtractionEntryType.DROP_POOL -> Icons.Outlined.Inventory2
    else -> Icons.Outlined.LocationOn
}

// Only separate fields in Wiki drop labels. Names containing an unspaced middle dot stay intact.
internal fun String.dropLabelParts(): List<String> = split(" · ").filter { it.isNotBlank() }
