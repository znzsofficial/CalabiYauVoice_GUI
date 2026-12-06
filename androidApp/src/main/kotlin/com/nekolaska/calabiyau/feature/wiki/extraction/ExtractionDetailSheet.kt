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
import com.nekolaska.calabiyau.core.ui.retainedWikiPageError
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
    val image = entry.imageUrl?.takeIf { it.isNotBlank() }
    var imageReady by remember(image) { mutableStateOf(false) }
    val isAttachment = kind == ExtractionCatalogKind.ATTACHMENTS
    val colors = MaterialTheme.colorScheme
    val fields = remember(entry.fields) { entry.fields.filter { it.value.isNotBlank() }.distinct() }
    val (metrics, prose) = remember(fields) {
        val (values, descriptions) = fields.partition { it.label in itemMetricLabels }
        val price = if (values.none { it.label == "价值" }) listOf(ExtractionField("价值", "未公布")) else emptyList()
        (price + values) to descriptions
    }
    val (effects, other) = remember(prose) { prose.partition { it.label in itemEffectLabels } }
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
        ExtractionSheetFooter("关闭", onDismiss) { ExtractionOriginalButton(onOpenOriginal) }
    }) {
        item("title") {
            ExtractionDetailHeader(
                title = entry.name,
                accent = catalogQualityMark(entry.quality, colors.surfaceContainerLow),
                artwork = if (image == null) null else { modifier ->
                    ExtractionArtworkFrame(modifier, previewLabel = "查看${entry.name}原图", onPreview = onPreview.takeIf { imageReady }) {
                        ExtractionCatalogArtwork(entry, Modifier.fillMaxSize().padding(6.dp), onReady = { imageReady = it })
                    }
                }
            ) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (entry.qualityLabel.isNotBlank()) ExtractionCatalogQualityBadge(entry.qualityLabel, entry.quality)
                    if (entry.category.isNotBlank()) TacticalBadge(if (isAttachment) "槽位：${entry.category}" else entry.category, tabular = true)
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
    dismissLabel: String = "返回",
    onViewSourceNotes: (() -> Unit)? = null,
    sharedSourceList: Boolean = false,
    evidenceGroups: List<ExtractionDropPoolGroup> = entry.dropPoolGroups,
    difficulty: DropDifficulty,
    onViewTableOriginal: (() -> Unit)? = null,
    onRefresh: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val subject = when (entry.type) {
        ExtractionEntryType.DROP_SOURCE -> "来源说明"
        ExtractionEntryType.DROP_STAGE -> "首领阶段对照"
        ExtractionEntryType.DROP_POOL -> "掉落池"
        ExtractionEntryType.ITEM -> "掉落图鉴"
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
    val (summaryFields, referenceFields) = remember(entry.type, fields) {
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
            secondary = if (tableOriginal != null) ({ ExtractionOriginalButton(tableOriginal, label = "掉落表原文") }) else null)
    }) {
        item(key = "title", contentType = "title") {
            ExtractionDetailHeader(entry.name, headerAccent) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    val labels = (listOf(difficulty.label, entry.category, entry.qualityLabel) + entry.tags)
                        .filter { it.isNotBlank() }.distinct()
                    labels.forEach { label ->
                        val dot = if (label == entry.qualityLabel) {
                            catalogQualityMark(headerCode, colors.surfaceContainerHigh, label = entry.qualityLabel)
                        } else null
                        TacticalBadge(label, tabular = true, dotColor = dot)
                    }
                }
                evidence?.caption?.let { caption ->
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
                        Text("来源说明")
                    }
                }
                if (!difficulty.isLegacy && refreshError == null) OutlinedButton(
                    onClick = onRefresh,
                    enabled = !pending,
                    modifier = Modifier.heightIn(min = 48.dp),
                    shape = TacticalStyle.tileShape,
                    border = TacticalStyle.cardBorder()
                ) {
                    Text(if (pending) "正在刷新…" else "刷新$subject", color = if (pending) LocalContentColor.current else colors.onSurface)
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
                        "此来源固定掉落 0 件物品。",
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
                    val dataSubject = if (containerDetails) "容器掉落表" else subject
                    val title = "$dataSubject：${retainedWikiPageError(error)}"
                    if (difficulty.isLegacy) {
                        Text(
                            title,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant
                        )
                    } else {
                        WikiListGroupError(
                            message = error.message,
                            loading = false,
                            title = title,
                            modifier = Modifier,
                            retryLabel = "重试$dataSubject",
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
                                    "暂不可用" -> "件数概率暂不可用"
                                    null, "", "—" -> "掉落件数未知"
                                    else -> "掉落件数未知\n件数概率：$reportedCount"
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
                            if (entry.containerId == null) "候选物品尚未公布" else "已公布的掉落池中没有候选物品",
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
                            Text(if (entry.containerId == null) "查看共用掉落池" else "查看完整掉落池")
                        }
                    } else if (tableOriginal == null && entry.containerId == null) {
                        Text("未关联候选池", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                    }
                    if (entry.dropImages.isNotEmpty() || summaryFields.isNotEmpty()) {
                        TacticalSectionHeader("掉落概览")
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
                    TacticalSectionHeader("候选物品")
                    SearchBar(
                        keyword = poolQuery,
                        onKeywordChange = { poolQuery = it },
                        onClear = { poolQuery = "" },
                        isSearching = false,
                        placeholder = "搜索候选物品"
                    )
                    ExtractionPoolQualityFilter(
                        qualities = entry.dropPoolGroups.distinctBy { it.label }.map { it.label to it.qualityCode },
                        selectedQuality = effectiveQuality,
                        onSelect = {
                            selectedQuality = it
                            qualityFromItem = false
                        },
                        summary = if (isFiltered) "$matchingItems / $totalItems 项" else "$totalItems 项"
                    )
                    if (isFiltered) {
                        val focus = LocalFocusManager.current
                        TextButton(
                            onClick = { focus.clearFocus(); showAllItems() },
                            modifier = Modifier.heightIn(min = 48.dp),
                            shape = TacticalStyle.tileShape
                        ) { Text("查看全部候选物品") }
                    }
                    Text(
                        if (sharedSourceList) "共用名单的顺序不代表此来源的掉率高低。" else "候选名单不代表物品掉率。",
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
                    message = "没有符合条件的候选物品",
                    actionLabel = if (effectiveQuality != null) "清除筛选" else "清除搜索",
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
                            "掉落规则与说明",
                            Modifier.weight(1f),
                            style = MaterialTheme.typography.labelLarge,
                            color = colors.onSurface,
                            fontWeight = FontWeight.SemiBold
                        )
                        Icon(
                            Icons.Outlined.ExpandMore,
                            modifier = Modifier.rotate(referenceRotation),
                            contentDescription = if (referenceExpanded) "收起" else "展开",
                            tint = colors.onSurfaceVariant
                        )
                    }
                }
            }
            if (referenceExpanded) {
                if (visibleContainerId != null) item(key = "container-id", contentType = "field") {
                    TacticalCard(Modifier.dropItemMotion(this), compact = true) {
                        ExtractionDetailField("容器编号", visibleContainerId, Modifier.fillMaxWidth().padding(12.dp))
                    }
                }
                if (containerDetails) item(key = "pool-rules", contentType = "description") {
                    TacticalCard(Modifier.dropItemMotion(this), compact = true) {
                        Text(
                            "先确定件数，再按权重逐件独立抽取。单件抽中率不等于整箱至少获得一件该物品的概率。",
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
    var expanded by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        DropFilterBar(
            summary = summary,
            label = "筛选品质",
            onClick = { focus.clearFocus(); expanded = !expanded },
            conditions = if (selectedQuality == null) emptyList() else listOf(ExtractionFilterCondition(selectedQuality) { onSelect(null) })
        )
        if (expanded) FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            TacticalFilterChip("全部品质", selectedQuality == null, onClick = { onSelect(null); expanded = false })
            qualities.forEach { (label, code) ->
                val selected = selectedQuality == label
                TacticalFilterChip(label, selected, onClick = { onSelect(label); expanded = false },
                    colorDot = catalogQualityMark(code, extractionChoiceBackground(selected), label = label))
            }
        }
    }
}

private val sourceSummaryLabels = setOf(
    "必掉物", "掉落材料（按权重抽）", "掉落材料（按概率抽）", "掉落物品",
    "限定池", "掉落池构成", "掉落池内最高权重", "抽中率最高", "掉落件数"
)
