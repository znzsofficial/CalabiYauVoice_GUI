package com.nekolaska.calabiyau.feature.wiki.extraction

import android.content.res.Configuration
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.materialkolor.Contrast
import com.materialkolor.DynamicMaterialExpressiveTheme
import com.materialkolor.PaletteStyle
import com.materialkolor.dynamiccolor.ColorSpec
import com.nekolaska.calabiyau.feature.wiki.extraction.model.ExtractionCatalogKind
import com.nekolaska.calabiyau.feature.wiki.extraction.model.ExtractionEntry
import com.nekolaska.calabiyau.feature.wiki.extraction.model.ExtractionField

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ExtractionPreviewTheme(amoled: Boolean = false, content: @Composable () -> Unit) {
    val dark = amoled || isSystemInDarkTheme()
    DynamicMaterialExpressiveTheme(
        seedColor = if (dark) Color(0xFF0F9D58) else Color(0xFFE91E63),
        motionScheme = MotionScheme.expressive(),
        isDark = dark,
        isAmoled = amoled,
        style = PaletteStyle.TonalSpot,
        contrastLevel = Contrast.Default.value,
        specVersion = ColorSpec.SpecVersion.SPEC_2025,
        animate = false,
        content = content
    )
}

private val previewMaterials = listOf(
    ExtractionEntry("material-1", "晶核储能内芯", "材料", 2, "精致", fields = listOf(ExtractionField("价值", "20758"))),
    ExtractionEntry("material-2", "集弦器", "材料", 2, "精致", fields = listOf(ExtractionField("价值", "0"))),
    ExtractionEntry("material-3", "弦元精工组件", "材料", 4, "完美"),
    ExtractionEntry("material-4", "阵列礼盒", "贵重物品", 5, "臻藏", fields = listOf(ExtractionField("价值", "12万")))
)

@Preview(name = "物资 · 浅色", widthDp = 390, heightDp = 620, locale = "zh-rCN")
@Preview(name = "物资 · 窄屏大字号", widthDp = 320, heightDp = 660, fontScale = 1.5f, locale = "zh-rCN")
@Preview(name = "物资 · 深色", widthDp = 480, heightDp = 620, uiMode = Configuration.UI_MODE_NIGHT_YES, locale = "zh-rCN")
@Composable
internal fun ExtractionCatalogLayoutPreview() {
    ExtractionPreviewTheme {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            LazyVerticalGrid(
                columns = extractionItemGridCells(),
                contentPadding = PaddingValues(12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    ExtractionBrowseControls("", {}, "搜索物资", "4 项物资",
                        listOf(ExtractionFilterCondition("能量") {}), onOpenFilters = {})
                }
                items(previewMaterials, key = { it.id }) { ExtractionItemCard(ExtractionCatalogKind.LOOT, it) {} }
            }
        }
    }
}

@Preview(name = "物资 · 首次加载", widthDp = 390, heightDp = 620, locale = "zh-rCN")
@Composable
internal fun ExtractionCatalogLoadingPreview() {
    ExtractionPreviewTheme {
        Surface(color = MaterialTheme.colorScheme.background) { ExtractionCatalogSkeleton(ExtractionCatalogKind.LOOT) }
    }
}

@Preview(name = "配件 · Q8 窄屏大字号", widthDp = 320, heightDp = 650, fontScale = 1.5f, locale = "zh-rCN")
@Preview(name = "配件 · Q8 深色", widthDp = 480, heightDp = 620, uiMode = Configuration.UI_MODE_NIGHT_YES, locale = "zh-rCN")
@Composable
internal fun ExtractionAttachmentDetailPreview() {
    val attachment = ExtractionEntry(
        id = "attachment-preview", name = "自动维护", category = "护甲插件", quality = 8, qualityLabel = "Q8",
        imageUrl = "file:///missing-extraction-preview.png",
        fields = listOf(ExtractionField("实际效果", "护甲恢复速度提升。"), ExtractionField("适用", "超弦装甲"),
            ExtractionField("售价", "0"), ExtractionField("搜刮耗时", "0.17s"))
    )
    ExtractionPreviewTheme {
        Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
            ExtractionItemDetailPanel(attachment, ExtractionCatalogKind.ATTACHMENTS, {}, {}, {})
        }
    }
}
