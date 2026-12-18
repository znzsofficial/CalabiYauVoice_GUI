package com.nekolaska.calabiyau.feature.weapon.detail

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalResources
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.core.i18n.gameName
import com.nekolaska.calabiyau.core.ui.ApiResourceContent
import com.nekolaska.calabiyau.core.ui.WikiPageTopBar
import com.nekolaska.calabiyau.core.ui.rememberLoadState
import com.nekolaska.calabiyau.feature.weapon.detail.WeaponDetailApi.WeaponDetail
import util.wikiPathEncode

@Composable
fun WeaponDetailScreen(
    weaponName: String,
    imageUrl: String? = null,
    onBack: () -> Unit,
    onOpenWikiUrl: (String) -> Unit,
    onOpenWeaponSkins: ((String) -> Unit)? = null,
    onOpenCharacter: ((String) -> Unit)? = null,
    canOpenCharacter: (String) -> Boolean = { false },
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
    onOpenRanking: (() -> Unit)? = null
) {
    val texts = LocalResources.current
    val listImageUrl = remember(imageUrl) { weaponImageUrl(imageUrl) }
    val loadedArtwork = remember(weaponName) { mutableStateOf<Painter?>(null) }
    val imageRetry = remember(weaponName) { mutableIntStateOf(0) }
    val state = key(weaponName) {
        rememberLoadState<WeaponDetail?>(null) { force ->
            if (force) imageRetry.intValue++
            WeaponDetailApi.fetchWeaponDetail(weaponName, force)
        }
    }
    val resolvedMainImage = rememberWeaponMainImage(weaponName, state, imageRetry)
    val wikiUrl = remember(weaponName) {
        "https://wiki.biligame.com/klbq/${weaponName.wikiPathEncode()}"
    }

    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        contentWindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top),
        topBar = {
            WikiPageTopBar(
                title = gameName(weaponName),
                originalDescription = texts.getString(R.string.page_browser),
                onBack = onBack,
                onRefresh = { state.reload(forceRefresh = true) },
                refreshEnabled = !state.isLoading,
                wikiUrl = wikiUrl,
                onOpenWikiUrl = onOpenWikiUrl,
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    scrolledContainerColor = MaterialTheme.colorScheme.surface
                ),
                scrollBehavior = scrollBehavior
            )
        }
    ) { innerPadding ->
        Box(Modifier.padding(innerPadding).consumeWindowInsets(innerPadding)) {
            ApiResourceContent(
                state = state,
                modifier = Modifier.fillMaxSize(),
                isDataEmpty = { it == null },
                enablePullToRefresh = false,
                loading = { mod ->
                    WeaponDetailSkeleton(
                        modifier = mod,
                        imageUrl = listImageUrl,
                        weaponName = weaponName,
                        sharedTransitionScope = sharedTransitionScope,
                        animatedVisibilityScope = animatedVisibilityScope,
                        loadedArtwork = loadedArtwork
                    )
                }
            ) { detail ->
                WeaponDetailContent(
                    detail = detail ?: return@ApiResourceContent,
                    onOpenWikiUrl = onOpenWikiUrl,
                    onOpenSkins = onOpenWeaponSkins,
                    onOpenCharacter = onOpenCharacter,
                    canOpenCharacter = canOpenCharacter,
                    sharedTransitionScope = sharedTransitionScope,
                    animatedVisibilityScope = animatedVisibilityScope,
                    listImageUrl = listImageUrl,
                    imageRetry = imageRetry.intValue,
                    onOpenRanking = onOpenRanking,
                    resolvedMainImage = resolvedMainImage,
                    loadedArtwork = loadedArtwork,
                    detailRefreshing = state.isLoading,
                    onRetryDetail = if (state.error == null) ({ state.reload(forceRefresh = true) }) else null
                )
            }
        }
    }
}
