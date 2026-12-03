package util

import com.nekolaska.calabiyau.core.media.audio.PcmWavData
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlin.coroutines.cancellation.CancellationException
import kotlin.test.Test
import kotlin.test.assertFailsWith

class DesktopWavToolsTest {
    @Test
    fun cancelledCoroutineCannotRenderSpectrogram() = runBlocking {
        val wav = PcmWavData(
            channels = 1,
            sampleRate = 48_000,
            bitsPerSample = 16,
            blockAlign = 2,
            pcmData = ByteArray(2)
        )

        launch {
            coroutineContext.cancel()
            assertFailsWith<CancellationException> {
                buildDesktopSpectrogramImage(wav)
            }
        }.join()
    }
}
