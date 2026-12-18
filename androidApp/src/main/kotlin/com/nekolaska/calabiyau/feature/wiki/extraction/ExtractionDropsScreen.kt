package com.nekolaska.calabiyau.feature.wiki.extraction

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.core.ui.BackNavButton
import com.nekolaska.calabiyau.core.ui.RefreshActionButton
import com.nekolaska.calabiyau.core.ui.TacticalFilterChip
import com.nekolaska.calabiyau.core.ui.isWikiListPending
import com.nekolaska.calabiyau.feature.wiki.extraction.model.DropDifficulty
import com.nekolaska.calabiyau.feature.wiki.extraction.model.DropNavigation
import com.nekolaska.calabiyau.feature.wiki.extraction.model.DropTask
import com.nekolaska.calabiyau.feature.wiki.extraction.model.ExtractionDropView
import com.nekolaska.calabiyau.feature.wiki.extraction.model.ExtractionEntryType
import com.nekolaska.calabiyau.feature.wiki.extraction.model.extractionArticleUrl
import com.nekolaska.calabiyau.feature.wiki.extraction.source.ExtractionCatalogRemoteSource
import data.SharedJson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private fun dropNavigationSaver(initial: DropNavigation) = Saver<DropNavigation, String>(
    save = { SharedJson.encodeToString(it) },
    restore = { encoded -> runCatching { SharedJson.decodeFromString<DropNavigation>(encoded) }
        .getOrNull()?.takeIf { it.history.isNotEmpty() } ?: initial }
)

@Composable
internal fun ExtractionDropsScreen(
    onBack: () -> Unit, onOpenWikiUrl: (String) -> Unit, isActive: () -> Boolean = { true },
    initialTask: DropTask = DropTask.ITEMS,
    initialDifficulty: DropDifficulty = DropDifficulty.BASE
) {
    var difficulty by rememberSaveable(initialDifficulty) { mutableStateOf(initialDifficulty) }
    var taskOnSwitch by rememberSaveable(initialTask) { mutableStateOf(initialTask) }
    var hasLegacyCache by remember { mutableStateOf(false) }
    val pageActive = isActive()
    LaunchedEffect(pageActive) {
        if (pageActive) hasLegacyCache = withContext(Dispatchers.IO) { ExtractionCatalogRemoteSource.hasLegacyDropCache() }
    }
    val uiState = rememberSaveableStateHolder()
    val detailState = rememberSaveableStateHolder()
    val current = difficulty
    key(current) {
        DropDifficultyScreen(
            current, taskOnSwitch, hasLegacyCache, uiState, detailState, onBack, onOpenWikiUrl,
            isActive = { difficulty == current && isActive() },
            onDifficultyChange = { next, task ->
                if (difficulty == current && isActive()) {
                    taskOnSwitch = task
                    difficulty = next
                }
            }
        )
    }
}

@Composable
private fun DropDifficultyScreen(
    difficulty: DropDifficulty, initialTask: DropTask, hasLegacyCache: Boolean,
    uiState: SaveableStateHolder, detailState: SaveableStateHolder,
    onBack: () -> Unit, onOpenWikiUrl: (String) -> Unit, isActive: () -> Boolean,
    onDifficultyChange: (DropDifficulty, DropTask) -> Unit
) {
    val texts = LocalResources.current
    val initial = remember(initialTask) { DropNavigation(initialTask) }
    var navigation by rememberSaveable(initialTask, stateSaver = remember(initial) { dropNavigationSaver(initial) }) {
        mutableStateOf(initial)
    }
    val displayedNavigation = navigation
    val location = displayedNavigation.current
    val focus = LocalFocusManager.current
    val activeVisit = rememberActiveExtractionCallbacks(isActive)
    fun navigate(change: (DropNavigation) -> DropNavigation) {
        if (activeVisit() && navigation === displayedNavigation) {
            focus.clearFocus()
            navigation = change(navigation)
        }
    }
    fun goBack() {
        // A dismiss animation or a second tap must not pop the next location in the same frame.
        if (!activeVisit() || navigation !== displayedNavigation) return
        if (navigation.canGoBack) navigation = navigation.back() else onBack()
    }
    fun openWikiArticle(article: String) {
        if (activeVisit() && navigation === displayedNavigation) onOpenWikiUrl(extractionArticleUrl(article))
    }

    // Declared before the sheets: a modal's own back handler retains priority.
    val pageActive = activeVisit()
    BackHandler(enabled = pageActive && navigation.canGoBack) { goBack() }
    val resources = rememberDropResources(difficulty, location, pageActive) {
        activeVisit() && navigation === displayedNavigation
    }
    val catalog = resources.catalog
    val catalogPending = catalog.isWikiListPending
    val contentKey = if (location.reference == null && location.task == DropTask.ITEMS && location.itemName != null)
        SharedJson.encodeToString(navigation.contentStatePath) else location.contentKey
    val hasStages = catalog.data.any { it.type == ExtractionEntryType.DROP_STAGE }
    LaunchedEffect(pageActive, hasStages, catalogPending, catalog.error, location.reference) {
        if (pageActive && !hasStages && catalog.data.isNotEmpty() && !catalogPending && catalog.error == null &&
            location.reference == ExtractionDropView.STAGES) navigate { it.selectReference(ExtractionDropView.POOLS) }
    }
    var moreActions by remember(displayedNavigation, pageActive) { mutableStateOf(false) }
    // Animate the single active subtree: outgoing pages never retain sheets or duplicate saved-state owners.
    val entrance = remember { Animatable(1f) }
    var lastContentKey by remember { mutableStateOf(contentKey) }
    LaunchedEffect(contentKey) {
        if (lastContentKey == contentKey) return@LaunchedEffect
        lastContentKey = contentKey
        entrance.snapTo(0f)
        entrance.animateTo(1f, tween(DropMotion.page, easing = FastOutSlowInEasing))
    }

    val background = MaterialTheme.colorScheme.background
    Scaffold(containerColor = background, topBar = {
        TopAppBar(
            title = { Text(if (location.reference != null) texts.getString(R.string.combat_drop_pools_and_boss_stages) else texts.getString(R.string.combat_drop_lookup),
                Modifier.semantics { heading() }, fontWeight = FontWeight.Bold) },
            navigationIcon = { BackNavButton(onClick = ::goBack) },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = background, scrolledContainerColor = background),
            actions = {
                if (!difficulty.isLegacy) RefreshActionButton(
                    onClick = resources::refreshCurrent,
                    enabled = resources.canRefresh
                )
                if (!difficulty.isLegacy || location.reference == null) Box {
                    IconButton(onClick = { moreActions = true }, enabled = pageActive && !location.hasDetail) {
                        Icon(Icons.Outlined.MoreVert, texts.getString(R.string.ui_more_actions))
                    }
                    DropdownMenu(expanded = moreActions && pageActive, onDismissRequest = { moreActions = false }) {
                        if (location.reference == null) DropdownMenuItem(
                            text = { Text(texts.getString(R.string.combat_drop_pools_and_boss_stages)) },
                            leadingIcon = { Icon(Icons.Outlined.Info, null) },
                            onClick = { moreActions = false; navigate { it.openReference() } }
                        )
                        if (!difficulty.isLegacy) DropdownMenuItem(
                            text = { Text(texts.getString(R.string.combat_chinese_wiki)) },
                            leadingIcon = { Icon(Icons.AutoMirrored.Outlined.OpenInNew, null) },
                            onClick = {
                                moreActions = false
                                openWikiArticle(resources.originalPage)
                            }
                        )
                    }
                }
            }
        )
    }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding()) {
            DropScopeControls(
                difficulty = difficulty, showLegacy = hasLegacyCache || difficulty.isLegacy,
                selectedTask = location.task.takeIf { location.reference == null },
                enabled = pageActive && !location.hasDetail,
                onSelectTask = { task -> if (location.task != task) navigate { it.selectTask(task) } },
                onSelectDifficulty = { next ->
                    if (navigation === displayedNavigation && activeVisit()) {
                        focus.clearFocus()
                        onDifficultyChange(next, location.task)
                    }
                }
            )
            val reference = location.reference
            if (reference != null && hasStages) {
                FlowRow(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp).selectableGroup(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(ExtractionDropView.POOLS to texts.getString(R.string.combat_drop_pools), ExtractionDropView.STAGES to texts.getString(R.string.combat_boss_stages)).forEach { [view, label] ->
                        TacticalFilterChip(label, selected = reference == view,
                            onClick = { if (reference != view) navigate { it.selectReference(view) } },
                            enabled = pageActive && !location.hasDetail,
                            modifier = Modifier.semantics { role = Role.Tab })
                    }
                }
            }
            Box(Modifier.weight(1f).graphicsLayer {
                alpha = 0.55f + 0.45f * entrance.value
                translationY = (1f - entrance.value) * 8.dp.toPx()
            }) {
                uiState.SaveableStateProvider("${difficulty.key}:$contentKey") {
                    PullToRefreshBox(
                        isRefreshing = resources.refreshing,
                        enabled = resources.canRefresh || resources.refreshing,
                        onRefresh = resources::refreshCurrent,
                        modifier = Modifier.fillMaxSize()
                    ) {
                        resources.DropListContent(
                            backToDetail = displayedNavigation.history.getOrNull(displayedNavigation.history.lastIndex - 1)?.hasDetail == true,
                            goBack = ::goBack, navigate = ::navigate
                        )
                    }
                }
            }
        }
    }

    if (pageActive && location.hasDetail) {
        resources.DropDetailHost(detailState, displayedNavigation, ::goBack, ::navigate, ::openWikiArticle)
    }
}
