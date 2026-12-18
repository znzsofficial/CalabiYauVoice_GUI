package com.nekolaska.calabiyau.feature.tools

import android.content.res.Resources
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.core.media.audio.PcmWavChannelMode
import com.nekolaska.calabiyau.core.media.audio.PcmWavData
import com.nekolaska.calabiyau.core.media.audio.PcmWavPhaseMode
import com.nekolaska.calabiyau.core.media.audio.PcmWavTrimMode
import com.nekolaska.calabiyau.core.media.audio.PcmWavVolumeMode
import com.nekolaska.calabiyau.core.media.audio.adjustPcmWavVolume
import com.nekolaska.calabiyau.core.media.audio.applyPcmWavFade
import com.nekolaska.calabiyau.core.media.audio.applyPcmWavNoiseGate
import com.nekolaska.calabiyau.core.media.audio.applyPcmWavPhase
import com.nekolaska.calabiyau.core.media.audio.convertPcmWavChannels
import com.nekolaska.calabiyau.core.media.audio.removePcmWavDcOffset
import com.nekolaska.calabiyau.core.media.audio.trimPcmWavSilence
import java.io.File

internal data class AudioEditResult(val file: File?, val message: Int, val args: List<Any> = emptyList())

/** Process a committed PCM version. The private history file name is never an export name. */
internal fun AudioEdit.process(input: File, dir: File, sourceName: String): AudioEditResult {
    val wav = readPcmWav(input) ?: mediaError(R.string.media_audio_unavailable_for_this_edit)
    fun save(
        output: PcmWavData?, suffix: String, message: Int = R.string.media_preview_updated,
        vararg args: Any
    ): AudioEditResult {
        if (output == null) return AudioEditResult(null, R.string.media_no_audio_data_to_process)
        checkToolCancellation()
        val base = sanitizeFileName(sourceName.substringBeforeLast('.'))
        val file = buildUniqueFile(dir, "${base}_$suffix", "wav")
        writePcmWav(file, output.pcmData, output.channels, output.sampleRate, output.bitsPerSample)
        return AudioEditResult(file, message, args.toList())
    }
    return when (this) {
        is AudioEdit.Trim -> {
            val [operation, suffix] = when (mode) {
                WavTrimMode.BOTH -> PcmWavTrimMode.BOTH to "trimmed"
                WavTrimMode.START_ONLY -> PcmWavTrimMode.START_ONLY to "trim_start"
                WavTrimMode.END_ONLY -> PcmWavTrimMode.END_ONLY to "trim_end"
            }
            val result = trimPcmWavSilence(wav, threshold, silenceMs, operation)
                ?: return AudioEditResult(null, R.string.media_no_silence_to_trim)
            save(result.wav, suffix, R.string.media_preview_updated_removed_ms_at_start_and,
                result.trimmedStartMs, result.trimmedEndMs)
        }
        is AudioEdit.Gate -> save(applyPcmWavNoiseGate(wav, threshold, reductionDb), "gate")
        is AudioEdit.Fade -> save(applyPcmWavFade(wav, startMs, endMs), "fade")
        AudioEdit.RemoveDc -> save(removePcmWavDcOffset(wav), "dc")
        is AudioEdit.Phase -> save(applyPcmWavPhase(wav, when (mode) {
            WavPhaseMode.INVERT_ALL -> PcmWavPhaseMode.INVERT_ALL
            WavPhaseMode.INVERT_LEFT -> PcmWavPhaseMode.INVERT_LEFT
            WavPhaseMode.INVERT_RIGHT -> PcmWavPhaseMode.INVERT_RIGHT
            WavPhaseMode.SWAP_STEREO -> PcmWavPhaseMode.SWAP_STEREO
        }), "phase")
        is AudioEdit.Volume -> {
            val [operation, suffix] = when (mode) {
                WavVolumeMode.GAIN -> PcmWavVolumeMode.GAIN to "gain_${gain}pct"
                WavVolumeMode.NORMALIZE -> PcmWavVolumeMode.NORMALIZE to "norm_${peak}pct"
            }
            val result = adjustPcmWavVolume(wav, operation, gain, peak)
                ?: return AudioEditResult(null, R.string.media_no_audio_data_to_process)
            save(result.wav, suffix, R.string.media_preview_updated_label,
                result.sourcePeakPercent.format1(), result.targetPeakPercent.format1())
        }
        is AudioEdit.Channels -> {
            val [operation, suffix] = when (mode) {
                WavChannelMode.MONO_TO_STEREO -> PcmWavChannelMode.MONO_TO_STEREO to "stereo"
                WavChannelMode.STEREO_TO_MONO -> PcmWavChannelMode.STEREO_TO_MONO to "mono"
            }
            val output = convertPcmWavChannels(wav, operation)
                ?: return AudioEditResult(null, R.string.media_unsupported_channel_conversion)
            save(output, suffix, R.string.media_preview_updated_channels, wav.channels, output.channels)
        }
    }
}

internal fun exportAudio(strings: Resources, file: File, name: String, outputPath: String): ToolOutput {
    val outputDir = resolveOutputDirectory(outputPath, "音频工具/导出音频")
    val requested = File(outputDir, "${sanitizeFileName(name.substringBeforeLast('.'))}.wav")
    val target = publishToolOutput(requested) { file.copyToolFile(it) }
    return ToolOutput(title = strings.getString(R.string.media_audio_exported), message = strings.getString(R.string.media_exported, target.name), files = listOf(target), directory = outputDir)
}

internal fun Double.format1(): String = String.format(java.util.Locale.getDefault(), "%.1f", this)
