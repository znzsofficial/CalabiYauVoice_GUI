package com.nekolaska.calabiyau.core.export

import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.nekolaska.calabiyau.R
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nekolaska.calabiyau.core.ui.*

internal data class CsvExportOption(
    val title: String,
    val rows: Int,
    val columns: Int,
    val summary: List<String>,
    val filename: String,
    val actionLabel: String,
    val snapshot: () -> String
)

@Composable
internal fun CsvExportSheet(
    title: String,
    options: List<CsvExportOption>,
    fieldGroups: List<Pair<String, String>>,
    onDismiss: () -> Unit,
    exporter: CsvExporter,
    source: (@Composable () -> Unit)? = null,
    sourceAction: (@Composable () -> Unit)? = null
) {
    val type = MaterialTheme.typography
    val colors = MaterialTheme.colorScheme
    var expanded by rememberSaveable { mutableStateOf(false) }
    val expansion = stringResource(if (expanded) R.string.csv_expanded else R.string.csv_collapsed)
    WikiSheetFrame(onDismiss) {
        Column(Modifier.fillMaxWidth().heightIn(max = 720.dp)) {
            Column(
                Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(title, style = type.titleLarge, fontWeight = FontWeight.Bold)
                options.forEachIndexed { index, option ->
                    TacticalCard(accentColor = colors.primary.takeIf { index == 0 }) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                itemVerticalAlignment = Alignment.CenterVertically) {
                                Text(option.title, style = type.titleMedium, fontWeight = FontWeight.Bold)
                                TacticalBadge(pluralStringResource(R.plurals.csv_rows, option.rows, option.rows), highlighted = index == 0, tabular = true)
                                TacticalBadge(pluralStringResource(R.plurals.csv_columns, option.columns, option.columns), tabular = true)
                            }
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                option.summary.filter(String::isNotBlank).forEach {
                                    Text(it, color = colors.onSurfaceVariant, style = type.bodyMedium.tacticalTabular())
                                }
                            }
                            CsvExportButton(option, prominent = index == 0, exporter = exporter)
                        }
                    }
                }
                TacticalCard(compact = true, containerColor = colors.surfaceContainer, border = TacticalStyle.tileBorder()) {
                    Column(Modifier.fillMaxWidth()) {
                        Surface(
                            onClick = { expanded = !expanded },
                            color = colors.surfaceContainer,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                .semantics { stateDescription = expansion }
                        ) {
                            Row(
                                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(stringResource(R.string.csv_fields, options.first().columns), Modifier.weight(1f),
                                    style = type.labelLarge.tacticalTabular(), fontWeight = FontWeight.SemiBold)
                                Icon(Icons.Outlined.ExpandMore, null, Modifier.rotate(if (expanded) 180f else 0f),
                                    tint = colors.onSurfaceVariant)
                            }
                        }
                        if (expanded) {
                            HorizontalDivider(color = TacticalStyle.dividerColor())
                            Column(
                                Modifier.fillMaxWidth().padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                fieldGroups.forEach { [label, fields] ->
                                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(label, style = type.labelLarge, fontWeight = FontWeight.SemiBold)
                                        Text(fields, style = type.bodySmall.tacticalTabular(), color = colors.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    }
                }
                source?.invoke()
                Spacer(Modifier.height(2.dp))
            }
            HorizontalDivider(color = TacticalStyle.dividerColor())
            FlowRow(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.End,
                itemVerticalAlignment = Alignment.CenterVertically
            ) {
                sourceAction?.invoke()
                Spacer(Modifier.width(8.dp))
                FilledTonalButton(onDismiss, Modifier.heightIn(min = 48.dp), shape = TacticalStyle.tileShape) {
                    Text(stringResource(R.string.core_ui_close))
                }
            }
        }
    }
}
