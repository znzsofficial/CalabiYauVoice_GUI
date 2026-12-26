package com.nekolaska.calabiyau.feature.download

import data.CharacterGroup
import data.SearchMode
import portrait.CharacterPortraitCatalog
import portrait.PortraitCostume

// A click can arrive after the displayed results changed. Check the originating pane
// before reading live selections; retries use their saved ResourceDownloadRequest.
internal fun SearchViewModel.selectedFileTask(
    byName: Boolean,
    expected: ExactFileSearchUiState
): DownloadTask? {
    if (searchMode.value != SearchMode.FILE_SEARCH || fileSearchByName.value != byName) return null
    if (byName) return selectedExactFiles(expected)
    val selected = fileSearchSelectedUrls.value
    val files = fileSearchResults.value.filter { it.second in selected }
    return if (files.isEmpty()) null else DownloadTask.FileSearch(files)
}

internal fun SearchViewModel.selectedCategoryTask(mode: SearchMode, group: CharacterGroup): DownloadTask.Category? {
    if (mode != SearchMode.VOICE_ONLY && mode != SearchMode.ALL_CATEGORIES) return null
    if (searchMode.value != mode || selectedGroup.value != group || isScanningTree.value || categoryScanFailure.value != null) {
        return null
    }
    return DownloadTask.Category(
        group = group,
        checkedCategories = checkedCategories.value,
        manualSelectionMap = manualSelectionMap.value,
        voiceOnly = mode == SearchMode.VOICE_ONLY
    )
}

internal fun PortraitViewModel.selectedPortraitTask(
    name: String,
    catalog: CharacterPortraitCatalog?,
    costume: PortraitCostume
): DownloadTask.Portrait? {
    if (selectedPortraitCharacter.value != name || isLoadingPortrait.value || catalog == null ||
        portraitCatalog.value !== catalog || catalog.characterName != name ||
        selectedPortraitCostume.value !== costume || costume !in catalog.costumes
    ) return null
    return DownloadTask.Portrait(name, costume)
}
