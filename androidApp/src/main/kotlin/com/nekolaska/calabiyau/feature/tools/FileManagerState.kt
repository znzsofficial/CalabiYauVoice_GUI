package com.nekolaska.calabiyau.feature.tools

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File

enum class FileManagerPickerMode { DIRECTORY, FILES }

// Identity distinguishes a refresh and even an A → B → A navigation from the original read.
internal class DirectoryReadRequest(val directory: File)

internal class DirectorySnapshot(
    val entries: List<ManagedFileEntry>,
    val metadata: Map<String, String> = emptyMap()
) {
    val byFile = entries.associateBy { it.file }
}

internal enum class FileAction { Rename, Delete, BatchDelete }
internal class FileConfirmation(val action: FileAction, val targets: List<ManagedFileEntry>)
internal enum class FileClick { Handled, Open, Pick, FileRequired, DirectoryRequired }

/** Main-thread state. IO returns one complete snapshot; no filesystem access in event handlers. */
internal class FileManagerState(
    val root: File,
    initial: File = root,
    val picker: FileManagerPickerMode? = null,
    val multiple: Boolean = true
) {
    var request by mutableStateOf(DirectoryReadRequest(initial))
        private set
    var snapshot by mutableStateOf<DirectorySnapshot?>(null)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var loading by mutableStateOf(true)
        private set
    // null = browsing; empty = selection mode with all items unchecked.
    var selection by mutableStateOf<Set<ManagedFileEntry>?>(null)
        private set
    var menu by mutableStateOf<ManagedFileEntry?>(null)
        private set
    var confirmation by mutableStateOf<FileConfirmation?>(null)
        private set
    var renameError by mutableStateOf<String?>(null)
        private set
    private var running by mutableStateOf<FileOperation?>(null)
    val busy get() = running != null
    val ready get() = !loading && snapshot != null && !busy

    fun refresh() {
        request = DirectoryReadRequest(request.directory)
        loading = true
        error = null
    }

    private fun navigate(directory: File) {
        request = DirectoryReadRequest(directory)
        loading = true
        error = null
        resetContent()
    }

    fun up() {
        if (request.directory != root) navigate(request.directory.parentFile ?: root)
    }

    private fun resetContent() {
        snapshot = null
        selection = null
        menu = null
        confirmation = null
        renameError = null
    }

    fun loaded(read: DirectoryReadRequest, result: DirectorySnapshot) {
        if (read !== request || !loading) return
        snapshot = result
        loading = false
        fun retained(entry: ManagedFileEntry) = result.byFile[entry.file] == entry
        selection = selection?.filterTo(linkedSetOf(), ::retained)?.takeIf { it.isNotEmpty() }
        menu = menu?.takeIf(::retained)
        confirmation = confirmation?.takeIf { dialog ->
            when (dialog.action) {
                FileAction.BatchDelete -> selection == dialog.targets.toSet()
                else -> menu == dialog.targets.single()
            }
        }
        if (confirmation == null) renameError = null
    }

    fun failed(read: DirectoryReadRequest, message: String) {
        if (read !== request || !loading) return
        resetContent()
        loading = false
        error = message
    }

    fun clearSelection() {
        if (selection != null) {
            selection = null
            confirmation = null
        }
    }

    fun toggleAll() {
        val selected = selection ?: return
        if (!ready || confirmation != null) return
        val eligible = snapshot!!.entries.filter { picker == null || !it.directory }
        selection = if (selected.size == eligible.size) emptySet() else eligible.toSet()
    }

    fun click(entry: ManagedFileEntry, longPress: Boolean): FileClick {
        if (!ready || menu != null || confirmation != null || snapshot?.byFile?.get(entry.file) != entry) {
            return FileClick.Handled
        }
        val selected = selection
        when {
            entry.directory && selected == null && (!longPress || picker != null) -> navigate(entry.file)
            entry.directory && picker != null -> return if (longPress) FileClick.Handled else FileClick.FileRequired
            picker == FileManagerPickerMode.DIRECTORY -> return FileClick.DirectoryRequired
            picker == FileManagerPickerMode.FILES && !multiple -> return FileClick.Pick
            picker == null && selected == null && !longPress -> return FileClick.Open
            else -> selection = if (entry in selected.orEmpty()) selected.orEmpty() - entry else selected.orEmpty() + entry
        }
        return FileClick.Handled
    }

    fun openMenu(entry: ManagedFileEntry) {
        if (ready && picker == null && selection == null && menu == null && snapshot?.byFile?.get(entry.file) == entry) {
            menu = entry
        }
    }

    fun closeMenu() {
        if (!busy && confirmation == null) menu = null
    }

    fun ask(action: FileAction) {
        if (!ready || picker != null || confirmation != null) return
        renameError = null
        val targets = if (action == FileAction.BatchDelete) selection.orEmpty().toList() else listOfNotNull(menu)
        if (targets.isNotEmpty()) confirmation = FileConfirmation(action, targets)
    }

    fun clearRenameError() { renameError = null }

    fun dismiss(dialog: FileConfirmation) {
        if (!busy && confirmation === dialog) confirmation = null
    }

    fun confirm(dialog: FileConfirmation, name: String? = null): FileOperation? {
        if (!ready || confirmation !== dialog) return null
        if (dialog.action == FileAction.Rename) {
            if (name == null || !validManagedFileName(name) || name == dialog.targets.single().file.name) return null
            return FileOperation.Rename(request, dialog.targets.single(), name).also { running = it }
        }
        menu = null
        confirmation = null
        selection = null
        return FileOperation.Delete(request, dialog.targets, dialog.action == FileAction.BatchDelete).also { running = it }
    }

    fun pick(read: DirectoryReadRequest, single: ManagedFileEntry? = null): FileOperation? {
        if (!ready || read !== request || picker == null) return null
        val operation = when (picker) {
            FileManagerPickerMode.DIRECTORY -> FileOperation.PickDirectory(read)
            FileManagerPickerMode.FILES -> {
                val targets = if (multiple) snapshot!!.entries.filter { it in selection.orEmpty() } else listOfNotNull(single)
                if (targets.isEmpty() || targets.any { it.directory || snapshot?.byFile?.get(it.file) != it }) return null
                FileOperation.PickFiles(read, targets, multiple)
            }
        }
        running = operation
        return operation
    }

    /** Only the owning request may deliver a callback or message. A concurrent read may predate a write. */
    fun finish(operation: FileOperation, failure: String? = null): Boolean {
        if (running !== operation) return false
        running = null
        val current = request === operation.read
        if (operation is FileOperation.Delete || operation is FileOperation.Rename) {
            if (current && failure == null) {
                menu = null
                confirmation = null
            } else if (current && operation is FileOperation.Rename) {
                renameError = failure
            }
            if (request.directory == operation.read.directory && error == null) refresh()
        } else {
            if (!current || (operation is FileOperation.PickFiles && multiple && selection == null)) return false
            if (failure != null) refresh()
        }
        return current
    }
}
