package com.nekolaska.calabiyau.feature.wiki.mechanics

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nekolaska.calabiyau.core.ui.*
import com.nekolaska.calabiyau.core.wiki.reading.GuideField
import com.nekolaska.calabiyau.feature.wiki.mechanics.model.MechanicsBlock

@Composable
internal fun MechanicsRecordCard(block: MechanicsBlock.Record, open: (String) -> Unit) {
    MechanicsRecordLayout(
        fieldCount = block.fields.size,
        title = { WikiRichText(block.title, open, Modifier.semantics { heading() }, heading = true) }
    ) { index, modifier ->
        MechanicsEnergyField(block.fields[index], modifier, open)
    }
}

@Composable
internal fun MechanicsRecordLayout(
    fieldCount: Int,
    title: @Composable () -> Unit,
    field: @Composable (Int, Modifier) -> Unit
) {
    MechanicsExhibitCard {
        BoxWithConstraints(Modifier.fillMaxWidth().padding(AppSpacing.large)) {
            val readingWidth = maxWidth / LocalDensity.current.fontScale.coerceAtLeast(1f)
            val columns = if (readingWidth >= 268.dp) 2 else 1
            if (fieldCount == 1 && columns == 2) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(AppSpacing.medium),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(Modifier.weight(1f)) { title() }
                    field(0, Modifier.weight(1f))
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.medium)) {
                    title()
                    (0 until fieldCount).chunked(columns).forEach { fields ->
                        val equalHeight = fields.size > 1
                        Row(
                            Modifier.fillMaxWidth().then(if (equalHeight) Modifier.height(IntrinsicSize.Min) else Modifier),
                            horizontalArrangement = Arrangement.spacedBy(AppSpacing.medium)
                        ) {
                            val tileModifier = if (equalHeight) Modifier.weight(1f).fillMaxHeight() else Modifier.weight(1f)
                            fields.forEach { index -> field(index, tileModifier) }
                            if (fields.size < columns) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MechanicsEnergyField(field: GuideField, modifier: Modifier, open: (String) -> Unit) {
    val typography = MaterialTheme.typography
    val value = field.value.text
    val plainValue = field.value.spans.none { it.url != null || it.bold }
    if (plainValue) {
        SelectionContainer(modifier) {
            TacticalSpecTile(field.label, value, Modifier.fillMaxSize())
        }
    } else {
        // Rich cells need the same frame while keeping their spans and links.
        TacticalSpecTileFrame(modifier, highlighted = false) {
            Text(field.label, style = typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            WikiRichText(
                content = field.value,
                onOpenLink = open,
                style = typography.titleSmall.tacticalTabular().copy(fontWeight = FontWeight.SemiBold)
            )
        }
    }
}
