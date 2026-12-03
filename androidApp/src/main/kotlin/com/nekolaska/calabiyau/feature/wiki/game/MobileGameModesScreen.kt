package com.nekolaska.calabiyau.feature.wiki.game

import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import com.nekolaska.calabiyau.core.ui.ApiResourceContent
import com.nekolaska.calabiyau.core.ui.BackNavButton
import com.nekolaska.calabiyau.core.ui.OpenWikiActionButton
import com.nekolaska.calabiyau.core.ui.RefreshActionButton
import com.nekolaska.calabiyau.core.ui.rememberLoadState
import com.nekolaska.calabiyau.core.ui.retainedWikiPageError
import com.nekolaska.calabiyau.feature.wiki.game.api.MobileGameModesApi
import com.nekolaska.calabiyau.feature.wiki.game.model.MobileGameModes
import com.nekolaska.calabiyau.feature.wiki.game.model.MobileGameModesPage

@Composable
fun MobileGameModesScreen(onBack: () -> Unit, onOpenWikiUrl: (String) -> Unit, onOpenLink: (String) -> Unit) {
    val state = rememberLoadState(
        initial = MobileGameModesPage(),
        cachedFetch = { MobileGameModesApi.fetch(cacheOnly = true) },
        fetch = { force -> MobileGameModesApi.fetch(forceRefresh = force, allowMemoryCache = false) }
    )
    Scaffold(topBar = {
        TopAppBar(
            title = { Text("移动端战斗模式", fontWeight = FontWeight.Bold) },
            navigationIcon = { BackNavButton(onClick = onBack) },
            actions = {
                RefreshActionButton(onClick = { state.reload(forceRefresh = true) }, enabled = !state.isLoading)
                OpenWikiActionButton(wikiUrl = MobileGameModes.overviewUrl, onOpenWikiUrl = onOpenWikiUrl)
            }
        )
    }) { padding ->
        ApiResourceContent(
            state = state,
            modifier = Modifier.padding(padding).consumeWindowInsets(padding),
            isDataEmpty = { it.chapters.isEmpty() },
            retainedErrorMessage = ::retainedWikiPageError,
            loading = { ModeReaderSkeleton(it, "正在加载移动端战斗模式") }
        ) { page ->
            ModeChapterReader(MobileGameModes.PAGE_NAME, page.chapters, selectorLabel = "分类", onOpenLink = onOpenLink)
        }
    }
}
