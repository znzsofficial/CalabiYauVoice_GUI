package com.nekolaska.calabiyau.feature.wiki.hub

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.core.preferences.AppPrefs
import com.nekolaska.calabiyau.core.ui.AppShapes
import com.nekolaska.calabiyau.core.ui.smoothCornerShape

@Composable
internal fun QuickAccessGrid(
    onNavigateTo: (WikiRoute) -> Unit,
    backdrop: Backdrop,
    columns: Int,
) {
    val configuredIds by AppPrefs.homeQuickEntryIdsState.collectAsState()
    val quickEntries = remember(configuredIds) {
        configuredIds.resolveQuickEntries()
    }
    val layout by AppPrefs.homeQuickEntryLayoutState.collectAsState()

    val edit = { onNavigateTo(WikiRoute.QuickEntryEditor) }
    if (layout == AppPrefs.HOME_QUICK_LAYOUT_BUTTONS) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween) {
                HomeFloatingSectionTitle(stringResource(R.string.quick_entries))
                QuickAccessEditPill(onClick = edit, onCard = false)
            }
            QuickAccessButtonGrid(quickEntries, columns, onNavigateTo, backdrop)
        }
    } else {
        QuickAccessGridCard(quickEntries, columns, edit, onNavigateTo, backdrop)
    }
}

internal fun quickEntryColumns(maxWidth: Dp, fontScale: Float): Int {
    val cellWidth = 66.dp * fontScale.coerceAtLeast(1f) + 12.dp
    return when {
        maxWidth >= maxOf(600.dp, cellWidth * 6) -> 6
        maxWidth >= cellWidth * 3 -> 3
        maxWidth >= cellWidth * 2 -> 2
        else -> 1
    }
}

@Composable
private fun QuickAccessGridCard(
    quickEntries: List<QuickEntry>,
    columns: Int,
    onEdit: () -> Unit,
    onNavigateTo: (WikiRoute) -> Unit,
    backdrop: Backdrop
) {
    val quickEntryRows = remember(quickEntries, columns) { quickEntries.chunked(columns) }

    val gridShape = AppShapes.card
    val cellShape = smoothCornerShape(16.dp)
    val contentColor = MaterialTheme.colorScheme.onSurface
    val material = rememberHubPanelMaterial(
        glassAlpha = 0.26f,
        tone = MaterialTheme.colorScheme.surfaceContainerLow,
        supportingInk = contentColor
    )

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .hubPanelGlass(backdrop, gridShape, material),
        shape = gridShape,
        color = material.containerColor,
        contentColor = contentColor
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                HomeSectionTitle(stringResource(R.string.quick_entries))
                QuickAccessEditPill(onClick = onEdit, onCard = true)
            }
            quickEntryRows.forEach { row ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    repeat(columns) { columnIndex ->
                        val entry = row.getOrNull(columnIndex)
                        if (entry != null) {
                            QuickAccessCell(
                                entry = entry,
                                cellShape = cellShape,
                                onClick = { entry.targetRoute?.let(onNavigateTo) },
                                modifier = Modifier.weight(1f)
                            )
                        } else {
                            Spacer(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(68.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickAccessButtonGrid(
    quickEntries: List<QuickEntry>,
    columns: Int,
    onNavigateTo: (WikiRoute) -> Unit,
    backdrop: Backdrop
) {
    val quickEntryRows = remember(quickEntries, columns) { quickEntries.chunked(columns) }
    val entryShape = smoothCornerShape(20.dp)
    val contentColor = MaterialTheme.colorScheme.onSurface
    val material = rememberHubPanelMaterial(
        glassAlpha = 0.26f,
        tone = MaterialTheme.colorScheme.surfaceContainerLow,
        supportingInk = contentColor
    )

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        quickEntryRows.forEach { row ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Max),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                row.forEach { entry ->
                    Surface(
                        onClick = { entry.targetRoute?.let(onNavigateTo) },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .heightIn(min = 78.dp)
                            .semantics { role = Role.Button }
                            .hubPanelGlass(backdrop, entryShape, material),
                        shape = entryShape,
                        color = material.containerColor,
                        contentColor = contentColor
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 6.dp, vertical = 10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            HubIconBadge(
                                icon = entry.icon,
                                size = 38.dp,
                                cornerRadius = 13.dp,
                                iconSize = 20.dp
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                stringResource(entry.labelRes),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Medium,
                                textAlign = TextAlign.Center,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun QuickAccessCell(
    entry: QuickEntry,
    cellShape: Shape,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .heightIn(min = 68.dp)
            .clip(cellShape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        HubIconBadge(
            icon = entry.icon,
            size = 38.dp,
            cornerRadius = 13.dp,
            iconSize = 20.dp
        )
        Spacer(Modifier.height(6.dp))
        Text(
            stringResource(entry.labelRes),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun QuickAccessEditPill(
    onClick: () -> Unit,
    onCard: Boolean,
    modifier: Modifier = Modifier
) {
    val editDescription = stringResource(R.string.edit_shortcuts)
    val colors = MaterialTheme.colorScheme
    val hasWallpaper = LocalHasWallpaper.current
    val containerColor = remember(colors.secondaryContainer, colors.onSecondaryContainer, onCard, hasWallpaper) {
        if (!onCard && hasWallpaper) {
            hubReadableTint(colors.secondaryContainer, colors.onSecondaryContainer, 0.84f)
        } else {
            colors.secondaryContainer.copy(alpha = 0.76f)
        }
    }
    val interactionSource = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick
            )
            .semantics { contentDescription = editDescription },
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier
                .heightIn(min = 34.dp)
                .clip(AppShapes.capsule)
                .background(containerColor)
                .indication(interactionSource, LocalIndication.current)
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                Icons.Outlined.Tune,
                contentDescription = null,
                modifier = Modifier.size(14.dp),
                tint = colors.onSecondaryContainer
            )
            Text(
                stringResource(R.string.edit),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Medium,
                color = colors.onSecondaryContainer
            )
        }
    }
}
