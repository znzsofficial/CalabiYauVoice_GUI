package viewmodel

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import kotlin.test.*

class FileDialogSelectionTest {
    @Test
    fun loadingFailureAndStaleConfirmationsCannotReplaceManualSelection() = runBlocking {
        val files = listOf("一.mp3" to "url-1", "二.mp3" to "url-2")
        var response = CompletableDeferred(files)
        val vm = MainViewModel(
            scope = this,
            loadCategoryFiles = { _, _, _ -> response.await() },
            scanCategoryTrees = { _, _ -> emptyList() }
        ) { _, _, _, _, _ -> emptyList() }
        vm.onSearchKeywordChange("") // No network search in this scenario.
        val cat = "Category:语音"
        fun open(): Long {
            vm.openFileDialog(cat)
            return assertNotNull(vm.fileDialog.value).requestId
        }
        val first = open()
        yield()
        vm.confirmFileDialog(first, setOf("url-2"))
        val saved = listOf(files.last())
        assertEquals(saved, vm.manualSelectionMap.value[cat])

        response = CompletableDeferred()
        val failed = open()
        vm.confirmFileDialog(failed, emptySet())
        assertIs<FileDialogContent.Loading>(vm.fileDialog.value?.content)
        response.completeExceptionally(java.io.IOException("offline"))
        yield()
        assertIs<FileDialogContent.Failed>(vm.fileDialog.value?.content)
        vm.confirmFileDialog(failed, emptySet())
        assertEquals(saved, vm.manualSelectionMap.value[cat])
        assertEquals(2, vm.categoryTotalCountMap.value[cat])

        response = CompletableDeferred(files)
        open()
        yield()
        assertEquals(setOf("url-2"), assertIs<FileDialogContent.Ready>(vm.fileDialog.value?.content).initialUrls)
        vm.confirmFileDialog(failed, emptySet())
        assertEquals(saved, vm.manualSelectionMap.value[cat])

        response = CompletableDeferred(emptyList())
        val empty = open()
        yield()
        vm.confirmFileDialog(empty, emptySet())
        assertEquals(emptyList(), vm.manualSelectionMap.value[cat])
        assertNull(vm.fileDialog.value)

        response = CompletableDeferred(files)
        val oldGroup = open()
        yield()
        vm.onSelectGroup(data.CharacterGroup("新角色", "Category:新角色", emptyList()))
        vm.confirmFileDialog(oldGroup, setOf("url-1"))
        assertNull(vm.fileDialog.value)
        assertTrue(cat !in vm.checkedCategories.value)
    }

    @Test
    fun filterCloseAndRefreshOnlyAffectTheirOwnDialogRequest() = runBlocking {
        val requests = mutableListOf<Pair<String, Boolean>>()
        val vm = MainViewModel(this) { category, _, force ->
            requests += category to force
            listOf("语音.mp3" to "url")
        }
        vm.onSearchKeywordChange("")
        vm.openFileDialog("Category:A")
        val first = assertNotNull(vm.fileDialog.value).requestId
        vm.setFileDialogFilter(first, "旧筛选")
        yield()
        assertEquals("旧筛选", vm.fileDialog.value?.filter)

        vm.openFileDialog("Category:B")
        val second = assertNotNull(vm.fileDialog.value).requestId
        assertNotEquals(first, second)
        assertEquals("", vm.fileDialog.value?.filter)
        vm.setFileDialogFilter(first, "迟到输入")
        vm.closeFileDialog(first)
        vm.refreshFileDialog(first)
        assertEquals(second, vm.fileDialog.value?.requestId)
        assertEquals("", vm.fileDialog.value?.filter)
        yield()

        vm.refreshFileDialog(second)
        val refreshed = assertNotNull(vm.fileDialog.value).requestId
        assertNotEquals(second, refreshed)
        vm.setFileDialogFilter(refreshed, "加载中输入")
        yield()
        assertEquals("加载中输入", vm.fileDialog.value?.filter)
        assertEquals(listOf("Category:A" to false, "Category:B" to false, "Category:B" to true), requests)
        vm.closeFileDialog(refreshed)
        assertNull(vm.fileDialog.value)
    }
}
