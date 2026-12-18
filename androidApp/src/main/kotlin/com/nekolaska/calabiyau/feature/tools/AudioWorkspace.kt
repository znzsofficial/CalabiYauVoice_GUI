package com.nekolaska.calabiyau.feature.tools

import com.nekolaska.calabiyau.R
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/** This directory owns only materializations and decoded/processed copies, never borrowed inputs. */
internal suspend fun <T> withAudioWorkspace(cacheDir: File, block: suspend (File) -> T): T {
    val directory = File(cacheDir, "audio_work_${UUID.randomUUID()}")
    try {
        withContext(Dispatchers.IO) { mediaCheck(directory.mkdir(), R.string.media_cannot_create_temporary_audio_folder) }
        return block(directory)
    } finally { withContext(NonCancellable + Dispatchers.IO) { directory.deleteRecursively() } }
}
