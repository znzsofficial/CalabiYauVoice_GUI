package com.nekolaska.calabiyau.feature.tools

import android.net.Uri
import java.io.File

/** Only published files belong in the tools home result, never an editing workspace. */
internal data class ToolOutput(
    val title: String,
    val message: String,
    val files: List<File> = emptyList(),
    val directory: File? = null
)

internal data class PickedInput(
    val file: File? = null,
    val uri: Uri? = null
)

internal fun List<String>.toPickedFileInputs(): List<PickedInput> = map { path ->
    PickedInput(file = File(path))
}

internal fun List<Uri>.toPickedUriInputs(): List<PickedInput> = map { uri ->
    PickedInput(uri = uri)
}

/** Suggest a name only. Public outputs still reserve it atomically in ToolOutputBatch. */
internal fun buildUniqueFile(directory: File, baseName: String, extension: String): File {
    directory.mkdirs()
    val ext = extension.trimStart('.')
    var candidate = File(directory, "$baseName.$ext")
    var index = 1
    while (candidate.exists()) {
        checkToolCancellation()
        candidate = File(directory, "${baseName}_$index.$ext")
        index++
    }
    return candidate
}

internal fun sanitizeFileName(name: String): String {
    return name
        .replace(Regex("[\\\\/:*?\"<>|]"), "_")
        .replace(Regex("\\s+"), " ")
        .trim()
        .ifBlank { "untitled" }
}
