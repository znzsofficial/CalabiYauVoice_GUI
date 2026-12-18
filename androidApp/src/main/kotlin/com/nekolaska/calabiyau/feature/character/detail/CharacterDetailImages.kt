package com.nekolaska.calabiyau.feature.character.detail

import androidx.compose.runtime.*
import com.nekolaska.calabiyau.core.cache.OfflineCache
import com.nekolaska.calabiyau.feature.character.detail.CharacterDetailApi.CharacterDetail
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive

internal class CharacterImageDemand {
    private var icons by mutableStateOf(false)
    private var stories by mutableStateOf(false)

    fun requestIcons() { icons = true }
    fun requestStories() { stories = true }

    @Composable
    fun rememberIllustratedDetail(base: CharacterDetail, portraitUrl: String?, refreshId: Int): CharacterDetail {
        val hasPortrait = base.portraitUrl != null || portraitUrl != null
        val iconUrls = rememberCharacterImages(if (!hasPortrait || icons) base.iconFiles(hasPortrait) else emptyList(), refreshId)
        val covers = rememberCharacterImages(if (stories) base.storyFiles() else emptyList(), refreshId)
        return remember(base, iconUrls, covers) { base.withImages(iconUrls + covers) }
    }
}

@Composable
internal fun rememberWeaponArtwork(detail: CharacterDetail, refreshId: Int): String? {
    // 主武器立绘：文件名规律 "<武器名>-weapon.png"，旧页面可能用 "<角色名>-weapon.png"。
    // 一次批量 imageinfo 查两个候选，加载失败时回退到占位图标，不阻塞卡片其余内容。
    val primaryWeaponFile = "${detail.weaponName}-weapon.png"
    val legacyWeaponFile = "${detail.name}-weapon.png"
    var weaponImageUrl by remember(detail.weaponName, detail.name) { mutableStateOf<String?>(null) }
    LaunchedEffect(detail.weaponName, detail.name, refreshId) {
        if (detail.weaponName.isBlank()) return@LaunchedEffect
        try {
            val result = OfflineCache.fetchWithCache(
                OfflineCache.Type.WEAPON_LIST, "detail_image_${detail.weaponName}_${detail.name}", refreshId != 0
            ) {
                val urls = CharacterDetailApi.loader.imageUrls(listOf(primaryWeaponFile, legacyWeaponFile), refreshId != 0)
                urls[primaryWeaponFile] ?: urls[legacyWeaponFile]
            }
            ensureActive()
            weaponImageUrl = result?.payload ?: weaponImageUrl
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Keep the previous artwork or its placeholder when the cache is unavailable.
        }
    }
    return weaponImageUrl
}

@Composable
internal fun rememberCharacterImages(files: List<String>, refreshId: Int): Map<String, String> {
    var urls by remember(files) { mutableStateOf(emptyMap<String, String>()) }
    LaunchedEffect(files, refreshId) {
        if (files.isNotEmpty()) {
            val loaded = CharacterDetailApi.loader.imageUrls(files, forceRefresh = refreshId != 0)
            ensureActive()
            urls = urls + loaded
        }
    }
    return urls
}
