package com.nekolaska.calabiyau.feature.wiki.game

import android.content.res.Configuration
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.nekolaska.calabiyau.core.ui.rememberLoadState
import com.nekolaska.calabiyau.core.wiki.reading.GuideSpan
import com.nekolaska.calabiyau.core.wiki.reading.GuideText
import com.nekolaska.calabiyau.feature.wiki.extraction.model.extractionArticleUrl
import com.nekolaska.calabiyau.feature.wiki.game.model.FieldGuideBlock
import com.nekolaska.calabiyau.feature.wiki.game.model.FieldGuideBlock.Kind
import com.nekolaska.calabiyau.feature.wiki.game.model.FieldGuideChapter
import com.nekolaska.calabiyau.feature.wiki.game.model.MobileGameModes
import com.nekolaska.calabiyau.feature.wiki.game.model.MobileGameModesPage
import com.nekolaska.calabiyau.feature.wiki.game.model.modeArticleTitle
import data.ApiResult

// A readable excerpt of Wiki 121610 for the two native views. No network in Preview.
private val samplePage = MobileGameModesPage(listOf(
    FieldGuideChapter("弦能匹配", supported("超弦推进", "极限推进", "一般爆破", "无限团竞", "个人乱斗")),
    rankSample("弦能排位", listOf("超弦推进", "极限推进", "一般爆破", "无限团竞"), ""),
    rankSample("晶源排位", listOf("晶源感染"), "_2"),
    FieldGuideChapter("娱乐模式", supported("大头乱斗", "极限刀战")),
    FieldGuideChapter("丘丘大作战", supported("丘丘大作战"))
))

private fun rankSample(name: String, modes: List<String>, suffix: String): FieldGuideChapter {
    val rewardLabel = if (suffix.isEmpty()) "" else "赛季段位奖励"
    val dateHead = "历史赛季时间"
    val rewardHead = "赛季奖励"
    return FieldGuideChapter(name, supported(*modes.toTypedArray()) + listOf(
        heading("规则说明", 3),
        FieldGuideBlock(Kind.TEXT, GuideText(listOf(GuideSpan("当等级到达10级时，即可开启${name}。")))),
        heading(dateHead, 3), sourceLink("查看${dateHead}原文", "$dateHead$suffix"),
        season("26SP6 弦海星歌", "2026年11月19日06:00 ~ 2027年01月21日05:59"),
        season("26SP5 错季花园", "2026年09月17日06:00 ~ 2026年11月19日05:59"),
        heading(rewardHead, 3), sourceLink("查看${rewardHead}原文", "$rewardHead$suffix"),
        heading("弦海星歌$rewardLabel", 4), sourceLink("查看本季段位奖励原文", "弦海星歌$rewardLabel"),
        heading("错季花园$rewardLabel", 4), sourceLink("查看本季段位奖励原文", "错季花园$rewardLabel")
    ))
}

private fun supported(vararg names: String) = listOf(heading("支持模式", 3)) + names.map { title ->
    FieldGuideBlock(Kind.LINK, GuideText(listOf(GuideSpan(title, url = extractionArticleUrl(modeArticleTitle(title))))), isModeButton = true)
}

private fun heading(title: String, level: Int) = FieldGuideBlock(Kind.HEADING, GuideText(listOf(GuideSpan(title))), headingLevel = level)

private fun sourceLink(title: String, fragment: String) =
    FieldGuideBlock(Kind.LINK, GuideText(listOf(GuideSpan(title, url = "${MobileGameModes.overviewUrl}#$fragment"))))

private fun season(name: String, period: String) = FieldGuideBlock(Kind.RECORD, GuideText(listOf(
    GuideSpan("赛季名称：", bold = true), GuideSpan(name), GuideSpan("\n"),
    GuideSpan("起止时间：", bold = true), GuideSpan(period)
)))

@Preview(widthDp = 320, heightDp = 680, fontScale = 1.5f, locale = "zh-rCN")
@Preview(widthDp = 480, heightDp = 680, uiMode = Configuration.UI_MODE_NIGHT_YES, locale = "zh-rCN")
@Composable
internal fun MobileModesDirectoryPreview() = MobileModesPreview(null)

@Preview(widthDp = 320, heightDp = 650, fontScale = 1.5f, locale = "zh-rCN")
@Preview(widthDp = 480, heightDp = 650, uiMode = Configuration.UI_MODE_NIGHT_YES, locale = "zh-rCN")
@Composable
internal fun MobileRankedSeasonsPreview() = MobileModesPreview("晶源排位")

@Composable
private fun MobileModesPreview(chapter: String?) {
    val state = rememberLoadState(samplePage, enabled = false, initiallyLoaded = true,
        cachedFetch = { ApiResult.Success(samplePage) }, fetch = { ApiResult.Success(samplePage) })
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()) {
        MobileGameModesPageLayout(state, onBack = {}, onOpenWikiUrl = {}, onOpenLink = {}, initialChapter = chapter)
    }
}
