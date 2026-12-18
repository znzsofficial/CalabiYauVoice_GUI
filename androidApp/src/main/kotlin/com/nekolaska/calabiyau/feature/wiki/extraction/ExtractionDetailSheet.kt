package com.nekolaska.calabiyau.feature.wiki.extraction

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.core.ui.LoadState
import com.nekolaska.calabiyau.core.ui.OfflineBanner
import com.nekolaska.calabiyau.core.ui.TacticalBadge
import com.nekolaska.calabiyau.core.ui.TacticalCard
import com.nekolaska.calabiyau.core.ui.TacticalSectionHeader
import com.nekolaska.calabiyau.core.ui.TacticalStyle
import com.nekolaska.calabiyau.core.ui.WikiListGroupError
import com.nekolaska.calabiyau.core.ui.isWikiListPending
import com.nekolaska.calabiyau.core.ui.tacticalTabular
import com.nekolaska.calabiyau.core.ui.wikiDiagnostic
import com.nekolaska.calabiyau.feature.wiki.extraction.model.*
import com.nekolaska.calabiyau.feature.wiki.extraction.parser.qualityCode

private val imageQualityPrefix = Regex("""^Q(\d+)\b""")

@Composable
internal fun ExtractionDetailSheet(
    entry: ExtractionEntry, query: String, resource: LoadState<List<ExtractionEntry>>,
    onViewCompletePool: (() -> Unit)? = null,
    onFindItem: (ExtractionDropItem) -> Unit,
    containerDetails: Boolean = false,
    initialPoolQuality: String? = null,
    artwork: DropArtworkIndex = DropArtworkIndex.Empty,
    dismissLabel: String = stringResource(R.string.go_back),
    onViewSourceNotes: (() -> Unit)? = null,
    sharedSourceList: Boolean = false,
    evidenceGroups: List<ExtractionDropPoolGroup> = entry.dropPoolGroups,
    difficulty: DropDifficulty,
    onViewTableOriginal: (() -> Unit)? = null,
    onRefresh: () -> Unit,
    onDismiss: () -> Unit
) {
    val texts = LocalResources.current
    val colors = MaterialTheme.colorScheme
    val subject = if (containerDetails) texts.getString(R.string.combat_container_drops) else when (entry.type) {
        ExtractionEntryType.DROP_SOURCE -> texts.getString(R.string.combat_source_notes)
        ExtractionEntryType.DROP_STAGE -> texts.getString(R.string.combat_boss_stages)
        ExtractionEntryType.DROP_POOL -> texts.getString(R.string.combat_drop_pools)
        ExtractionEntryType.ITEM -> texts.getString(R.string.combat_drop_catalog)
    }
    val pending = resource.isWikiListPending
    val offlineAgeMs = resource.offlineAge
    val refreshError = resource.settledError
    val pool = rememberPoolSelection(entry, query, initialPoolQuality,
        authoritative = !pending && !resource.isOffline && refreshError == null)
    var referenceExpanded by rememberSaveable(entry.id) { mutableStateOf(false) }
    val readingDescription = remember(entry.description, entry.sectionIntroduction) {
        listOf(entry.description, entry.sectionIntroduction).filter { it.isNotBlank() }.joinToString("\n")
    }
    // These entries are the reference itself, not extra rules behind an item list.
    // Legacy pool text also remains readable when it has no structured item groups.
    val referenceIsMainContent = entry.type == ExtractionEntryType.DROP_STAGE ||
        (entry.isDropPool && !containerDetails && entry.dropPoolGroups.isEmpty())
    val fields = remember(entry) {
        if (entry.dropPoolGroups.isNotEmpty()) entry.fields.filterNot { it.label == "掉落池条目（完整）" } else entry.fields
    }
    val countRule = if (containerDetails && entry.dropCountState != DropCountState.ZERO) fields.firstOrNull { it.label == "件数概率" } else null
    val [summaryFields, referenceFields] = remember(entry.type, fields) {
        fields.partition { entry.type == ExtractionEntryType.DROP_SOURCE && it.label in sourceSummaryLabels }
    }
    val otherFields = referenceFields.filterNot { it == countRule }
    val visibleContainerId = entry.containerId.takeIf { difficulty.isLegacy }
    val evidence = remember(entry, query, evidenceGroups) { extractionDropMatchEvidence(entry, query, evidenceGroups) }
    val totalItems = entry.dropPoolGroups.sumOf { it.items.size }
    val referenceRotation by animateFloatAsState(
        if (referenceExpanded) 180f else 0f,
        animationSpec = tween(DropMotion.reveal),
        label = "drop-reference-arrow"
    )
    val headerCode = entry.quality ?: qualityCode(entry.qualityLabel)
    val headerAccent = when {
        qualityVisualSlot(headerCode, entry.qualityLabel) != null ->
            catalogQualityMark(headerCode, colors.surfaceContainerLow, label = entry.qualityLabel)
        entry.dropCountState == DropCountState.ZERO -> colors.error
        else -> colors.primary
    }
    val tableOriginal = onViewTableOriginal.takeIf { entry.type == ExtractionEntryType.DROP_SOURCE && onViewCompletePool == null }

    ExtractionFixedSheet(onDismiss, footer = {
        ExtractionSheetFooter(dismissLabel, onDismiss,
            secondary = if (tableOriginal != null) ({ ExtractionOriginalButton(tableOriginal, label = texts.getString(R.string.combat_wiki_drop_table)) }) else null)
    }) {
        item(key = "title", contentType = "title") {
            val titleParts = entry.name.dropLabelParts()
            ExtractionDetailHeader(texts.dropHeading(entry, titleParts), headerAccent) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    val labels = (titleParts.dropLast(1) + listOf(difficulty.label, entry.category, entry.qualityLabel) + entry.tags)
                        .flatMap { it.dropLabelParts() }.distinct()
                    labels.forEach { label ->
                        val dot = if (label == entry.qualityLabel) {
                            catalogQualityMark(headerCode, colors.surfaceContainerHigh, label = entry.qualityLabel)
                        } else null
                        TacticalBadge(texts.extractionLabel(label), tabular = true, dotColor = dot)
                    }
                }
                evidence?.displayCaption(texts)?.let { caption ->
                    Surface(
                        shape = TacticalStyle.badgeShape,
                        color = colors.primaryContainer,
                        contentColor = colors.onPrimaryContainer
                    ) {
                        Text(caption, Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 7.dp),
                            style = MaterialTheme.typography.bodySmall.tacticalTabular())
                    }
                }
            }
        }
        if ((!difficulty.isLegacy && refreshError == null) || onViewSourceNotes != null) item(key = "detail-actions") {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (onViewSourceNotes != null) {
                    FilledTonalButton(onClick = onViewSourceNotes, modifier = Modifier.heightIn(min = 48.dp), shape = TacticalStyle.tileShape) {
                        Text(texts.getString(R.string.combat_source_notes))
                    }
                }
                if (!difficulty.isLegacy && refreshError == null) OutlinedButton(
                    onClick = onRefresh,
                    enabled = !pending,
                    modifier = Modifier.heightIn(min = 48.dp),
                    shape = TacticalStyle.tileShape,
                    border = TacticalStyle.cardBorder()
                ) {
                    Text(if (pending) texts.getString(R.string.combat_refreshing) else texts.getString(R.string.combat_refresh, subject), color = if (pending) LocalContentColor.current else colors.onSurface)
                }
            }
        }
        if (entry.dropCountState == DropCountState.ZERO) item(key = "zero-warning") {
            TacticalCard(compact = true) {
                Row(
                    Modifier.fillMaxWidth().padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(
                        Icons.Outlined.ErrorOutline,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = colors.error
                    )
                    Text(
                        texts.getString(R.string.combat_this_source_always_drops_zero_items),
                        style = MaterialTheme.typography.bodySmall.tacticalTabular()
                    )
                }
            }
        }
        if (offlineAgeMs != null || refreshError != null || countRule != null || (containerDetails &&
                (entry.dropCountState == DropCountState.UNKNOWN || totalItems == 0))) item(key = "pool-status", contentType = "pool-status") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                offlineAgeMs?.let { OfflineBanner(ageMs = it) }
                refreshError?.let { error ->
                    val title = texts.getString(R.string.extraction_field, subject, texts.extractionRefreshError(error.kind))
                    if (difficulty.isLegacy) {
                        Text(
                            title,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant
                        )
                    } else {
                        WikiListGroupError(
                            message = error.wikiDiagnostic(texts),
                            loading = false,
                            title = title,
                            modifier = Modifier,
                            retryLabel = texts.getString(R.string.combat_retry, subject),
                            onRetry = { if (resource.error === error) onRefresh() }
                        )
                    }
                }
                if (countRule != null && entry.dropCountState == DropCountState.POSITIVE) ExtractionDetailInfoCard(listOf(countRule))
                if (containerDetails && entry.dropCountState == DropCountState.UNKNOWN) {
                    TacticalCard(compact = true) {
                        Row(
                            Modifier.fillMaxWidth().padding(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Icon(Icons.Outlined.Info, null, Modifier.size(16.dp), tint = colors.onSurfaceVariant)
                            val reportedCount = countRule?.value
                            Text(
                                when (reportedCount) {
                                    "暂不可用" -> texts.getString(R.string.combat_drop_count_probabilities_unavailable)
                                    null, "", "—" -> texts.getString(R.string.combat_unknown_drop_count)
                                    else -> texts.getString(R.string.combat_unknown_drop_count_ncount_probabilities, texts.extractionFieldValue("件数概率", reportedCount))
                                },
                                style = MaterialTheme.typography.bodySmall.tacticalTabular(),
                                color = colors.onSurfaceVariant
                            )
                        }
                    }
                }
                if (containerDetails && totalItems == 0) {
                    TacticalCard(compact = true) {
                        Text(
                            if (entry.containerId == null) texts.getString(R.string.combat_possible_items_unpublished) else texts.getString(R.string.combat_no_possible_items_in_the_published_pool),
                            Modifier.fillMaxWidth().padding(12.dp),
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }
        }
        if (entry.type == ExtractionEntryType.DROP_SOURCE) {
            item(key = "source-summary", contentType = "source-summary") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (onViewCompletePool != null) {
                        FilledTonalButton(
                            onClick = onViewCompletePool,
                            modifier = Modifier.fillMaxWidth(),
                            shape = TacticalStyle.tileShape
                        ) {
                            Icon(Icons.Outlined.Inventory2, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(if (entry.containerId == null) texts.getString(R.string.combat_view_shared_pool) else texts.getString(R.string.combat_view_full_pool))
                        }
                    } else if (tableOriginal == null && entry.containerId == null) {
                        Text(texts.getString(R.string.combat_no_pool_linked), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                    }
                    if (entry.dropImages.isNotEmpty() || summaryFields.isNotEmpty()) {
                        TacticalSectionHeader(texts.getString(R.string.combat_drop_overview))
                    }
                }
            }
            items(entry.dropImages.size, key = { "source-image-$it" }, contentType = { "pool-item" }) { index ->
                val image = entry.dropImages[index]
                // The image is explicitly attached to this named item, not to the container.
                // An unqualified image must not create a name-only reverse-lookup identity.
                ExtractionDetailItemRow(
                    name = image.name,
                    qualityLabel = image.qualityLabel.orEmpty(),
                    qualityCode = image.qualityLabel?.let { imageQualityPrefix.find(it)?.groupValues?.get(1)?.toIntOrNull() } ?: -1,
                    imageUrl = image.imageUrl,
                    onClick = null
                )
            }
            items(summaryFields.size, key = { "source-summary-field-$it" }, contentType = { "field" }) { index ->
                val field = summaryFields[index]
                if (field.value.isNotBlank()) ExtractionDetailInfoCard(listOf(field))
            }
        }
        dropPoolItems(entry, pool, sharedSourceList, difficulty, artwork, onFindItem)
        if (!referenceIsMainContent) {
            val hasReference = otherFields.isNotEmpty() || readingDescription.isNotBlank() || containerDetails || visibleContainerId != null
            if (hasReference) item(key = "reference-toggle", contentType = "reference-toggle") {
                TacticalCard(
                    onClick = { referenceExpanded = !referenceExpanded },
                    modifier = Modifier.dropItemMotion(this).fillMaxWidth(),
                    compact = true
                ) {
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            texts.getString(R.string.combat_drop_rules_and_notes),
                            Modifier.weight(1f),
                            style = MaterialTheme.typography.labelLarge,
                            color = colors.onSurface,
                            fontWeight = FontWeight.SemiBold
                        )
                        Icon(
                            Icons.Outlined.ExpandMore,
                            modifier = Modifier.rotate(referenceRotation),
                            contentDescription = if (referenceExpanded) texts.getString(R.string.page_collapse) else texts.getString(R.string.combat_expand),
                            tint = colors.onSurfaceVariant
                        )
                    }
                }
            }
            if (referenceExpanded) {
                if (visibleContainerId != null) item(key = "container-id", contentType = "field") {
                    TacticalCard(Modifier.dropItemMotion(this), compact = true) {
                        ExtractionDetailField(texts.getString(R.string.combat_container_id), visibleContainerId, Modifier.fillMaxWidth().padding(12.dp))
                    }
                }
                if (containerDetails) item(key = "pool-rules", contentType = "description") {
                    TacticalCard(Modifier.dropItemMotion(this), compact = true) {
                        Text(
                            texts.getString(R.string.extraction_rate_scope),
                            modifier = Modifier.padding(12.dp),
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant
                        )
                    }
                }
                if (readingDescription.isNotBlank()) item(key = "description", contentType = "description") {
                    TacticalCard(Modifier.dropItemMotion(this), compact = true) {
                        Text(readingDescription, Modifier.padding(12.dp), style = MaterialTheme.typography.bodyMedium.tacticalTabular())
                    }
                }
                items(otherFields.size, key = { "field-$it" }, contentType = { "field" }) { index ->
                    val field = otherFields[index]
                    if (field.value.isNotBlank()) {
                        TacticalCard(Modifier.dropItemMotion(this), compact = true) {
                            ExtractionDetailField(field.label, field.value, Modifier.fillMaxWidth().padding(12.dp))
                        }
                    }
                }
            }
        } else {
            if (readingDescription.isNotBlank()) item(key = "description", contentType = "description") {
                TacticalCard(compact = true) {
                    Text(readingDescription, Modifier.fillMaxWidth().padding(12.dp), style = MaterialTheme.typography.bodyMedium.tacticalTabular())
                }
            }
            items(fields.size, key = { "field-$it" }, contentType = { "field" }) { index ->
                val field = fields[index]
                if (field.value.isNotBlank()) ExtractionDetailInfoCard(listOf(field))
            }
        }
    }
}

private val sourceSummaryLabels = setOf(
    "必掉物", "掉落材料（按权重抽）", "掉落材料（按概率抽）", "掉落物品",
    "限定池", "掉落池构成", "掉落池内最高权重", "抽中率最高", "掉落件数"
)
