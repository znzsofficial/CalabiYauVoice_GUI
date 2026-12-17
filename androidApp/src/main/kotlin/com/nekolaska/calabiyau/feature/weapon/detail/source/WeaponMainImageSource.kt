package com.nekolaska.calabiyau.feature.weapon.detail.source

import com.nekolaska.calabiyau.core.cache.OfflineCache
import com.nekolaska.calabiyau.core.wiki.ImageUrlBatch
import com.nekolaska.calabiyau.core.wiki.WikiEngine
import com.nekolaska.calabiyau.feature.weapon.detail.WeaponDetailApi.WeaponDetail
import com.nekolaska.calabiyau.feature.weapon.detail.originalWeaponImageUrl
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** The per-weapon ticket protects all aliases, including lookups started before a cache clear. */
internal object WeaponMainImageSource {
    suspend fun invalidate(weaponName: String) {
        OfflineCache.captureWrite(OfflineCache.Type.WEAPON_DETAIL, mainImageKey(weaponName))
    }

    suspend fun fetchMainImage(
        detail: WeaponDetail,
        forceRefresh: Boolean,
        loadImage: suspend (List<String>, Boolean, OfflineCache.WriteTicket) -> OfflineCache.CacheResult?,
        onImage: (String) -> Unit
    ) {
        if (detail.imageUrl != null || detail.mainImageFiles.isEmpty()) return
        val context = currentCoroutineContext()
        val ticket = OfflineCache.captureWrite(OfflineCache.Type.WEAPON_DETAIL, mainImageKey(detail.name))
        val result = try {
            withContext(Dispatchers.IO) { loadImage(detail.mainImageFiles, forceRefresh, ticket) }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return
        }
        val url = originalWeaponImageUrl(result?.payload) ?: return
        OfflineCache.publishIfCurrent(ticket) {
            context.ensureActive()
            onImage(url)
        }
    }

    private fun mainImageKey(weaponName: String) = "main-image:$weaponName"

    suspend fun resolveWeaponImageUrl(
        fileNames: List<String>,
        forceRefresh: Boolean,
        ticket: OfflineCache.WriteTicket
    ): OfflineCache.CacheResult? {
        // Keep the original per-file disk keys for source-only caches; at most one lookup on a disk miss.
        var batch: ImageUrlBatch? = null
        for (fileName in fileNames) {
            val image = OfflineCache.fetchWithCache(
                type = OfflineCache.Type.WEAPON_DETAIL,
                key = "image_$fileName",
                forceRefresh = forceRefresh,
                validatePayload = { originalWeaponImageUrl(it) != null }
            ) {
                val images = batch ?: WikiEngine.readImageUrls(fileNames, forceRefresh).also { batch = it }
                // Later aliases may start after a cache clear while still carrying a pre-clear batch.
                var url: String? = null
                OfflineCache.publishIfCurrent(ticket) { url = originalWeaponImageUrl(images.urls[fileName]) }
                url
            }
            if (image != null) return image
        }
        return null
    }
}
