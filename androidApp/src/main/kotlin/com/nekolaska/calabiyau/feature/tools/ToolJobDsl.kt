package com.nekolaska.calabiyau.feature.tools

import com.nekolaska.calabiyau.R
import android.content.res.Resources
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.asContextElement
import kotlinx.coroutines.currentCoroutineContext

/**
 * 工具页任务回调集合，避免每个任务重复传递同一组三个回调。
 */
internal data class ToolJobCallbacks(
    val strings: Resources,
    val onBusyChange: (Boolean) -> Unit,
    val onResult: (ToolOutput) -> Unit,
    val showSnack: (String) -> Unit
)

internal data class ToolPreview<T>(val data: T? = null, val error: Throwable? = null)

internal suspend fun <T : Any> loadToolPreview(read: () -> T?): ToolPreview<T> = try {
    val data = withContext(Dispatchers.IO + toolTaskJob.asContextElement(currentCoroutineContext()[Job])) {
        checkToolCancellation()
        read().also { checkToolCancellation() }
    }
    if (data == null) ToolPreview(error = MediaFailure(R.string.media_cannot_read_image)) else ToolPreview(data = data)
} catch (e: CancellationException) { throw e }
catch (e: Exception) { ToolPreview(error = e) }

/**
 * 工具页通用执行框架：管理 busy 状态、IO 调度、错误提示。
 *
 * @param callbacks 工具页任务回调集合
 * @param errorLabel 操作名称（用于错误提示 "xxx失败：..."）
 * @param onSuccess 成功后的额外清理（可选）
 * @param block 在 IO 线程执行的核心逻辑，须返回 [ToolOutput]
 */
internal fun CoroutineScope.launchToolJob(
    callbacks: ToolJobCallbacks,
    errorLabel: String,
    onSuccess: ((ToolOutput) -> Unit)? = null,
    block: suspend () -> ToolOutput
): Job = launch {
    callbacks.onBusyChange(true)
    try {
        val output = withContext(Dispatchers.IO + toolTaskJob.asContextElement(currentCoroutineContext()[Job])) {
            checkToolCancellation()
            block().also { checkToolCancellation() }
        }
        callbacks.onResult(output)
        callbacks.showSnack(output.message)
        onSuccess?.invoke(output)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        callbacks.showSnack(callbacks.strings.getString(R.string.media_error_detail, errorLabel, e.mediaMessage(callbacks.strings)))
    } finally {
        callbacks.onBusyChange(false)
    }
}

private class MediaFailure(val id: Int, val args: Array<out Any> = emptyArray()) : IllegalStateException()
private class InvalidMedia(val id: Int) : IllegalArgumentException()

internal fun mediaError(id: Int, vararg args: Any): Nothing = throw MediaFailure(id, args)

internal fun mediaCheck(valid: Boolean, id: Int, vararg args: Any) {
    if (!valid) mediaError(id, *args)
}

internal fun mediaRequire(valid: Boolean, id: Int) {
    if (!valid) throw InvalidMedia(id)
}

internal fun Throwable.mediaMessage(strings: Resources): String = when (this) {
    is MediaFailure -> strings.getString(id, *args)
    is InvalidMedia -> strings.getString(id)
    else -> message ?: strings.getString(R.string.media_unknown_error)
}
