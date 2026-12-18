package com.nekolaska.calabiyau.feature.tools

import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.mapSaver
import androidx.compose.runtime.saveable.rememberSaveable
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.core.media.audio.SpectrogramConfig
import com.nekolaska.calabiyau.core.preferences.AppPrefs
import kotlin.math.roundToInt

private val SpectrogramSettingsSaver = mapSaver(
    save = { it: AudioSpectrogramSettings -> it.savedOptions() },
    restore = ::AudioSpectrogramSettings
)

@Composable
internal fun rememberAudioSpectrogramSettings(): AudioSpectrogramSettings =
    rememberSaveable(saver = SpectrogramSettingsSaver) { AudioSpectrogramSettings() }

internal class AudioSpectrogramSettings(saved: Map<String, Any?> = emptyMap()) {
    var spectrogramWindowSize by mutableStateOf(saved["spectrogramWindowSize"] as? String ?: AppPrefs.audioSpectrogramWindowSize.toString())
    var spectrogramHopPercent by mutableStateOf(saved["spectrogramHopPercent"] as? String ?: AppPrefs.audioSpectrogramHopPercent.toString())
    var spectrogramTimeBins by mutableStateOf(saved["spectrogramTimeBins"] as? String ?: AppPrefs.audioSpectrogramTimeBins.toString())
    var spectrogramFrequencyBins by mutableStateOf(saved["spectrogramFrequencyBins"] as? String ?: AppPrefs.audioSpectrogramFrequencyBins.toString())
    var spectrogramCutoffHz by mutableStateOf(saved["spectrogramCutoffHz"] as? String ?: AppPrefs.audioSpectrogramCutoffHz.toString())
    var spectrogramGainDb by mutableStateOf(saved["spectrogramGainDb"] as? String ?: AppPrefs.audioSpectrogramGainDb.toString())
    var spectrogramGamma by mutableStateOf(saved["spectrogramGamma"] as? String ?: AppPrefs.audioSpectrogramGamma.toString())
    var spectrogramFloorDb by mutableStateOf(saved["spectrogramFloorDb"] as? String ?: AppPrefs.audioSpectrogramFloorDb.toString())
    var autoSpectrogramTuning by mutableStateOf(saved["autoSpectrogramTuning"] as? Boolean ?: true)
    var spectrogramPalette by mutableStateOf(saved["spectrogramPalette"] as? SpectrogramPalette ?: SpectrogramPalette.fromPref(AppPrefs.audioSpectrogramPalette))

    fun savedOptions(): Map<String, Any> = mapOf(
        "spectrogramWindowSize" to spectrogramWindowSize,
        "spectrogramHopPercent" to spectrogramHopPercent,
        "spectrogramTimeBins" to spectrogramTimeBins,
        "spectrogramFrequencyBins" to spectrogramFrequencyBins,
        "spectrogramCutoffHz" to spectrogramCutoffHz,
        "spectrogramGainDb" to spectrogramGainDb,
        "spectrogramGamma" to spectrogramGamma,
        "spectrogramFloorDb" to spectrogramFloorDb,
        "autoSpectrogramTuning" to autoSpectrogramTuning,
        "spectrogramPalette" to spectrogramPalette,
    )

    fun applyAutoSpectrogramTuning(wav: LoadedWavAudio?) {
        val durationSeconds = wav?.durationMs?.takeIf { it > 0 }?.let { it / 1000.0 } ?: 60.0
        spectrogramWindowSize = when {
            durationSeconds < 20.0 -> "512"
            durationSeconds < 180.0 -> "768"
            else -> "1024"
        }
        spectrogramHopPercent = when {
            durationSeconds < 60.0 -> "8"
            durationSeconds < 600.0 -> "10"
            else -> "14"
        }
        val timeBins = when {
            durationSeconds < 15.0 -> 2400
            durationSeconds < 120.0 -> 3200
            durationSeconds < 600.0 -> 5000
            else -> 7000
        }
        spectrogramTimeBins = timeBins.toString()
        val frequencyBins = if ((wav?.data?.sampleRate ?: 0) >= 96000) 1024 else 768
        spectrogramFrequencyBins = frequencyBins.toString()
    }

    fun currentSpectrogramConfig(): SpectrogramConfig {
        return SpectrogramConfig(
            windowSize = spectrogramWindowSize.toIntOrNull()?.coerceIn(256, 8192) ?: 1024,
            hopRatio = (spectrogramHopPercent.toIntOrNull()?.coerceIn(5, 80) ?: 25) / 100f,
            maxTimeBins = spectrogramTimeBins.toIntOrNull()?.coerceIn(120, 12000) ?: 1200,
            maxFrequencyBins = spectrogramFrequencyBins.toIntOrNull()?.coerceIn(64, 2048) ?: 512,
            cutoffFrequencyHz = spectrogramCutoffHz.toIntOrNull()?.coerceIn(0, 96000) ?: 0,
            lowColorArgb = spectrogramPalette.lowColorArgb,
            highColorArgb = spectrogramPalette.highColorArgb,
            gainDb = spectrogramGainDb.toDoubleOrNull()?.takeIf { it.isFinite() }?.coerceIn(-24.0, 36.0) ?: 6.0,
            gamma = spectrogramGamma.toDoubleOrNull()?.takeIf { it.isFinite() }?.coerceIn(0.35, 3.0) ?: 1.2,
            floorDb = spectrogramFloorDb.toDoubleOrNull()?.takeIf { it.isFinite() }?.coerceIn(-120.0, -24.0) ?: -72.0
        )
    }

    fun persistSpectrogramPreferences() {
        val config = currentSpectrogramConfig()
        AppPrefs.audioSpectrogramWindowSize = config.windowSize
        AppPrefs.audioSpectrogramHopPercent = (config.hopRatio * 100).roundToInt()
        AppPrefs.audioSpectrogramTimeBins = config.maxTimeBins
        AppPrefs.audioSpectrogramFrequencyBins = config.maxFrequencyBins
        AppPrefs.audioSpectrogramCutoffHz = config.cutoffFrequencyHz
        AppPrefs.audioSpectrogramPalette = spectrogramPalette.prefKey
        AppPrefs.audioSpectrogramGainDb = config.gainDb.toFloat()
        AppPrefs.audioSpectrogramGamma = config.gamma.toFloat()
        AppPrefs.audioSpectrogramFloorDb = config.floorDb.toFloat()
    }
}

internal enum class SpectrogramPalette(
    val label: Int,
    val lowColorArgb: Int,
    val highColorArgb: Int
) {
    Ocean(R.string.media_ocean, 0xFF0F172A.toInt(), 0xFF38BDF8.toInt()),
    Sunset(R.string.media_sunset, 0xFF1F2937.toInt(), 0xFFF97316.toInt()),
    Neon(R.string.media_neon, 0xFF111827.toInt(), 0xFFA78BFA.toInt()),
    Forest(R.string.media_forest, 0xFF052E16.toInt(), 0xFF4ADE80.toInt());

    val prefKey: String
        get() = name

    companion object {
        fun fromPref(value: String): SpectrogramPalette = entries.firstOrNull { it.name == value } ?: Ocean
    }
}
