package com.nekolaska.calabiyau.feature.wiki.bio

import androidx.compose.ui.platform.LocalResources
import com.nekolaska.calabiyau.R
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.nekolaska.calabiyau.core.ui.TacticalBadge
import com.nekolaska.calabiyau.core.ui.TacticalSectionHeader
import com.nekolaska.calabiyau.core.ui.TacticalSpecTile
import com.nekolaska.calabiyau.core.ui.tacticalTabular

@Composable
internal fun BioColorBadge(text: String, color: Color) {
    TacticalBadge(
        text = text,
        dotColor = color,
        containerColor = color.copy(alpha = 0.14f),
        contentColor = MaterialTheme.colorScheme.onSurface,
        borderColor = color.copy(alpha = 0.32f)
    )
}

@Composable
internal fun BioDeckQualitySummary(counts: Map<String, Int>, minimums: Map<String, Int>) {
    val texts = LocalResources.current
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        TacticalSectionHeader(texts.getString(R.string.combat_deck_rarity))
        Text(
            texts.getString(R.string.combat_up_to_cards_per_rarity_including_defaults, MAX_PER_RARITY),
            style = MaterialTheme.typography.bodySmall.tacticalTabular(),
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val columns = (maxWidth / (88.dp * LocalDensity.current.fontScale.coerceAtLeast(1f))).toInt().coerceIn(1, 3)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                for (row in listOf("完美", "卓越", "精致").chunked(columns)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        for (quality in row) {
                            val count = counts[quality] ?: 0
                            val minimum = minimums[quality] ?: 0
                            val status = when {
                                count < minimum -> texts.getString(R.string.combat_needed, minimum - count)
                                count > MAX_PER_RARITY -> texts.getString(R.string.combat_over_limit_by, count - MAX_PER_RARITY)
                                else -> texts.getString(R.string.combat_requirement_met)
                            }
                            TacticalSpecTile(
                                label = texts.bioQualityName(quality),
                                value = texts.getString(R.string.combat_selected, count),
                                modifier = Modifier.weight(1f),
                                supportingText = texts.getString(R.string.combat_minimum, minimum),
                                deltaText = status,
                                deltaColor = if (count in minimum..MAX_PER_RARITY) MaterialTheme.colorScheme.onSurfaceVariant
                                else MaterialTheme.colorScheme.error
                            )
                        }
                        repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}
