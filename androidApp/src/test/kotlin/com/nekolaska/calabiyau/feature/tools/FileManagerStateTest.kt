package com.nekolaska.calabiyau.feature.tools

import java.io.File
import kotlin.test.*

class FileManagerStateTest {
    private val root = File("root").absoluteFile
    private val a = ManagedFileEntry(File(root, "a"), false, 10, 20, null)
    private val b = ManagedFileEntry(File(root, "b"), false, 15, 30, null)
    private val folder = ManagedFileEntry(File(root, "dir"), true, 0, 40, 1)

    private fun FileManagerState.load(vararg rows: ManagedFileEntry) = loaded(request, DirectorySnapshot(rows.toList()))

    @Test fun navigatingBackRejectsLateReadsEvenAtTheSamePath() {
        val state = FileManagerState(root)
        val first = state.request
        state.load(folder)
        state.click(folder, false)
        val child = state.request
        assertEquals(folder.file, child.directory)
        assertNull(state.snapshot)
        state.up()
        state.loaded(first, DirectorySnapshot(listOf(a)))
        state.failed(child, "late")
        assertTrue(state.loading)
        assertNull(state.error)
        state.load(b)
        state.failed(first, "late")
        state.loaded(child, DirectorySnapshot(emptyList()))
        assertEquals(listOf(b), state.snapshot?.entries)
        assertTrue(state.ready)
    }

    @Test fun refreshKeepsUnchangedTargetsButNeverConfirmsASmallerBatch() {
        val state = FileManagerState(root)
        state.load(a, b)
        state.click(a, true)
        state.toggleAll()
        state.ask(FileAction.BatchDelete)
        val dialog = assertNotNull(state.confirmation)
        state.refresh()
        assertNull(state.confirm(dialog))
        state.load(folder, b, a.copy())
        assertSame(dialog, state.confirmation)
        state.refresh()
        state.load(a)
        assertEquals(setOf(a), state.selection)
        assertNull(state.confirmation)
        state.ask(FileAction.BatchDelete)
        assertNull(state.confirm(dialog))
        val next = assertNotNull(state.confirmation)
        val operation = assertIs<FileOperation.Delete>(state.confirm(next))
        assertEquals(listOf(a), operation.targets)
        assertNull(state.confirm(next))
        assertNull(state.selection)
        assertTrue(state.finish(operation))
        assertTrue(state.loading)
    }

    @Test fun lateDeleteDoesNotRefreshTheParentOrDeliverFeedbackThere() {
        val state = FileManagerState(root, initial = folder.file)
        val child = a.copy(file = File(folder.file, "a"))
        state.load(child)
        state.openMenu(child)
        state.ask(FileAction.Delete)
        val dialog = assertNotNull(state.confirmation)
        val operation = assertNotNull(state.confirm(dialog))
        assertNull(state.confirm(dialog))
        state.up()
        val parent = state.request
        state.load(folder)
        assertFalse(state.finish(operation))
        assertSame(parent, state.request)
        assertTrue(state.ready)
        assertNull(state.menu)
    }

    @Test fun samePathReplacementInvalidatesMenuAndBothConfirmations() {
        for (action in listOf(FileAction.Delete, FileAction.Rename)) {
            for (changed in listOf(a.copy(directory = true), a.copy(size = 11), a.copy(modified = 21),
                a.copy(link = true), a.copy(canonicalPath = b.canonicalPath))) {
                val state = FileManagerState(root)
                state.load(a)
                state.openMenu(a)
                state.ask(action)
                val dialog = assertNotNull(state.confirmation)
                state.refresh()
                state.load(changed)
                assertNull(state.menu)
                assertNull(state.confirmation)
                assertNull(state.confirm(dialog, "new"))
            }
        }
    }

    @Test fun renameFailureAllowsRetryOnlyAfterReloadAndReadFailureClearsTheDialog() {
        val state = FileManagerState(root)
        state.load(a)
        state.openMenu(a)
        state.ask(FileAction.Rename)
        val dialog = assertNotNull(state.confirmation)
        assertNull(state.confirm(dialog, ".."))
        val first = assertNotNull(state.confirm(dialog, "new"))
        state.dismiss(dialog)
        assertSame(dialog, state.confirmation)
        assertNull(state.confirm(dialog, "again"))
        assertTrue(state.finish(first, "exists"))
        assertNull(state.confirm(dialog, "again"))
        state.load(a)
        assertEquals("exists", state.renameError)
        val retry = assertNotNull(state.confirm(dialog, "again"))
        assertFalse(state.finish(first))
        assertTrue(state.busy)
        state.refresh()
        state.failed(state.request, "unreadable")
        assertNull(state.confirmation)
        assertNull(state.menu)
        assertFalse(state.finish(retry, "late"))
        assertFalse(state.busy)
        assertEquals("unreadable", state.error)
        assertNull(state.renameError)
    }

    @Test fun pickerRejectsDirectoriesAndOnlyDeliversTheCurrentSelection() {
        val state = FileManagerState(root, picker = FileManagerPickerMode.FILES)
        state.load(folder, a, b)
        state.openMenu(a)
        assertNull(state.menu)
        state.click(a, false)
        assertEquals(FileClick.FileRequired, state.click(folder, false))
        state.click(folder, true)
        state.toggleAll()
        assertEquals(setOf(a, b), state.selection)
        state.ask(FileAction.BatchDelete)
        assertNull(state.confirmation)
        val op = assertIs<FileOperation.PickFiles>(state.pick(state.request))
        assertEquals(listOf(a, b), op.targets)
        assertNull(state.pick(state.request))
        state.refresh()
        state.load(folder, b, a.copy(directory = true))
        assertFalse(state.finish(op))
        assertEquals(setOf(b), state.selection)
        val next = assertNotNull(state.pick(state.request))
        state.clearSelection()
        assertFalse(state.finish(next))
        assertNull(state.pick(state.request))
    }

    @Test fun singlePickerClickAndLongPressCannotEnterMultiSelection() {
        val state = FileManagerState(root, picker = FileManagerPickerMode.FILES, multiple = false)
        state.load(folder, a)
        for (longPress in listOf(true, false)) {
            assertEquals(FileClick.Pick, state.click(a, longPress))
            state.toggleAll()
            assertNull(state.selection)
            assertNull(state.pick(state.request, folder))
            assertNull(state.pick(state.request, b))
            val op = assertIs<FileOperation.PickFiles>(state.pick(state.request, a))
            assertFalse(op.multiple)
            assertTrue(state.finish(op))
        }
    }

    @Test fun emptyDirectoryCanBePickedButLoadingErrorAndOldRequestsCannot() {
        val state = FileManagerState(root, picker = FileManagerPickerMode.DIRECTORY)
        val old = state.request
        assertNull(state.pick(old))
        state.load()
        val pick = assertIs<FileOperation.PickDirectory>(state.pick(old))
        state.refresh()
        state.failed(state.request, "error")
        assertFalse(state.finish(pick, "late"))
        assertEquals("error", state.error)
        assertNull(state.pick(state.request))
        state.refresh()
        state.load(a)
        assertNull(state.pick(old))
        assertEquals(FileClick.DirectoryRequired, state.click(a, true))
    }
}
