package com.nekolaska.calabiyau.feature.wiki.balance

import androidx.compose.ui.platform.LocalResources
import com.nekolaska.calabiyau.R
import androidx.compose.runtime.*
import com.nekolaska.calabiyau.core.i18n.gameName
import com.nekolaska.calabiyau.core.export.CsvExportOption
import com.nekolaska.calabiyau.core.export.CsvExportSheet
import com.nekolaska.calabiyau.core.export.rememberCsvExporter

/** Register the picker even during a cold reload. The pending private file belongs to the exporter. */
@Composable
internal fun balanceExportAction(visible: BalanceExport?): (() -> Unit)? {
    val strings = LocalResources.current
    val exporter = rememberCsvExporter()
    var current by remember { mutableStateOf<BalanceExport?>(null) }
    current?.let { preview ->
        val groups = preview.groups
        CsvExportSheet(
            exporter = exporter,
            title = strings.getString(R.string.csv_title),
            options = listOf(CsvExportOption(
                title = if (preview.trend) strings.getString(R.string.page_csv_trend) else strings.getString(R.string.page_csv_rank),
                rows = preview.rows,
                columns = groups.sumOf { it.second.size },
                summary = preview.displaySummary(),
                filename = preview.filename,
                actionLabel = strings.getString(R.string.page_csv_save),
                snapshot = preview.snapshot
            )),
            fieldGroups = groups.map { [group, fields] ->
                val title = when (group) {
                    BalanceColumnGroup.SCOPE -> R.string.page_scope
                    BalanceColumnGroup.AGENTS -> R.string.page_csv_agents
                    BalanceColumnGroup.METRICS -> R.string.page_csv_metrics
                    BalanceColumnGroup.COMPARISON -> R.string.page_csv_comparison
                }
                strings.getString(title) to fields.joinToString("、")
            },
            onDismiss = { current = null }
        )
    }
    return if (visible == null) null else ({ current = visible })
}

@Composable
private fun BalanceExport.displaySummary(): List<String> {
    val strings = LocalResources.current
    val ranks = scope.ranks.split("、").map { gameName(it) }
    val labels = listOfNotNull(
        seasons, gameName(scope.mode), gameName(scope.map), ranks.joinToString(strings.getString(R.string.page_separator)),
        strings.getString(if (scope.attack) R.string.page_attack else R.string.page_defense)
    )
    return labels + when (val selected = selection) {
        is ExportSelection.Ranking -> {
            val order = if (selected.order == BalanceSortOrder.DESC) R.string.page_desc else R.string.page_asc
            listOfNotNull(
                selected.comparisonCode?.let { strings.getString(R.string.page_vs, "S$it") },
                selected.metric.displayName(strings) + " " + strings.getString(order)
            )
        }
        is ExportSelection.Trend -> listOf(
            strings.getString(R.string.page_agent_count, selected.agentCount),
            strings.getString(R.string.page_csv_status)
        )
    }
}
