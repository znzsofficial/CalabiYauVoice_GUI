package com.nekolaska.calabiyau.feature.download

import android.content.res.Resources
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.core.i18n.gameName
import data.DownloadRecord
import java.io.File

internal const val FILE_SEARCH_NAME = "文件搜索"
internal const val EXACT_FILES_NAME = "按文件名"

internal fun DownloadRecord.historyTitle(): String {
    // The old file-search writer used this exact title/count pair for successful batches.
    if (status != "success" || fileCount <= 0 || name != "$FILE_SEARCH_NAME (${fileCount}个)") return name
    // Category records use the character name as their directory, even when it looks like this title.
    return if (savePath.isEmpty() || File(savePath).name == FILE_SEARCH_NAME) FILE_SEARCH_NAME else name
}

/** Localize only task labels and known names, never a path or a file name. */
internal fun DownloadRecord.localizedTitle(strings: Resources): String = when (val source = historyTitle()) {
    FILE_SEARCH_NAME -> strings.getString(R.string.ui_files)
    EXACT_FILES_NAME -> strings.getString(R.string.ui_file_names)
    else -> {
        val name = source.substringBefore(" / ")
        strings.gameName(name) + source.removePrefix(name)
    }
}
