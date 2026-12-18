package com.nekolaska.calabiyau.feature.settings

import android.content.Context
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import android.webkit.WebView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Cached
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.EventRepeat
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.SingletonImageLoader
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.core.cache.OfflineCache
import com.nekolaska.calabiyau.core.preferences.AppPrefs
import com.nekolaska.calabiyau.core.ui.AppShapes
import com.nekolaska.calabiyau.core.ui.AppSizes
import com.nekolaska.calabiyau.core.ui.AppSpacing
import com.nekolaska.calabiyau.core.ui.AppTextStyles
import com.nekolaska.calabiyau.core.ui.BackNavButton
import com.nekolaska.calabiyau.core.ui.WikiSheetFrame
import com.nekolaska.calabiyau.core.ui.rememberSnackbarLauncher
import com.nekolaska.calabiyau.core.ui.smoothCornerShape
import com.nekolaska.calabiyau.core.ui.tacticalTabular
import com.nekolaska.calabiyau.core.wiki.AndroidVoiceCache
import com.nekolaska.calabiyau.feature.tools.formatFileSize
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

private data class StorageSnapshot(
    val download: DownloadStorageInfo,
    val cacheSizes: Map<CacheCategory, Long>
) {
    val cacheTotalSize: Long get() = cacheSizes.values.sum()
    val knownSize: Long get() = download.totalSize + cacheTotalSize
}

private data class StorageSegment(
    val label: String,
    val size: Long,
    val color: Color
)

enum class CacheCategory(
    val titleRes: Int,
    val subtitleRes: Int,
    val icon: ImageVector
) {
    OFFLINE(R.string.ui_offline_data, R.string.ui_wiki_pages_and_voice_lines, Icons.Outlined.Cached),
    IMAGE(R.string.ui_image_cache, R.string.ui_coil_disk_cache, Icons.Outlined.Image),
    WEBVIEW(R.string.ui_web_cache, R.string.ui_webview_pages_and_scripts, Icons.Outlined.Language),
}

@Composable
internal fun StorageSettingsScreen(onBack: () -> Unit) {
    val strings = LocalResources.current
    val context = LocalContext.current
    var revision by remember { mutableIntStateOf(0) }
    var download by remember(revision) { mutableStateOf<DownloadStorageInfo?>(null) }
    LaunchedEffect(revision) { download = computeDownloadStorage() }
    val materials = remember { OfflineMaterials() }
    var entries by remember { mutableStateOf<Map<OfflineMaterial, OfflineMaterialState>>(emptyMap()) }
    var sizes by remember { mutableStateOf<Map<CacheCategory, Long>>(emptyMap()) }
    var cacheRevision by remember { mutableIntStateOf(0) }
    var inspecting by remember { mutableStateOf(true) }
    var inspectionFailed by remember { mutableStateOf(false) }
    LaunchedEffect(cacheRevision) {
        try {
            sizes = computeAllCacheSizes(context)
            entries = materials.inspect()
            inspectionFailed = false
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            inspectionFailed = true
        } finally {
            inspecting = false
        }
    }
    val snapshot = download?.let { StorageSnapshot(it, sizes) }?.takeIf { sizes.isNotEmpty() }
    val isCalculating = download == null || inspecting
    val scope = rememberCoroutineScope()
    val showSnack = rememberSnackbarLauncher()
    var clearingCategory by remember { mutableStateOf<CacheCategory?>(null) }
    var isClearingAll by remember { mutableStateOf(false) }
    var showClearAllConfirm by remember { mutableStateOf(false) }
    var showClearOfflineConfirm by remember { mutableStateOf(false) }
    var activeMaterial by remember { mutableStateOf<OfflineMaterial?>(null) }
    var showMaterials by remember { mutableStateOf(false) }
    var materialFeedback by remember { mutableStateOf<String?>(null) }
    var failedUpdates by remember { mutableStateOf(emptySet<OfflineMaterial>()) }
    var removing by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var offlineCacheNeverExpire by remember { mutableStateOf(AppPrefs.offlineCacheNeverExpire) }
    val colors = MaterialTheme.colorScheme

    fun changeCache(materialChange: Boolean = false, change: suspend () -> String) {
        if (busy || inspecting) return
        materialFeedback = null
        if (!materialChange) failedUpdates = emptySet()
        busy = true // Claim before dispatch: a second tap can arrive before recomposition.
        scope.launch {
            val message = try {
                change()
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                strings.getString(R.string.ui_cache_operation_failed)
            } finally {
                activeMaterial = null
                removing = false
                clearingCategory = null
                isClearingAll = false
                showClearAllConfirm = false
                showClearOfflineConfirm = false
                inspecting = true
                busy = false
                cacheRevision++
            }
            if (materialChange && showMaterials) materialFeedback = message else showSnack(message)
        }
    }

    fun clearCategory(category: CacheCategory) = changeCache {
        clearingCategory = category
        clearCache(context, category)
        if (category == CacheCategory.WEBVIEW) strings.getString(R.string.ui_web_cache_cleared)
        else strings.getString(R.string.ui_cleared, strings.getString(category.titleRes))
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(strings.getString(R.string.settings_space), style = AppTextStyles.topBarTitle) },
                navigationIcon = { BackNavButton(onClick = onBack) },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = colors.background
                )
            )
        },
        containerColor = colors.background
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 680.dp)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(top = AppSpacing.small, bottom = AppSpacing.xxxLarge)
            ) {
                SettingsGroupHeader(strings.getString(R.string.ui_overview), topPadding = AppSpacing.small)
                SettingsCard(highlighted = true, accentTopBar = true) {
                    Column(
                        modifier = Modifier.padding(AppSpacing.screen),
                        verticalArrangement = Arrangement.spacedBy(AppSpacing.sectionGap)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            SettingsFramedIcon(
                                icon = Icons.Outlined.Storage,
                                size = 44.dp,
                                iconSize = 22.dp,
                                containerColor = colors.primaryContainer,
                                borderColor = colors.primary.copy(alpha = 0.3f),
                                iconTint = colors.onPrimaryContainer
                            )
                            Spacer(Modifier.width(SettingsRowIconGap))
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(AppSpacing.tiny)
                            ) {
                                Text(
                                    text = strings.getString(R.string.ui_space_used),
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = FontWeight.SemiBold,
                                        letterSpacing = 0.4.sp
                                    ),
                                    color = colors.primary
                                )
                                val current = snapshot
                                Text(
                                    text = when {
                                        current == null -> if (inspectionFailed) strings.getString(R.string.ui_usage_unknown) else strings.getString(R.string.ui_calculating)
                                        current.download.coverage == ScanCoverage.Complete -> formatFileSize(current.knownSize)
                                        current.knownSize > 0 -> strings.getString(R.string.ui_size, formatFileSize(current.knownSize))
                                        else -> strings.getString(R.string.ui_usage_unknown)
                                    },
                                    style = MaterialTheme.typography.headlineSmall.tacticalTabular().copy(
                                        fontWeight = FontWeight.Bold
                                    ),
                                    color = colors.onSurface
                                )
                                Text(
                                    text = when (current?.download?.coverage) {
                                        ScanCoverage.RootUnavailable -> strings.getString(R.string.ui_app_cache_only_downloads_unavailable)
                                        ScanCoverage.Partial -> strings.getString(R.string.ui_includes_readable_downloads_and_app_cache)
                                        else -> strings.getString(R.string.ui_downloads_and_app_cache)
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.onSurfaceVariant
                                )
                            }
                            if (isCalculating) {
                                CircularProgressIndicator(Modifier.size(AppSizes.iconLarge), strokeWidth = 2.dp)
                            }
                        }

                        val current = snapshot
                        if (current != null && current.download.coverage == ScanCoverage.Complete) {
                            StorageUsageChart(segments = buildStorageSegments(current))
                        }
                    }
                }

                SettingsGroupHeader(strings.getString(R.string.ui_downloads))
                SettingsCard {
                    StorageStatisticsCard(download, onRetry = { revision++ })
                }

                SettingsGroupHeader(strings.getString(R.string.ui_cache))
                SettingsCard {
                    OfflineMaterialsItem(entries, activeMaterial, removing, inspectionFailed, inspecting) {
                        materialFeedback = null
                        showMaterials = true
                    }
                    SettingsDivider()
                    SettingsToggleItem(
                        icon = Icons.Outlined.EventRepeat,
                        title = strings.getString(R.string.ui_offline_pages_do_not_expire_automatically),
                        subtitle = if (offlineCacheNeverExpire) strings.getString(R.string.ui_clear_manually) else strings.getString(R.string.ui_clear_expired_data_automatically),
                        checked = offlineCacheNeverExpire,
                        onCheckedChange = {
                            offlineCacheNeverExpire = it
                            AppPrefs.offlineCacheNeverExpire = it
                        }
                    )
                    SettingsDivider()

                    CacheCategory.entries.forEach { category ->
                        CacheCategoryRow(
                            category = category,
                            size = sizes[category] ?: 0L,
                            isClearing = clearingCategory == category,
                            enabled = !inspecting && !busy,
                            onClear = {
                                if (category == CacheCategory.OFFLINE) showClearOfflineConfirm = true
                                else clearCategory(category)
                            }
                        )
                        if (category != CacheCategory.entries.last()) {
                            SettingsDivider()
                        }
                    }

                    SettingsDivider(startIndent = SettingsRowHorizontalPadding)
                    Box(Modifier.padding(AppSpacing.screen)) {
                        FilledTonalButton(
                            enabled = sizes.values.any { it > 0 } && !inspecting && !busy,
                            onClick = { showClearAllConfirm = true },
                            modifier = Modifier.fillMaxWidth(),
                            shape = SettingsIconFrameShape,
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = colors.errorContainer,
                                contentColor = colors.onErrorContainer
                            )
                        ) {
                            if (isClearingAll) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(AppSizes.iconXSmall),
                                    strokeWidth = 2.dp,
                                    color = colors.onErrorContainer
                                )
                                Spacer(Modifier.width(AppSpacing.itemGap))
                            }
                            Text(strings.getString(R.string.ui_clear_all_caches))
                        }
                    }
                }
            }
        }
    }

    if (showMaterials) {
        val dismiss = { showMaterials = false }
        WikiSheetFrame(onDismiss = dismiss) {
            OfflineMaterialsContent(
                entries = entries, enabled = !busy && !inspecting, active = activeMaterial,
                removing = removing, inspectionFailed = inspectionFailed,
                feedback = if (inspecting) strings.getString(R.string.ui_reading_cache_information) else materialFeedback,
                failedUpdates = failedUpdates,
                onInspect = { materialFeedback = null; inspecting = true; cacheRevision++ },
                onUpdate = { items ->
                    changeCache(materialChange = true) {
                        failedUpdates = failedUpdates - items.toSet()
                        val failed = materials.update(items) { activeMaterial = it }
                        failedUpdates = failedUpdates + failed
                        val single = items.singleOrNull()
                        when {
                            single != null && failed.isNotEmpty() -> strings.getString(R.string.ui_item_failed, single.displayTitle(strings))
                            single != null -> if (entries[single]?.readable == true) strings.getString(R.string.ui_item_updated, single.displayTitle(strings)) else strings.getString(R.string.ui_item_saved, single.displayTitle(strings))
                            failed.isEmpty() -> strings.getString(R.string.ui_all_pages_saved_offline)
                            else -> strings.getString(R.string.ui_failed_updates, failed.size)
                        }
                    }
                },
                onRemove = { item ->
                    changeCache(materialChange = true) {
                        activeMaterial = item
                        removing = true
                        if (OfflineCache.removeEntry(item.type, item.key)) {
                            failedUpdates = failedUpdates - item
                            strings.getString(R.string.ui_cache_deleted, item.displayTitle(strings))
                        } else strings.getString(R.string.ui_cache_failed, item.displayTitle(strings))
                    }
                },
                onDismiss = dismiss
            )
        }
    }

    if (showClearOfflineConfirm) {
        SettingsDialog(
            onDismissRequest = { if (!busy) showClearOfflineConfirm = false },
            title = { Text(strings.getString(R.string.ui_clear_all_offline_data)) },
            text = { Text(strings.getString(R.string.ui_this_removes_offline_pages_other_cached_wiki)) },
            confirmButton = {
                TextButton(enabled = !busy, onClick = { clearCategory(CacheCategory.OFFLINE) }) {
                    Text(strings.getString(R.string.ui_clear), color = colors.error)
                }
            },
            dismissButton = {
                TextButton(enabled = !busy, onClick = { showClearOfflineConfirm = false }) { Text(strings.getString(R.string.cancel)) }
            }
        )
    }

    if (showClearAllConfirm) {
        SettingsDialog(
            onDismissRequest = { if (!isClearingAll) showClearAllConfirm = false },
            icon = { Icon(Icons.Outlined.DeleteSweep, contentDescription = null) },
            title = { Text(strings.getString(R.string.ui_clear_all_prompt)) },
            text = { Text(strings.getString(R.string.ui_offline_data_images_and_web_caches_will)) },
            shape = AppShapes.dialog,
            confirmButton = {
                FilledTonalButton(
                    enabled = !isClearingAll,
                    onClick = {
                        changeCache {
                            isClearingAll = true
                            val failures = mutableListOf<String>()
                            for (category in CacheCategory.entries) {
                                try {
                                    clearCache(context, category)
                                } catch (error: CancellationException) {
                                    throw error
                                } catch (_: Exception) {
                                    failures += strings.getString(category.titleRes)
                                }
                            }
                            if (failures.isEmpty()) strings.getString(R.string.ui_cache_cleared)
                            else strings.getString(R.string.ui_failed_cleanup, failures.joinToString(strings.getString(R.string.page_separator)))
                        }
                    },
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = colors.errorContainer,
                        contentColor = colors.onErrorContainer
                    )
                ) {
                    if (isClearingAll) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(AppSizes.iconXSmall),
                            strokeWidth = 2.dp,
                            color = colors.onErrorContainer
                        )
                        Spacer(Modifier.width(AppSpacing.itemGap))
                    }
                    Text(strings.getString(R.string.ui_clear))
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !isClearingAll,
                    onClick = { showClearAllConfirm = false }
                ) { Text(strings.getString(R.string.cancel)) }
            }
        )
    }
}

@Composable
private fun StorageUsageChart(segments: List<StorageSegment>) {
    val strings = LocalResources.current
    val colors = MaterialTheme.colorScheme
    val visibleSegments = segments.filter { it.size > 0L }
    if (visibleSegments.isEmpty()) {
        Text(
            strings.getString(R.string.ui_no_data_available),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurfaceVariant
        )
        return
    }
    val total = visibleSegments.sumOf { it.size }.coerceAtLeast(1L)

    Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.large)) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .height(14.dp),
            shape = SettingsIconFrameShape,
            color = colors.surfaceContainerHigh,
            border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.35f))
        ) {
            Row(
                modifier = Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                visibleSegments.forEach { segment ->
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            // Do not inflate small categories: the legend keeps them discoverable.
                            .weight(segment.size.toFloat() / total)
                            .background(segment.color)
                    )
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.medium)) {
            visibleSegments.forEach { segment ->
                val percent = segment.size * 100f / total
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(9.dp)
                            .clip(smoothCornerShape(3.dp))
                            .background(segment.color)
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = segment.label,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                        color = colors.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(AppSpacing.medium))
                    Text(
                        text = formatFileSize(segment.size),
                        style = MaterialTheme.typography.bodySmall.tacticalTabular().copy(
                            fontWeight = FontWeight.Medium
                        ),
                        color = colors.onSurface,
                        textAlign = TextAlign.End
                    )
                    Spacer(Modifier.width(AppSpacing.medium))
                    Text(
                        text = "${String.format(Locale.ROOT, "%.1f", percent)}%",
                        style = MaterialTheme.typography.labelSmall.tacticalTabular(),
                        color = colors.onSurfaceVariant,
                        textAlign = TextAlign.End,
                        modifier = Modifier.widthIn(min = 42.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun buildStorageSegments(snapshot: StorageSnapshot): List<StorageSegment> {
    val strings = LocalResources.current
    return listOf(
        StorageSegment(strings.getString(R.string.ui_downloads), snapshot.download.totalSize, MaterialTheme.colorScheme.primary),
        StorageSegment(strings.getString(CacheCategory.OFFLINE.titleRes), snapshot.cacheSizes[CacheCategory.OFFLINE] ?: 0L, MaterialTheme.colorScheme.secondary),
        StorageSegment(strings.getString(CacheCategory.IMAGE.titleRes), snapshot.cacheSizes[CacheCategory.IMAGE] ?: 0L, MaterialTheme.colorScheme.tertiary),
        StorageSegment(strings.getString(CacheCategory.WEBVIEW.titleRes), snapshot.cacheSizes[CacheCategory.WEBVIEW] ?: 0L, MaterialTheme.colorScheme.outline)
    )
}

@Composable
private fun StorageStatisticsCard(download: DownloadStorageInfo?, onRetry: () -> Unit) {
    val strings = LocalResources.current
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(AppSpacing.screen)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            SettingsFramedIcon(icon = Icons.Outlined.Folder)
            Spacer(Modifier.width(SettingsRowIconGap))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(AppSpacing.tiny)
            ) {
                Text(
                    text = strings.getString(R.string.ui_space_used),
                    style = AppTextStyles.settingsItemTitle,
                    color = colors.onSurface
                )
                val usage = when (download?.coverage) {
                    null -> strings.getString(R.string.ui_calculating)
                    ScanCoverage.RootUnavailable -> strings.getString(R.string.ui_cannot_read_downloads_check_the_folder_and)
                    ScanCoverage.Partial -> if (download.fileCount == 0) strings.getString(R.string.ui_some_files_could_not_be_read_usage)
                        else strings.getString(R.string.ui_size_partial, download.fileCount)
                    ScanCoverage.Complete -> strings.getString(R.string.ui_file_count, download.fileCount)
                }
                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(usage, Modifier.padding(end = AppSpacing.small), style = MaterialTheme.typography.bodySmall.tacticalTabular(),
                        color = colors.onSurfaceVariant)
                    if (download != null && (download.coverage == ScanCoverage.Complete ||
                            (download.coverage == ScanCoverage.Partial && download.fileCount > 0))) {
                        Text(formatFileSize(download.totalSize), style = MaterialTheme.typography.titleSmall.tacticalTabular(),
                            color = colors.primary)
                    }
                }
            }
            if (download == null) {
                CircularProgressIndicator(Modifier.size(AppSizes.iconMedium), strokeWidth = 2.dp)
            } else if (download.coverage != ScanCoverage.Complete) {
                TextButton(onClick = onRetry) { Text(strings.getString(R.string.ui_retry)) }
            }
        }

        val subDirSizes = download?.subDirSizes.orEmpty()
        if (subDirSizes.isNotEmpty()) {
            Spacer(Modifier.height(14.dp))
            HorizontalDivider(thickness = 1.dp, color = settingsDividerColor())
            Spacer(Modifier.height(10.dp))

            Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.small)) {
                subDirSizes.forEach { dirInfo ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Folder,
                            contentDescription = null,
                            modifier = Modifier.size(AppSizes.iconXSmall),
                            tint = colors.primary.copy(alpha = 0.72f)
                        )
                        Spacer(Modifier.width(AppSpacing.itemGap))
                        Text(
                            text = dirInfo.name,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = colors.onSurface
                        )
                        Spacer(Modifier.width(AppSpacing.medium))
                        Text(
                            text = when {
                                !dirInfo.incomplete -> formatFileSize(dirInfo.size)
                                dirInfo.size > 0 -> strings.getString(R.string.ui_size, formatFileSize(dirInfo.size))
                                else -> strings.getString(R.string.ui_usage_unknown)
                            },
                            style = MaterialTheme.typography.bodySmall.tacticalTabular().copy(
                                fontWeight = FontWeight.Medium
                            ),
                            color = colors.onSurfaceVariant,
                            textAlign = TextAlign.End
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CacheCategoryRow(
    category: CacheCategory,
    size: Long,
    isClearing: Boolean,
    enabled: Boolean,
    onClear: () -> Unit
) {
    val strings = LocalResources.current
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 58.dp)
            .padding(
                start = SettingsRowHorizontalPadding,
                end = AppSpacing.medium,
                top = 10.dp,
                bottom = 10.dp
            ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SettingsFramedIcon(icon = category.icon)
        Spacer(Modifier.width(SettingsRowIconGap))
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.tiny)
        ) {
            Text(
                text = strings.getString(category.titleRes),
                style = AppTextStyles.settingsItemTitle,
                color = colors.onSurface
            )
            Text(
                text = strings.getString(category.subtitleRes),
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.width(AppSpacing.medium))
        Text(
            text = formatFileSize(size),
            style = MaterialTheme.typography.bodySmall.tacticalTabular().copy(
                fontWeight = FontWeight.Medium
            ),
            color = if (size > 0) colors.onSurface else colors.onSurfaceVariant,
            textAlign = TextAlign.End
        )
        Spacer(Modifier.width(AppSpacing.xSmall))
        if (isClearing) {
            Box(Modifier.size(AppSizes.iconButton), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(Modifier.size(AppSizes.iconSmall), strokeWidth = 2.dp)
            }
        } else {
            IconButton(
                onClick = onClear,
                enabled = enabled && size > 0
            ) {
                Icon(
                    imageVector = Icons.Outlined.Delete,
                    contentDescription = strings.getString(R.string.ui_remove_cache, strings.getString(category.titleRes)),
                    modifier = Modifier.size(AppSizes.iconSmall),
                    tint = colors.error.copy(
                        alpha = if (enabled && size > 0) 1f else 0.3f
                    )
                )
            }
        }
    }
}

// ─────────────────────── 存储计算工具 ───────────────────────

internal suspend fun computeAllCacheSizes(
    context: Context
): Map<CacheCategory, Long> = withContext(Dispatchers.IO) {
    val loader = SingletonImageLoader.get(context)
    mapOf(
        CacheCategory.OFFLINE to (OfflineCache.totalSize() + AndroidVoiceCache.size(context)),
        CacheCategory.IMAGE to (loader.diskCache?.size ?: 0L),
        CacheCategory.WEBVIEW to calculateWebViewCacheSize(context),
    )
}

private suspend fun computeDownloadStorage(): DownloadStorageInfo = withContext(Dispatchers.IO) {
    scanDownloadStorage(File(AppPrefs.savePath)) { file ->
        try {
            val stat = Os.lstat(file.absolutePath)
            when {
                OsConstants.S_ISDIR(stat.st_mode) -> StorageEntry.Directory
                OsConstants.S_ISREG(stat.st_mode) -> StorageEntry.RegularFile(stat.st_size)
                else -> StorageEntry.Skipped
            }
        } catch (_: ErrnoException) { StorageEntry.Unreadable }
    }
}

private suspend fun clearCache(
    context: Context,
    category: CacheCategory
) = withContext(Dispatchers.IO) {
    when (category) {
        CacheCategory.OFFLINE -> {
            OfflineCache.clearAll()
            AndroidVoiceCache.clear(context)
        }

        CacheCategory.IMAGE -> {
            val loader = SingletonImageLoader.get(context)
            loader.diskCache?.clear()
            loader.memoryCache?.clear()
        }

        CacheCategory.WEBVIEW -> {
            withContext(Dispatchers.Main) {
                WebView(context).apply {
                    clearCache(true)
                    clearHistory()
                    destroy()
                }
            }
        }
    }
}

private suspend fun calculateWebViewCacheSize(context: Context): Long {
    val scanContext = currentCoroutineContext()
    var total = 0L
    for (dir in webViewCacheDirs(context)) {
        if (dir.exists() && dir.isDirectory) {
            total += dir.walkTopDown().sumOf { file ->
                scanContext.ensureActive()
                if (file.isFile) file.length() else 0L
            }
        }
    }
    return total
}

/** Known WebView cache locations, used only for estimating disk usage. */
private fun webViewCacheDirs(context: Context): List<File> {
    val dataDir = context.dataDir
    return listOf(
        File(context.cacheDir, "WebView"),
        File(context.codeCacheDir, "WebView"),
        File(dataDir, "app_webview/Cache"),
        File(dataDir, "app_webview/Code Cache"),
        File(dataDir, "app_webview/Default/Cache"),
        File(dataDir, "app_webview/Default/HTTP Cache"),
        File(dataDir, "app_webview/Default/Code Cache"),
        File(dataDir, "app_webview/GPUCache"),
        File(dataDir, "app_webview/Default/GPUCache")
    ).mapNotNull { runCatching { it.canonicalFile }.getOrNull() }
        .distinctBy { it.path }
}
