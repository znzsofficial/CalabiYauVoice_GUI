package com.nekolaska.calabiyau.feature.wiki.achievement

import android.content.res.Configuration
import android.graphics.BitmapFactory
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MotionScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.tooling.preview.Preview
import coil3.annotation.ExperimentalCoilApi
import coil3.asImage
import coil3.compose.AsyncImagePreviewHandler
import coil3.compose.LocalAsyncImagePreviewHandler
import com.materialkolor.Contrast
import com.materialkolor.DynamicMaterialExpressiveTheme
import com.materialkolor.PaletteStyle
import com.materialkolor.dynamiccolor.ColorSpec
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.core.ui.LocalShimmerPhase
import com.nekolaska.calabiyau.core.ui.rememberLoadState
import com.nekolaska.calabiyau.feature.wiki.achievement.model.ACHIEVEMENT_PAGE_NAME
import com.nekolaska.calabiyau.feature.wiki.achievement.model.ACHIEVEMENT_PAGE_URL
import com.nekolaska.calabiyau.feature.wiki.achievement.model.AchievementItem
import com.nekolaska.calabiyau.feature.wiki.achievement.model.AchievementPage
import com.nekolaska.calabiyau.feature.wiki.achievement.model.AchievementSection
import com.nekolaska.calabiyau.feature.wiki.hub.LocalHasWallpaper
import data.ApiResult

@Preview(name = "首载 · 浅色", widthDp = 360, heightDp = 760, uiMode = Configuration.UI_MODE_NIGHT_NO, locale = "zh-rCN")
@Preview(name = "首载 · 深色", widthDp = 360, heightDp = 760, uiMode = Configuration.UI_MODE_NIGHT_YES, locale = "zh-rCN")
@Preview(name = "首载 · 窄屏大字号", widthDp = 320, heightDp = 800, fontScale = 1.5f,
    uiMode = Configuration.UI_MODE_NIGHT_YES, locale = "zh-rCN")
@Composable
internal fun AchievementLoadingPreview() = AchievementPreview(loading = true)

@Preview(name = "已加载 · 浅色", widthDp = 360, heightDp = 760, uiMode = Configuration.UI_MODE_NIGHT_NO, locale = "zh-rCN")
@Preview(name = "已加载 · 深色", widthDp = 360, heightDp = 760, uiMode = Configuration.UI_MODE_NIGHT_YES, locale = "zh-rCN")
@Preview(name = "已加载 · 窄屏大字号", widthDp = 320, heightDp = 800, fontScale = 1.5f,
    uiMode = Configuration.UI_MODE_NIGHT_YES, locale = "zh-rCN")
@Composable
internal fun AchievementLoadedPreview() = AchievementPreview(loading = false)

@Preview(name = "已加载 · AMOLED 高对比壁纸", widthDp = 390, heightDp = 760,
    uiMode = Configuration.UI_MODE_NIGHT_YES, locale = "zh-rCN")
@Composable
internal fun AchievementAmoledWallpaperPreview() = AchievementPreview(loading = false, amoledWallpaper = true)

@Preview(name = "部分资料可读", widthDp = 320, heightDp = 760, fontScale = 1.5f, locale = "en")
@Composable
internal fun AchievementPartialPreview() = AchievementPreview(loading = false, partial = true)

@Preview(name = "部分资料 · AMOLED 壁纸", widthDp = 390, heightDp = 760,
    uiMode = Configuration.UI_MODE_NIGHT_YES, locale = "zh-rCN")
@Composable
internal fun AchievementPartialWallpaperPreview() = AchievementPreview(loading = false, amoledWallpaper = true, partial = true)

@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalCoilApi::class)
@Composable
private fun AchievementPreview(loading: Boolean, amoledWallpaper: Boolean = false, partial: Boolean = false) {
    val state = rememberLoadState(
        initial = if (loading) samplePage.copy(sections = emptyList()) else samplePage,
        initiallyLoaded = !loading,
        reloadOnEnter = partial,
        cachedFetch = { ApiResult.Success(samplePage) },
        fetch = { ApiResult.Success(samplePage, isPartial = partial) }
    )
    val shimmerPhase = remember { mutableFloatStateOf(0.35f) }
    val resources = LocalResources.current
    val previewHandler = remember(resources) {
        AsyncImagePreviewHandler {
            BitmapFactory.decodeResource(resources, R.drawable.achievement_preview_medal).asImage()
        }
    }
    DynamicMaterialExpressiveTheme(
        seedColor = Color(0xFF586698),
        motionScheme = MotionScheme.expressive(),
        isDark = amoledWallpaper || isSystemInDarkTheme(),
        isAmoled = amoledWallpaper,
        style = PaletteStyle.TonalSpot,
        contrastLevel = Contrast.Default.value,
        specVersion = ColorSpec.SpecVersion.SPEC_2025,
        animate = false
    ) {
        CompositionLocalProvider(
            LocalShimmerPhase provides shimmerPhase,
            LocalHasWallpaper provides amoledWallpaper,
            LocalAsyncImagePreviewHandler provides previewHandler
        ) {
            val backdrop = if (amoledWallpaper) {
                Modifier.background(Brush.horizontalGradient(0.48f to Color.White, 0.52f to Color.Black))
            } else Modifier
            Box(Modifier.fillMaxSize().then(backdrop)) {
                AchievementPageLayout(state, onBack = {}, onOpenWikiUrl = {})
            }
        }
    }
}

// Representative entries from the Wiki snapshot (oldid 89474). The first medal has a local
// copy of its Wiki thumbnail; the next entry exercises the normal missing-art fallback.
private const val SAMPLE_MEDAL_URL = "https://patchwiki.biligame.com/images/klbq/f/fb/lb6joz90pvbxdh0lllmh5trg9zfmhnw.png"

private val firstCombatBadge = AchievementItem(
    category = "战斗勋章",
    level = "等级1成就",
    name = "弱者为何要战斗",
    flavorText = "【……因为不战斗就无法生存！】",
    condition = "在任意匹配比赛中，全场总伤害高于100，且全场第一达成5次",
    imageUrl = null,
    fileName = null
)

private val samplePage = AchievementPage(
    title = ACHIEVEMENT_PAGE_NAME,
    wikiUrl = ACHIEVEMENT_PAGE_URL,
    sections = listOf(
        AchievementSection(firstCombatBadge.category, listOf(
            firstCombatBadge.copy(imageUrl = SAMPLE_MEDAL_URL, fileName = "勋章_33100011.png"),
            firstCombatBadge.copy(
                name = "为我臣服",
                flavorText = "【跪下吧，这是你应得的。】",
                condition = "在一般爆破/排位爆破的匹配比赛中，全场击倒多于3次，且次数最多达成5次"
            ),
            firstCombatBadge.copy(level = "等级2成就", condition = firstCombatBadge.condition.replace("5次", "15次")),
            firstCombatBadge.copy(level = "等级3成就", condition = firstCombatBadge.condition.replace("5次", "50次")),
            firstCombatBadge.copy(level = "等级4成就", condition = firstCombatBadge.condition.replace("5次", "100次"))
        )),
        AchievementSection("荣耀成就", listOf(
            firstCombatBadge.copy(
                category = "荣耀成就",
                name = "卡丘友人帐",
                flavorText = "【我是一位普通的卡丘人，能告诉我你的名字吗？】",
                condition = "拥有10名好友"
            )
        )),
        AchievementSection("光辉事迹", listOf(
            firstCombatBadge.copy(
                category = "光辉事迹",
                level = null,
                name = "引航之路",
                flavorText = "【漫漫长路，感谢有你。】",
                condition = "玩家账号等级100级"
            )
        ))
    )
)
