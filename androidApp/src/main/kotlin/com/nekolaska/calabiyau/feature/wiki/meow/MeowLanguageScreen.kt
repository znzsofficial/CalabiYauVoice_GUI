package com.nekolaska.calabiyau.feature.wiki.meow

import androidx.compose.ui.platform.LocalResources
import com.nekolaska.calabiyau.R
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Article
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Pets
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nekolaska.calabiyau.core.ui.ApiResourceContent
import com.nekolaska.calabiyau.core.ui.WikiPageTopBar
import com.nekolaska.calabiyau.core.ui.RetryWikiReadOnReconnect
import com.nekolaska.calabiyau.core.ui.catalogKeys
import com.nekolaska.calabiyau.core.ui.rememberLoadState
import com.nekolaska.calabiyau.core.ui.rememberPlainTextClipboardCopier
import com.nekolaska.calabiyau.core.ui.rememberSnackbarLauncher
import com.nekolaska.calabiyau.core.ui.AppShapes
import com.nekolaska.calabiyau.core.ui.ShimmerBox
import com.nekolaska.calabiyau.core.ui.SkeletonTextLine
import com.nekolaska.calabiyau.feature.wiki.hub.WikiReadingScaffold
import com.nekolaska.calabiyau.feature.wiki.hub.wikiReadingTopBarColors
import com.nekolaska.calabiyau.feature.wiki.meow.api.MeowLanguageApi
import com.nekolaska.calabiyau.feature.wiki.meow.model.MEOW_LANGUAGE_PAGE_URL
import com.nekolaska.calabiyau.feature.wiki.meow.model.MeowLanguageGroup
import com.nekolaska.calabiyau.feature.wiki.meow.model.MeowLanguageSection
import com.nekolaska.calabiyau.feature.wiki.tips.QuoteReaderList
import com.nekolaska.calabiyau.feature.wiki.tips.QuoteSectionHeader
import com.nekolaska.calabiyau.feature.wiki.tips.RandomQuoteCard
import com.nekolaska.calabiyau.feature.wiki.tips.quoteLines

@Composable
fun MeowLanguageScreen(
    onBack: () -> Unit,
    onOpenWikiUrl: (String) -> Unit
) {
    val strings = LocalResources.current
    val showSnack = rememberSnackbarLauncher()
    val copyText = rememberPlainTextClipboardCopier { showSnack(strings.getString(R.string.extras_copied)) }
    val state = rememberLoadState(
        initial = emptyList<MeowLanguageSection>(),
        cachedFetch = { MeowLanguageApi.fetch(cacheOnly = true) },
        fetch = { force -> MeowLanguageApi.fetch(forceRefresh = force, allowMemoryCache = false) }
    )
    RetryWikiReadOnReconnect(state)

    WikiReadingScaffold(
        topBar = {
            WikiPageTopBar(
                title = strings.getString(R.string.extras_meow), onBack = onBack,
                onRefresh = { state.reload(forceRefresh = true) }, refreshEnabled = !state.isLoading,
                wikiUrl = MEOW_LANGUAGE_PAGE_URL, onOpenWikiUrl = onOpenWikiUrl,
                colors = wikiReadingTopBarColors()
            )
        }
    ) { innerPadding ->
        ApiResourceContent(
            state = state,
            modifier = Modifier.padding(innerPadding).consumeWindowInsets(innerPadding),
            loading = { mod -> MeowLanguageSkeleton(mod) }
        ) { sections ->
            val sectionKeys = remember(sections) { catalogKeys(sections, MeowLanguageSection::title) }
            val groupKeys = remember(sections) { sections.map { catalogKeys(it.groups, MeowLanguageGroup::title) } }
            val quotes = remember(sections) {
                sections.flatMap { section ->
                    section.groups.flatMap { group -> group.lines }
                }
            }
            var randomQuote by remember(sections) { mutableStateOf(quotes.randomOrNull()) }

            QuoteReaderList {
                if (quotes.isNotEmpty()) {
                    item(key = "random-meow-quote") {
                        val quote = randomQuote ?: return@item
                        RandomQuoteCard(
                            title = strings.getString(R.string.extras_random_meow),
                            quote = quote,
                            refreshLabel = strings.getString(R.string.extras_another),
                            onRefresh = { randomQuote = quotes.random() },
                            onCopy = { copyText(strings.getString(R.string.extras_meow), quote) }
                        )
                    }
                }
                sections.forEachIndexed { index, section ->
                    val key = sectionKeys[index]
                    item(key = "section:$key") {
                        QuoteSectionHeader(
                            title = section.title,
                            count = section.groups.sumOf { it.lines.size } + section.intro.size,
                            icon = if (section.title == "说明") Icons.AutoMirrored.Outlined.Article else Icons.Outlined.Pets
                        )
                    }
                    quoteLines("intro:$key", section.intro)
                    section.groups.forEachIndexed { groupIndex, group ->
                        val groupKey = "group:$key:${groupKeys[index][groupIndex]}"
                        item(key = groupKey) { MeowGroupHeader(group.title) }
                        quoteLines(groupKey, group.lines) { copyText(strings.getString(R.string.extras_meow), it) }
                    }
                }
            }
        }
    }
}

@Composable
internal fun MeowGroupHeader(title: String? = null) {
    val style = MaterialTheme.typography.titleMedium
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (title == null) {
            ShimmerBox(Modifier.size(32.dp), AppShapes.chip)
            SkeletonTextLine(widthFraction = 0.6f, height = with(LocalDensity.current) { style.lineHeight.toDp() })
        } else {
            Surface(shape = AppShapes.chip, color = MaterialTheme.colorScheme.secondaryContainer) {
                Icon(Icons.Outlined.ChatBubbleOutline, null, Modifier.padding(7.dp).size(18.dp))
            }
            Text(title, style = style, fontWeight = FontWeight.Bold)
        }
    }
}
