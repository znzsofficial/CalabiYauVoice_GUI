package com.nekolaska.calabiyau.feature.wiki.hub

import com.nekolaska.calabiyau.core.i18n.gameName
import androidx.compose.ui.res.stringResource
import com.nekolaska.calabiyau.R
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.nekolaska.calabiyau.core.ui.tacticalTabular
import com.nekolaska.calabiyau.feature.character.list.CharacterListApi
import com.nekolaska.calabiyau.core.ui.AppShapes

@Composable
internal fun HubSearchPanel(
    textFieldState: TextFieldState,
    placeholder: String,
    onNavigateTo: (WikiRoute) -> Unit,
    factions: List<CharacterListApi.FactionData> = emptyList(),
    mapState: HubMapState,
    isIndexLoading: Boolean = false,
    isPageActive: Boolean = true,
    backdrop: Backdrop,
) {
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val history = rememberHubSearchHistory()
    val navigation = LocalHubSearchNavigation.current
    val snapshotGeneration = HubListDataSnapshot.generation
    val normalizedQuery = textFieldState.text.toString().trim()
    var debouncedQuery by remember { mutableStateOf(normalizedQuery) }
    LaunchedEffect(normalizedQuery) {
        if (normalizedQuery == debouncedQuery) return@LaunchedEffect
        if (normalizedQuery.isEmpty()) {
            debouncedQuery = ""
        } else {
            delay(90L)
            debouncedQuery = normalizedQuery
        }
    }
    val panel = remember { HubSearchPanelState() }
    val pageActive by rememberUpdatedState(isPageActive)

    fun collapseSearch() {
        focusManager.clearFocus(force = true)
        panel.collapse()
    }

    fun selectResult(entry: HubSearchEntry) {
        // A retained result row can still receive a click during collapse or before the next frame.
        val accepted = panel.acceptResult(
            pageActive, textFieldState.text, debouncedQuery, snapshotGeneration, HubListDataSnapshot.generation
        )
        if (!accepted) return
        history.submit(debouncedQuery)
        navigation?.prepare(entry.selection)
        // The home visit owns the query and cursor. Only the clear button edits them on dismissal.
        focusManager.clearFocus(force = true)
        onNavigateTo(entry.targetRoute)
    }

    BackHandler(enabled = panel.active && isPageActive) { collapseSearch() }
    if (panel.active && isPageActive && debouncedQuery.isNotBlank()) {
        LaunchedEffect(mapState) { mapState.restoreDisk() }
    }
    val session = rememberHubSearchSession(
        debouncedQuery, factions, snapshotGeneration, searching = panel.active && isPageActive
    )
    val localMatches = session.localMatches

    val shape = AppShapes.sheet
    val colors = MaterialTheme.colorScheme
    val material = rememberHubPanelMaterial(0.22f, tone = colors.surfaceContainerHigh, wallpaperAlpha = 0.86f)

    Surface(
        shape = shape,
        color = material.containerColor,
        contentColor = colors.onSurface,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        modifier = Modifier
            .fillMaxWidth()
            .hubPanelGlass(backdrop, shape, material)
    ) {
        Column {
            TextField(
                state = textFieldState,
                placeholder = {
                    Text(
                        placeholder,
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                leadingIcon = {
                    Surface(
                        shape = AppShapes.capsule,
                        color = colors.primaryContainer.copy(alpha = 0.72f),
                        contentColor = colors.onPrimaryContainer,
                        modifier = Modifier
                            .padding(start = 6.dp)
                            .size(34.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Outlined.Search,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                },
                trailingIcon = if (normalizedQuery.isNotEmpty()) {
                    {
                        IconButton(
                            onClick = { textFieldState.edit { replace(0, length, "") } }
                        ) {
                            Surface(
                                shape = AppShapes.capsule,
                                color = colors.surfaceContainerHighest.copy(alpha = 0.72f),
                                contentColor = colors.onSurfaceVariant,
                                modifier = Modifier.size(28.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        Icons.Default.Close,
                                        contentDescription = stringResource(R.string.clear),
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }
                } else null,
                lineLimits = TextFieldLineLimits.SingleLine,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                onKeyboardAction = {
                    if (panel.active && isPageActive) {
                        history.submit(textFieldState.text.toString())
                        keyboard?.hide()
                    }
                },
                shape = shape,
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .onFocusChanged { if (it.isFocused) panel.open() }
            )

            AnimatedVisibility(
                visible = panel.active && (normalizedQuery.isNotBlank() || history.terms.isNotEmpty()),
                enter = expandVertically(
                    expandFrom = Alignment.Top,
                    animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing)
                ) + fadeIn(animationSpec = tween(durationMillis = 220)),
                exit = shrinkVertically(
                    shrinkTowards = Alignment.Top,
                    animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing)
                ) + fadeOut(animationSpec = tween(durationMillis = 160)),
            ) {
                Column {
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        color = colors.outlineVariant.copy(alpha = 0.36f)
                    )
                    Column(
                        modifier = Modifier.padding(
                            PaddingValues(start = 12.dp, top = 8.dp, end = 12.dp, bottom = 14.dp)
                        ),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val groupedResults = rememberHubSearchResults(
                            debouncedQuery, factions, session.weaponCategories, mapState.modes, mapState.supplementalNames
                        )
                        val queryPending = normalizedQuery != debouncedQuery
                        when {
                            groupedResults == null && (!queryPending || history.terms.isNotEmpty()) -> {
                                HubSearchHistoryRows(history) { term ->
                                    if (panel.active && isPageActive && textFieldState.text.isBlank()) {
                                        debouncedQuery = term.trim()
                                        textFieldState.edit { replace(0, length, term) }
                                    }
                                }
                            }

                            (isIndexLoading || session.loading || mapState.indexPending || queryPending) &&
                                (groupedResults == null || (groupedResults.isEmpty && localMatches.isEmpty())) -> {
                                Text(
                                    stringResource(R.string.searching),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp)
                                )
                            }

                            groupedResults == null || (groupedResults.isEmpty && localMatches.isEmpty()) -> {
                                Text(
                                    stringResource(R.string.none_found),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp)
                                )
                            }

                            else -> {
                                SearchResultSection(
                                    stringResource(R.string.characters),
                                    groupedResults.characters,
                                    ::selectResult
                                )
                                SearchResultSection(
                                    stringResource(R.string.related_weapons),
                                    groupedResults.relatedWeapons,
                                    ::selectResult
                                )
                                SearchResultSection(stringResource(R.string.visited), localMatches, ::selectResult)
                                val entryBeforeMaps = groupedResults.entryBeforeMaps(debouncedQuery)
                                if (!entryBeforeMaps) SearchResultSection(stringResource(R.string.maps), groupedResults.maps, ::selectResult)
                                SearchResultSection(stringResource(R.string.tools), groupedResults.entries, ::selectResult)
                                if (entryBeforeMaps) SearchResultSection(stringResource(R.string.maps), groupedResults.maps, ::selectResult)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchResultSection(
    title: String,
    entries: List<HubSearchEntry>,
    onEntryClick: (HubSearchEntry) -> Unit,
) {
    if (entries.isEmpty()) return
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 6.dp, end = 6.dp, top = 8.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            title,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = colors.onSurfaceVariant
        )
        Surface(
            shape = AppShapes.capsule,
            color = colors.secondaryContainer.copy(alpha = 0.72f),
            contentColor = colors.onSecondaryContainer
        ) {
            Text(
                entries.size.toString(),
                style = MaterialTheme.typography.labelSmall.tacticalTabular(),
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(horizontal = 7.dp, vertical = 1.dp)
            )
        }
    }
    entries.forEach { entry ->
        HubSearchResultRow(entry = entry, onClick = { onEntryClick(entry) })
    }
}

@Composable
private fun HubSearchResultRow(
    entry: HubSearchEntry,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val isDark = colors.surface.luminance() < 0.5f
    val rowContainerColor = if (isDark) {
        colors.surfaceContainerHighest.copy(alpha = 0.46f)
    } else {
        colors.surface.copy(alpha = 0.74f)
    }
    val [badgeContainer, badgeContent] = when (entry.kind) {
        SearchEntryKind.Character -> colors.primaryContainer.copy(alpha = 0.78f) to colors.onPrimaryContainer
        SearchEntryKind.Weapon -> colors.secondaryContainer.copy(alpha = 0.82f) to colors.onSecondaryContainer
        SearchEntryKind.Map, SearchEntryKind.MapMode -> colors.tertiaryContainer.copy(alpha = 0.82f) to colors.onTertiaryContainer
        SearchEntryKind.Local, SearchEntryKind.Static -> colors.primaryContainer.copy(alpha = 0.68f) to colors.onPrimaryContainer
    }
    Surface(
        onClick = onClick,
        shape = AppShapes.compactCard,
        color = rowContainerColor,
        contentColor = colors.onSurface,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = AppShapes.chip,
                color = badgeContainer,
                contentColor = badgeContent,
                modifier = Modifier.size(36.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(entry.icon, contentDescription = null, modifier = Modifier.size(18.dp))
                }
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(
                    entry.displayTitle(),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    entry.subtitle.displayText(),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    maxLines = if (entry.kind == SearchEntryKind.Weapon) 2 else 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(6.dp))
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
                tint = colors.onSurfaceVariant.copy(alpha = 0.55f)
            )
        }
    }
}

@Composable
private fun HubSearchEntry.displayTitle(): String = when (kind) {
    SearchEntryKind.Static -> titleRes?.let { stringResource(it) } ?: title
    SearchEntryKind.Local -> title
    SearchEntryKind.MapMode -> hubModeName(title)
    else -> gameName(title)
}
