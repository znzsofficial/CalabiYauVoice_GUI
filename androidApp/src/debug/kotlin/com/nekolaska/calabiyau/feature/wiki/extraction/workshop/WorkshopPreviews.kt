package com.nekolaska.calabiyau.feature.wiki.extraction.workshop

import android.content.res.Configuration
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import com.nekolaska.calabiyau.core.ui.LocalShimmerPhase
import com.nekolaska.calabiyau.feature.wiki.extraction.ExtractionOriginalButton
import com.nekolaska.calabiyau.feature.wiki.extraction.ExtractionPreviewTheme
import com.nekolaska.calabiyau.feature.wiki.extraction.ExtractionSheetBody
import com.nekolaska.calabiyau.feature.wiki.extraction.ExtractionSheetFooter
import com.nekolaska.calabiyau.feature.wiki.extraction.workshop.model.*

@Preview(name = "工坊配方 · 浅色", widthDp = 390, heightDp = 680, locale = "zh-rCN")
@Preview(name = "工坊配方 · 窄屏大字号", widthDp = 320, heightDp = 680, fontScale = 1.5f, locale = "zh-rCN")
@Composable
internal fun WorkshopReadyPreview() = WorkshopPagePreview(WorkshopTab.RECIPES)

@Preview(name = "工坊配方 · 浅色首载", widthDp = 390, heightDp = 680, locale = "zh-rCN")
@Preview(name = "工坊配方 · 窄屏大字号首载", widthDp = 320, heightDp = 680, fontScale = 1.5f, locale = "zh-rCN")
@Composable
internal fun WorkshopLoadingPreview() = WorkshopPagePreview(WorkshopTab.RECIPES, loading = true)

@Preview(name = "工坊舱室", widthDp = 320, heightDp = 600, fontScale = 1.5f, locale = "zh-rCN")
@Composable
internal fun WorkshopRoomsReadyPreview() = WorkshopPagePreview(WorkshopTab.ROOMS)

@Preview(name = "工坊舱室 · 首载", widthDp = 320, heightDp = 600, fontScale = 1.5f, locale = "zh-rCN")
@Composable
internal fun WorkshopRoomsLoadingPreview() = WorkshopPagePreview(WorkshopTab.ROOMS, loading = true)

@Preview(name = "工坊派驻", widthDp = 320, heightDp = 680, fontScale = 1.5f, locale = "zh-rCN")
@Composable
internal fun WorkshopStaffReadyPreview() = WorkshopPagePreview(WorkshopTab.STAFF)

@Preview(name = "工坊派驻 · 首载", widthDp = 320, heightDp = 680, fontScale = 1.5f, locale = "zh-rCN")
@Composable
internal fun WorkshopStaffLoadingPreview() = WorkshopPagePreview(WorkshopTab.STAFF, loading = true)

@Preview(name = "工坊装修", widthDp = 320, heightDp = 600, fontScale = 1.5f, locale = "zh-rCN")
@Composable
internal fun WorkshopDecorReadyPreview() = WorkshopPagePreview(WorkshopTab.DECOR)

@Preview(name = "工坊装修 · 首载", widthDp = 320, heightDp = 600, fontScale = 1.5f, locale = "zh-rCN")
@Composable
internal fun WorkshopDecorLoadingPreview() = WorkshopPagePreview(WorkshopTab.DECOR, loading = true)

@Preview(name = "工坊配方详情 · 窄屏大字号", widthDp = 320, heightDp = 640, fontScale = 1.5f, locale = "zh-rCN")
@Preview(name = "工坊配方详情 · 深色", widthDp = 390, heightDp = 620, uiMode = Configuration.UI_MODE_NIGHT_YES, locale = "zh-rCN")
@Composable
internal fun WorkshopRecipeDetailPreview() = RecipeDetailPreview(amoled = false)

@Preview(name = "工坊配方详情 · AMOLED 大字号", widthDp = 320, heightDp = 640, fontScale = 1.5f,
    uiMode = Configuration.UI_MODE_NIGHT_YES, locale = "zh-rCN")
@Composable
internal fun WorkshopRecipeAmoledPreview() = RecipeDetailPreview(amoled = true)

@Composable
private fun RecipeDetailPreview(amoled: Boolean) {
    var tier by remember { mutableStateOf(watchmanRecipe.tiers.last()) }
    ExtractionPreviewTheme(amoled) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surfaceContainerLow) {
            // Use the sheet's actual list and action bar without opening a preview window.
            ExtractionSheetBody(footer = { ExtractionSheetFooter("关闭", {}) { ExtractionOriginalButton({}) } }) {
                workshopRecipeDetails(watchmanRecipe, tier, "弦能缓冲翼甲") { quality ->
                    tier = watchmanRecipe.tiers.first { it.quality == quality }
                }
            }
        }
    }
}

@Composable
private fun WorkshopPagePreview(initialTab: WorkshopTab, loading: Boolean = false) {
    var tab by rememberSaveable { mutableStateOf(initialTab) }
    var query by rememberSaveable { mutableStateOf("") }
    var staffGroup by rememberSaveable { mutableStateOf(WORKSHOP_STAFF_ROSTER) }
    var decorGroup by rememberSaveable { mutableStateOf(WORKSHOP_DECOR_FURNITURE) }
    val shimmerPhase = remember { mutableFloatStateOf(0.32f) }
    ExtractionPreviewTheme {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column {
                WorkshopTabs(tab) { tab = it }
                if (loading) {
                    CompositionLocalProvider(LocalShimmerPhase provides shimmerPhase) { WorkshopSkeleton(tab) }
                } else {
                    when (tab) {
                        WorkshopTab.RECIPES -> WorkshopRecipes(sampleWorkshop, query, { true }, { query = it }, {}, {})
                        WorkshopTab.ROOMS -> WorkshopRooms(sampleWorkshop, {}, {})
                        WorkshopTab.STAFF -> WorkshopStaff(sampleWorkshop, staffGroup) { staffGroup = it }
                        WorkshopTab.DECOR -> WorkshopDecorations(sampleWorkshop, decorGroup) { decorGroup = it }
                    }
                }
            }
        }
    }
}

// Entries excerpted from Wiki revision 121849. Layoutlib can show the normal image fallback offline.
private val watchmanRecipe = WorkshopRecipe(
    room = "武器制造舱",
    category = "突击步枪",
    name = "警探",
    range = "优秀 → 传说",
    image = "https://patchwiki.biligame.com/images/klbq/thumb/2/25/fd33kgpqcgf6pbmkqhvm91yt6cq0ztn.png/204px-%E5%BC%A6%E6%BA%AF%E6%88%98%E7%BA%BF%E5%9B%BE%E6%A0%87_4000001.png",
    tiers = listOf(
        previewTier("优秀", 1, "10 分", 10, "限量版小熊玩偶" to 1, "涂鸦罐" to 1),
        previewTier("精致", 1, "20 分", 20, "超级能量包" to 1, "邮票" to 1, "涂鸦罐" to 2),
        previewTier("卓越", 1, "30 分", 30, "涂鸦罐" to 7, "穿梭轻轨模型" to 1),
        previewTier("完美", 2, "40 分", 40, "优质解算序列" to 1, "快速分离器" to 3, "压合弹仓" to 2, "辅助动力" to 1),
        previewTier("臻藏", 3, "46 分", 46, "强效解算序列" to 1, "脉冲匕首" to 1, "调和滴液" to 4, "切割器" to 2),
        previewTier("传说", 3, "50 分", 50, "强效解算序列" to 1, "枫叶装饰" to 3, "弦能缓冲翼甲" to 1, "脉冲匕首" to 1)
    )
)

private val sampleWorkshop = WorkshopPage(
    recipes = listOf(
        watchmanRecipe,
        WorkshopRecipe("器具研发舱", "背包", "旗舰款序列转容背包", "完美",
            "https://patchwiki.biligame.com/images/klbq/thumb/6/64/enegld6ivqp2dmn0d15dvcbvpdksigg.png/80px-%E5%BC%A6%E6%BA%AF%E6%88%98%E7%BA%BF%E5%9B%BE%E6%A0%87_4020008.png",
            listOf(previewTier("完美", 2, "1 小时 20 分", 80, "优质弦能节点" to 1, "蝴蝶结" to 6, "防护袖套" to 2, "辅助动力" to 1))),
        WorkshopRecipe("医疗保障舱", "扩容道具", "仓库扩容模组", "完美", null,
            listOf(previewTier("完美", 2, "40 分", 40, "凝态晶体" to 1)))
    ),
    rooms = listOf(
        WorkshopRoom(WorkshopCard("指挥中枢", "默认开放", "本舱不生产物品，升级后提升功能",
            "承担航行操控、管控各个工坊建设与生产的进度。解锁：武器制造舱LV1"), emptyList()),
        WorkshopRoom(WorkshopCard("武器制造舱", "需解锁", "可建造：突击步枪、微型冲锋枪、狙击枪、神射手武器、霰弹枪、轻机枪、便携武器",
            "在此制造、维护、升级枪械、配件与高级子弹。"), emptyList()),
        WorkshopRoom(WorkshopCard("器具研发舱", "需解锁", "可建造：防具、背包",
            "在此研发、制作防具、背包与其他战备物资。"), emptyList())
    ),
    staffNotes = "派驻到舱室后，角色会按自带增益加快该舱室的制作速度。所有角色的能源上限都是 100、恢复 600/秒，差别只在自带增益。",
    staff = listOf(
        WorkshopCard("米雪儿·李", "能源 100", "工作能力", "调遣任意舱室后，每次制作物品时速度提升 1%"),
        WorkshopCard("奥黛丽", "能源 100", "后勤支持、工作能力",
            "调遣后，同舱室其他角色每次制作少消耗 1 点专注；调遣任意舱室后，每次制作物品时速度提升 1%"),
        WorkshopCard("玛德蕾娜", "能源 100", "枪械能手、工作能力",
            "调遣到武器制造舱后，每次制作物品时速度提升 3%；调遣任意舱室后，每次制作物品时速度提升 1%")
    ),
    buffs = listOf(
        WorkshopBuff("枪械能手", "调遣到武器制造舱后，每次制作物品时速度提升 3%", "武器制造舱"),
        WorkshopBuff("技术能手", "调遣到器具研发舱后，每次制作物品时速度提升 3%", "器具研发舱")
    ),
    decorations = listOf(
        DecorationGroup(WORKSHOP_DECOR_FURNITURE, "家具全部用于休闲区，共 16 件。",
            listOf("初始硬装", "大沙发（带茶几）", "墙面隔断", "硬装（三面墙+天花板+地面）", "懒人沙发", "墙面绿植")
                .map { WorkshopCard(it, "", "", "") }),
        DecorationGroup(WORKSHOP_DECOR_SETS,
            "套装沿用了另一套房间名，对应关系（套装名＝舱室名）：总控室＝指挥中枢、武器工坊＝武器制造舱、研发工坊＝器具研发舱、医疗器械所＝医疗保障舱、后勤保障室＝仓储中心、藏品馆＝收藏厅、活动室＝休闲区。",
            listOf(WorkshopCard("总控室初始房间", "精致", "", ""), WorkshopCard("暖木晨光套装", "卓越", "", "含 22 件家具"))),
        DecorationGroup(WORKSHOP_DECOR_COLLECTIBLES, "第 1 赛季珍藏品，共 4 件。\n\n（另有 7 件名称尚未公布。）",
            listOf("「火力大喵」", "「科斯迷特」", "「心海」", "「银河」").map { WorkshopCard(it, "", "", "") })
    )
)

private fun previewTier(quality: String, level: Int, duration: String, energy: Int, vararg materials: Pair<String, Int>) =
    RecipeTier(quality, "Lv.$level", RecipeCost.Listed(materials.map { (name, amount) -> WorkshopMaterial(name, amount) }), duration, energy)
