package viewmodel

import data.CharacterGroup
import data.ExactFileEntry
import data.ExactFileLookupResult
import data.ExactFileStatus
import data.SearchMode
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import portrait.CharacterPortraitCatalog
import portrait.PortraitAsset
import portrait.PortraitCostume
import java.io.File
import java.io.IOException
import kotlin.coroutines.Continuation
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MainViewModelSearchTest {
    @Test
    fun selectedExactNamesUseTheExplicitBatchAndAFixedFolder(): Unit = runBlocking {
        withTimeout(5_000) {
            val cdn = "https://example.test/original.mp3"
            val input = "File:一.mp3\n\"二,别名.mp3\"\n未选择.mp3\n不存在.mp3"
            val response = ExactFileLookupResult(listOf(
                ExactFileEntry("一.mp3", ExactFileStatus.FOUND, cdn),
                ExactFileEntry("二,别名.mp3", ExactFileStatus.FOUND, cdn),
                ExactFileEntry("未选择.mp3", ExactFileStatus.FOUND, "https://example.test/unselected.mp3"),
                ExactFileEntry("一.mp3", ExactFileStatus.FOUND, cdn),
                ExactFileEntry("不存在.mp3", ExactFileStatus.MISSING)
            ), error = "后续批次失败")
            val queued = CompletableDeferred<Pair<List<Pair<String, String>>, File>>()
            val vm = MainViewModel(
                scope = this,
                loadCategoryFiles = { _, _, _ -> error("Unexpected category load") },
                lookupExactFiles = { text, force ->
                    assertEquals(input, text)
                    assertFalse(force)
                    response
                },
                downloadExactBatch = { files, dir, _, _, _ ->
                    queued.complete(files to dir)
                    emptyList()
                }
            ) { _, _, _, _, _ -> error("Exact files must use their own batch entry point") }
            vm.openExactFileSearch()
            vm.onExactFileInputChange(input)
            vm.performSearch()
            vm.isSearching.first { !it }
            assertEquals(response, vm.exactFileSearch.value.result)
            assertEquals(setOf("一.mp3", "二,别名.mp3", "未选择.mp3"), vm.exactFileSearch.value.selectedNames)

            vm.setExactFileSelected("未选择.mp3", false)
            vm.setExactFileSelected("不存在.mp3", true)
            vm.startDownload()

            val (files, dir) = queued.await()
            assertEquals(listOf("一.mp3" to cdn, "二,别名.mp3" to cdn), files)
            assertEquals(File(vm.savePath.value, "按文件名"), dir)
            vm.isDownloading.first { !it }
        }
    }

    @Test
    fun refreshPreservesMatchingSelectionsAndKeepsUsableResultsOnFailure() = runBlocking {
        withTimeout(5_000) {
            val first = ExactFileEntry("一.mp3", ExactFileStatus.FOUND, "https://example.test/one.mp3")
            val second = ExactFileEntry("二.mp3", ExactFileStatus.FOUND, "https://example.test/two.mp3")
            val updated = ExactFileLookupResult(listOf(first.copy(url = "https://example.test/new.mp3"), second))
            val refreshes = mutableListOf<Boolean>()
            var next = ExactFileLookupResult(listOf(first, second))
            val vm = MainViewModel(
                scope = this,
                loadCategoryFiles = { _, _, _ -> emptyList() },
                lookupExactFiles = { _, force -> refreshes.add(force); next }
            ) { _, _, _, _, _ -> emptyList() }
            vm.openExactFileSearch()
            vm.onExactFileInputChange("一.mp3,二.mp3")
            vm.performSearch()
            vm.isSearching.first { !it }
            vm.setExactFileSelected(first.name, false)

            next = updated
            vm.refreshSearch()
            vm.isSearching.first { !it }
            assertEquals(updated, vm.exactFileSearch.value.result)
            assertEquals(setOf(second.name), vm.exactFileSearch.value.selectedNames)

            next = ExactFileLookupResult(updated.entries.map { ExactFileEntry(it.name, ExactFileStatus.UNRESOLVED) }, "网络暂不可用")
            vm.refreshSearch()
            vm.isSearching.first { !it }
            assertEquals(updated.entries.map { it.copy(stale = true) }, vm.exactFileSearch.value.result?.entries)
            assertEquals(setOf(second.name), vm.exactFileSearch.value.selectedNames)
            assertTrue(vm.exactFileSearch.value.result?.error.orEmpty().contains("2 个文件沿用上次结果"))

            next = ExactFileLookupResult(listOf(ExactFileEntry(second.name, ExactFileStatus.MISSING)))
            vm.refreshSearch()
            vm.isSearching.first { !it }
            assertTrue(vm.exactFileSearch.value.selectedNames.isEmpty())
            assertEquals(next, vm.exactFileSearch.value.result)
            assertNull(vm.exactFileSearch.value.refreshError)
            assertEquals(listOf(false, true, true, true), refreshes)
        }
    }

    @Test
    fun failedExactRefreshKeepsDeselectedMatchesStaleWithoutConfirmingAnOldMiss() = runBlocking {
        withTimeout(5_000) {
            val found = ExactFileEntry("一.mp3", ExactFileStatus.FOUND, "https://example.test/one.mp3")
            val missing = ExactFileEntry("二.mp3", ExactFileStatus.MISSING)
            val vm = MainViewModel(
                scope = this,
                loadCategoryFiles = { _, _, _ -> emptyList() },
                lookupExactFiles = { _, force ->
                    if (force) throw IOException("offline")
                    ExactFileLookupResult(listOf(found, missing))
                }
            ) { _, _, _, _, _ -> error("No selected exact files") }
            vm.openExactFileSearch()
            vm.onExactFileInputChange("一.mp3,二.mp3")
            vm.performSearch()
            vm.isSearching.first { !it }
            vm.selectAllExactFiles(false)
            vm.refreshSearch()
            vm.isSearching.first { !it }

            val state = vm.exactFileSearch.value
            assertEquals(listOf(found.copy(stale = true), missing.copy(status = ExactFileStatus.UNRESOLVED)), state.result?.entries)
            assertTrue(state.selectedNames.isEmpty())
            assertEquals("offline", state.refreshError)
        }
    }

    @Test
    fun editingSwitchingModesAndClosingRejectLateLookupResults() = runBlocking {
        withTimeout(5_000) {
            val oldResult = ExactFileLookupResult(listOf(ExactFileEntry("旧.mp3", ExactFileStatus.FOUND, "https://example.test/old.mp3")))
            var started = CompletableDeferred<Continuation<ExactFileLookupResult>>()
            val vm = MainViewModel(
                scope = this,
                loadCategoryFiles = { _, _, _ -> emptyList() },
                lookupExactFiles = { _, _ -> suspendCoroutine { started.complete(it) } }
            ) { _, _, _, _, _ -> emptyList() }

            suspend fun checkLateResult(cancel: () -> Unit) {
                started = CompletableDeferred()
                vm.openExactFileSearch()
                vm.onExactFileInputChange("旧.mp3")
                vm.performSearch()
                val lateLookup = started.await()
                try {
                    cancel()
                } finally {
                    lateLookup.resume(oldResult)
                }
                yield()
                assertNull(vm.exactFileSearch.value.result)
                assertTrue(vm.exactFileSearch.value.selectedNames.isEmpty())
                assertFalse(vm.isSearching.value)
            }

            checkLateResult { vm.onExactFileInputChange("新.mp3") }
            checkLateResult { vm.onSearchModeChange(SearchMode.FILE_SEARCH) }
            checkLateResult { vm.close() }
        }
    }

    @Test
    fun categoryRetryUsesAllOriginalSeedsAndRevisitingDoesNotReuseAnUnboundedTreeCache() = runBlocking {
        withTimeout(5_000) {
            val root = "Category:共同根"
            val first = CharacterGroup("第一组", root, listOf("Category:第一组分支"))
            val second = CharacterGroup("第二组", root, listOf("Category:第二组分支"))
            val firstSeeds = listOf(root) + first.subCategories
            val secondSeeds = listOf(root) + second.subCategories
            val scans = mutableListOf<Pair<List<String>, Boolean>>()
            val child = "Category:子分类"
            val vm = MainViewModel(
                scope = this,
                loadCategoryFiles = { _, _, _ -> emptyList() },
                scanCategoryTrees = { seeds, force ->
                    scans.add(seeds to force)
                    if (scans.size == 2) error("temporary failure")
                    seeds + child
                }
            ) { _, _, _, _, _ -> emptyList() }
            vm.onSearchKeywordChange("")
            assertTrue(scans.isEmpty())

            vm.onSelectGroup(first)
            vm.isScanningTree.first { !it }
            assertEquals(firstSeeds + child, vm.subCategories.value)
            assertEquals(first, vm.selectedGroup.value)

            vm.onSelectGroup(second)
            vm.isScanningTree.first { !it }
            assertEquals(secondSeeds, vm.subCategories.value)
            assertEquals("temporary failure", vm.categoryTreeError.value)
            vm.retryCategoryTree(first)
            assertEquals(2, scans.size)
            vm.retryCategoryTree(second)
            vm.isScanningTree.first { !it }
            assertEquals(secondSeeds + child, vm.subCategories.value)
            assertNull(vm.categoryTreeError.value)

            vm.onSelectGroup(first)
            vm.isScanningTree.first { !it }
            assertEquals(firstSeeds + child, vm.subCategories.value)
            assertEquals(listOf(firstSeeds to false, secondSeeds to false, secondSeeds to true, firstSeeds to false), scans)
        }
    }

    @Test
    fun switchingModesResumesCategoryScanAndRefreshKeepsPriorSelectionsOnFailure() = runBlocking {
        withTimeout(5_000) {
            val group = CharacterGroup("角色甲", "Category:根", listOf("Category:种子"))
            val firstScan = CompletableDeferred<Continuation<List<String>>>()
            val searches = mutableListOf<Boolean>()
            val scans = mutableListOf<Boolean>()
            val categories = listOf(group.rootCategory, group.subCategories.single(), "Category:子分类")
            val vm = MainViewModel(
                scope = this,
                loadCategoryFiles = { _, _, _ -> emptyList() },
                searchGroups = { _, _, force -> searches += force; listOf(group) },
                scanCategoryTrees = { _, force ->
                    scans += force
                    when (scans.size) {
                        1 -> suspendCoroutine { firstScan.complete(it) }
                        3 -> throw IOException("刷新暂不可用")
                        else -> categories
                    }
                }
            ) { _, _, _, _, _ -> emptyList() }
            vm.performSearch()
            vm.isSearching.first { !it }
            vm.onSelectGroup(group)
            val late = firstScan.await()
            try {
                vm.onSearchModeChange(SearchMode.FILE_SEARCH)
                vm.onSearchModeChange(SearchMode.VOICE_ONLY)
                vm.isScanningTree.first { !it }
                assertEquals(categories, vm.subCategories.value)
            } finally {
                late.resume(listOf("Category:旧响应"))
            }
            yield()
            assertEquals(categories, vm.subCategories.value)
            vm.setCategoryChecked(group.rootCategory, false)

            vm.refreshSearch()
            vm.isSearching.first { !it }
            vm.isScanningTree.first { !it }
            assertEquals("刷新暂不可用", vm.categoryTreeError.value)
            assertEquals(categories, vm.subCategories.value)
            assertEquals(categories.drop(1), vm.checkedCategories.value)

            vm.retryCategoryTree(group)
            vm.isScanningTree.first { !it }
            assertEquals(categories.drop(1), vm.checkedCategories.value)
            assertNull(vm.categoryTreeError.value)
            assertEquals(listOf(false, true), searches)
            assertEquals(listOf(false, false, true, true), scans)
        }
    }

    @Test
    fun portraitDetailsResumeAfterModeSwitchAndFailuresCanBeForcedToRetry() = runBlocking {
        withTimeout(5_000) {
            val character = "角色甲"
            val costume = PortraitCostume("first", "时装", PortraitAsset("一.png", "https://example.test/one.png"), null, null)
            val firstLoad = CompletableDeferred<Unit>()
            val detailRefreshes = mutableListOf<Boolean>()
            val indexRefreshes = mutableListOf<Boolean>()
            val vm = MainViewModel(
                scope = this,
                loadCategoryFiles = { _, _, _ -> emptyList() },
                searchPortraits = { _, force -> indexRefreshes += force; listOf(character) },
                loadPortrait = { name, force ->
                    detailRefreshes += force
                    when (detailRefreshes.size) {
                        1 -> { firstLoad.complete(Unit); awaitCancellation() }
                        2 -> throw IOException("立绘暂不可用")
                        else -> CharacterPortraitCatalog(name, listOf(costume))
                    }
                }
            ) { _, _, _, _, _ -> emptyList() }
            vm.onSearchModeChange(SearchMode.PORTRAIT)
            firstLoad.await()
            vm.onSearchModeChange(SearchMode.FILE_SEARCH)
            vm.onSearchModeChange(SearchMode.PORTRAIT)
            vm.isPortraitLoading.first { !it }
            assertEquals("立绘暂不可用", vm.portraitError.value)
            assertEquals(character, vm.selectedPortraitCharacter.value)

            vm.retryPortraitDetails(character)
            vm.isPortraitLoading.first { !it }
            assertEquals(listOf(costume), vm.portraitCostumes.value)
            assertNull(vm.portraitError.value)
            vm.togglePortraitCostume(costume.key)

            vm.refreshSearch()
            vm.isSearching.first { !it }
            vm.isPortraitLoading.first { !it }
            assertNull(vm.selectedPortraitCostumeKey.value)
            assertEquals(listOf(false, true), indexRefreshes)
            assertEquals(listOf(false, false, true, false), detailRefreshes)
        }
    }
}
