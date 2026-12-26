package com.nekolaska.calabiyau.feature.download

import data.SearchMode
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ResourceSearchRetryTest {
    @Test
    fun fileDownloadUsesCurrentSelectionOnlyInTheOriginalSearchKind() = withSearchScope {
        val files = listOf("A.mp3" to "https://example.test/a", "B.mp3" to "https://example.test/b")
        val vm = newFileSearch { _, _ -> files }
        vm.ensureLoaded()
        vm.onSearchKeywordChange("mp3")
        vm.performSearch()
        val exact = vm.exactFiles.state.value
        fun keywordTask() = vm.selectedFileTask(byName = false, expected = exact)

        assertNull(keywordTask())
        vm.selectAllFileSearchResults()
        vm.toggleFileSearchSelection(files.first().second)
        assertEquals(DownloadTask.FileSearch(files.drop(1)), keywordTask())
        vm.setFileSearchByName(true)
        assertNull(keywordTask())
        vm.setFileSearchByName(false)
        assertEquals(DownloadTask.FileSearch(files.drop(1)), keywordTask())
    }

    @Test
    fun bufferedFailuresCarryTheirOriginalQueryAndCannotClearNewResults() = withSearchScope {
        val calls = mutableListOf<Pair<String, Boolean>>()
        val vm = newFileSearch { keyword, force ->
            calls += keyword to force
            if (calls.size < 3) error("同一错误文案")
            listOf("$keyword.mp3" to "https://example.test/$keyword.mp3")
        }
        vm.ensureLoaded()
        val waitForSnackbar = CompletableDeferred<Unit>()
        val received = mutableListOf<ResourceSearchFailure>()
        launch {
            vm.errorEvent.collect { failure ->
                received += failure
                waitForSnackbar.await()
                vm.retrySearch(failure)
            }
        }

        vm.onSearchKeywordChange("A")
        vm.performSearch()
        vm.onSearchKeywordChange("B")
        vm.performSearch()
        vm.onSearchKeywordChange("A")
        vm.performSearch()
        vm.selectAllFileSearchResults()
        waitForSnackbar.complete(Unit)

        assertEquals(listOf(SearchMode.FILE_SEARCH to "A", SearchMode.FILE_SEARCH to "B"), received.map { it.mode to it.keyword })
        assertEquals(listOf("A" to false, "B" to false, "A" to false), calls)
        assertEquals(listOf("A.mp3" to "https://example.test/A.mp3"), vm.fileSearchResults.value)
        assertEquals(setOf("https://example.test/A.mp3"), vm.fileSearchSelectedUrls.value)
    }

    @Test
    fun onlyTheCurrentAttemptCanForceARefreshEvenWhenQueryAndErrorAreEqual() = withSearchScope {
        val calls = mutableListOf<Boolean>()
        val vm = newFileSearch { _, force ->
            calls += force
            if (!force) error("离线")
            emptyList()
        }
        vm.ensureLoaded()
        vm.onSearchKeywordChange("A")
        vm.performSearch()
        val original = assertNotNull(vm.searchFailure.value)
        vm.performSearch()
        val newer = assertNotNull(vm.searchFailure.value)
        vm.retrySearch(original)
        vm.onDownloaderHidden()
        vm.ensureLoaded()
        vm.retrySearch(newer)
        assertEquals(listOf(false, false), calls)

        vm.retrySearch(assertNotNull(vm.searchFailure.value))
        assertEquals(listOf(false, false, true), calls)
        assertTrue(vm.hasSearched.value)
    }

    @Test
    fun overlayPreventsPublicationAndOnlyResumesAnInterruptedSubmittedSearch() = withSearchScope {
        val late = CompletableDeferred<List<Pair<String, String>>>()
        val latest = listOf("current.mp3" to "https://example.test/current.mp3")
        val calls = mutableListOf<Boolean>()
        var active = true
        val vm = newFileSearch { _, force ->
            calls += force
            if (calls.size == 1) withContext(NonCancellable) { late.await() } else latest
        }
        vm.ensureLoaded { active }
        vm.onSearchKeywordChange("A")
        vm.onDownloaderHidden()
        vm.ensureLoaded { active }
        assertTrue(calls.isEmpty()) // An unsubmitted manual query remains a draft.
        vm.performSearch()
        active = false
        late.complete(listOf("old.mp3" to "https://example.test/old.mp3"))
        assertTrue(vm.fileSearchResults.value.isEmpty())
        vm.onDownloaderHidden()
        assertFalse(vm.isSearching.value)

        active = true
        vm.ensureLoaded { active }
        vm.selectAllFileSearchResults()
        vm.onDownloaderHidden()
        vm.ensureLoaded { active }
        assertEquals(listOf(false, false), calls)
        assertEquals(latest, vm.fileSearchResults.value)
        assertEquals(setOf(latest.single().second), vm.fileSearchSelectedUrls.value)
    }

    private fun CoroutineScope.newFileSearch(load: suspend (String, Boolean) -> List<Pair<String, String>>) =
        SearchViewModel(this, scanCategoryTrees = { _, _ -> error("Unexpected category scan") }, searchForFiles = load)
            .also { it.onSearchModeChange(SearchMode.FILE_SEARCH) }

    private fun withSearchScope(block: CoroutineScope.() -> Unit) {
        val scope = CoroutineScope(Dispatchers.Unconfined + Job())
        try { scope.block() } finally { scope.cancel() }
    }
}
