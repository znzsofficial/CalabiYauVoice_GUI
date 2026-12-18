package com.nekolaska.calabiyau.feature.tools

import android.content.res.Resources
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalResources
import com.nekolaska.calabiyau.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.asContextElement
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal class ToolJobCallbacks(
    val strings: Resources,
    onBusyChange: (Boolean) -> Unit,
    val onResult: (ToolOutput) -> Unit,
    val showSnack: (String) -> Unit
) {
    val tasks = ToolTaskRunner(onBusyChange)
}

/** Parent callbacks may change on recomposition without replacing the editor's task owner. */
@Composable
internal fun rememberToolJobCallbacks(
    onBusyChange: (Boolean) -> Unit,
    onResult: (ToolOutput) -> Unit,
    showSnack: (String) -> Unit
): ToolJobCallbacks {
    val strings = LocalResources.current
    val busy by rememberUpdatedState(onBusyChange)
    val result by rememberUpdatedState(onResult)
    val snack by rememberUpdatedState(showSnack)
    return remember(strings) {
        ToolJobCallbacks(strings, { busy(it) }, { result(it) }, { snack(it) })
    }
}

/** Editor actions start on the UI thread. Ignore repeated taps instead of queuing writes. */
internal class ToolTaskRunner(private val onBusyChange: (Boolean) -> Unit) {
    private var running = false

    fun start(scope: CoroutineScope, onError: (Exception) -> Unit, block: suspend () -> Unit): Job =
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            ensureActive()
            if (running) return@launch
            running = true
            try {
                onBusyChange(true)
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ensureActive()
                onError(e)
            } finally {
                running = false
                onBusyChange(false)
            }
        }
}

internal fun CoroutineScope.launchToolTask(
    callbacks: ToolJobCallbacks,
    onError: (Exception) -> Unit,
    block: suspend () -> Unit
): Job = callbacks.tasks.start(this, onError, block)

/** Bind synchronous codec and file copy loops to the calling coroutine's cancellation. */
internal suspend fun <T> withToolIo(block: suspend () -> T): T =
    withContext(Dispatchers.IO + toolTaskJob.asContextElement(currentCoroutineContext()[Job])) {
        checkToolCancellation()
        block().also { checkToolCancellation() }
    }

internal data class ToolPreview<T>(val data: T? = null, val error: Throwable? = null)

internal suspend fun <T : Any> loadToolPreview(read: () -> T?): ToolPreview<T> = try {
    val data = withToolIo { read() }
    if (data == null) ToolPreview(error = MediaFailure(R.string.media_cannot_read_image)) else ToolPreview(data = data)
} catch (e: CancellationException) { throw e }
catch (e: Exception) { ToolPreview(error = e) }

/** Editing and previews stay private; only a successful export updates the result card. */
internal fun CoroutineScope.launchToolJob(
    callbacks: ToolJobCallbacks,
    errorLabel: String,
    onSuccess: ((ToolOutput) -> Unit)? = null,
    block: suspend () -> ToolOutput
): Job = launchToolTask(callbacks, onError = { e ->
    val strings = callbacks.strings
    val reason = e.mediaMessage(strings)
    callbacks.showSnack(if (reason == errorLabel) reason else strings.getString(R.string.media_error_detail, errorLabel, reason))
}) {
    val output = withToolIo(block)
    callbacks.onResult(output)
    callbacks.showSnack(output.message)
    onSuccess?.invoke(output)
}

private class MediaFailure(val id: Int, val args: Array<out Any> = emptyArray()) : IllegalStateException()
private class InvalidMedia(val id: Int) : IllegalArgumentException()

internal fun mediaError(id: Int, vararg args: Any): Nothing = throw MediaFailure(id, args)

internal fun mediaCheck(valid: Boolean, id: Int, vararg args: Any) {
    if (!valid) mediaError(id, *args)
}

internal fun invalidMedia(id: Int): Nothing = throw InvalidMedia(id)

internal fun mediaRequire(valid: Boolean, id: Int) {
    if (!valid) invalidMedia(id)
}

internal fun Throwable.mediaMessage(strings: Resources): String = when (this) {
    is MediaFailure -> strings.getString(id, *args)
    is InvalidMedia -> strings.getString(id)
    is SecurityException -> strings.getString(R.string.transfer_permission)
    is java.io.FileNotFoundException -> strings.getString(R.string.ui_selected_file_unavailable)
    else -> strings.getString(R.string.media_unknown_error)
}
