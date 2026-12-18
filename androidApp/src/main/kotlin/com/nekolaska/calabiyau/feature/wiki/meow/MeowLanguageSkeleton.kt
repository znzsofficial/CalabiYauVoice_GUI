package com.nekolaska.calabiyau.feature.wiki.meow

import androidx.compose.ui.platform.LocalResources
import com.nekolaska.calabiyau.R
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.nekolaska.calabiyau.core.ui.ShimmerGroup
import com.nekolaska.calabiyau.feature.wiki.tips.QuoteLine
import com.nekolaska.calabiyau.feature.wiki.tips.QuoteReaderList
import com.nekolaska.calabiyau.feature.wiki.tips.QuoteSectionHeader
import com.nekolaska.calabiyau.feature.wiki.tips.RandomQuoteCard

@Composable
internal fun MeowLanguageSkeleton(modifier: Modifier = Modifier) = ShimmerGroup {
    val strings = LocalResources.current
    QuoteReaderList(modifier, loadingDescription = strings.getString(R.string.extras_load_meow)) {
        item { RandomQuoteCard(title = strings.getString(R.string.extras_random_meow)) }
        item { QuoteSectionHeader("", 0, null) }
        item { QuoteLine(bullet = false) }
        repeat(2) {
            item { MeowGroupHeader() }
            items(4) { QuoteLine() }
        }
    }
}
