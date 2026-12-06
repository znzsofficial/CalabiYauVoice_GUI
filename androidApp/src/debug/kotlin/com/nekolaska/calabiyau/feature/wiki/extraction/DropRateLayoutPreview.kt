package com.nekolaska.calabiyau.feature.wiki.extraction

import android.content.res.Configuration
import android.graphics.BitmapFactory
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.tooling.preview.Preview
import coil3.annotation.ExperimentalCoilApi
import coil3.asImage
import coil3.compose.AsyncImagePainter
import coil3.compose.AsyncImagePreviewHandler
import coil3.compose.LocalAsyncImagePreviewHandler
import coil3.decode.DataSource
import coil3.request.SuccessResult
import com.nekolaska.calabiyau.core.ui.OfflineBanner
import com.nekolaska.calabiyau.core.ui.rememberLoadState
import com.nekolaska.calabiyau.feature.wiki.extraction.model.*
import com.nekolaska.calabiyau.feature.wiki.extraction.parser.qualityCode
import data.ApiResult
import java.io.File
import java.math.BigDecimal

// 升变反查修订 121832：切割器的三条记录原值，保留同名的两种来源。
private val sampleRates = listOf(
    DropRate("晶骸核心（阶段 6·升变）", "Boss阶段", 3, "升变", BigDecimal("1.7537273964925453")),
    DropRate("战车", "野怪掉落容器", 3, "升变", BigDecimal("1.0512725968461822")),
    DropRate("战车", "晶源体", 3, "升变", BigDecimal("1.0512725968461822"))
)

// 升变反查修订 121830：超载核心【破晓】的八条记录均低于 0.001%。
private val lowRates = listOf(
    "特种装备箱" to "0.0007826709953033129",
    "加强装备箱" to "0.0007826709819966992",
    "标准装备箱" to "0.0007826709819966992",
    "临时收纳格" to "0.000052200316177315085",
    "物料柜" to "0.000052200316177315085",
    "设备安置仓" to "0.000052200316177315085",
    "便携式勤务箱" to "0.00005220031555090751",
    "储运箱" to "0.00005220031555090751"
).map { (source, rate) -> DropRate(source, "地图场景容器", 4, "升变", BigDecimal(rate), "升变新增") }

@Preview(name = "单件抽中率 · 浅色", widthDp = 390, heightDp = 650, locale = "zh-rCN")
@Preview(name = "单件抽中率 · 窄屏大字号", widthDp = 320, heightDp = 650, fontScale = 1.5f, locale = "zh-rCN")
@Preview(name = "单件抽中率 · 深色", widthDp = 480, heightDp = 650, uiMode = Configuration.UI_MODE_NIGHT_YES, locale = "zh-rCN")
@Composable
internal fun DropRateLayoutPreview() = RatePreview()

@Preview(name = "单件抽中率 · AMOLED 大字号 · 极低概率", widthDp = 320, heightDp = 650, fontScale = 1.5f, locale = "zh-rCN")
@Composable
internal fun DropRateAmoledLayoutPreview() = RatePreview(amoled = true, item = "超载核心【破晓】", quality = "完美", rows = lowRates)

@Preview(name = "单件抽中率 · 首次加载", widthDp = 390, heightDp = 650, locale = "zh-rCN")
@Composable
internal fun DropRateLoadingLayoutPreview() = RatePreview(loading = true)

@Composable
private fun RatePreview(
    amoled: Boolean = false, loading: Boolean = false,
    item: String = "切割器", quality: String = "卓越", rows: List<DropRate> = sampleRates
) {
    val rates = rememberLoadState(if (loading) emptyList() else rows, enabled = false, initiallyLoaded = !loading,
        cachedFetch = { ApiResult.Success(rows) }, fetch = { ApiResult.Success(rows) })
    LookupPreview(DropDifficulty.RISE, DropTask.ITEMS, amoled) {
        ExtractionDropLookupList(emptyMap(), item, quality, {}, {}, artwork = previewArtwork,
            rates = rates, onShowRates = {})
    }
}

@Preview(name = "候选容器 · 旧版样本", widthDp = 320, heightDp = 650, fontScale = 1.5f, locale = "zh-rCN")
@Composable
internal fun DropCandidateLayoutPreview() = LookupPreview(DropDifficulty.LEGACY, DropTask.ITEMS) {
    ExtractionDropLookupList(historicalLookup, "标准弦能节点", "Q3 卓越", {}, {}, artwork = previewArtwork,
        rates = null, onShowRates = {}, status = { OfflineBanner(ageMs = 0) })
}

@Preview(name = "按来源 · 旧版样本", widthDp = 390, heightDp = 650, locale = "zh-rCN")
@Composable
internal fun DropSourceLayoutPreview() = LookupPreview(DropDifficulty.LEGACY, DropTask.SOURCES) {
    ExtractionDropBrowser(historicalRecords, previewArtwork, onSelect = { _, _ -> })
}

@Preview(name = "按来源 · 首次加载", widthDp = 320, heightDp = 650, fontScale = 1.5f, locale = "zh-rCN")
@Composable
internal fun DropSourceLoadingLayoutPreview() = LookupPreview(DropDifficulty.PEAK, DropTask.SOURCES) {
    ExtractionDropBrowser(emptyList(), DropArtworkIndex.Empty, loading = true, onSelect = { _, _ -> })
}

@Preview(name = "筛选 · 品质与固定底栏", widthDp = 320, heightDp = 450, fontScale = 1.5f, locale = "zh-rCN")
@Composable
internal fun DropQualityFilterLayoutPreview() = ExtractionPreviewTheme(amoled = true) {
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        val colors = MaterialTheme.colorScheme
        DropFilterSheetBody("物品品质", "全部品质", historicalLookup.keys.map { it.qualityLabel }.distinct(),
            selected = "Q3 卓越", onSelect = {}, onDismiss = {}, qualityDot = { label, selected ->
                catalogQualityMark(qualityCode(label), if (selected) colors.primaryContainer else colors.surfaceContainerLow)
            })
    }
}

@Preview(name = "筛选 · 来源与零掉落", widthDp = 320, heightDp = 450, fontScale = 1.5f, locale = "zh-rCN")
@Composable
internal fun DropCandidateFilterLayoutPreview() = ExtractionPreviewTheme {
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        DropFilterSheetBody("筛选来源", "全部来源类别", historicalContainers.map { it.filterCategory }.distinct(),
            selected = "地图场景容器", onSelect = {}, onDismiss = {}, includeZero = true)
    }
}

@OptIn(ExperimentalCoilApi::class)
@Composable
private fun LookupPreview(
    difficulty: DropDifficulty, task: DropTask, amoled: Boolean = false, content: @Composable () -> Unit
) = ExtractionPreviewTheme(amoled) {
    // Use an optional local copy of the exact Wiki art in Layoutlib, without substituting unrelated icons.
    val imageHandler = remember {
        val cachedArtwork = mapOf(
            cutterUrl to previewBitmap("WIKI_DROP_PREVIEW_CUTTER"),
            nodeUrl to previewBitmap("WIKI_DROP_PREVIEW_NODE")
        )
        AsyncImagePreviewHandler { _, request ->
            val bitmap = cachedArtwork[request.data.toString()]
            if (bitmap == null) AsyncImagePainter.State.Loading(null)
            else AsyncImagePainter.State.Success(
                BitmapPainter(bitmap.asImageBitmap()), SuccessResult(bitmap.asImage(), request, DataSource.MEMORY)
            )
        }
    }
    CompositionLocalProvider(LocalAsyncImagePreviewHandler provides imageHandler) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column {
                DropScopeControls(difficulty, showLegacy = true, selectedTask = task, onSelectTask = {}, onSelectDifficulty = {})
                Box(Modifier.weight(1f)) { content() }
            }
        }
    }
}

private fun previewBitmap(variable: String) = runCatching {
    System.getenv(variable)?.let { path -> File(path).inputStream().use(BitmapFactory::decodeStream) }
}.getOrNull()

// 物资图鉴修订 121890，与样本中两件物资的品质相符。
private const val cutterUrl = "https://patchwiki.biligame.com/images/klbq/thumb/d/d8/78v2byqy3qpnvo2tbug9z9ykoin50fj.png/120px-%E5%BC%A6%E6%BA%AF%E6%88%98%E7%BA%BF%E5%9B%BE%E6%A0%87_4041314.png"
private const val nodeUrl = "https://patchwiki.biligame.com/images/klbq/thumb/9/9d/7w288mt19tv3tfo0n5o9rta1553wtjp.png/120px-%E5%BC%A6%E6%BA%AF%E6%88%98%E7%BA%BF%E5%9B%BE%E6%A0%87_4040101.png"
private val previewArtwork = buildDropArtworkIndex(listOf(
    ExtractionEntry("4041314", "切割器", "材料", 3, "卓越", cutterUrl),
    ExtractionEntry("4040101", "标准弦能节点", "材料", 3, "卓越", nodeUrl)
))

// 掉落全表修订 119486：两个旧版容器的完整名单、编号和件数概率。
private val historicalContainers = listOf(
    ExtractionEntry(
        id = "container:20306", name = "晶骸核心（阶段 6）", category = "首领掉落容器",
        containerId = "20306", type = ExtractionEntryType.DROP_POOL, dropCountState = DropCountState.POSITIVE,
        fields = listOf(ExtractionField("件数概率", "3 件 50%、4 件 30%、5 件 15%、6 件 5%")),
        dropPoolGroups = listOf(
            ExtractionDropPoolGroup("Q5 臻藏", listOf("强效弦能节点", "强效解算序列"), 5),
            ExtractionDropPoolGroup("Q4 完美", listOf("优质弦能节点", "优质解算序列", "稳态序列膜"), 4),
            ExtractionDropPoolGroup("Q3 卓越", listOf("标准弦能节点", "标准解算序列", "富集弦流体"), 3),
            ExtractionDropPoolGroup("Q2 精致", listOf("轻量弦流体"), 2)
        )
    ),
    ExtractionEntry(
        id = "container:13010", name = "弹药仓", category = "地图场景容器",
        containerId = "13010", type = ExtractionEntryType.DROP_POOL, dropCountState = DropCountState.POSITIVE,
        fields = listOf(ExtractionField("件数概率", "4 件 100%")),
        dropPoolGroups = listOf(ExtractionDropPoolGroup("Q1 优秀", listOf("轻型弹药", "标准弹药", "重型弹药", "霰弹弹药", "狙击弹药"), 1))
    )
)
private val historicalRecords = dropSourceRecords(historicalContainers, emptyList())
private val historicalLookup = buildDropLookup(historicalContainers)
