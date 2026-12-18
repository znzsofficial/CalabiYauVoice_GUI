package com.nekolaska.calabiyau.feature.wiki.extraction.workshop

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.feature.wiki.extraction.extractionRefreshError
import com.nekolaska.calabiyau.feature.wiki.extraction.extractionLabel
import com.nekolaska.calabiyau.core.ui.ApiResourceContent
import com.nekolaska.calabiyau.core.ui.TacticalCard
import com.nekolaska.calabiyau.core.ui.TacticalStyle
import com.nekolaska.calabiyau.core.ui.WikiPageTopBar
import com.nekolaska.calabiyau.core.ui.rememberLoadState
import com.nekolaska.calabiyau.core.ui.tacticalTabular
import com.nekolaska.calabiyau.feature.wiki.extraction.ExtractionDetailField
import com.nekolaska.calabiyau.feature.wiki.extraction.ExtractionDetailHeader
import com.nekolaska.calabiyau.feature.wiki.extraction.model.extractionArticleUrl
import com.nekolaska.calabiyau.feature.wiki.extraction.workshop.api.WorkshopApi
import com.nekolaska.calabiyau.feature.wiki.extraction.workshop.model.WORKSHOP_PAGE
import com.nekolaska.calabiyau.feature.wiki.extraction.workshop.model.WorkshopPage

internal enum class WorkshopTab(val title: String) { RECIPES("配方"), ROOMS("舱室"), STAFF("派驻"), DECOR("装修与收藏") }
private enum class WorkshopPanel { NOTES, DETAIL }

@Composable
internal fun ExtractionWorkshopScreen(onBack: () -> Unit, onOpenWikiUrl: (String) -> Unit, isActive: () -> Boolean = { true }) {
    val texts = LocalResources.current
    val state = rememberLoadState(
        initial = WorkshopPage(),
        cachedPrefetchDelayMs = 300,
        cachedFetch = { WorkshopApi.fetch(cacheOnly = true) },
        fetch = { WorkshopApi.fetch(forceRefresh = it, allowMemoryCache = false) }
    )
    var tab by rememberSaveable { mutableStateOf(WorkshopTab.RECIPES) }
    val tabStates = rememberSaveableStateHolder()
    val panelStates = rememberSaveableStateHolder()
    val focus = LocalFocusManager.current
    val active = isActive()
    var query by rememberSaveable { mutableStateOf("") }
    var staffGroup by rememberSaveable { mutableStateOf(WORKSHOP_STAFF_ROSTER) }
    var decorGroup by rememberSaveable { mutableStateOf(WORKSHOP_DECOR_FURNITURE) }
    // The Web overlay removes the modal window, not its selected tier or reading position.
    var panel by rememberSaveable(tab) { mutableStateOf<WorkshopPanel?>(null) }
    var selectedId by rememberSaveable(tab) { mutableStateOf<String?>(null) }
    var quality by rememberSaveable(tab) { mutableStateOf<String?>(null) }
    val currentActive by rememberUpdatedState(isActive)
    // Invalidate callbacks captured by the old modal even if the same detail is shown again.
    val displayedPanel = panel
    val displayedId = selectedId
    val inputOwner = remember(active, tab, displayedPanel, displayedId) { mutableStateOf(active) }
    DisposableEffect(inputOwner) { onDispose { inputOwner.value = false } }
    fun acceptsInput() = inputOwner.value && currentActive() && panel == displayedPanel && selectedId == displayedId
    val wikiUrl = remember { extractionArticleUrl(WORKSHOP_PAGE) }
    fun openOriginal() { if (acceptsInput()) { focus.clearFocus(); onOpenWikiUrl(wikiUrl) } }
    fun dismissPanel() { if (acceptsInput()) { panelStates.removeState("panel"); panel = null } }
    fun openPanel(target: WorkshopPanel, id: String? = null, tier: String? = null) {
        if (!acceptsInput()) return
        panelStates.removeState("panel")
        focus.clearFocus(); selectedId = id; quality = tier; panel = target
    }
    // Toggling pull-to-refresh for the web overlay changes the content's parent. Move the
    // live tab with it: remounting the same saveable key in a new branch resets its controls.
    val keepTab = remember { movableContentOf<@Composable () -> Unit> { content -> content() } }
    val colors = MaterialTheme.colorScheme
    Scaffold(containerColor = colors.background, topBar = {
        Column {
            WikiPageTopBar(
                title = texts.getString(R.string.combat_workshop), onBack = { if (acceptsInput()) { focus.clearFocus(); onBack() } },
                onRefresh = { if (acceptsInput()) state.reload(forceRefresh = true) },
                refreshEnabled = active && !state.isLoading,
                wikiUrl = wikiUrl, onOpenWikiUrl = { openOriginal() },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = colors.background, scrolledContainerColor = colors.background)
            )
            WorkshopTabs(tab) { choice ->
                if (acceptsInput()) { focus.clearFocus(); tab = choice }
            }
        }
    }) { padding ->
        ApiResourceContent(
            state,
            retainedErrorMessage = { texts.extractionRefreshError(it.kind) },
            modifier = Modifier.padding(padding).consumeWindowInsets(padding).imePadding(),
            isDataEmpty = { it.recipes.isEmpty() },
            enablePullToRefresh = active,
            loading = { WorkshopSkeleton(tab, it, staffGroup = staffGroup, decorGroup = decorGroup) }
        ) { page ->
            keepTab {
                tabStates.SaveableStateProvider(tab.name) {
                    when (tab) {
                        WorkshopTab.RECIPES -> WorkshopRecipes(
                            page, query,
                            acceptsInput = ::acceptsInput,
                            onQuery = { query = it },
                            onNotes = { openPanel(WorkshopPanel.NOTES) },
                            onRecipe = { match ->
                                openPanel(WorkshopPanel.DETAIL, match.recipe.id, match.materialTiers.firstOrNull()?.quality)
                            }
                        )
                        WorkshopTab.ROOMS -> WorkshopRooms(
                            page,
                            onNotes = { openPanel(WorkshopPanel.NOTES) },
                            onRoom = { openPanel(WorkshopPanel.DETAIL, it.overview.name) }
                        )
                        WorkshopTab.STAFF -> WorkshopStaff(page, staffGroup) { if (acceptsInput()) staffGroup = it }
                        WorkshopTab.DECOR -> WorkshopDecorations(page, decorGroup) { if (acceptsInput()) decorGroup = it }
                    }
                }
            }
        }
    }
    val page = state.data
    val recipe = if (panel == WorkshopPanel.DETAIL && tab == WorkshopTab.RECIPES) page.recipes.find { it.id == selectedId } else null
    val room = if (panel == WorkshopPanel.DETAIL && tab == WorkshopTab.ROOMS) page.rooms.find { it.overview.name == selectedId } else null
    // A successful refresh may remove an entry while its source article is open. An empty
    // prefetch is not authoritative and must not erase a restored selection on rotation.
    val removed = panel == WorkshopPanel.DETAIL && recipe == null && room == null && page.recipes.isNotEmpty() &&
        !state.isLoading && !state.isShowingCachedPrefetch && state.error == null
    LaunchedEffect(active, removed, selectedId) { if (removed && active) dismissPanel() }
    if (active && panel != null && page.recipes.isNotEmpty()) panelStates.SaveableStateProvider("panel") {
        when (panel) {
            WorkshopPanel.NOTES -> WorkshopNotesSheet(page, tab, ::openOriginal, ::dismissPanel)
            WorkshopPanel.DETAIL -> when {
                recipe != null -> {
                    val tier = recipe.tiers.find { it.quality == quality } ?: recipe.tiers.first()
                    WorkshopRecipeSheet(
                        recipe, tier, query,
                        onQuality = { if (acceptsInput()) quality = it },
                        onOriginal = ::openOriginal,
                        onDismiss = ::dismissPanel
                    )
                }
                room != null -> WorkshopRoomSheet(room, ::openOriginal, ::dismissPanel)
                else -> Unit
            }
            null -> Unit
        }
    }
}

@Composable
internal fun WorkshopTabs(tab: WorkshopTab, onSelect: (WorkshopTab) -> Unit) {
    val texts = LocalResources.current
    val colors = MaterialTheme.colorScheme
    SecondaryTabRow(
        selectedTabIndex = tab.ordinal,
        containerColor = colors.background,
        indicator = {
            TabRowDefaults.SecondaryIndicator(
                Modifier.tabIndicatorOffset(tab.ordinal),
                height = TacticalStyle.accentBarHeight,
                color = colors.primary
            )
        },
        divider = { HorizontalDivider(color = TacticalStyle.dividerColor()) }
    ) {
        WorkshopTab.entries.forEach { choice ->
            Tab(
                selected = tab == choice,
                onClick = { onSelect(choice) },
                text = {
                    val label = if (choice == WorkshopTab.DECOR) texts.getString(R.string.combat_decor) else texts.extractionLabel(choice.title)
                    Text(
                        label,
                        modifier = Modifier.clearAndSetSemantics { contentDescription = texts.extractionLabel(choice.title) },
                        fontWeight = if (tab == choice) FontWeight.SemiBold else FontWeight.Normal,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                selectedContentColor = colors.primary,
                unselectedContentColor = colors.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun WorkshopNotesSheet(page: WorkshopPage, tab: WorkshopTab, onOriginal: () -> Unit, onDismiss: () -> Unit) {
    val texts = LocalResources.current
    val recipes = tab == WorkshopTab.RECIPES
    val title = if (recipes) WORKSHOP_RECIPE_NOTES_LABEL else WORKSHOP_ROOM_NOTES_LABEL
    val overview = if (recipes) page.recipeNotes else page.intro
    WorkshopSheet(onOriginal, onDismiss) {
        item("overview") {
            ExtractionDetailHeader(title, MaterialTheme.colorScheme.primary) {
                Text(overview, style = MaterialTheme.typography.bodyMedium.tacticalTabular())
            }
        }
        if (!recipes && (page.roomNotes.isNotBlank() || page.upgradeNotes.isNotBlank())) item("room-notes") {
            TacticalCard(compact = true) {
                WorkshopInfoCardContent {
                    if (page.roomNotes.isNotBlank()) ExtractionDetailField(texts.getString(R.string.combat_room_functions), page.roomNotes)
                    if (page.upgradeNotes.isNotBlank()) ExtractionDetailField(texts.getString(R.string.combat_upgrade_rules), page.upgradeNotes)
                }
            }
        }
    }
}
