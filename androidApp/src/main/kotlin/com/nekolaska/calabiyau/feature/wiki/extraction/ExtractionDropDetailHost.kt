package com.nekolaska.calabiyau.feature.wiki.extraction

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.core.ui.TacticalEmptyResults
import com.nekolaska.calabiyau.core.ui.isWikiListPending
import com.nekolaska.calabiyau.feature.wiki.extraction.model.DropNavigation
import com.nekolaska.calabiyau.feature.wiki.extraction.model.ExtractionEntry
import com.nekolaska.calabiyau.feature.wiki.extraction.model.ExtractionEntryType
import com.nekolaska.calabiyau.feature.wiki.extraction.model.DropLocation
import com.nekolaska.calabiyau.feature.wiki.extraction.model.DropSourceRecord
import com.nekolaska.calabiyau.feature.wiki.extraction.model.linkedDropContainer
import com.nekolaska.calabiyau.feature.wiki.extraction.model.linkedDropSharedPool
import data.SharedJson

/** A shared pool proves membership only, even when two sources are in the same section. */
internal fun sourcePoolDetail(source: ExtractionEntry, pool: ExtractionEntry, title: String = source.name): ExtractionEntry =
    pool.copy(name = title, category = source.category, sourceCategory = source.category,
        description = source.description, sectionIntroduction = source.sectionIntroduction,
        containerId = null, dropCountState = source.dropCountState,
        fields = pool.fields.filter { it.label == "池规模" } +
            source.fields.filter { it.label in setOf("掉落件数", "本节掉落说明", "抽中率最高") })

/** A linked list either belongs to the table or to this catalog. Never substitute one for the other. */
internal sealed interface DropDetail {
    data class Container(val entry: ExtractionEntry, val notes: ExtractionEntry?) : DropDetail
    data class Catalog(val entry: ExtractionEntry, val sharedPool: ExtractionEntry?) : DropDetail {
        val canOpenPool get() = entry.type == ExtractionEntryType.DROP_SOURCE &&
            (entry.containerId != null || sharedPool != null)
    }
    data class Shared(val source: ExtractionEntry, val pool: ExtractionEntry) : DropDetail
    data class Missing(val source: ExtractionEntry?) : DropDetail
}

internal fun DropLocation.resolveDetail(
    containers: List<ExtractionEntry>, catalog: List<ExtractionEntry>, records: List<DropSourceRecord>
): DropDetail {
    val source = sourceId?.let { id -> catalog.singleOrNull { it.id == id } }
    if (source != null && !linkedPool) return DropDetail.Catalog(source, linkedDropSharedPool(source, catalog))
    if (linkedPool && source?.containerId == null) {
        val pool = source?.let { linkedDropSharedPool(it, catalog) }
        return if (source != null && pool != null) DropDetail.Shared(source, pool) else DropDetail.Missing(source)
    }
    val container = if (linkedPool && source != null) linkedDropContainer(source, containers)
        else containers.singleOrNull { it.id == containerId }
    if (container == null) return DropDetail.Missing(source)
    val notes = records.singleOrNull { it.isContainer && it.entry.id == container.id }?.sourceNotes
    return DropDetail.Container(container, notes)
}

@Composable
internal fun DropResources.DropDetailHost(
    detailState: SaveableStateHolder, navigation: DropNavigation,
    goBack: () -> Unit, navigate: ((DropNavigation) -> DropNavigation) -> Unit, openWikiArticle: (String) -> Unit
) {
    val texts = LocalResources.current
    val detailKey = "${difficulty.key}:${SharedJson.encodeToString(navigation.history)}"
    // The loading sheet also belongs to this visit, but must not consume its saved pool filters.
    val detail = location.resolveDetail(containers.data, catalog.data, sourceRecords)
    val entry = when (detail) {
        is DropDetail.Container -> detail.entry
        is DropDetail.Catalog -> detail.entry
        is DropDetail.Shared -> sourcePoolDetail(detail.source, detail.pool,
            texts.getString(R.string.extraction_item_list, detail.source.name))
        is DropDetail.Missing -> {
            key(detailKey) { MissingDropDetail(detail.source, goBack) }
            return
        }
    }
    key(detailKey) {
        detailState.SaveableStateProvider(detailKey) {
            val owner = if (detail is DropDetail.Container) containers else catalog
            val notes = (detail as? DropDetail.Container)?.notes
            val source = detail as? DropDetail.Catalog
            ExtractionDetailSheet(
                entry, location.query, resource = owner, difficulty = difficulty, artwork = artwork,
                containerDetails = detail is DropDetail.Container, sharedSourceList = detail is DropDetail.Shared,
                initialPoolQuality = location.poolQuality.takeIf { detail is DropDetail.Container },
                evidenceGroups = source?.sharedPool?.dropPoolGroups ?: entry.dropPoolGroups,
                onFindItem = { item -> navigate { it.openItem(item) } },
                onViewSourceNotes = notes?.let { note -> { navigate { it.openSource(note.id) } } },
                onViewCompletePool = if (source?.canOpenPool == true) ({ navigate { it.openLinkedPool() } }) else null,
                onViewTableOriginal = if (!difficulty.isLegacy && entry.type == ExtractionEntryType.DROP_SOURCE &&
                    source?.canOpenPool == false) ({ openWikiArticle(difficulty.containersPage) }) else null,
                onRefresh = { refresh(owner) },
                dismissLabel = texts.getString(if (detail is DropDetail.Shared) R.string.combat_back_to_source_notes
                    else R.string.combat_previous_page), onDismiss = goBack
            )
        }
    }
}

@Composable
private fun DropResources.MissingDropDetail(source: ExtractionEntry?, goBack: () -> Unit) {
    val texts = LocalResources.current
    val linked = location.linkedPool
    val needsTable = if (linked) source?.containerId != null else location.containerId != null
    val needsCatalog = linked || !needsTable
    val pending = (needsTable && containers.isWikiListPending) || (needsCatalog && catalog.isWikiListPending)
    val failed = when {
        needsTable && containers.settledError != null -> containers
        needsCatalog && catalog.settledError != null -> catalog
        else -> null
    }
    val error = failed?.settledError
    val back = if (linked) R.string.combat_back_to_source_notes else R.string.combat_previous_page
    ExtractionFixedSheet(onDismiss = goBack, footer = { ExtractionSheetFooter(texts.getString(back), goBack) }) {
        if (linked) item("title") {
            Text(source?.name ?: texts.getString(R.string.combat_possible_items), Modifier.semantics { heading() },
                style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        }
        item("missing") {
            when {
                pending && linked -> DropLoadingRows(texts.getString(R.string.combat_loading_possible_items), count = 2) { DropLookupRowSkeleton() }
                pending -> DropLoadingRows(texts.getString(R.string.combat_loading_source_details), count = 1) { DropSourceCardSkeleton(withCandidateArt = false) }
                failed != null && error != null -> {
                    val subject = when {
                        !linked -> R.string.combat_source_details
                        failed === containers -> R.string.combat_container_drops
                        else -> R.string.combat_source_notes
                    }
                    DropLoadIssue(difficulty, texts.getString(subject), error) { retry(failed, error) }
                }
                else -> TacticalEmptyResults(texts.getString(if (linked) R.string.combat_no_matching_drop_pool else R.string.combat_source_not_found))
            }
        }
    }
}
