package com.nekolaska.calabiyau.feature.tools

import com.nekolaska.calabiyau.R
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.File
import java.io.IOException

internal data class ManagedFileEntry(
    val file: File,
    val directory: Boolean,
    val size: Long,
    val modified: Long,
    val childCount: Int?,
    val canonicalPath: String = file.absolutePath,
    val link: Boolean = false
)

private fun withinCanonicalRoot(base: File, target: File): Boolean =
    target == base || target.path.startsWith(base.path.trimEnd(File.separatorChar) + File.separator)

internal fun File.isWithinManagedRoot(root: File): Boolean = withinCanonicalRoot(root.canonicalFile, canonicalFile)

internal data class ToolBrowserLocation(val rootPath: String, val initialPath: String?)

/** Resolves a tool request at the navigation boundary. An initial location never grants authority. */
internal fun toolBrowserLocation(savedRoot: String, requested: String?): ToolBrowserLocation {
    val root = File(savedRoot).absoluteFile
    val initial = requested?.let { path -> runCatching {
        File(path).canonicalFile.takeIf { it.isDirectory && it.isWithinManagedRoot(root) }?.path
    }.getOrNull() }
    return ToolBrowserLocation(root.path, initial)
}

/** Keep the root's spelling (including system aliases) so walking up stops at the configured root. */
internal fun initialManagedDirectory(root: File, requested: String?): File {
    val path = toolBrowserLocation(root.path, requested).initialPath ?: return root
    return runCatching {
        val base = root.canonicalFile
        val initial = File(path)
        if (withinCanonicalRoot(base, initial)) root.resolve(initial.relativeTo(base)).normalize() else root
    }.getOrDefault(root)
}

internal class FileOperationFailure(val label: Int) : IOException()
internal class InvalidFileSelection(val label: Int) : IllegalArgumentException()

internal fun requireFile(valid: Boolean, label: Int) {
    if (!valid) throw InvalidFileSelection(label)
}

internal fun validManagedFileName(name: String): Boolean = name.isNotBlank() && name != "." && name != ".." &&
    name.none { it == '/' || it == '\\' || it.isISOControl() }

/** Called on IO; a failed read must never masquerade as an empty folder. */
internal fun readManagedDirectory(
    root: File, directory: File, isLink: (File) -> Boolean = { false }
): List<ManagedFileEntry> {
    requireFile(directory.isWithinManagedRoot(root), R.string.ui_file_folder_boundary)
    if (!directory.isDirectory) throw FileOperationFailure(R.string.ui_file_moved)
    val children = directory.listFiles() ?: throw FileOperationFailure(R.string.ui_file_read)
    val base = root.canonicalFile
    return children.mapNotNull { file ->
        val canonical = runCatching { file.canonicalFile }.getOrNull() ?: return@mapNotNull null
        if (!withinCanonicalRoot(base, canonical)) return@mapNotNull null
        managedEntry(file, isLink, canonical.path)
    }.sortedWith(compareByDescending<ManagedFileEntry> { it.directory }.thenBy { it.file.name.lowercase() })
}

private fun managedEntry(file: File, isLink: (File) -> Boolean, canonicalPath: String): ManagedFileEntry {
    val directory = file.isDirectory
    return ManagedFileEntry(file, directory, file.length(), file.lastModified(),
        if (directory) file.list()?.size else null, canonicalPath, isLink(file))
}

internal fun ManagedFileEntry.requireUnchanged(root: File, isLink: (File) -> Boolean) {
    val canonical = file.canonicalFile
    requireFile(withinCanonicalRoot(root.canonicalFile, canonical) && file.exists() && managedEntry(file, isLink, canonical.path) == this,
        R.string.ui_file_missing)
}

internal fun renameManagedFile(root: File, source: File, name: String, isLink: (File) -> Boolean = { false }): File {
    requireFile(validManagedFileName(name), R.string.ui_file_name)
    val parent = source.parentFile ?: throw FileOperationFailure(R.string.ui_file_rename_root)
    requireFile(source.canonicalFile != root.canonicalFile && source.isWithinManagedRoot(root) && parent.isWithinManagedRoot(root), R.string.ui_file_file_boundary)
    val target = File(parent, name)
    requireFile(target.canonicalFile.parentFile == parent.canonicalFile, R.string.ui_file_destination)
    if (target.exists() || isLink(target)) throw FileOperationFailure(R.string.ui_file_exists)
    if (!source.renameTo(target)) throw FileOperationFailure(R.string.ui_file_rename)
    return target
}

/** No chmod or shell bypass. Never follow directory symlinks, including during permission changes. */
internal suspend fun deleteManagedFile(root: File, source: File, isLink: (File) -> Boolean): Boolean {
    val parent = source.parentFile ?: return false
    requireFile(parent.isWithinManagedRoot(root) && source.absoluteFile.normalize() != root.absoluteFile.normalize(), R.string.ui_file_delete_boundary)
    suspend fun remove(file: File): Boolean {
        currentCoroutineContext().ensureActive()
        requireFile(file.parentFile?.isWithinManagedRoot(root) == true, R.string.ui_file_file_boundary)
        val link = isLink(file)
        requireFile(link || file.canonicalFile != root.canonicalFile, R.string.ui_file_delete_boundary)
        if (!link && file.isDirectory) {
            requireFile(file.isWithinManagedRoot(root), R.string.ui_file_folder_boundary)
            val children = file.listFiles() ?: return false
            var complete = true
            for (child in children) if (!remove(child)) complete = false
            if (!complete) return false
        }
        return file.delete() || (!link && !file.exists())
    }
    return remove(source)
}

internal fun selectableManagedFiles(entries: List<ManagedFileEntry>, picker: Boolean): List<File> =
    entries.filter { !picker || !it.directory }.map { it.file }

internal fun validateManagedFileSelection(root: File, files: List<File>, multiple: Boolean): List<File> {
    val selected = files.distinctBy { it.canonicalPath }
    requireFile(selected.isNotEmpty() && (multiple || selected.size == 1),
        if (multiple) R.string.ui_file_multiple else R.string.ui_file_choose)
    requireFile(selected.all { it.isFile && it.isWithinManagedRoot(root) }, R.string.ui_file_missing)
    return selected
}

internal fun managedGalleryFiles(entries: List<ManagedFileEntry>): List<File> = entries
    .filter { !it.directory && it.file.extension.lowercase() in setOf("png", "jpg", "jpeg", "webp", "gif", "bmp") }
    .map { it.file }
