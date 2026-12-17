package com.nekolaska.calabiyau.feature.wiki.balance

import androidx.compose.runtime.*
import com.nekolaska.calabiyau.core.export.CsvExportOption
import com.nekolaska.calabiyau.core.export.CsvExportSheet
import com.nekolaska.calabiyau.core.export.rememberCsvExporter

/** Register the picker even during a cold reload. The pending private file belongs to the exporter. */
@Composable
internal fun balanceExportAction(visible: BalanceExport?): (() -> Unit)? {
    val exporter = rememberCsvExporter()
    var current by remember { mutableStateOf<BalanceExport?>(null) }
    current?.let { preview ->
        val groups = preview.groups
        CsvExportSheet(
            exporter = exporter,
            title = "导出表格（CSV）",
            options = listOf(CsvExportOption(
                title = if (preview.trend) "跨赛季趋势" else "当前平衡排名",
                rows = preview.rows,
                columns = groups.sumOf { it.second.size },
                summary = preview.summary,
                filename = preview.filename,
                actionLabel = "保存 CSV",
                snapshot = preview.snapshot
            )),
            fieldGroups = groups.map { (label, fields) -> label to fields.joinToString("、") },
            onDismiss = { current = null }
        )
    }
    return if (visible == null) null else ({ current = visible })
}
