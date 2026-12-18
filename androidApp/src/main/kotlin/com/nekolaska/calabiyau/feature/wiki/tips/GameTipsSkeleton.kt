package com.nekolaska.calabiyau.feature.wiki.tips

import androidx.compose.ui.platform.LocalResources
import com.nekolaska.calabiyau.R
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.nekolaska.calabiyau.core.ui.ShimmerGroup

@Composable
internal fun GameTipsSkeleton(modifier: Modifier = Modifier) = ShimmerGroup {
    val strings = LocalResources.current
    QuoteReaderList(modifier, loadingDescription = strings.getString(R.string.extras_load_tips)) {
        item { RandomQuoteCard(title = strings.getString(R.string.extras_random_tip)) }
        item { QuoteSectionHeader("", 0, null) }
        items(10) { QuoteLine() }
    }
}
