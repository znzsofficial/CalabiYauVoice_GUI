package com.nekolaska.calabiyau.core.wiki

import android.content.Context
import coil3.ImageLoader
import coil3.annotation.ExperimentalCoilApi
import coil3.decode.BlackholeDecoder
import coil3.memory.MemoryCache
import coil3.request.CachePolicy
import coil3.request.ErrorResult
import coil3.request.ImageRequest
import coil3.request.crossfade
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlin.coroutines.cancellation.CancellationException

private val portraitPrefetchBudget = PortraitPrefetchBudget()

fun wikiPortraitUrl(url: String?): String? = WikiImageUrls.originalFromThumbnail(url)

fun wikiPortraitRequest(
    context: Context,
    url: String?,
    crossfade: Boolean = true,
    placeholder: MemoryCache.Key? = null
): ImageRequest? {
    val data = wikiPortraitUrl(url) ?: return null
    return ImageRequest.Builder(context)
        .data(data)
        .apply { placeholder?.let { placeholderMemoryCacheKey(it) } }
        .memoryCachePolicy(CachePolicy.ENABLED)
        .diskCachePolicy(CachePolicy.ENABLED)
        .networkCachePolicy(CachePolicy.ENABLED)
        .crossfade(crossfade)
        .build()
}

@OptIn(ExperimentalCoilApi::class)
internal suspend fun ImageLoader.prefetchWikiPortraits(context: Context, urls: Collection<String?>) {
    val pending = urls.mapNotNull(::wikiPortraitUrl).distinct()
    coroutineScope {
        pending.map { url ->
            async {
                try {
                    portraitPrefetchBudget.run(url) {
                        // Another caller may have completed while this request waited.
                        if (withContext(Dispatchers.IO) { isWikiPortraitOnDisk(url) }) return@run
                        val result = execute(
                            ImageRequest.Builder(context)
                                .data(url)
                                .memoryCachePolicy(CachePolicy.DISABLED)
                                .diskCachePolicy(CachePolicy.ENABLED)
                                .decoderFactory(BlackholeDecoder.Factory())
                                .build()
                        )
                        if (result is ErrorResult && result.throwable is CancellationException) {
                            throw result.throwable
                        }
                    }
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Exception) {
                    // Best effort only; the shared budget always releases its inflight claim.
                }
            }
        }.awaitAll()
    }
}

// Prefetch populates disk only. A decoded image may have a size-specific key or outlive its file.
private fun ImageLoader.isWikiPortraitOnDisk(url: String): Boolean {
    val snapshot = diskCache?.openSnapshot(url) ?: return false
    snapshot.close()
    return true
}
