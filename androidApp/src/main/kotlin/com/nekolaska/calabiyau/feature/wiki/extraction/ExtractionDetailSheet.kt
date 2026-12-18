package com.nekolaska.calabiyau.feature.wiki.extraction

import com.nekolaska.calabiyau.core.ui.wikiDiagnostic
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import com.nekolaska.calabiyau.R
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
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nekolaska.calabiyau.core.ui.ImagePreviewDialog
import com.nekolaska.calabiyau.core.ui.LoadState
import com.nekolaska.calabiyau.core.ui.OfflineBanner
import com.nekolaska.calabiyau.core.ui.SearchBar
import com.nekolaska.calabiyau.core.ui.TacticalBadge
import com.nekolaska.calabiyau.core.ui.TacticalCard
import com.nekolaska.calabiyau.core.ui.TacticalEmptyResults
import com.nekolaska.calabiyau.core.ui.TacticalFilterChip
import com.nekolaska.calabiyau.core.ui.TacticalSectionHeader
import com.nekolaska.calabiyau.core.ui.TacticalStyle
import com.nekolaska.calabiyau.core.ui.WikiListGroupError
import com.nekolaska.calabiyau.core.ui.WikiSheetFrame

import com.nekolaska.calabiyau.core.ui.tacticalTabular
import com.nekolaska.calabiyau.feature.wiki.extraction.model.*
import com.nekolaska.calabiyau.feature.wiki.extraction.parser.qualityCode

@Composable
internal fun ExtractionItemDetailSheet(
    entry: ExtractionEntry,
    kind: ExtractionCatalogKind,
    onOpenOriginal: () -> Unit,
    onDismiss: () -> Unit
) {
    var preview by rememberSaveable(entry.id) { mutableStateOf(false) }
    val image = entry.imageUrl?.takeIf { it.isNotBlank() }
    WikiSheetFrame(onDismiss) {
        ExtractionItemDetailPanel(entry, kind, onOpenOriginal, onDismiss, onPreview = { preview = true })
    }
    if (preview && image != null) ImagePreviewDialog(model = image, contentDescription = entry.name, onDismiss = { preview = false })
}

@Composable
internal fun ExtractionItemDetailPanel(
    entry: ExtractionEntry,
    kind: ExtractionCatalogKind,
    onOpenOriginal: () -> Unit,
    onDismiss: () -> Unit,
    onPreview: () -> Unit
) {
    val texts = LocalResources.current
    val image = entry.imageUrl?.takeIf { it.isNotBlank() }
    var imageReady by remember(image) { mutableStateOf(false) }
    val isAttachment = kind == ExtractionCatalogKind.ATTACHMENTS
    val colors = MaterialTheme.colorScheme
    val fields = remember(entry.fields) { entry.fields.filter { it.value.isNotBlank() }.distinct() }
    val [metrics, prose] = remember(fields) {
        val [values, descriptions] = fields.partition { it.label in itemMetricLabels }
        val price = if (values.none { it.label == "价值" }) listOf(ExtractionField("价值", "未公布")) else emptyList()
        (price + values) to descriptions
    }
    val [effects, other] = remember(prose) { prose.partition { it.label in itemEffectLabels } }
    val descriptionField = remember(entry.description, fields) {
        entry.description.takeIf { it.isNotBlank() && fields.none { f -> f.value == it } }
            ?.let { ExtractionField("描述", it) }
    }
    val primaryProse = remember(effects, descriptionField) { effects + listOfNotNull(descriptionField) }
    val tags = remember(entry.tags, entry.materialTags, entry.category, entry.qualityLabel) {
        entry.tags.distinct().filter { it.isNotBlank() && it != entry.category && it != entry.qualityLabel && it !in entry.materialTags }
    }
    val secondaryProse = remember(other, tags, entry.materialTags) {
        other + listOfNotNull(
            entry.materialTags.takeIf { it.isNotEmpty() }?.let { ExtractionField("材料标签", it.joinToString("、")) },
            tags.takeIf { it.isNotEmpty() }?.let { ExtractionField("标签", it.joinToString("、")) }
        )
    }
    ExtractionSheetBody(footer = {
        ExtractionSheetFooter(texts.getString(R.string.core_ui_close), onDismiss) { ExtractionOriginalButton(onOpenOriginal) }
    }) {
        item("title") {
            ExtractionDetailHeader(
                title = entry.name,
                accent = catalogQualityMark(entry.quality, colors.surfaceContainerLow),
                artwork = if (image == null) null else { modifier ->
                    ExtractionArtworkFrame(modifier, previewLabel = texts.getString(R.string.combat_view_original_image_of, entry.name), onPreview = onPreview.takeIf { imageReady }) {
                        ExtractionCatalogArtwork(entry, Modifier.fillMaxSize().padding(6.dp), onReady = { imageReady = it })
                    }
                }
            ) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (entry.qualityLabel.isNotBlank()) ExtractionCatalogQualityBadge(entry.qualityLabel, entry.quality)
                    if (entry.category.isNotBlank()) TacticalBadge(if (isAttachment) texts.getString(R.string.combat_slot, texts.extractionLabel(entry.category)) else texts.extractionLabel(entry.category), tabular = true)
                }
            }
        }
        if (!isAttachment) item("metrics") { ExtractionSpecGrid(metrics) }
        if (primaryProse.isNotEmpty()) item("primary-prose") { ExtractionDetailInfoCard(primaryProse) }
        if (isAttachment) item("metrics") { ExtractionSpecGrid(metrics) }
        if (secondaryProse.isNotEmpty()) item("secondary-prose") { ExtractionDetailInfoCard(secondaryProse) }
    }
}

private val itemMetricLabels = setOf("价值", "占格", "重量", "售价", "搜刮耗时", "叠加上限")
private val itemEffectLabels = setOf("实际效果", "适用", "使用效果")
private val imageQualityPrefix = Regex("""^Q(\d+)\b""")

@Composable
internal fun ExtractionDetailInfoCard(fields: List<ExtractionField>) {
    TacticalCard(compact = true) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            fields.forEachIndexed { index, field ->
                if (index > 0) HorizontalDivider(color = TacticalStyle.dividerColor())
                ExtractionDetailField(label = field.label, value = field.value)
            }
        }
    }
}

@Composable
internal fun ExtractionDetailSheet(
    entry: ExtractionEntry, query: String, resource: LoadState<List<ExtractionEntry>>,
    onViewCompletePool: (() -> Unit)? = null,
    onFindItem: ((ExtractionDropItem) -> Unit)? = null,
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
    val subject = when (entry.type) {
        ExtractionEntryType.DROP_SOURCE -> texts.getString(R.string.combat_source_notes)
        ExtractionEntryType.DROP_STAGE -> texts.getString(R.string.combat_boss_stages)
        ExtractionEntryType.DROP_POOL -> texts.getString(R.string.combat_drop_pools)
        ExtractionEntryType.ITEM -> texts.getString(R.string.combat_drop_catalog)
    }
    val pending = resource.isLoading || resource.isShowingCachedPrefetch
    val offlineAgeMs = resource.cacheAgeMs.takeIf { resource.isOffline && !resource.isShowingCachedPrefetch }
    val refreshError = resource.error.takeUnless { pending }
    // A source name or rule can match the browser without matching any pool item.
    var poolQuery by rememberSaveable(entry.id) {
        mutableStateOf(query.takeIf { filterDropPoolGroups(entry.dropPoolGroups, it).isNotEmpty() }.orEmpty())
    }
    var expandedGroups by rememberSaveable(entry.id) { mutableStateOf(emptyList<String>()) }
    var selectedQuality by rememberSaveable(entry.id) { mutableStateOf(initialPoolQuality) }
    var qualityFromItem by rememberSaveable(entry.id) {
        mutableStateOf(initialPoolQuality != null && selectedQuality == initialPoolQuality && query.isNotBlank())
    }
    val itemName = query.takeIf { qualityFromItem }
    val effectiveQuality = remember(entry.dropPoolGroups, selectedQuality, itemName) {
        resolveDropPoolQualityLabel(selectedQuality, entry.dropPoolGroups, itemName)
    }
    val poolIsCurrent = !pending && !resource.isOffline && resource.error == null
    LaunchedEffect(poolIsCurrent, qualityFromItem, selectedQuality, effectiveQuality) {
        if (poolIsCurrent && !qualityFromItem) selectedQuality = effectiveQuality
    }
    var referenceExpanded by rememberSaveable(entry.id) { mutableStateOf(false) }
    val readingDescription = remember(entry.description, entry.sectionIntroduction) {
        listOf(entry.description, entry.sectionIntroduction).filter { it.isNotBlank() }.joinToString("\n")
    }
    // These entries are the reference itself, not extra rules behind an item list.
    // Legacy pool text also remains readable when it has no structured item groups.
    val referenceIsMainContent = entry.type == ExtractionEntryType.DROP_STAGE ||
        (entry.isDropPool && !containerDetails && entry.dropPoolGroups.isEmpty())
    val poolGroups = remember(entry.dropPoolGroups, poolQuery, effectiveQuality) {
        filterDropPoolGroups(entry.dropPoolGroups, poolQuery).filter { effectiveQuality == null || it.label == effectiveQuality }
    }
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
    val isFiltered = poolQuery.isNotBlank() || effectiveQuality != null
    val totalItems = entry.dropPoolGroups.sumOf { it.items.size }
    val matchingItems = poolGroups.sumOf { it.items.size }
    val showAllItems: () -> Unit = {
        poolQuery = ""
        selectedQuality = null
        qualityFromItem = false
        expandedGroups = entry.dropPoolGroups.map { it.key }
    }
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
                    val dataSubject = if (containerDetails) texts.getString(R.string.combat_container_drops) else subject
                    val title = texts.getString(R.string.extraction_field, dataSubject, texts.extractionRefreshError(error.kind))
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
                            retryLabel = texts.getString(R.string.combat_retry, dataSubject),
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
                                    else -> texts.getString(R.string.combat_unknown_drop_count_ncount_probabilities, texts.extractionValue(reportedCount))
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
        if (entry.dropPoolGroups.isNotEmpty()) {
            item(key = "pool-search", contentType = "pool-search") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    TacticalSectionHeader(texts.getString(R.string.combat_possible_items))
                    SearchBar(
                        keyword = poolQuery,
                        onKeywordChange = { poolQuery = it },
                        onClear = { poolQuery = "" },
                        isSearching = false,
                        placeholder = texts.getString(R.string.combat_search_possible_items)
                    )
                    ExtractionPoolQualityFilter(
                        qualities = entry.dropPoolGroups.distinctBy { it.label }.map { it.label to it.qualityCode },
                        selectedQuality = effectiveQuality,
                        onSelect = {
                            selectedQuality = it
                            qualityFromItem = false
                        },
                        summary = if (isFiltered) texts.getString(R.string.combat_items_alt, matchingItems, totalItems) else texts.getString(R.string.ui_item_count, totalItems)
                    )
                    if (isFiltered) {
                        val focus = LocalFocusManager.current
                        TextButton(
                            onClick = { focus.clearFocus(); showAllItems() },
                            modifier = Modifier.heightIn(min = 48.dp),
                            shape = TacticalStyle.tileShape
                        ) { Text(texts.getString(R.string.combat_view_all_possible_items)) }
                    }
                    Text(
                        if (sharedSourceList) texts.getString(R.string.combat_the_shared_list_is_not_ordered_by) else texts.getString(R.string.combat_the_list_shows_possible_items_only_without),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant
                    )
                }
            }
            if (matchingItems == 0 && isFiltered) item(key = "pool-empty", contentType = "pool-empty") {
                val onClear: () -> Unit = if (effectiveQuality != null) ({
                    selectedQuality = null
                    qualityFromItem = false
                }) else ({ poolQuery = "" })
                TacticalEmptyResults(
                    message = texts.getString(R.string.combat_no_matching_possible_items),
                    actionLabel = if (effectiveQuality != null) texts.getString(R.string.combat_clear_filters) else texts.getString(R.string.ui_clear_search),
                    onClear = onClear
                )
            }
            poolGroups.forEach { group ->
                extractionDropPoolSection(
                    group,
                    expanded = group.key in expandedGroups,
                    artwork = artwork,
                    exclusiveLabel = difficulty.exclusiveLabel,
                    onItemClick = onFindItem?.let { find ->
                        { name -> find(ExtractionDropItem(name, group.label, group.qualityCode)) }
                    },
                    onToggle = {
                        expandedGroups = if (group.key in expandedGroups) expandedGroups - group.key else expandedGroups + group.key
                    }
                )
            }
        }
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
                            texts.getString(R.string.combat_the_count_is_determined_first_each_item),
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

@Composable
private fun ExtractionPoolQualityFilter(qualities: List<Pair<String, Int?>>, selectedQuality: String?, onSelect: (String?) -> Unit, summary: String) {
    val texts = LocalResources.current
    var expanded by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        DropFilterBar(
            summary = summary,
            label = texts.getString(R.string.combat_filter_by_rarity),
            onClick = { focus.clearFocus(); expanded = !expanded },
            conditions = if (selectedQuality == null) emptyList() else listOf(ExtractionFilterCondition(texts.extractionLabel(selectedQuality)) { onSelect(null) })
        )
        if (expanded) FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            TacticalFilterChip(texts.getString(R.string.ui_rarity), selectedQuality == null, onClick = { onSelect(null); expanded = false })
            qualities.forEach { [label, code] ->
                val selected = selectedQuality == label
                TacticalFilterChip(texts.extractionLabel(label), selected, onClick = { onSelect(label); expanded = false },
                    colorDot = catalogQualityMark(code, extractionChoiceBackground(selected), label = label))
            }
        }
    }
}

private val sourceSummaryLabels = setOf(
    "必掉物", "掉落材料（按权重抽）", "掉落材料（按概率抽）", "掉落物品",
    "限定池", "掉落池构成", "掉落池内最高权重", "抽中率最高", "掉落件数"
)
