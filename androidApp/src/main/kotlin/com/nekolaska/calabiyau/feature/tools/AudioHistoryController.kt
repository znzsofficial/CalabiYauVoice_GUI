package com.nekolaska.calabiyau.feature.tools

import com.nekolaska.calabiyau.R
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.nekolaska.calabiyau.core.util.bestEffort
import java.io.File
import kotlinx.coroutines.CancellationException

private const val AUDIO_HISTORY_MAX_STEPS = 24
private const val AUDIO_HISTORY_MAX_BYTES = 256L * 1024L * 1024L

internal data class AudioPreviewState(val meta: AudioMeta, val wav: LoadedWavAudio? = null)

internal data class AudioHistoryStep(
    val label: String,
    val wavFile: File,
    val meta: AudioMeta
)

internal class AudioHistoryController(
    private val historyDir: File,
    private val maxSteps: Int = AUDIO_HISTORY_MAX_STEPS,
    private val maxBytes: Long = AUDIO_HISTORY_MAX_BYTES
) {
    var current by mutableStateOf<AudioPreviewState?>(null)
        private set
    private var closed = false
    private val entries = mutableStateListOf<AudioHistoryStep>()
    val steps: List<AudioHistoryStep> get() = entries
    var currentIndex by mutableIntStateOf(-1)
        private set

    var sourceName: String = ""
        private set

    suspend fun replaceSource(label: String, source: AudioImport): AudioPreviewState {
        requireOpen()
        source.wavFile?.let { return append(label, it, source.meta, replace = true) }
        mediaCheck(steps.isEmpty(), R.string.media_decoding_failed_your_edits_are_intact)
        return AudioPreviewState(source.meta).also { current = it }
    }

    private fun requireOpen() {
        if (closed) throw CancellationException("Audio session closed")
    }

    suspend fun append(label: String, file: File, meta: AudioMeta, replace: Boolean = false): AudioPreviewState {
        requireOpen()
        val keep = if (replace) 0 else currentIndex + 1
        var candidate: File? = null
        var committed = false
        try {
            val prepared = withToolIo {
                historyDir.mkdirs()
                val target = File.createTempFile("step_${keep + 1}_", ".wav", historyDir)
                candidate = target
                file.copyToolFile(target)
                val step = AudioHistoryStep(label, target, meta)
                step to readStep(step)
            }
            requireOpen()
            // No suspension between replacing the branch and installing the validated candidate.
            val removed = steps.drop(keep)
            while (steps.size > keep) entries.removeAt(steps.lastIndex)
            entries.add(prepared.first)
            currentIndex = steps.lastIndex
            if (keep == 0) sourceName = meta.name
            current = prepared.second
            committed = true
            removed.forEach { it.wavFile.deleteTempQuietly() }
            trimCache()
            return prepared.second
        } finally {
            if (!committed) candidate?.deleteTempQuietly()
            // A cancelled worker may have created the directory after page disposal.
            if (closed) bestEffort { historyDir.deleteRecursively() }
        }
    }

    suspend fun select(index: Int): Pair<AudioHistoryStep, AudioPreviewState>? {
        if (index == currentIndex || index !in steps.indices) return null
        val step = steps[index]
        val state = withToolIo { readStep(step) }
        requireOpen()
        if (steps.getOrNull(index) !== step) return null
        currentIndex = index
        current = state
        return step to state
    }

    fun nextIndex(delta: Int): Int = if (steps.isEmpty()) -1 else (currentIndex + delta).coerceIn(0, steps.lastIndex)

    private fun clear() {
        steps.forEach { it.wavFile.deleteTempQuietly() }
        current = null
        sourceName = ""
        entries.clear()
        currentIndex = -1
    }

    fun cleanup() {
        closed = true
        clear()
        bestEffort { historyDir.takeIf { it.isDirectory }?.deleteRecursively() }
    }

    private fun readStep(step: AudioHistoryStep): AudioPreviewState {
        val wav = loadWavAudioFileForPreview(step.wavFile, step.meta.name)
            ?: mediaError(R.string.media_audio_unavailable_for_this_edit)
        return AudioPreviewState(step.meta, wav)
    }

    private fun trimCache() {
        while (steps.size > maxSteps) {
            val removed = entries.removeAt(0)
            removed.wavFile.deleteTempQuietly()
            currentIndex--
        }
        while (steps.sumOf { it.wavFile.length() } > maxBytes && steps.size > 1) {
            val removeIndex = if (currentIndex == 0) 1 else 0
            val removed = entries.removeAt(removeIndex)
            removed.wavFile.deleteTempQuietly()
            if (removeIndex < currentIndex) currentIndex--
        }
        currentIndex = currentIndex.coerceIn(-1, steps.lastIndex)
    }
}
