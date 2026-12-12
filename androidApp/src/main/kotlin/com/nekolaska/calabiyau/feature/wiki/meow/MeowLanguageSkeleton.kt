package com.nekolaska.calabiyau.feature.wiki.meow

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.nekolaska.calabiyau.core.ui.ShimmerGroup
import com.nekolaska.calabiyau.feature.wiki.tips.QuoteLine
import com.nekolaska.calabiyau.feature.wiki.tips.QuoteReaderList
import com.nekolaska.calabiyau.feature.wiki.tips.QuoteSectionHeader
import com.nekolaska.calabiyau.feature.wiki.tips.RandomQuoteCard

@Composable
internal fun MeowLanguageSkeleton(modifier: Modifier = Modifier) = ShimmerGroup {
    QuoteReaderList(modifier, loadingDescription = "正在加载喵言喵语") {
        item { RandomQuoteCard(title = "随机喵言喵语") }
        item { QuoteSectionHeader("", 0, null) }
        item { QuoteLine(bullet = false) }
        repeat(2) {
            item { MeowGroupHeader() }
            items(4) { QuoteLine() }
        }
    }
}
