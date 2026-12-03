package com.nekolaska.calabiyau.core.media.audio

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertNotNull

class PcmWavCoreTest {
    @Test
    fun sixtySecondMinimumDoesNotTrimShortSilenceAt48Khz() {
        val wav = monoWav(0, 1_000, 0)

        val result = assertNotNull(
            trimPcmWavSilence(wav, thresholdRatio = 0.0, minSilenceMs = 60_000, mode = PcmWavTrimMode.BOTH)
        )

        assertContentEquals(wav.pcmData, result.wav.pcmData)
    }

    @Test
    fun sixtySecondFadesAt48KhzAreClampedToClipAndReachZeroAtBothEnds() {
        val wav = monoWav(1_000, 1_000, 1_000, 1_000)

        val faded = assertNotNull(applyPcmWavFade(wav, fadeInMs = 60_000, fadeOutMs = 60_000))

        assertContentEquals(monoWav(0, 250, 250, 0).pcmData, faded.pcmData)
    }

    private fun monoWav(vararg samples: Int): PcmWavData {
        val pcm = ByteArray(samples.size * 2)
        samples.forEachIndexed { frame, sample -> writeSignedSample(pcm, frame * 2, sample, 16) }
        return PcmWavData(channels = 1, sampleRate = 48_000, bitsPerSample = 16, blockAlign = 2, pcmData = pcm)
    }
}
