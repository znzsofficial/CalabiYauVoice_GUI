package com.nekolaska.calabiyau.feature.wiki.tips

import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.core.ui.ApiResourceContent
import com.nekolaska.calabiyau.core.ui.RetryWikiReadOnReconnect
import com.nekolaska.calabiyau.core.ui.WikiPageTopBar
import com.nekolaska.calabiyau.core.ui.catalogKeys
import com.nekolaska.calabiyau.core.ui.rememberLoadState
import com.nekolaska.calabiyau.core.ui.rememberPlainTextClipboardCopier
import com.nekolaska.calabiyau.core.ui.rememberSnackbarLauncher
import com.nekolaska.calabiyau.feature.wiki.hub.WikiReadingScaffold
import com.nekolaska.calabiyau.feature.wiki.hub.wikiReadingTopBarColors
import com.nekolaska.calabiyau.feature.wiki.tips.api.GameTipsApi
import com.nekolaska.calabiyau.feature.wiki.tips.model.GAME_TIPS_PAGE_URL
import com.nekolaska.calabiyau.feature.wiki.tips.model.GameTipsSection

@Composable
fun GameTipsScreen(
    onBack: () -> Unit,
    onOpenWikiUrl: (String) -> Unit
) {
    val strings = LocalResources.current
    val showSnack = rememberSnackbarLauncher()
    val copyText = rememberPlainTextClipboardCopier { showSnack(strings.getString(R.string.extras_copied)) }
    val state = rememberLoadState(
        initial = emptyList<GameTipsSection>(),
        cachedFetch = { GameTipsApi.fetch(cacheOnly = true) },
        fetch = { force -> GameTipsApi.fetch(forceRefresh = force, allowMemoryCache = false) }
    )
    RetryWikiReadOnReconnect(state)

    WikiReadingScaffold(
        topBar = {
            WikiPageTopBar(
                title = strings.getString(R.string.ui_offline_tips), onBack = onBack,
                onRefresh = { state.reload(forceRefresh = true) }, refreshEnabled = !state.isLoading,
                wikiUrl = GAME_TIPS_PAGE_URL, onOpenWikiUrl = onOpenWikiUrl,
                colors = wikiReadingTopBarColors()
            )
        }
    ) { innerPadding ->
        ApiResourceContent(
            state = state,
            modifier = Modifier.padding(innerPadding).consumeWindowInsets(innerPadding),
            loading = { mod -> GameTipsSkeleton(mod) }
        ) { sections ->
            val tips = remember(sections) { sections.flatMap { it.tips } }
            val sectionKeys = remember(sections) { catalogKeys(sections, GameTipsSection::title) }
            var randomTip by remember(sections) { mutableStateOf(tips.randomOrNull()) }

            QuoteReaderList {
                if (tips.isNotEmpty()) {
                    item(key = "random-game-tip") {
                        val tip = randomTip ?: return@item
                        RandomQuoteCard(
                            title = strings.getString(R.string.extras_random_tip),
                            quote = tip,
                            onRefresh = { randomTip = tips.random() },
                            onCopy = { copyText(strings.getString(R.string.extras_tip), tip) }
                        )
                    }
                }
                sections.forEachIndexed { index, section ->
                    val key = sectionKeys[index]
                    item(key = key) { QuoteSectionHeader(section.title, section.tips.size, Icons.Outlined.Lightbulb) }
                    quoteLines(key, section.tips) { copyText(strings.getString(R.string.extras_tip), it) }
                }
            }
        }
    }
}
