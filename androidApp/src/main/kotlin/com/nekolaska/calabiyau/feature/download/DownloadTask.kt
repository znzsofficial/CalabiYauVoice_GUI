package com.nekolaska.calabiyau.feature.download

import android.content.res.Resources
import com.nekolaska.calabiyau.R
import data.CharacterGroup
import data.SharedJson
import kotlinx.serialization.Serializable
import portrait.PortraitCostume
import java.util.UUID

@Serializable
sealed class DownloadTask {
    @Serializable
    data class Portrait(val characterName: String, val costume: PortraitCostume) : DownloadTask()
    @Serializable
    data class FileSearch(val files: List<Pair<String, String>>) : DownloadTask()
    @Serializable
    data class ExactFiles(val files: List<Pair<String, String>>) : DownloadTask()
    @Serializable
    data class Category(
        val group: CharacterGroup,
        val checkedCategories: List<String>,
        val manualSelectionMap: Map<String, List<Pair<String, String>>>,
        val voiceOnly: Boolean
    ) : DownloadTask()
}

/** Persist task, directory and options together. Retries never read the current UI selection. */
@Serializable
data class ResourceDownloadRequest(
    val task: DownloadTask,
    val savePath: String,
    val maxConcurrency: Int,
    val id: String = UUID.randomUUID().toString()
) {
    fun encode(): String = SharedJson.encodeToString(serializer(), this)

    companion object {
        fun restore(json: String?): ResourceDownloadRequest? = json?.let {
            runCatching { SharedJson.decodeFromString(serializer(), it) }.getOrNull()
        }

        /** Deep-copy all caller-owned collections before starting asynchronous work. */
        fun snapshot(task: DownloadTask, path: String, concurrency: Int): ResourceDownloadRequest =
            checkNotNull(restore(ResourceDownloadRequest(task, path, concurrency).encode()))
    }
}

internal class DownloadText(private val id: Int, private vararg val args: Any) {
    fun render(strings: Resources): String = strings.getString(id, *args)
}

internal sealed interface DownloadIssue {
    data class Files(val failed: Int, val missing: Int) : DownloadIssue
    data class Categories(val failed: Int) : DownloadIssue
    data class Reason(val label: Int) : DownloadIssue
    data class InCategory(val name: String, val issue: DownloadIssue) : DownloadIssue

    fun render(strings: Resources): String = when (this) {
        is Files -> if (missing > 0) strings.getString(R.string.transfer_failures_with_missing, failed, missing)
            else strings.getString(R.string.transfer_failures, failed)
        is Categories -> strings.getString(R.string.transfer_categories, failed)
        is Reason -> strings.getString(label)
        is InCategory -> strings.getString(R.string.transfer_detail, name, issue.render(strings))
    }
}

internal data class ResourceDownloadFailure(
    val request: ResourceDownloadRequest,
    val warnings: List<ResumeWarning> = emptyList(),
    val savedCount: Int = 0,
    val details: List<DownloadIssue> = emptyList(),
) {
    fun render(strings: Resources): String = buildList {
        warnings.distinct().forEach { add(strings.getString(it.label)) }
        add(if (savedCount > 0) strings.getString(R.string.transfer_partial, savedCount)
            else strings.getString(R.string.ui_download_failed))
        details.forEach { add(it.render(strings)) }
    }.joinToString("\n")
}

internal enum class ResumeWarning(val label: Int) {
    SAVE(R.string.transfer_resume_save),
    CLEAR(R.string.transfer_resume_clear)
}
