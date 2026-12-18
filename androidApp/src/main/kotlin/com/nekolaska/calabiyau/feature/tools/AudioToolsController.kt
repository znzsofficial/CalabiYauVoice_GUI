package com.nekolaska.calabiyau.feature.tools

import android.content.Context
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import com.nekolaska.calabiyau.R
import java.io.File
import kotlinx.coroutines.CoroutineScope

@Composable
internal fun rememberAudioToolsController(callbacks: ToolJobCallbacks): AudioToolsController {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings = rememberAudioSpectrogramSettings()
    val controller = remember(context, scope, callbacks, settings) {
        AudioToolsController(context, scope, callbacks, settings)
    }
    DisposableEffect(controller) { onDispose { controller.close() } }
    TrackAudioPlayback(controller.preview)
    return controller
}

internal class AudioToolsController(
    private val context: Context,
    private val scope: CoroutineScope,
    private val callbacks: ToolJobCallbacks,
    settings: AudioSpectrogramSettings
) {
    private val strings get() = callbacks.strings
    val history = AudioHistoryController(File(context.cacheDir, "audio_tool_history_${System.nanoTime()}"))
    val options = AudioEditOptions()
    val preview = AudioPreviewController(scope, callbacks, settings)

    fun close() {
        preview.close()
        history.cleanup()
    }

    private fun show(state: AudioPreviewState) {
        val wav = state.wav
        if (wav != null) {
            options.channelMode = if (wav.data.channels == 1) WavChannelMode.MONO_TO_STEREO else WavChannelMode.STEREO_TO_MONO
        }
        preview.show(wav)
    }

    private fun task(error: Int, block: suspend () -> Unit) {
        scope.launchToolTask(callbacks, { e ->
            callbacks.showSnack(strings.getString(error, e.mediaMessage(strings)))
        }, block)
    }

    fun select(index: Int) {
        val step = history.steps.getOrNull(index) ?: return
        task(R.string.media_cannot_load_history) {
            if (history.steps.getOrNull(index) !== step) return@task
            val selected = history.select(index) ?: return@task
            show(selected.second)
            callbacks.showSnack(strings.getString(R.string.media_timeline, step.label))
        }
    }

    fun loadInput(input: PickedInput) {
        task(R.string.media_audio_import_failed) {
            withAudioWorkspace(context.cacheDir) { dir ->
                val asset = withToolIo {
                    prepareAudioImport(context, input, dir) ?: mediaError(R.string.media_cannot_read_audio_file)
                }
                show(history.replaceSource(strings.getString(R.string.media_import), asset))
                callbacks.showSnack(strings.getString(R.string.media_imported, asset.meta.name))
            }
        }
    }

    fun edit(operation: AudioEdit) {
        val input = history.current?.wav?.file ?: return callbacks.showSnack(strings.getString(R.string.media_no_audio_imported))
        val sourceName = history.sourceName
        val label = strings.getString(operation.label)
        task(R.string.media_processing_failed) {
            withAudioWorkspace(context.cacheDir) { dir ->
                val result = withToolIo { operation.process(input, dir, sourceName) }
                result.file?.let { file ->
                    val meta = withToolIo {
                        inspectAudioMeta(context, PickedInput(file = file)) ?: mediaError(R.string.media_cannot_read_audio_metadata)
                    }
                    show(history.append(label, file, meta))
                }
                callbacks.showSnack(strings.getString(result.message, *result.args.toTypedArray()))
            }
        }
    }

    fun export(outputPath: String) {
        val wav = history.current?.wav ?: return callbacks.showSnack(strings.getString(R.string.media_no_audio_to_export))
        val resources = strings
        scope.launchToolJob(callbacks, resources.getString(R.string.media_export_failed)) {
            exportAudio(resources, wav.file, wav.name, outputPath)
        }
    }
}
