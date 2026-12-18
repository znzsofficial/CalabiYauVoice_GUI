package com.nekolaska.calabiyau.feature.wiki.stringer

import androidx.compose.ui.platform.LocalResources
import com.nekolaska.calabiyau.R
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.PhotoFilter
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.nekolaska.calabiyau.core.ui.ApiResourceContent
import com.nekolaska.calabiyau.core.ui.AppShapes
import com.nekolaska.calabiyau.core.ui.AppSpacing
import com.nekolaska.calabiyau.core.ui.WikiPageTopBar
import com.nekolaska.calabiyau.core.ui.ShimmerBox
import com.nekolaska.calabiyau.core.ui.ShimmerGroup
import com.nekolaska.calabiyau.core.ui.SkeletonTextLine
import com.nekolaska.calabiyau.core.ui.catalogKeys
import com.nekolaska.calabiyau.core.ui.rememberLoadState
import com.nekolaska.calabiyau.core.ui.smoothCornerShape
import com.nekolaska.calabiyau.core.ui.tacticalTabular
import com.nekolaska.calabiyau.feature.wiki.stringer.api.StringerTalentApi
import com.nekolaska.calabiyau.feature.wiki.stringer.model.TalentItem
import com.nekolaska.calabiyau.feature.wiki.stringer.model.TalentPage
import com.nekolaska.calabiyau.feature.wiki.stringer.model.TalentSection

@Composable
fun StringerTalentScreen(
    onBack: () -> Unit,
    onOpenWikiUrl: (String) -> Unit
) {
    val strings = LocalResources.current
    val state = rememberLoadState(
        initial = TalentPage(
            title = "超弦体天赋",
            wikiUrl = "",
            sections = emptyList()
        ),
        cachedPrefetchDelayMs = 300L,
        cachedFetch = { StringerTalentApi.fetch(cacheOnly = true) },
        fetch = { force -> StringerTalentApi.fetch(forceRefresh = force) }
    )

    Scaffold(
        topBar = {
            WikiPageTopBar(
                title = strings.getString(R.string.extras_talents), onBack = onBack,
                onRefresh = { state.reload(forceRefresh = true) }, refreshEnabled = !state.isLoading,
                wikiUrl = state.data.wikiUrl, onOpenWikiUrl = onOpenWikiUrl,
                originalDescription = strings.getString(R.string.page_browser)
            )
        }
    ) { innerPadding ->
        ApiResourceContent(
            state = state,
            modifier = Modifier.padding(innerPadding),
            isDataEmpty = { it.sections.isEmpty() },
            loading = { mod -> StringerTalentSkeleton(mod) }
        ) { page ->
            TalentSectionList(page.sections)
        }
    }
}

@Composable
internal fun TalentSectionList(sections: List<TalentSection>) {
    var collapsedSections by rememberSaveable(
        stateSaver = listSaver<Set<String>, String>(
            save = { it.toList() },
            restore = { it.toSet() }
        )
    ) { mutableStateOf(emptySet()) }
    val sectionKeys = remember(sections) { catalogKeys(sections, TalentSection::title) }
    val itemKeysBySection = remember(sections) {
        sections.map { section ->
            catalogKeys(section.items) { "${it.name}:${it.unlockLevel}:${it.maxLevel}" }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 30.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        sections.forEachIndexed { sectionIndex, section ->
            val sectionKey = sectionKeys[sectionIndex]
            val isExpanded = sectionKey !in collapsedSections
            item(key = "section:$sectionKey", contentType = "section-header") {
                TalentSectionHeader(
                    title = section.title,
                    count = section.items.size,
                    expanded = isExpanded,
                    modifier = Modifier.padding(top = if (sectionIndex > 0) AppSpacing.small else 0.dp),
                    onToggle = {
                        collapsedSections = if (isExpanded) collapsedSections + sectionKey else collapsedSections - sectionKey
                    }
                )
            }
            if (isExpanded) {
                val entryKeys = itemKeysBySection[sectionIndex]
                items(
                    count = section.items.size,
                    key = { idx -> "talent:$sectionKey:${entryKeys[idx]}" },
                    contentType = { "talent-item" }
                ) { idx ->
                    TalentItemCard(item = section.items[idx])
                }
            }
        }
    }
}

@Composable
private fun TalentSectionHeader(
    title: String,
    count: Int,
    expanded: Boolean,
    modifier: Modifier = Modifier,
    onToggle: () -> Unit
) {
    val strings = LocalResources.current
    Surface(
        onClick = onToggle,
        modifier = modifier.fillMaxWidth(),
        shape = AppShapes.compactCard,
        color = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    title,
                    modifier = Modifier.semantics { heading() },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    strings.getString(R.string.extras_talent_count, count),
                    style = MaterialTheme.typography.bodySmall.tacticalTabular(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                if (expanded) strings.getString(R.string.page_collapse) else strings.getString(R.string.extras_expand),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(end = 6.dp)
            )
            Icon(
                if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun TalentItemCard(item: TalentItem) {
    val strings = LocalResources.current
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = smoothCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.Top
            ) {
                val imageUrl = item.imageUrl?.takeIf(String::isNotBlank)
                var imageFailed by remember(imageUrl) { mutableStateOf(false) }
                Surface(
                    modifier = Modifier.size(64.dp),
                    shape = AppShapes.sectionIcon,
                    color = MaterialTheme.colorScheme.surfaceContainer
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        if (imageUrl != null && !imageFailed) {
                            AsyncImage(
                                model = imageUrl,
                                contentDescription = item.name,
                                modifier = Modifier.fillMaxSize().padding(AppSpacing.xSmall),
                                contentScale = ContentScale.Fit,
                                onError = { imageFailed = true }
                            )
                        } else {
                            Icon(
                                Icons.Outlined.PhotoFilter,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        item.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (item.unlockLevel.isNotBlank()) TalentLevelPill(strings.getString(R.string.extras_unlock, item.unlockLevel))
                        if (item.maxLevel.isNotBlank()) TalentLevelPill(strings.getString(R.string.extras_max, item.maxLevel))
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                item.details.forEach { detail ->
                    TalentDetailRow(detail = detail)
                }
            }
        }
    }
}

@Composable
private fun TalentLevelPill(text: String) {
    Surface(
        shape = AppShapes.capsule,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            style = MaterialTheme.typography.labelSmall.tacticalTabular(),
            fontWeight = FontWeight.Medium
        )
    }
}

@Composable
private fun TalentDetailRow(detail: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top
    ) {
        Icon(
            Icons.Outlined.StarOutline,
            contentDescription = null,
            modifier = Modifier.padding(top = 2.dp).size(18.dp),
            tint = MaterialTheme.colorScheme.primary
        )
        Spacer(Modifier.width(8.dp))
        Text(
            detail,
            style = MaterialTheme.typography.bodyMedium.tacticalTabular(),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun StringerTalentSkeleton(modifier: Modifier = Modifier) = ShimmerGroup {
    val strings = LocalResources.current
    val typography = MaterialTheme.typography
    val density = LocalDensity.current
    val titleHeight = with(density) { typography.titleMedium.lineHeight.toDp() }
    val subtitleHeight = with(density) { typography.bodySmall.lineHeight.toDp() }
    val bodyHeight = with(density) { typography.bodyMedium.lineHeight.toDp() }
    val pillHeight = with(density) { typography.labelSmall.lineHeight.toDp() } + 8.dp
    LazyColumn(
        modifier = modifier.fillMaxSize().clearAndSetSemantics {
            contentDescription = strings.getString(R.string.extras_load_talents)
            progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate
        },
        userScrollEnabled = false,
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 30.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item(key = "loading-section") {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = AppShapes.compactCard,
                color = MaterialTheme.colorScheme.surfaceContainerHigh
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        SkeletonTextLine(widthFraction = 0.42f, height = titleHeight)
                        SkeletonTextLine(widthFraction = 0.24f, height = subtitleHeight)
                    }
                    ShimmerBox(Modifier.size(24.dp), AppShapes.chip)
                }
            }
        }
        items(4, key = { "loading-talent:$it" }) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = smoothCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        ShimmerBox(Modifier.size(64.dp), AppShapes.sectionIcon)
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            SkeletonTextLine(widthFraction = 0.56f, height = titleHeight)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                ShimmerBox(Modifier.width(72.dp).height(pillHeight), AppShapes.capsule)
                                ShimmerBox(Modifier.width(72.dp).height(pillHeight), AppShapes.capsule)
                            }
                        }
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SkeletonTextLine(widthFraction = 0.94f, height = bodyHeight)
                        SkeletonTextLine(widthFraction = 0.76f, height = bodyHeight)
                    }
                }
            }
        }
    }
}
