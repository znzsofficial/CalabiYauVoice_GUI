package com.nekolaska.calabiyau.feature.wiki.game

import android.content.res.Configuration
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.nekolaska.calabiyau.core.wiki.reading.GuideSpan
import com.nekolaska.calabiyau.core.wiki.reading.GuideText
import com.nekolaska.calabiyau.feature.wiki.game.model.FieldGuideBlock
import com.nekolaska.calabiyau.feature.wiki.game.model.FieldGuideChapter
import com.nekolaska.calabiyau.feature.wiki.game.model.GameModeDetail

// A local excerpt from revision 121618; no page or image requests during preview.
private val catalysts = FieldGuideChapter("催化能力", listOf(
    FieldGuideBlock(FieldGuideBlock.Kind.TEXT, GuideText(listOf(GuideSpan("局内可携带 5 类催化能力，每类占用一个槽位；同类型的高品质催化会覆盖低品质催化。"))))
) + listOf(
    "疾风催化" to "移动速度 +7%", "贪食催化" to "吞噬意识团获得的质量 +9%", "稳质催化" to "因质量衰减损失的质量 -10%",
    "巨噬催化" to "初始质量 +50%", "引力催化" to "吞噬意识团的范围 +5%"
).map { (name, effect) ->
    FieldGuideBlock(FieldGuideBlock.Kind.RECORD, GuideText(listOf(
        GuideSpan("能力：", bold = true), GuideSpan("$name\n"), GuideSpan("效果：", bold = true), GuideSpan(effect)
    )))
})

@Preview(widthDp = 320, heightDp = 600, fontScale = 1.5f, locale = "zh-rCN")
@Preview(widthDp = 480, heightDp = 600, uiMode = Configuration.UI_MODE_NIGHT_YES, locale = "zh-rCN")
@Composable
internal fun QiuqiuModeReaderPreview() {
    ModePreviewSurface {
        ModeReader(GameModeDetail(
            name = "丘丘大作战",
            summary = "",
            winCondition = "• 时间结束时，质量越大，排名越高。",
            settings = "• 模式地图：晶源演算域\n• 模式解锁等级：3级\n• 每局6分钟，共40名玩家自由混战、无队伍机制。",
            maps = emptyList(),
            wikiUrl = "",
            chapters = listOf(catalysts),
            tutorial = "引航者操纵模拟晶源体吞噬地图中诞生的意识团或其他引航者的模拟晶源体来增加质量；质量越大，速度越慢。分裂或吐出质量可提升速度，但要小心更大的模拟晶源体。",
            mobileOnly = true
        ), onMap = {}, onOpenLink = {})
    }
}

@Preview(widthDp = 320, heightDp = 600, fontScale = 1.5f, locale = "zh-rCN")
@Preview(widthDp = 480, heightDp = 600, uiMode = Configuration.UI_MODE_NIGHT_YES, locale = "zh-rCN")
@Composable
internal fun QiuqiuCatalystPreview() {
    ModePreviewSurface { FieldGuideChapterPage(catalysts, onOpenLink = {}) }
}

@Composable
private fun ModePreviewSurface(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()) {
        Surface(content = content)
    }
}
