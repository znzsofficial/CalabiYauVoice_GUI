package com.nekolaska.calabiyau.feature.wiki.extraction

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SelectableDropdownMenuItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.core.ui.TacticalStyle
import com.nekolaska.calabiyau.feature.wiki.extraction.model.DropDifficulty
import com.nekolaska.calabiyau.feature.wiki.extraction.model.DropTask

@Composable
internal fun DropScopeControls(
    difficulty: DropDifficulty, showLegacy: Boolean, selectedTask: DropTask?,
    onSelectTask: (DropTask) -> Unit, onSelectDifficulty: (DropDifficulty) -> Unit,
    enabled: Boolean = true
) {
    FlowRow(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        itemVerticalAlignment = Alignment.CenterVertically
    ) {
        if (selectedTask != null) {
            DropTaskSwitcher(selectedTask, enabled, onSelectTask)
        }
        DropDifficultyPicker(difficulty, showLegacy, enabled, onSelectDifficulty)
    }
}

@Composable
private fun DropDifficultyPicker(difficulty: DropDifficulty, showLegacy: Boolean, enabled: Boolean, onSelect: (DropDifficulty) -> Unit) {
    val texts = LocalResources.current
    var expanded by remember(enabled) { mutableStateOf(false) }
    Box {
        OutlinedButton(
            onClick = { expanded = true },
            enabled = enabled,
            modifier = Modifier.heightIn(min = 52.dp),
            shape = TacticalStyle.tileShape,
            colors = ButtonDefaults.outlinedButtonColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                contentColor = MaterialTheme.colorScheme.onSurface
            ),
            border = TacticalStyle.cardBorder(),
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
        ) {
            Text(
                texts.extractionLabel(difficulty.label),
                Modifier.clearAndSetSemantics {
                    contentDescription = if (difficulty.isLegacy) texts.extractionLabel(difficulty.label) else texts.getString(R.string.combat_difficulty, texts.extractionLabel(difficulty.label))
                },
                style = MaterialTheme.typography.labelMedium
            )
            Spacer(Modifier.width(4.dp))
            Icon(Icons.Outlined.ExpandMore, contentDescription = null, modifier = Modifier.size(16.dp))
        }
        DropdownMenu(expanded && enabled, onDismissRequest = { expanded = false }) {
            val options = if (showLegacy) DropDifficulty.current + DropDifficulty.LEGACY else DropDifficulty.current
            options.forEach { option ->
                SelectableDropdownMenuItem(
                    selected = difficulty == option,
                    text = { Text(texts.extractionLabel(option.label)) },
                    shapes = MenuDefaults.itemShapes(),
                    onClick = {
                        expanded = false
                        if (difficulty != option) onSelect(option)
                    }
                )
            }
        }
    }
}

@Composable
private fun DropTaskSwitcher(selectedTask: DropTask, enabled: Boolean, onSelect: (DropTask) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = TacticalStyle.tileShape,
        color = colors.surfaceContainerLow,
        border = TacticalStyle.cardBorder()
    ) {
        FlowRow(
            Modifier.selectableGroup().padding(2.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            DropTask.entries.forEach { task ->
                val isSelected = selectedTask == task
                val textColor = (if (isSelected) colors.onPrimaryContainer else colors.onSurfaceVariant).let {
                    if (enabled) it else it.copy(alpha = 0.38f)
                }
                Box(
                    modifier = Modifier
                        .clip(TacticalStyle.badgeShape)
                        .background(if (isSelected) colors.primaryContainer else Color.Transparent)
                        .selectable(selected = isSelected, enabled = enabled, role = Role.Tab, onClick = { onSelect(task) })
                        .heightIn(min = 48.dp)
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(androidx.compose.ui.res.stringResource(task.displayRes), style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        color = textColor)
                }
            }
        }
    }
}
