package com.nekolaska.calabiyau.feature.character.detail

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.nekolaska.calabiyau.core.ui.LoadState
import com.nekolaska.calabiyau.core.ui.RetryWikiReadOnReconnect
import com.nekolaska.calabiyau.core.ui.rememberLoadState
import com.nekolaska.calabiyau.feature.character.detail.CharacterDetailApi.CharacterDetail

internal class CharacterDetailState(
    val article: LoadState<CharacterArticle?>,
    val refreshId: Int
)

@Composable
internal fun rememberCharacterDetailState(name: String): CharacterDetailState = key(name) {
    val loader = CharacterDetailApi.loader
    val cached = remember { loader.cachedArticle(name) }
    var refreshId by remember { mutableIntStateOf(0) }
    val article = rememberLoadState<CharacterArticle?>(
        initial = cached,
        initiallyLoaded = cached != null,
        reloadOnEnter = cached == null,
        cachedFetch = { loader.article(name, cacheOnly = true) },
        fetch = { force ->
            if (force) refreshId++
            loader.article(name, forceRefresh = force)
        }
    )
    RetryWikiReadOnReconnect(article)
    remember(article, refreshId) { CharacterDetailState(article, refreshId) }
}

internal class CharacterPresentation(
    val detail: CharacterDetail,
    val settingAge: Long?,
    val settingsPending: Boolean,
    val showSettingLoadError: Boolean,
    val retrySettings: () -> Unit
)

/** Start only once the article is readable. A new body can reuse the same in-flight settings read. */
@Composable
internal fun CharacterDetailState.rememberPresentation(body: CharacterArticle): CharacterPresentation {
    val loader = CharacterDetailApi.loader
    val settings = key(refreshId) {
        val known = remember { loader.knownSettings() }
        val state = rememberLoadState<CharacterSettingsSnapshot?>(
            initial = known,
            initiallyLoaded = known != null && refreshId == 0,
            reloadOnEnter = known == null && refreshId == 0,
            cachedFetch = { loader.supplement(cacheOnly = true) },
            fetch = { force -> loader.supplement(forceRefresh = force) }
        )
        LaunchedEffect(refreshId) {
            if (refreshId != 0) state.reload(forceRefresh = true)
        }
        state
    }
    val snapshot = settings.data
    val pending = settings.isShowingCachedPrefetch || settings.isLoading
    val valid = !pending && !settings.isOffline && settings.error == null
    LaunchedEffect(body, snapshot, valid) {
        if (valid && snapshot != null) loader.publish(body, snapshot)
    }
    val detail = remember(body, snapshot, settings.error) {
        body.detail.withSettings(snapshot, settings.error)
    }
    return CharacterPresentation(
        detail = detail,
        settingAge = settings.cacheAgeMs.takeIf {
            !pending && settings.isOffline && article.error == null && !article.isOffline
        },
        settingsPending = pending,
        showSettingLoadError = article.error == null && !article.isLoading && !article.isShowingCachedPrefetch,
        retrySettings = { settings.reload(forceRefresh = true) }
    )
}

@Composable
internal fun rememberCharacterImages(files: List<String>, refreshId: Int): Map<String, String> {
    var urls by remember(files) { mutableStateOf(emptyMap<String, String>()) }
    LaunchedEffect(files, refreshId) {
        if (files.isNotEmpty()) {
            val loaded = CharacterDetailApi.loader.imageUrls(files, forceRefresh = refreshId != 0)
            urls = urls + loaded
        }
    }
    return urls
}
