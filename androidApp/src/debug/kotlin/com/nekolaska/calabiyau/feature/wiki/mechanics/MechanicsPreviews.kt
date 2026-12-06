package com.nekolaska.calabiyau.feature.wiki.mechanics

import android.content.res.Configuration
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.tooling.preview.Preview
import coil3.annotation.ExperimentalCoilApi
import coil3.asImage
import coil3.compose.AsyncImagePainter
import coil3.compose.AsyncImagePreviewHandler
import coil3.compose.LocalAsyncImagePreviewHandler
import coil3.decode.DataSource
import coil3.request.SuccessResult
import com.materialkolor.Contrast
import com.materialkolor.DynamicMaterialExpressiveTheme
import com.materialkolor.PaletteStyle
import com.materialkolor.dynamiccolor.ColorSpec
import com.nekolaska.calabiyau.core.ui.LocalSnackbarHostState
import com.nekolaska.calabiyau.core.ui.SectionSelectionState
import com.nekolaska.calabiyau.core.ui.rememberLoadState
import com.nekolaska.calabiyau.core.wiki.reading.GuideField
import com.nekolaska.calabiyau.core.wiki.reading.GuideSpan
import com.nekolaska.calabiyau.core.wiki.reading.GuideText
import com.nekolaska.calabiyau.feature.wiki.hub.LocalHasWallpaper
import com.nekolaska.calabiyau.feature.wiki.mechanics.model.MechanicsBlock
import com.nekolaska.calabiyau.feature.wiki.mechanics.model.MechanicsKind
import com.nekolaska.calabiyau.feature.wiki.mechanics.model.MechanicsPage
import com.nekolaska.calabiyau.feature.wiki.mechanics.model.MechanicsSection
import data.ApiResult
import java.io.File

@Preview(name = "弦化 · 窄屏大字号", widthDp = 320, heightDp = 680, fontScale = 1.5f,
    uiMode = Configuration.UI_MODE_NIGHT_NO, locale = "zh-rCN")
@Preview(name = "弦化 · 宽屏深色", widthDp = 840, heightDp = 560, uiMode = Configuration.UI_MODE_NIGHT_YES, locale = "zh-rCN")
@Composable
internal fun MechanicsStringifyPreview() = MechanicsPreview(MechanicsKind.STRINGIFY, stringifySample)

@Preview(name = "超弦体定位 · 窄屏大字号", widthDp = 320, heightDp = 680, fontScale = 1.5f,
    uiMode = Configuration.UI_MODE_NIGHT_NO, locale = "zh-rCN")
@Preview(name = "超弦体定位 · 概览", widthDp = 390, heightDp = 680, locale = "zh-rCN")
@Preview(name = "超弦体定位 · 宽屏深色", widthDp = 840, heightDp = 560, uiMode = Configuration.UI_MODE_NIGHT_YES, locale = "zh-rCN")
@Composable
internal fun MechanicsRolesPreview() = MechanicsPreview(MechanicsKind.ROLES, rolesSample)

@Preview(name = "守护名录 · 单列大字号", widthDp = 320, heightDp = 680, fontScale = 1.5f, locale = "zh-rCN")
@Preview(name = "守护名录 · 双列", widthDp = 390, heightDp = 680, locale = "zh-rCN")
@Preview(name = "守护名录 · 三列深色", widthDp = 840, heightDp = 680, uiMode = Configuration.UI_MODE_NIGHT_YES, locale = "zh-rCN")
@Composable
internal fun MechanicsRoleRosterPreview() = MechanicsPreview(MechanicsKind.ROLES, rolesSample, "守护")

@Preview(name = "弦能增幅 · 能量表大字号", widthDp = 320, heightDp = 760, fontScale = 1.5f, locale = "zh-rCN")
@Preview(name = "弦能增幅 · 宽屏深色", widthDp = 900, heightDp = 760, uiMode = Configuration.UI_MODE_NIGHT_YES, locale = "zh-rCN")
@Composable
internal fun MechanicsAugmentationPreview() = MechanicsPreview(MechanicsKind.AUGMENTATION, augmentationSample, "能量点获得详情")

@Preview(name = "弦能增幅 · 能量表 AMOLED", widthDp = 390, heightDp = 720, uiMode = Configuration.UI_MODE_NIGHT_YES, locale = "zh-rCN")
@Composable
internal fun MechanicsAugmentationAmoledPreview() =
    MechanicsPreview(MechanicsKind.AUGMENTATION, augmentationSample, "能量点获得详情", hasWallpaper = false, amoled = true)

@Preview(name = "弦能增幅 · 配图", widthDp = 390, heightDp = 720, locale = "zh-rCN")
@Composable
internal fun MechanicsIllustrationPreview() = MechanicsPreview(MechanicsKind.AUGMENTATION, augmentationSample)

@Preview(name = "弦化 · 爬墙演示", widthDp = 320, heightDp = 650, fontScale = 1.5f, locale = "zh-rCN")
@Composable
internal fun MechanicsVideoPreview() = MechanicsPreview(MechanicsKind.STRINGIFY, stringifySample, "爬墙")

@Preview(name = "弦化 · 首次加载", widthDp = 390, heightDp = 680, locale = "zh-rCN")
@Composable
internal fun MechanicsStringifyLoadingPreview() = MechanicsPreview(MechanicsKind.STRINGIFY)

@Preview(name = "超弦体定位 · 名录加载", widthDp = 320, heightDp = 680, fontScale = 1.5f, locale = "zh-rCN")
@Preview(name = "超弦体定位 · 三列名录加载", widthDp = 840, heightDp = 680, uiMode = Configuration.UI_MODE_NIGHT_YES, locale = "zh-rCN")
@Composable
internal fun MechanicsRolesLoadingPreview() = MechanicsPreview(MechanicsKind.ROLES, initialSection = "守护")

@Preview(name = "弦能增幅 · 能量表加载", widthDp = 320, heightDp = 760, fontScale = 1.5f, locale = "zh-rCN")
@Composable
internal fun MechanicsAugmentationLoadingPreview() = MechanicsPreview(MechanicsKind.AUGMENTATION, initialSection = "能量点获得详情")

@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalCoilApi::class)
@Composable
private fun MechanicsPreview(
    kind: MechanicsKind,
    page: MechanicsPage = MechanicsPage(),
    initialSection: String? = null,
    hasWallpaper: Boolean = true,
    amoled: Boolean = false
) {
    val state = rememberLoadState(
        initial = page,
        enabled = false,
        initiallyLoaded = !page.isEmpty(),
        cachedFetch = { ApiResult.Success(page) },
        fetch = { ApiResult.Success(page) }
    )
    val selection = remember(initialSection) { SectionSelectionState(initialSection) }
    val wallpaper = remember(hasWallpaper) {
        if (hasWallpaper) previewBitmap("WIKI_READING_PREVIEW_WALLPAPER")?.asImageBitmap() else null
    }
    // Layoutlib uses local art when provided and the normal missing-art slot otherwise.
    val previewHandler = remember {
        val artwork = mapOf(
            michelePortrait to previewBitmap("WIKI_MECHANICS_PREVIEW_PORTRAIT"),
            augmentationThumbnail to previewBitmap("WIKI_MECHANICS_PREVIEW_ILLUSTRATION")
        )
        AsyncImagePreviewHandler { _, request ->
            val bitmap = artwork[request.data.toString()]
            if (bitmap == null) AsyncImagePainter.State.Loading(null)
            else AsyncImagePainter.State.Success(
                BitmapPainter(bitmap.asImageBitmap()), SuccessResult(bitmap.asImage(), request, DataSource.MEMORY)
            )
        }
    }
    DynamicMaterialExpressiveTheme(
        seedColor = Color(0xFF586698),
        motionScheme = MotionScheme.expressive(),
        isDark = amoled || isSystemInDarkTheme(),
        isAmoled = amoled,
        style = PaletteStyle.TonalSpot,
        contrastLevel = Contrast.Default.value,
        specVersion = ColorSpec.SpecVersion.SPEC_2025,
        animate = false
    ) {
        CompositionLocalProvider(
            LocalHasWallpaper provides hasWallpaper,
            LocalAsyncImagePreviewHandler provides previewHandler,
            LocalSnackbarHostState provides remember { SnackbarHostState() }
        ) {
            Box(Modifier.fillMaxSize()) {
                if (wallpaper != null) {
                    Image(wallpaper, null, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
                } else if (hasWallpaper) {
                    Box(Modifier.matchParentSize().background(previewWallpaper))
                }
                MechanicsPageLayout(kind, state, onBack = {}, onOpenWikiUrl = {}, onOpenCharacter = { _, _ -> }, selection = selection)
            }
        }
    }
}

private fun previewBitmap(variable: String) = runCatching {
    System.getenv(variable)?.let { path -> File(path).inputStream().use(BitmapFactory::decodeStream) }
}.getOrNull()

private val previewWallpaper = Brush.horizontalGradient(listOf(Color(0xFF24274B), Color(0xFFE9CD99), Color(0xFF4F6484)))
private const val michelePortrait = "https://patchwiki.biligame.com/images/klbq/thumb/4/49/elxyfk2g5sk0h37uhfg7tub4iwdyhty.png/100px-%E7%B1%B3%E9%9B%AA%E5%84%BF%C2%B7%E6%9D%8E-%E5%8D%8A%E8%BA%AB%E5%9B%BE.png"
private const val augmentationThumbnail = "https://patchwiki.biligame.com/images/klbq/thumb/8/80/gvs1qni8pre9oftgpru2ahgi7jfws6f.png/600px-%E8%B6%85%E5%BC%A6%E8%BF%9B%E5%8C%96-%E6%98%9F%E7%BB%98.png"

// Short excerpts from the offline Wiki captures (117507 and 113939).
private val stringifySample = MechanicsPage(listOf(
    section("概览",
        paragraph("intro", "弦化系统是游戏内一大特色系统，玩家在战斗中可以通过弦化系统进行2D 3D之间的形态转换，以打出更多奇妙的操作。"),
        MechanicsBlock.Text("damage", GuideText(listOf(
            GuideSpan("减小受弹面积，弦化时角色带有33%的减伤效果（减伤对近战武器、"),
            GuideSpan("焚焰者", url = "https://wiki.biligame.com/klbq/焚焰者"),
            GuideSpan("无效）。")
        )), depth = 1, marker = "•"),
        paragraph("formula", "蓝色加点【弦化伤害提升】为加算，即直接增加弦化伤害比例；伤害计算公式为：武器伤害*弦化伤害比例=实际造成伤害。", depth = 2),
        paragraph("movement", "极大的提高机动范围。", depth = 1)
    ),
    section("纸片人", paragraph("paper", "玩家在战斗中可以按键盘的Ctrl键来弦化变成纸片人，如视频展示。"),
        MechanicsBlock.Video("paper-video", "https://www.bilibili.com/video/BV1Ug4y1w7NJ?p=1", "纸片人 · P1")),
    section("爬墙", paragraph("wall", "玩家在靠近部分墙壁时可以按键盘的E键来弦化贴墙或进行爬墙，如视频展示，这样极大的提高了人物的机动性和作战路线的多样性。"),
        MechanicsBlock.Video("wall-video", "https://www.bilibili.com/video/BV1Ug4y1w7NJ?p=2", "爬墙 · P2")),
    section("飘飞", paragraph("glide", "玩家在空中时也可以按Ctrl键来弦化进行飘飞。"),
        MechanicsBlock.Video("glide-video", "https://www.bilibili.com/video/BV1Ug4y1w7NJ?p=3", "飘飞 · P3")),
    section("官方教学视频", MechanicsBlock.Video("video", "https://www.bilibili.com/video/BV1LP411473e?p=1", "官方教学视频 · P1")),
    section("历史更新改动", MechanicsBlock.Heading("date", "2025年3月25日更新"),
        paragraph("history", "弦化减伤比例由40%调整为33%；", depth = 1))
))

private val rolesSample = MechanicsPage(listOf(
    section("概览", MechanicsBlock.Text("intro", GuideText(listOf(
        GuideSpan("目前游戏角色共分为6个角色定位，分别为"),
        GuideSpan("突击", bold = true), GuideSpan("、"), GuideSpan("决斗", bold = true), GuideSpan("、"),
        GuideSpan("守护", bold = true), GuideSpan("、"), GuideSpan("支援", bold = true), GuideSpan("、"),
        GuideSpan("先锋", bold = true), GuideSpan("和"), GuideSpan("控场", bold = true), GuideSpan("。")
    )))),
    section("突击", duty("吸引敌方火力，拉近交战距离，带领队伍突破敌阵。"), character("芙拉薇娅")),
    section("决斗", duty("抢夺交战先手，倾泻输出火力，快速削减敌方人数。"), character("白墨")),
    section("守护", duty("构筑防守阵地，辅助区域作战，延缓敌方进攻节奏。"),
        MechanicsBlock.Text("roster", GuideText(listOf(GuideSpan("定位角色：", bold = true))), depth = 1, marker = "•"),
        character("米雪儿·李", portrait = michelePortrait), character("信"), character("奥黛丽·格罗夫", "奥黛丽"), character("蕾欧娜")),
    section("支援", duty("管控队伍状态，提供团队增益，保障队伍作战能力。"), character("心夏")),
    section("先锋", duty("刺探敌方情报，揭示敌方意图，指明队伍进攻方向。"), character("拉薇")),
    section("控场", duty("改变战场环境，控制战斗节奏，掌握局部战场优势。"), character("伊薇特")),
    section("更新改动历史", MechanicsBlock.Heading("date", "2026年9月15日赛季更新"),
        paragraph("history", "新增职能分类【突击】，明、玛拉、汐、芙拉薇娅的职能由【决斗】调整为【突击】。", depth = 1))
))

// Energy excerpts from revision 115733. The linked value is a fixture for the rich cell layout.
private val augmentationSample = MechanicsPage(listOf(
    section("系统简介",
        paragraph("intro", "弦能增幅网络是游戏内开放的一个武器和角色属性升级系统，"),
        MechanicsBlock.Text("modes", GuideText(listOf(
            GuideSpan("一般爆破", url = "https://wiki.biligame.com/klbq/战斗模式/一般爆破"),
            GuideSpan("、"),
            GuideSpan("极限推进", url = "https://wiki.biligame.com/klbq/战斗模式/极限推进"),
            GuideSpan("、"),
            GuideSpan("弦区争夺", url = "https://wiki.biligame.com/klbq/战斗模式/弦区争夺"),
            GuideSpan("和"),
            GuideSpan("排位爆破", url = "https://wiki.biligame.com/klbq/战斗模式#排位赛"),
            GuideSpan("模式可开启完整的弦能增幅网络，且需要通过每回合的战斗来赚取能量点，通过能量点购买属性进行属性升级。；")
        )), depth = 1, marker = "•"),
        MechanicsBlock.Image("illustration", "超弦进化-星绘.png", augmentationThumbnail,
            "https://wiki.biligame.com/klbq/文件:超弦进化-星绘.png")
    ),
    section("升级项目", paragraph("upgrades", "每个类型升级项目只能二选一，不可两项同时升级。", depth = 1)),
    section("能量点获得详情",
        MechanicsBlock.Heading("demolition", "爆破模式"),
        record("opening", "游戏开局", field("一般爆破模式", "180"), field("排位赛模式", "180")),
        record("round", "回合胜利且生存", field("一般爆破模式", "375"), field("排位赛模式", "250")),
        record("damage", "每造成10点伤害（向上取整十）", field("一般爆破模式", "1"), field("排位赛模式", "1")),
        MechanicsBlock.Heading("push", "极限推进模式"),
        record("push-opening", "游戏开局", field("增加点数", "250")),
        record("time", "时间", field("增加点数", "每5秒增加15")),
        record("cart", "推车", GuideField("增加点数", GuideText(listOf(
            GuideSpan("每行进1米", url = "https://wiki.biligame.com/klbq/战斗模式/极限推进"), GuideSpan("增加3", bold = true)
        )))),
        MechanicsBlock.Heading("occupation", "弦区争夺模式"),
        record("occupation-time", "占点", field("增加点数", "每1秒增加1")),
        MechanicsBlock.Heading("stringer-demolition", "超弦爆破模式"),
        record("stringer-performance", "表现分", field("获得点数", "每1分1点"))
    ),
    section("更新改动历史", MechanicsBlock.Heading("date", "2026年9月16日不停机更新"),
        paragraph("update", "修复了部分模式下【弦能增幅网络】界面交互异常的问题", depth = 1))
))

private fun section(title: String, vararg blocks: MechanicsBlock) = MechanicsSection(title, title, blocks.toList())

private fun character(name: String, label: String = name, portrait: String? = null) = MechanicsBlock.Character(name, name, label, portrait)

private fun record(id: String, title: String, vararg fields: GuideField) =
    MechanicsBlock.Record(id, GuideText(listOf(GuideSpan(title))), fields.toList())

private fun field(label: String, value: String) = GuideField(label, GuideText(listOf(GuideSpan(value))))

private fun paragraph(id: String, text: String, depth: Int = 0) = MechanicsBlock.Text(
    id, GuideText(listOf(GuideSpan(text))), depth = depth, marker = "•".takeIf { depth > 0 }
)

private fun duty(text: String) = MechanicsBlock.Text(
    "duty", GuideText(listOf(GuideSpan("定位职责：", bold = true), GuideSpan(text))), depth = 1, marker = "•"
)
