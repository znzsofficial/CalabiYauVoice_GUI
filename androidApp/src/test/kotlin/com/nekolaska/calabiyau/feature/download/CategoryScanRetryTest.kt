package com.nekolaska.calabiyau.feature.download

import data.CharacterGroup
import data.SearchMode
import kotlinx.coroutines.CancellationException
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

class CategoryScanRetryTest {
    private val a = CharacterGroup("A", "分类:A", listOf("分类:A语音"))
    private val b = CharacterGroup("B", "分类:B", emptyList())

    @Test
    fun categoryDownloadRequiresCompletedScanAndMatchingGroupAndMode() = withScanScope {
        val response = CompletableDeferred<List<String>>()
        val vm = SearchViewModel(this, scanCategoryTrees = { _, force ->
            if (!force) error("offline")
            response.await()
        })
        vm.onSelectGroup(a)
        assertNull(vm.selectedCategoryTask(SearchMode.VOICE_ONLY, a))
        vm.retryCategoryScan(assertNotNull(vm.categoryScanFailure.value))
        assertNull(vm.selectedCategoryTask(SearchMode.VOICE_ONLY, a))
        response.complete(listOf(a.rootCategory) + a.subCategories)
        vm.setCategoryChecked(a.rootCategory, false)

        assertNull(vm.selectedCategoryTask(SearchMode.VOICE_ONLY, b))
        assertNull(vm.selectedCategoryTask(SearchMode.ALL_CATEGORIES, a))
        assertEquals(
            DownloadTask.Category(a, a.subCategories, emptyMap(), voiceOnly = true),
            vm.selectedCategoryTask(SearchMode.VOICE_ONLY, a)
        )
    }

    @Test
    fun defaultCatalogNeverBecomesTypedTextOrAFileQuery() = withScanScope {
        val vm = SearchViewModel(this) { emptyList() }
        assertNull(vm.searchKeyword.value)
        assertEquals("角色", vm.searchMode.value.sourceKeyword(vm.searchKeyword.value))
        vm.onSearchKeywordChange("  Kanami  ")
        vm.onSearchModeChange(SearchMode.FILE_SEARCH)
        assertEquals("", vm.searchMode.value.sourceKeyword(vm.searchKeyword.value))
        vm.onSearchKeywordChange("Kanami 500 JP.mp3")
        vm.onSearchModeChange(SearchMode.VOICE_ONLY)
        assertEquals("  Kanami  ", vm.searchKeyword.value)
        vm.onSearchKeywordChange("")
        vm.onSearchModeChange(SearchMode.FILE_SEARCH)
        assertEquals("Kanami 500 JP.mp3", vm.searchKeyword.value)
        vm.onSearchModeChange(SearchMode.VOICE_ONLY)
        assertEquals("", vm.searchMode.value.sourceKeyword(vm.searchKeyword.value))
    }

    @Test
    fun retryScansOnlyTheOriginalSeedsAndKeepsTheDetailOpen() = withScanScope {
        val calls = mutableListOf<Pair<List<String>, Boolean>>()
        val response = CompletableDeferred<List<String>>()
        val vm = SearchViewModel(this, scanCategoryTrees = { roots, forceRefresh ->
            calls.add(roots to forceRefresh)
            if (calls.size == 1) throw util.HttpStatusFailure(567)
            response.await()
        })
        val searchErrors = mutableListOf<ResourceSearchFailure>()
        launch { vm.errorEvent.collect { searchErrors.add(it) } }
        vm.onSearchKeywordChange("语音")
        vm.onSelectGroup(a)

        val failure = assertNotNull(vm.categoryScanFailure.value)
        assertEquals(util.HttpStatusFailure(567).lookupIssue(), failure.issue)
        assertTrue(searchErrors.isEmpty())
        assertNull(vm.searchFailure.value)
        vm.retryCategoryScan(failure)
        vm.retryCategoryScan(failure) // A double tap while the new scan is pending.
        assertNull(vm.categoryScanFailure.value)
        assertTrue(vm.isScanningTree.value)
        val seeds = listOf("分类:A", "分类:A语音")
        assertEquals(listOf(seeds to false, seeds to true), calls)

        val categories = seeds + "分类:语音/中文"
        response.complete(categories)
        assertFalse(vm.isScanningTree.value)
        assertEquals(categories, vm.subCategories.value)
        assertEquals(categories, vm.checkedCategories.value)
        assertEquals(a, vm.selectedGroup.value)
        assertEquals("语音", vm.searchKeyword.value)
    }

    @Test
    fun upstreamInterruptionLeavesACategoryRetryWhileThePageIsActive() = withScanScope {
        val calls = mutableListOf<Pair<List<String>, Boolean>>()
        val vm = SearchViewModel(this, scanCategoryTrees = { roots, force ->
            calls += roots to force
            if (calls.size == 1) throw CancellationException("upstream")
            roots
        })
        val seeds = listOf(a.rootCategory) + a.subCategories
        vm.onSelectGroup(a)
        assertFalse(vm.isScanningTree.value)
        assertTrue(vm.checkedCategories.value.isEmpty())
        vm.retryCategoryScan(assertNotNull(vm.categoryScanFailure.value))

        assertEquals(listOf(seeds to false, seeds to true), calls)
        assertEquals(seeds, vm.checkedCategories.value)
    }

    @Test
    fun staleRetryCannotReopenOrReplaceADetailEvenWhenTheSameGroupFailsAgain() = withScanScope {
        var calls = 0
        val vm = SearchViewModel(this) { calls++; error("offline") }
        vm.onSelectGroup(a)
        val first = assertNotNull(vm.categoryScanFailure.value)
        vm.clearSelectedGroup()
        vm.retryCategoryScan(first)
        assertNull(vm.selectedGroup.value)

        vm.onSelectGroup(a)
        val reopened = assertNotNull(vm.categoryScanFailure.value)
        vm.retryCategoryScan(first)
        assertEquals(reopened, vm.categoryScanFailure.value)

        vm.onSelectGroup(b)
        val other = assertNotNull(vm.categoryScanFailure.value)
        vm.retryCategoryScan(reopened)
        assertEquals(b, vm.selectedGroup.value)
        assertEquals(other, vm.categoryScanFailure.value)
        vm.onSearchKeywordChange("新关键词")
        vm.retryCategoryScan(other)
        assertNull(vm.selectedGroup.value)
        assertNull(vm.categoryScanFailure.value)

        vm.onSelectGroup(b)
        val beforeModeChange = assertNotNull(vm.categoryScanFailure.value)
        vm.onSearchModeChange(SearchMode.FILE_SEARCH)
        vm.retryCategoryScan(beforeModeChange)
        assertNull(vm.selectedGroup.value)
        assertNull(vm.categoryScanFailure.value)
        assertEquals(4, calls)
    }

    @Test
    fun lateFailureFromRetriedGroupCannotInterruptTheNextGroupScan() = withScanScope {
        val late = CompletableDeferred<List<String>>()
        val current = CompletableDeferred<List<String>>()
        var calls = 0
        val vm = SearchViewModel(this) { roots ->
            if (++calls == 1) error("offline")
            withContext(NonCancellable) { (if (a.rootCategory in roots) late else current).await() }
        }
        vm.onSelectGroup(a)
        vm.retryCategoryScan(assertNotNull(vm.categoryScanFailure.value))
        vm.onSelectGroup(b)
        late.completeExceptionally(IllegalStateException("late failure"))
        assertNull(vm.categoryScanFailure.value)
        assertTrue(vm.isScanningTree.value)
        current.complete(listOf(b.rootCategory))
        assertEquals(b, vm.selectedGroup.value)
        assertEquals(listOf(b.rootCategory), vm.checkedCategories.value)
        assertFalse(vm.isScanningTree.value)
    }

    @Test
    fun leavingTheDownloaderCancelsCategoryPublicationAndReopensTheSameGroup() = withScanScope {
        val late = CompletableDeferred<List<String>>()
        val calls = mutableListOf<List<String>>()
        val seeds = listOf(a.rootCategory) + a.subCategories
        val vm = SearchViewModel(this) { roots ->
            calls += roots
            if (calls.size == 1) withContext(NonCancellable) { late.await() } else seeds
        }
        vm.onSearchKeywordChange("")
        vm.ensureLoaded()
        vm.onSelectGroup(a)
        vm.onDownloaderHidden()
        late.complete(listOf("分类:过期结果"))
        assertTrue(vm.subCategories.value.isEmpty())
        assertFalse(vm.isScanningTree.value)

        vm.ensureLoaded()
        assertEquals(listOf(seeds, seeds), calls)
        assertEquals(a, vm.selectedGroup.value)
        assertEquals(seeds, vm.subCategories.value)
    }

    @Test
    fun returningToAnInterruptedCategoryRetryStillBypassesTheCache() = withScanScope {
        val late = CompletableDeferred<List<String>>()
        val calls = mutableListOf<Pair<List<String>, Boolean>>()
        val seeds = listOf(a.rootCategory) + a.subCategories
        val vm = SearchViewModel(this, scanCategoryTrees = { roots, force ->
            calls += roots to force
            when (calls.size) {
                1 -> throw util.HttpStatusFailure(503)
                2 -> withContext(NonCancellable) { late.await() }
                else -> roots
            }
        })
        vm.onSearchKeywordChange("")
        vm.ensureLoaded()
        vm.onSelectGroup(a)
        val failure = assertNotNull(vm.categoryScanFailure.value)
        vm.retryCategoryScan(failure)
        vm.onDownloaderHidden()
        late.complete(listOf("分类:过期结果"))
        vm.ensureLoaded()
        vm.retryCategoryScan(failure)

        assertEquals(listOf(seeds to false, seeds to true, seeds to true), calls)
        assertEquals(seeds, vm.checkedCategories.value)
    }

    private fun withScanScope(block: CoroutineScope.() -> Unit) {
        val scope = CoroutineScope(Dispatchers.Unconfined + Job())
        try { scope.block() } finally { scope.cancel() }
    }
}
