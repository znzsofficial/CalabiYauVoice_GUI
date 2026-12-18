package com.nekolaska.calabiyau.feature.settings

import java.io.File

// Match the Download directory at an Android volume root, not a nested folder with the same name.
private val publicDownloadDirectory = Regex(
    """/(?:storage/(?:emulated/[0-9]+|self/primary|[0-9A-Fa-f]{4}-[0-9A-Fa-f]{4})|sdcard|mnt/sdcard)/Download"""
)

internal fun downloadDirectorySummary(
    path: String, includeParent: Boolean = true, downloads: String = "下载", unset: String = "未设置"
): String {
    if (path.isBlank()) return unset
    val directory = File(path).normalize()
    if (directory.name.isEmpty()) return "/"
    if (publicDownloadDirectory.matches(directory.invariantSeparatorsPath)) return downloads
    if (!includeParent) return directory.name

    val parent = directory.parentFile ?: return directory.name
    val parentName = if (publicDownloadDirectory.matches(parent.invariantSeparatorsPath)) downloads else parent.name
    return if (parentName.isEmpty()) directory.name else "$parentName › ${directory.name}"
}
