package com.nekolaska.calabiyau.feature.tools

import com.nekolaska.calabiyau.R
import kotlinx.coroutines.CancellationException
import java.io.File

internal sealed class FileOperation(val read: DirectoryReadRequest) {
    class PickDirectory(read: DirectoryReadRequest) : FileOperation(read)
    class PickFiles(read: DirectoryReadRequest, val targets: List<ManagedFileEntry>, val multiple: Boolean) : FileOperation(read)
    class Rename(read: DirectoryReadRequest, val target: ManagedFileEntry, val name: String) : FileOperation(read)
    class Delete(read: DirectoryReadRequest, val targets: List<ManagedFileEntry>, val batch: Boolean) : FileOperation(read)
}

internal sealed interface FileResult {
    class Directory(val directory: File) : FileResult
    class Files(val files: List<File>) : FileResult
    object Renamed : FileResult
    class Deleted(val count: Int, val failures: Int, val batch: Boolean) : FileResult
}

/** Run on IO. Recheck the exact entry shown to the user, including changes since the last refresh. */
internal suspend fun FileOperation.execute(root: File, isLink: (File) -> Boolean): FileResult = when (this) {
    is FileOperation.PickDirectory -> {
        val directory = read.directory
        requireFile(directory.isDirectory && directory.isWithinManagedRoot(root), R.string.ui_folder_unavailable)
        FileResult.Directory(directory)
    }
    is FileOperation.PickFiles -> {
        targets.forEach { it.requireUnchanged(root, isLink) }
        FileResult.Files(validateManagedFileSelection(root, targets.map { it.file }, multiple))
    }
    is FileOperation.Rename -> {
        target.requireUnchanged(root, isLink)
        renameManagedFile(root, target.file, name, isLink)
        FileResult.Renamed
    }
    is FileOperation.Delete -> {
        var count = 0
        for (target in targets) {
            try {
                target.requireUnchanged(root, isLink)
                if (deleteManagedFile(root, target.file, isLink)) count++
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!batch) throw e
            }
        }
        FileResult.Deleted(count, targets.size - count, batch)
    }
}
