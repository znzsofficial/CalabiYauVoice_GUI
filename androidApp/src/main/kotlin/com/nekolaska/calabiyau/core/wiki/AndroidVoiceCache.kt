package com.nekolaska.calabiyau.core.wiki

import android.content.Context
import data.NativeVoiceRepository
import java.io.File

/** One repository owns the parsed voice cache for both the download screen and storage settings. */
internal object AndroidVoiceCache {
    private var instance: NativeVoiceRepository? = null

    private fun directory(context: Context) = File(context.cacheDir, "native_voice")

    fun repository(context: Context): NativeVoiceRepository = synchronized(this) {
        instance ?: NativeVoiceRepository.usingSiteCache(directory(context), WikiEngine::readPublicWiki)
            .also { instance = it }
    }

    fun size(context: Context): Long = directory(context).walkTopDown().filter(File::isFile).sumOf(File::length)

    suspend fun clear(context: Context) = repository(context).clearCache()
}
