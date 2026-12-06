package com.nekolaska.calabiyau.feature.wiki.extraction.equipment

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.nekolaska.calabiyau.feature.wiki.extraction.ExtractionBrowseControls
import com.nekolaska.calabiyau.feature.wiki.extraction.ExtractionFilterCondition
import com.nekolaska.calabiyau.feature.wiki.extraction.ExtractionPreviewTheme
import com.nekolaska.calabiyau.feature.wiki.extraction.equipment.model.*

// Local UI fixtures: distinct named Q5/Q8, an explicit zero and an unpublished price.
private val armorBase = EquipmentVariant(
    id = 4074002,
    quality = EquipmentQuality(1, "优秀"),
    imageUrl = "file:///missing-equipment-preview.png",
    description = "用于弦溯战线的超弦装甲。",
    stats = EquipmentStats.Armor("45", "0", "0%", "2×2", "3.8"),
    extraStats = emptyMap(),
    value = "2万",
    tags = listOf("防具"),
    sourceTags = mapOf("用途" to "售价 1200"),
    lootText = "出现率 0%",
    weight = "3.8",
    searchTimeCentiseconds = "17",
    numericValue = 19831,
    numericRate = 0.0
)
private val legendary = armorBase.copy(id = 4074006, quality = EquipmentQuality(5, "传说"), value = "0", numericValue = 0)
private val collectible = armorBase.copy(
    id = 4074007, quality = EquipmentQuality(8, "臻藏"), value = null, numericValue = null,
    stats = EquipmentStats.Armor("90", "20", null, "2×2", "3.8")
)
private val armor = EquipmentSeries("armor-preview", "适应性超弦装甲", "适应性超弦装甲", listOf(armorBase, legendary, collectible))
private val guns = EquipmentSeries(
    "gun-preview", "伏闪", "突击步枪", armor.variants.mapIndexed { index, item ->
        item.copy(id = 4000030 + index, imageUrl = null, tags = listOf("突击步枪"),
            stats = EquipmentStats.Gun("28.5", "720", "30 发", "67", "75", "72"))
    }
)

@Preview(name = "枪械 · 细框列表 · 浅色", widthDp = 390, heightDp = 560, locale = "zh-rCN")
@Preview(name = "枪械 · 细框列表 · 深色", widthDp = 480, heightDp = 560, uiMode = Configuration.UI_MODE_NIGHT_YES, locale = "zh-rCN")
@Composable
internal fun EquipmentListLayoutPreview() {
    ExtractionPreviewTheme {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            LazyColumn(contentPadding = equipmentListPadding, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    ExtractionBrowseControls("", {}, "搜索枪械、弹药或来源", "1 种枪械",
                        listOf(ExtractionFilterCondition("突击步枪") {}), onOpenFilters = {})
                }
                item { EquipmentSeriesCard(EquipmentKind.GUNS, EquipmentRow(guns, guns.variants.first()), EquipmentSort.DEFAULT) {} }
            }
        }
    }
}

@Preview(name = "枪械 · 首次加载", widthDp = 390, heightDp = 560, locale = "zh-rCN")
@Composable
internal fun EquipmentLoadingLayoutPreview() {
    ExtractionPreviewTheme {
        Surface(color = MaterialTheme.colorScheme.background) { EquipmentSkeleton(EquipmentKind.GUNS, Modifier) }
    }
}

@Preview(name = "防具 · 对比 · 320dp 大字号", widthDp = 320, heightDp = 700, fontScale = 1.5f, locale = "zh-rCN")
@Preview(name = "防具 · 对比 · 宽屏深色", widthDp = 520, heightDp = 700, uiMode = Configuration.UI_MODE_NIGHT_YES, locale = "zh-rCN")
@Composable
internal fun EquipmentComparisonPreview() = EquipmentComparisonExample(amoled = false)

@Preview(name = "防具 · 对比 · AMOLED", widthDp = 390, heightDp = 700, uiMode = Configuration.UI_MODE_NIGHT_YES, locale = "zh-rCN")
@Composable
internal fun EquipmentComparisonAmoledPreview() = EquipmentComparisonExample(amoled = true)

@Composable
private fun EquipmentComparisonExample(amoled: Boolean) {
    var current by remember { mutableStateOf(legendary) }
    var peer by remember { mutableStateOf<EquipmentVariant?>(collectible) }
    ExtractionPreviewTheme(amoled) {
        Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
            EquipmentDetailPanel(EquipmentKind.ARMOR, armor, current, peer, isActive = { true },
                onSelect = { current = it }, onCompare = { peer = it }, onOriginal = {}, onDismiss = {}, onPreview = {})
        }
    }
}

@Preview(name = "防具 · 筛选固定底栏", widthDp = 320, heightDp = 375, fontScale = 1.5f, locale = "zh-rCN")
@Composable
internal fun EquipmentFilterLayoutPreview() {
    val page = EquipmentPage(listOf(armor), listOf(armor.category), armor.variants.map { it.quality })
    var category by remember { mutableStateOf<String?>(armor.category) }
    var quality by remember { mutableStateOf<Int?>(8) }
    var sort by remember { mutableStateOf(EquipmentSort.VALUE) }
    val hasOptions = category != null || quality != null || sort != EquipmentSort.DEFAULT
    ExtractionPreviewTheme {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surfaceContainerLow) {
            EquipmentFilterPanel(EquipmentKind.ARMOR, page, category, quality, sort,
                onCategory = { category = it }, onQuality = { quality = it }, onSort = { sort = it },
                onReset = if (hasOptions) ({ category = null; quality = null; sort = EquipmentSort.DEFAULT }) else null,
                onDismiss = {})
        }
    }
}
