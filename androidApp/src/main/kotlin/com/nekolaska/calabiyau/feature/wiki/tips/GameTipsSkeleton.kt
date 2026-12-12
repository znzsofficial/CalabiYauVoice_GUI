package com.nekolaska.calabiyau.feature.wiki.tips

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.nekolaska.calabiyau.core.ui.ShimmerGroup

@Composable
internal fun GameTipsSkeleton(modifier: Modifier = Modifier) = ShimmerGroup {
    QuoteReaderList(modifier, loadingDescription = "正在加载游戏Tips") {
        item { RandomQuoteCard(title = "随机游戏Tips") }
        item { QuoteSectionHeader("", 0, null) }
        items(10) { QuoteLine() }
    }
}
