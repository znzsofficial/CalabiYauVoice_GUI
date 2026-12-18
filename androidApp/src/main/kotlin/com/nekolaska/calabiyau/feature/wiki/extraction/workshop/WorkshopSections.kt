package com.nekolaska.calabiyau.feature.wiki.extraction.workshop

import androidx.compose.ui.platform.LocalResources
import com.nekolaska.calabiyau.R
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BuildCircle
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nekolaska.calabiyau.core.ui.TacticalBadge
import com.nekolaska.calabiyau.core.ui.TacticalCard
import com.nekolaska.calabiyau.core.ui.TacticalEmptyResults
import com.nekolaska.calabiyau.core.ui.TacticalFilterChip
import com.nekolaska.calabiyau.core.ui.TacticalFramedIcon
import com.nekolaska.calabiyau.core.ui.tacticalTabular
import com.nekolaska.calabiyau.feature.wiki.extraction.ExtractionDetailHeader
import com.nekolaska.calabiyau.feature.wiki.extraction.workshop.model.*

internal const val WORKSHOP_STAFF_ROSTER = "派驻角色"
internal const val WORKSHOP_DECOR_FURNITURE = "家具"
internal const val WORKSHOP_DECOR_SETS = "套装"
internal const val WORKSHOP_DECOR_COLLECTIBLES = "赛季珍藏品"
internal val WorkshopStaffGroups = listOf(WORKSHOP_STAFF_ROSTER, "派驻增益")
internal val WorkshopDecorationGroups = listOf(WORKSHOP_DECOR_FURNITURE, WORKSHOP_DECOR_SETS, WORKSHOP_DECOR_COLLECTIBLES)

@Composable
internal fun WorkshopRooms(page: WorkshopPage, onNotes: () -> Unit, onRoom: (WorkshopRoom) -> Unit) {
    val texts = LocalResources.current
    LazyColumn(contentPadding = WorkshopListPadding, verticalArrangement = WorkshopListSpacing) {
        item("notes") { WorkshopListHeader(texts.getString(R.string.combat_rooms, page.rooms.size), WORKSHOP_ROOM_NOTES_LABEL, onNotes) }
        if (page.rooms.isEmpty()) item("empty") { TacticalEmptyResults(texts.getString(R.string.combat_no_room_data)) }
        items(page.rooms, key = { "room:${it.overview.name}" }) { room ->
            val card = room.overview
            TacticalCard(
                onClick = { onRoom(room) },
                modifier = Modifier.semantics {
                    role = Role.Button
                    onClick(label = texts.getString(R.string.combat_view_upgrade_details), action = null)
                },
                compact = true
            ) {
                WorkshopLinkedCardContent(leading = {
                    TacticalFramedIcon(Icons.Outlined.BuildCircle, size = WorkshopRoomIconSize, iconSize = 20.dp)
                }) {
                    WorkshopLabels {
                        WorkshopCardTitle(card.name)
                        if (card.badge.isNotBlank()) TacticalBadge(card.badge, highlighted = true, tabular = true)
                    }
                    if (card.subtitle.isNotBlank()) {
                        Text(
                            card.subtitle,
                            style = MaterialTheme.typography.bodySmall.tacticalTabular(),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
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
internal fun WorkshopRoomSheet(room: WorkshopRoom, onOriginal: () -> Unit, onDismiss: () -> Unit) {
    val texts = LocalResources.current
    WorkshopSheet(onOriginal, onDismiss) {
        item("overview") {
            val overview = room.overview
            ExtractionDetailHeader(overview.name, MaterialTheme.colorScheme.primary) {
                if (overview.badge.isNotBlank()) TacticalBadge(overview.badge, highlighted = true, tabular = true)
                if (overview.detail.isNotBlank()) WorkshopBody(overview.detail)
                if (overview.subtitle.isNotBlank()) WorkshopCaption(overview.subtitle)
            }
        }
        items(room.upgrades, key = { it.level }) { upgrade ->
            TacticalCard(compact = true) {
                WorkshopInfoCardContent {
                    WorkshopLabels {
                        TacticalBadge(upgrade.level, highlighted = true, tabular = true)
                        if (upgrade.stats.isNotBlank()) WorkshopCaption(upgrade.stats)
                    }
                    WorkshopBody(upgrade.effect)
                    if (upgrade.materials.isEmpty()) {
                        if (upgrade.costNote.isNotBlank()) WorkshopCaption(upgrade.costNote)
                    } else {
                        Text(
                            texts.getString(R.string.combat_upgrade_materials),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = FontWeight.SemiBold
                        )
                        WorkshopMaterials(upgrade.materials)
                    }
                }
            }
        }
    }
}

@Composable
internal fun WorkshopStaff(page: WorkshopPage, group: String, onSelect: (String) -> Unit) {
    val texts = LocalResources.current
    val states = rememberSaveableStateHolder()
    Column(Modifier.fillMaxSize()) {
        WorkshopChoices(WorkshopStaffGroups, group, onSelect)
        states.SaveableStateProvider(group) {
            LazyColumn(contentPadding = WorkshopListPadding, verticalArrangement = WorkshopListSpacing) {
                if (page.staffNotes.isNotBlank()) item("notes") { WorkshopNoteCard { WorkshopCaption(page.staffNotes) } }
                if (group == WORKSHOP_STAFF_ROSTER) {
                    if (page.staff.isEmpty()) item("empty") { TacticalEmptyResults(texts.getString(R.string.combat_no_staff_data)) }
                    items(page.staff, key = { "role:${it.name}" }) { WorkshopInfoCard(it) }
                } else {
                    if (page.buffs.isEmpty()) item("empty") { TacticalEmptyResults(texts.getString(R.string.combat_no_staff_bonus_data)) }
                    items(page.buffs, key = { "buff:${it.name}" }) { buff ->
                        TacticalCard(compact = true) {
                            WorkshopInfoCardContent {
                                WorkshopCardTitle(buff.name)
                                WorkshopBody(buff.effect)
                                if (buff.rooms.isNotBlank()) WorkshopCaption(texts.getString(R.string.combat_rooms_alt, buff.rooms))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun WorkshopDecorations(page: WorkshopPage, selected: String, onSelect: (String) -> Unit) {
    val texts = LocalResources.current
    val group = page.decorations.find { it.title == selected } ?: page.decorations.firstOrNull()
    if (group == null) {
        TacticalEmptyResults(texts.getString(R.string.combat_no_decor_or_collection_data), Modifier.padding(16.dp))
        return
    }
    val states = rememberSaveableStateHolder()
    Column(Modifier.fillMaxSize()) {
        WorkshopChoices(page.decorations.map { it.title }, group.title, onSelect)
        states.SaveableStateProvider(group.title) {
            LazyColumn(contentPadding = WorkshopListPadding, verticalArrangement = WorkshopListSpacing) {
                if (group.notes.isNotBlank()) item("notes") { WorkshopNoteCard { WorkshopCaption(group.notes) } }
                if (group.cards.isEmpty()) item("empty") { TacticalEmptyResults(texts.getString(R.string.combat_no_data_for_alt, group.title)) }
                items(group.cards, key = { "card:${it.name}" }) { WorkshopInfoCard(it) }
            }
        }
    }
}

@Composable
private fun WorkshopCardTitle(text: String) = Text(
    text,
    style = MaterialTheme.typography.titleMedium.tacticalTabular(),
    fontWeight = FontWeight.SemiBold
)

@Composable
private fun WorkshopChoices(options: List<String>, selected: String, onSelect: (String) -> Unit) {
    WorkshopChoiceRow(WorkshopChoiceBarModifier) {
        options.forEach { option ->
            TacticalFilterChip(label = option, selected = selected == option, onClick = { onSelect(option) })
        }
    }
}

@Composable
private fun WorkshopInfoCard(card: WorkshopCard) {
    TacticalCard(compact = true) {
        WorkshopInfoCardContent {
            WorkshopLabels {
                WorkshopCardTitle(card.name)
                if (card.badge.isNotBlank()) TacticalBadge(card.badge, tabular = true)
            }
            if (card.subtitle.isNotBlank()) WorkshopCaption(card.subtitle)
            if (card.detail.isNotBlank()) WorkshopBody(card.detail)
        }
    }
}

@Composable
private fun WorkshopBody(text: String) = Text(text, style = MaterialTheme.typography.bodyMedium.tacticalTabular())

@Composable
internal fun WorkshopMaterials(materials: List<WorkshopMaterial>, query: String = "") {
    val density = LocalDensity.current
    val typography = MaterialTheme.typography
    val amountStyle = typography.labelLarge.tacticalTabular().copy(fontWeight = FontWeight.SemiBold)
    val measurer = rememberTextMeasurer()
    val gap = 12.dp
    val minimumNameWidth = with(density) { typography.bodyMedium.fontSize.toDp() * 6 }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val availableWidth = maxWidth
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            materials.forEach { material ->
                val name = workshopMatchText(material.name, query)
                val amount = "×\u00A0${material.quantity}"
                val amountWidth = with(density) {
                    measurer.measure(amount, style = amountStyle, softWrap = false, maxLines = 1).size.width.toDp()
                }
                val row = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}
                if (availableWidth >= minimumNameWidth + gap + amountWidth) {
                    Row(row, horizontalArrangement = Arrangement.spacedBy(gap), verticalAlignment = Alignment.Top) {
                        Text(name, Modifier.weight(1f), style = typography.bodyMedium.tacticalTabular())
                        Text(amount, style = amountStyle, softWrap = false)
                    }
                } else {
                    Column(row, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(name, style = typography.bodyMedium.tacticalTabular())
                        Text(amount, modifier = Modifier.align(Alignment.End), style = amountStyle, softWrap = false)
                    }
                }
            }
        }
    }
}
