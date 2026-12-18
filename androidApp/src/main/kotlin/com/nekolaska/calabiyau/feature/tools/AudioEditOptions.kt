package com.nekolaska.calabiyau.feature.tools

import androidx.compose.runtime.*
import com.nekolaska.calabiyau.R

internal class AudioEditOptions {
    var trimThresholdPercent by mutableStateOf("1.5")
    var minimumSilenceMs by mutableStateOf("120")
    var trimMode by mutableStateOf(WavTrimMode.BOTH)
    var channelMode by mutableStateOf(WavChannelMode.STEREO_TO_MONO)
    var volumeMode by mutableStateOf(WavVolumeMode.NORMALIZE)
    var gainPercent by mutableStateOf("120")
    var targetPeakPercent by mutableStateOf("90")
    var gateThresholdPercent by mutableStateOf("2")
    var gateReductionDb by mutableStateOf("24")
    var fadeInMs by mutableStateOf("10")
    var fadeOutMs by mutableStateOf("50")
    var phaseMode by mutableStateOf(WavPhaseMode.INVERT_ALL)

    fun trim() = AudioEdit.Trim(
        trimThresholdPercent.toDoubleOrNull()?.div(100.0)?.coerceIn(0.001, 0.2) ?: 0.015,
        minimumSilenceMs.toIntOrNull()?.coerceIn(10, 5000) ?: 120,
        trimMode
    )

    fun gate() = AudioEdit.Gate(gateThresholdPercent.toDoubleOrNull() ?: 2.0, gateReductionDb.toDoubleOrNull() ?: 24.0)
    fun fade() = AudioEdit.Fade(fadeInMs.toIntOrNull() ?: 10, fadeOutMs.toIntOrNull() ?: 50)
    fun volume() = AudioEdit.Volume(
        volumeMode,
        gainPercent.toIntOrNull()?.coerceIn(10, 400) ?: 120,
        targetPeakPercent.toIntOrNull()?.coerceIn(10, 100) ?: 90
    )
}

internal sealed class AudioEdit(val label: Int) {
    class Trim(val threshold: Double, val silenceMs: Int, val mode: WavTrimMode) : AudioEdit(R.string.media_trim_silence)
    class Gate(val threshold: Double, val reductionDb: Double) : AudioEdit(R.string.media_noise_gate)
    class Fade(val startMs: Int, val endMs: Int) : AudioEdit(R.string.media_fade)
    object RemoveDc : AudioEdit(R.string.media_dc_offset)
    class Phase(val mode: WavPhaseMode) : AudioEdit(R.string.media_phase)
    class Volume(val mode: WavVolumeMode, val gain: Int, val peak: Int) : AudioEdit(R.string.media_volume)
    class Channels(val mode: WavChannelMode) : AudioEdit(R.string.media_channel_conversion)
}
