package com.nekolaska.calabiyau.feature.wiki.hub

import android.content.res.Configuration
import android.graphics.BitmapFactory
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.tooling.preview.Preview
import com.nekolaska.calabiyau.core.ui.LocalSnackbarHostState
import com.nekolaska.calabiyau.core.ui.rememberLoadState
import com.nekolaska.calabiyau.core.wiki.reading.GuideSpan
import com.nekolaska.calabiyau.core.wiki.reading.GuideText
import com.nekolaska.calabiyau.feature.wiki.beginner.BeginnerGuidePageLayout
import com.nekolaska.calabiyau.feature.wiki.beginner.model.BeginnerGuidePage
import com.nekolaska.calabiyau.feature.wiki.beginner.model.GuideBlock
import com.nekolaska.calabiyau.feature.wiki.beginner.model.GuideSection
import com.nekolaska.calabiyau.feature.wiki.gamesettings.PcGameSettingsPageLayout
import com.nekolaska.calabiyau.feature.wiki.gamesettings.model.PcGameSettingsPage
import com.nekolaska.calabiyau.feature.wiki.gamesettings.model.PcSettingField
import com.nekolaska.calabiyau.feature.wiki.gamesettings.model.PcSettingsBlock
import com.nekolaska.calabiyau.feature.wiki.gamesettings.model.PcSettingsSection
import com.nekolaska.calabiyau.feature.wiki.gamesettings.model.PcSettingsView
import data.ApiResult
import java.io.File

private val settingsSample = PcGameSettingsPage(listOf(
    PcSettingsSection("intro", "启动模式", PcSettingsView.KNOWLEDGE, listOf(
        PcSettingsBlock.Text("start", "DX11 和 DX12", "游戏默认使用DX11模式启动，可选择DX12启动。"),
        PcSettingsBlock.Text("compare", "DX11 和 DX12",
            "简单来说，DX11追求的是“易用与普适”，让开发者能轻松地为广泛的硬件带来稳定的表现；" +
                "而DX12追求的是“极致与控制”，将性能的缰绳完全交到开发者手中，以期释放现代多核CPU和GPU的全部潜力。"),
        PcSettingsBlock.Reference("ratio", "渲染比例对照", "质量档位", "质量",
            listOf(PcSettingField("DLSS 渲染比例", "66.7%"), PcSettingField("XeSS 渲染比例", "66.7%")))
    )),
    PcSettingsSection("recommendations", "画质推荐设置", PcSettingsView.RECOMMENDATIONS, listOf(
        PcSettingsBlock.Setting("screen", "显示", "显示模式", listOf(
            PcSettingField("推荐", "DX11模式启动：全屏\nDX12模式启动：无边框"),
            PcSettingField("说明", "在现代 DX12 游戏中，即便你选择“全屏”选项，它通常也只是一个模拟模式。")
        ), recommendationCategory = "显示", isQuickReference = true)
    ))
))

private val guideSample = BeginnerGuidePage(listOf(
    GuideSection("intro", "这是一款怎样的游戏", listOf(
        GuideBlock.Heading("intro-heading", "这是一款怎样的游戏"),
        GuideBlock.Paragraph("intro-paragraph", GuideText(listOf(
            GuideSpan("《卡拉彼丘》是一款二次元风格的第三人称战术竞技射击游戏。玩家将扮演不同的"),
            GuideSpan("超弦体", url = "https://wiki.biligame.com/klbq/超弦体"),
            GuideSpan("，利用专属武器、角色技能和弦化机制，与其他玩家进行团队对抗。")
        ))),
        GuideBlock.Paragraph("intro-perspective", GuideText(listOf(GuideSpan(
            "如果你之前玩过《无畏契约》《CS2》等 FPS 游戏，那么在开始游玩前，最好先了解一下两种射击游戏在视角和战斗方式上的区别。"
        )))),
        GuideBlock.Paragraph("intro-tips", GuideText(listOf(GuideSpan(
            "尤其是在 TPS 游戏中，视野、站位、掩体利用和信息判断同样是非常重要的能力。"
        ))))
    )),
    GuideSection("version", "我该下哪个版本", listOf(GuideBlock.Heading("version-heading", "我该下哪个版本")))
))

@Preview(widthDp = 320, heightDp = 680, fontScale = 1.5f, locale = "zh-rCN")
@Composable
internal fun PcReadingKnowledgePreview() = SettingsReadingPreview(PcSettingsView.KNOWLEDGE)

@Preview(widthDp = 390, heightDp = 650, uiMode = Configuration.UI_MODE_NIGHT_YES, locale = "zh-rCN")
@Composable
internal fun PcReadingRecommendationsPreview() = SettingsReadingPreview(PcSettingsView.RECOMMENDATIONS)

@Composable
private fun SettingsReadingPreview(view: PcSettingsView) {
    val state = rememberLoadState(settingsSample, enabled = false, initiallyLoaded = true,
        cachedFetch = { ApiResult.Success(settingsSample) }, fetch = { ApiResult.Success(settingsSample) })
    ReadingPreviewWallpaper { PcGameSettingsPageLayout(state, onBack = {}, onOpenWikiUrl = {}, initialView = view) }
}

@Preview(widthDp = 390, heightDp = 650, uiMode = Configuration.UI_MODE_NIGHT_YES, locale = "zh-rCN")
@Composable
internal fun GuideReadingWallpaperPreview() = GuideReadingPreview(true)

@Preview(widthDp = 390, heightDp = 650, locale = "zh-rCN")
@Composable
internal fun GuideReadingPlainPreview() = GuideReadingPreview(false)

@Composable
private fun GuideReadingPreview(wallpaper: Boolean) {
    val state = rememberLoadState(guideSample, enabled = false, initiallyLoaded = true,
        cachedFetch = { ApiResult.Success(guideSample) }, fetch = { ApiResult.Success(guideSample) })
    ReadingPreviewWallpaper(wallpaper) { BeginnerGuidePageLayout(state, onBack = {}, onOpenWikiUrl = {}) }
}

/** Layoutlib can use a local wallpaper; Android Studio falls back to deterministic contrast blocks. */
@Composable
private fun ReadingPreviewWallpaper(wallpaper: Boolean = true, content: @Composable () -> Unit) {
    val localArt = remember(wallpaper) {
        if (!wallpaper) null else System.getenv("WIKI_READING_PREVIEW_WALLPAPER")?.let { path ->
            runCatching { File(path).inputStream().use { BitmapFactory.decodeStream(it)?.asImageBitmap() } }.getOrNull()
        }
    }
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()) {
        CompositionLocalProvider(
            LocalHasWallpaper provides wallpaper,
            LocalSnackbarHostState provides remember { SnackbarHostState() }
        ) {
            Box(Modifier.fillMaxSize()) {
                if (localArt != null) Image(localArt, null, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
                else if (wallpaper) Canvas(Modifier.matchParentSize()) {
                    drawRect(Color(0xFF171A35))
                    drawCircle(Color(0xFFFDF0CA), radius = size.width * .68f, center = Offset(size.width * .8f, size.height * .26f))
                    drawRect(Color(0xFF59728B), topLeft = Offset(0f, size.height * .52f), size = Size(size.width, size.height * .48f))
                    drawCircle(Color(0xFF252355), radius = size.width * .65f, center = Offset(size.width * .7f, size.height * .85f))
                }
                content()
            }
        }
    }
}
