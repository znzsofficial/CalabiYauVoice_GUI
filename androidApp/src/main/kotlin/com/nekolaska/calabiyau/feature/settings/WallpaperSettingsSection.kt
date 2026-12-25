package com.nekolaska.calabiyau.feature.settings

import android.system.Os
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Autorenew
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.SaveAlt
import androidx.compose.material.icons.outlined.Wallpaper
import androidx.compose.material.icons.outlined.ZoomIn
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.core.preferences.AppPrefs
import com.nekolaska.calabiyau.core.ui.AppSizes
import com.nekolaska.calabiyau.core.ui.AppSpacing
import com.nekolaska.calabiyau.core.ui.ImagePreviewDialog
import com.nekolaska.calabiyau.core.ui.LocalSeedColor
import com.nekolaska.calabiyau.core.wiki.WikiEngine
import com.nekolaska.calabiyau.feature.wiki.gallery.WallpaperApi
import com.nekolaska.calabiyau.feature.wiki.gallery.WallpaperRefresh
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import util.awaitGetToFile
import java.io.File
import java.io.IOException

@Composable
internal fun WallpaperSettingsSection(
    wallpaperAutoRefresh: Boolean,
    onAutoRefreshChange: (Boolean) -> Unit
) {
    val strings = LocalResources.current
    val scope = rememberCoroutineScope()
    val wallpaperUrl by AppPrefs.wallpaperUrlState.collectAsState()
    val followsWallpaperColor = LocalSeedColor.current.intValue == AppPrefs.SEED_WALLPAPER
    var isRefreshing by remember { mutableStateOf(false) }
    var isSaving by remember { mutableStateOf(false) }
    var wallpaperMessage by remember { mutableStateOf<String?>(null) }
    var saveMessage by remember(wallpaperUrl) { mutableStateOf<String?>(null) }
    var showImagePreview by remember(wallpaperUrl) { mutableStateOf(false) }

    SettingsGroupHeader(strings.getString(R.string.ui_current_wallpaper), topPadding = AppSpacing.small)
    WallpaperPreviewCard(
        wallpaperUrl = wallpaperUrl,
        wallpaperAutoRefresh = wallpaperAutoRefresh,
        followsWallpaperColor = followsWallpaperColor,
        isRefreshing = isRefreshing,
        onPreview = { showImagePreview = true }
    )

    SettingsGroupHeader(strings.getString(R.string.ui_wallpaper_settings))
    SettingsCard {
        SettingsToggleItem(
            icon = Icons.Outlined.Autorenew,
            title = strings.getString(R.string.ui_shuffle_automatically),
            subtitle = strings.getString(R.string.ui_choose_a_random_wallpaper_on_launch),
            checked = wallpaperAutoRefresh,
            onCheckedChange = onAutoRefreshChange
        )

        SettingsDivider()
        SettingsItem(
            icon = Icons.Outlined.Refresh,
            title = strings.getString(R.string.ui_shuffle_now),
            subtitle = if (isRefreshing) strings.getString(R.string.ui_fetching_wallpaper) else wallpaperMessage ?: strings.getString(R.string.ui_pick_a_random_wallpaper),
            enabled = !isRefreshing,
            showChevron = false,
            trailing = if (isRefreshing) {
                {
                    CircularProgressIndicator(
                        modifier = Modifier.size(AppSizes.iconSmall),
                        strokeWidth = 2.dp
                    )
                }
            } else null,
            onClick = {
                if (isRefreshing) return@SettingsItem
                isRefreshing = true
                wallpaperMessage = null
                scope.launch {
                    try {
                        wallpaperMessage = when (WallpaperApi.refresh(manual = true)) {
                            WallpaperRefresh.UPDATED -> strings.getString(R.string.ui_updated)
                            WallpaperRefresh.RETAINED -> strings.getString(R.string.ui_keeping_current_wallpaper)
                            WallpaperRefresh.UNAVAILABLE -> strings.getString(R.string.ui_could_not_load_wallpaper)
                        }
                    } finally {
                        isRefreshing = false
                    }
                }
            }
        )

        SettingsDivider()
        SettingsItem(
            icon = Icons.Outlined.SaveAlt,
            title = strings.getString(R.string.ui_save_to_downloads),
            subtitle = if (isSaving) strings.getString(R.string.ui_saving) else saveMessage ?: strings.getString(R.string.ui_save_wallpaper_to_downloads),
            enabled = !isSaving,
            showChevron = false,
            trailing = if (isSaving) {
                {
                    CircularProgressIndicator(
                        modifier = Modifier.size(AppSizes.iconSmall),
                        strokeWidth = 2.dp
                    )
                }
            } else null,
            onClick = {
                if (isSaving) return@SettingsItem
                val currentUrl = wallpaperUrl
                if (currentUrl.isNullOrBlank()) {
                    saveMessage = strings.getString(R.string.ui_shuffle_to_load_a_wallpaper_first)
                    return@SettingsItem
                }
                isSaving = true
                scope.launch {
                    try {
                        val path = withContext(Dispatchers.IO) {
                            val fileName = currentUrl.substringAfterLast("/")
                                .substringBefore("?")
                                .ifBlank { "wallpaper_${System.currentTimeMillis()}.jpg" }
                            val saveDir = File(AppPrefs.savePath)
                            if (!saveDir.exists()) saveDir.mkdirs()
                            saveWallpaperFile(currentUrl, File(saveDir, fileName))
                            saveDir.absolutePath
                        }
                        saveMessage = strings.getString(R.string.ui_saved_path, path)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        saveMessage = strings.getString(R.string.ui_save_failed)
                    } finally {
                        isSaving = false
                    }
                }
            }
        )
    }

    if (showImagePreview && !wallpaperUrl.isNullOrBlank()) {
        ImagePreviewDialog(
            model = wallpaperUrl,
            contentDescription = strings.getString(R.string.ui_current_wallpaper),
            onDismiss = { showImagePreview = false }
        )
    }
}

@Composable
private fun WallpaperPreviewCard(
    wallpaperUrl: String?,
    wallpaperAutoRefresh: Boolean,
    followsWallpaperColor: Boolean,
    isRefreshing: Boolean,
    onPreview: () -> Unit
) {
    val strings = LocalResources.current
    val colors = MaterialTheme.colorScheme
    val isPreview = LocalInspectionMode.current
    val hasWallpaper = !wallpaperUrl.isNullOrBlank()
    val statusSummary = buildString {
        append(if (wallpaperAutoRefresh) strings.getString(R.string.wall_auto) else strings.getString(R.string.wall_manual))
        if (followsWallpaperColor) append(strings.getString(R.string.ui_wallpaper_colors))
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = AppSpacing.screen),
        shape = SettingsCardShape,
        color = colors.surfaceContainerLow,
        border = settingsCardBorder(highlighted = hasWallpaper)
    ) {
        Column(Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(SettingsAccentBarHeight)
                    .background(colors.primary)
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .background(
                        Brush.linearGradient(
                            listOf(colors.primaryContainer, colors.tertiaryContainer)
                        )
                    )
                    .then(
                        if (hasWallpaper) Modifier.clickable(role = Role.Button, onClick = onPreview)
                        else Modifier
                    )
            ) {
                Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(AppSpacing.screen),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(AppSpacing.medium)
                ) {
                    SettingsFramedIcon(
                        icon = Icons.Outlined.Wallpaper,
                        size = 46.dp,
                        iconSize = 24.dp
                    )
                    Text(
                        text = if (hasWallpaper && !isPreview) strings.getString(R.string.ui_loading_wallpaper) else strings.getString(R.string.ui_no_wallpaper_yet_tap_shuffle_now_to),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onPrimaryContainer,
                        textAlign = TextAlign.Center
                    )
                }

                if (hasWallpaper && !isPreview) {
                    AsyncImage(
                        model = wallpaperUrl,
                        contentDescription = strings.getString(R.string.ui_current_wallpaper),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                if (isRefreshing) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.36f)),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(26.dp),
                            strokeWidth = 2.5.dp,
                            color = Color.White
                        )
                    }
                }

                if (hasWallpaper) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .background(
                                Brush.verticalGradient(
                                    listOf(
                                        Color.Transparent,
                                        Color.Black.copy(alpha = 0.72f)
                                    )
                                )
                            )
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(AppSpacing.medium)
                        ) {
                            Text(
                                text = statusSummary,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Surface(
                                shape = SettingsBadgeShape,
                                color = Color.Black.copy(alpha = 0.48f),
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.28f))
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.ZoomIn,
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = strings.getString(R.string.ui_tap_to_preview),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private suspend fun saveWallpaperFile(url: String, target: File) {
    // Scoped storage accepts images in Pictures/DCIM but refuses generic .tmp files there.
    val temp = File.createTempFile(".wallpaper-", ".${target.extension}", target.parentFile)
    try {
        if (!WikiEngine.client.awaitGetToFile(url, temp) || temp.length() == 0L) {
            throw IOException("Empty or failed wallpaper download")
        }
        currentCoroutineContext().ensureActive()
        Os.rename(temp.absolutePath, target.absolutePath)
    } finally {
        temp.delete()
    }
}
