package com.nekolaska.calabiyau.feature.wiki.gallery

import androidx.compose.ui.res.stringResource
import com.nekolaska.calabiyau.R
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.nekolaska.calabiyau.core.ui.ApiResourceContent
import com.nekolaska.calabiyau.core.ui.BackNavButton
import com.nekolaska.calabiyau.core.ui.DetailField
import com.nekolaska.calabiyau.core.ui.ImagePreviewDialog
import com.nekolaska.calabiyau.core.ui.RefreshActionButton
import com.nekolaska.calabiyau.core.ui.SelectionOptionRow
import com.nekolaska.calabiyau.core.ui.ShimmerBox
import com.nekolaska.calabiyau.core.ui.ShimmerGroup
import com.nekolaska.calabiyau.core.ui.WikiContentSheet
import com.nekolaska.calabiyau.core.ui.WikiSelectionSheet
import com.nekolaska.calabiyau.core.ui.catalogKeys
import com.nekolaska.calabiyau.core.ui.rememberLoadState
import com.nekolaska.calabiyau.core.ui.rememberSectionSelection
import com.nekolaska.calabiyau.core.ui.smoothCornerShape
import com.nekolaska.calabiyau.core.ui.tacticalTabular
import com.nekolaska.calabiyau.feature.wiki.gallery.api.GalleryApi
import com.nekolaska.calabiyau.feature.wiki.gallery.api.GalleryPage
import com.nekolaska.calabiyau.feature.wiki.gallery.model.GalleryImage
import com.nekolaska.calabiyau.feature.wiki.gallery.model.GallerySection

// ════════════════════════════════════════════════════════
//  画廊页 —— 壁纸 / 表情包 / 四格漫画 通用
// ════════════════════════════════════════════════════════

@Composable
fun GalleryScreen(
    title: String,
    pageName: String,
    onBack: () -> Unit
) {
    key(pageName) { GalleryContent(title, pageName, onBack) }
}

@Composable
private fun GalleryContent(title: String, pageName: String, onBack: () -> Unit) {
    val state = rememberLoadState(
        initial = GalleryPage(emptyList()),
        key = pageName,
        cachedFetch = { GalleryApi.readPage(pageName, cacheOnly = true) }
    ) { force ->
        GalleryApi.readPage(pageName, forceRefresh = force)
    }
    val page = state.data
    var sections by remember(page) { mutableStateOf(page.sections) }
    var resolving by remember(page) { mutableStateOf(page.refreshImages != null) }
    LaunchedEffect(page) {
        try { page.refreshImages?.let { sections = it() } } finally { resolving = false }
    }
    val sectionKeys = remember(page) { catalogKeys(page.sections) { it.title } }
    val sectionSelection = rememberSectionSelection(pageName, if (state.isShowingCachedPrefetch) emptyList() else sectionKeys)
    val selectedSectionIndex = sectionKeys.indexOf(sectionSelection.selectedKey).coerceAtLeast(0)
    val sectionKey = sectionKeys.getOrNull(selectedSectionIndex)
    val gridStates = rememberSaveableStateHolder()
    var previewFile by remember(sectionKey) { mutableStateOf<String?>(null) }
    val previewImage = previewFile?.let { file -> sections.getOrNull(selectedSectionIndex)?.images?.firstOrNull { it.fileName == file } }
    LaunchedEffect(previewImage) { if (previewImage == null) previewFile = null }
    val sticker = pageName.contains("表情包")
    val gridMinSize = (if (sticker) 120.dp else 160.dp) * LocalDensity.current.fontScale.coerceAtLeast(1f)
    val imageAspectRatio = if (sticker) 1f else 16f / 10f
    val pending = resolving || state.isShowingCachedPrefetch || state.isLoading

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title, fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    BackNavButton(onClick = onBack)
                },
                actions = {
                    if (sections.isNotEmpty()) {
                        RefreshActionButton(onClick = { state.reload(forceRefresh = true) }, enabled = !state.isLoading)
                    }
                }
            )
        }
    ) { innerPadding ->
        ApiResourceContent(
            state = state,
            modifier = Modifier.padding(innerPadding),
            isDataEmpty = { it.sections.isEmpty() },
            loading = { mod -> GallerySkeleton(mod, gridMinSize, imageAspectRatio) }
        ) {
            Column(Modifier.fillMaxSize()) {
                val safeSelectedSectionIndex = selectedSectionIndex.coerceIn(0, sections.lastIndex.coerceAtLeast(0))

                // ── Section 选择器 ──
                if (sections.size > 1) {
                    GallerySectionSelector(
                        sections = sections,
                        sectionKeys = sectionKeys,
                        retryKey = page,
                        selectedIndex = safeSelectedSectionIndex,
                        onSelectedIndexChange = { index -> sectionKeys.getOrNull(index)?.let(sectionSelection::select) },
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                }

                // ── 图片网格 ──
                val currentSection = sections.getOrNull(safeSelectedSectionIndex)
                if (currentSection != null && sectionKey != null) gridStates.SaveableStateProvider(sectionKey) {
                    val gridState = rememberLazyGridState()

                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = gridMinSize),
                        state = gridState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(
                            start = 12.dp, end = 12.dp,
                            top = 8.dp, bottom = 16.dp
                        ),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(
                            currentSection.images,
                            key = { it.fileName }
                        ) { image ->
                            GalleryImageCard(
                                image = image,
                                imageAspectRatio = imageAspectRatio,
                                pending = pending,
                                retryKey = page,
                                onClick = { previewFile = image.fileName }
                            )
                        }
                    }
                }
            }
        }
    }

    // ── 全屏预览 Dialog（支持缩放 + 长按保存） ──
    previewImage?.let { image ->
        val dismiss = { if (previewFile == image.fileName) previewFile = null }
        if (image.imageUrl.isBlank()) {
            WikiContentSheet(onDismiss = dismiss) {
                item { Text(image.caption, style = MaterialTheme.typography.titleLarge) }
                item { Text(if (pending) stringResource(R.string.catalog_ui_loading_images) else stringResource(R.string.catalog_ui_image_missing), color = MaterialTheme.colorScheme.onSurfaceVariant) }
                if (image.description.isNotBlank()) item { DetailField(label = stringResource(R.string.catalog_ui_description), value = image.description) }
                if (image.obtainMethod.isNotBlank()) item { DetailField(label = stringResource(R.string.catalog_ui_obtain), value = image.obtainMethod) }
            }
        } else ImagePreviewDialog(
            model = image.imageUrl,
            contentDescription = image.caption,
            onDismiss = dismiss,
            saveConfirmationLabel = image.fileName
        ) {
            if (image.caption.isNotBlank()) {
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(Color.Black.copy(alpha = 0.5f))
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = image.caption,
                        color = Color.White,
                        style = MaterialTheme.typography.bodyMedium,
                        textAlign = TextAlign.Center
                    )
                    if (image.description.isNotBlank()) {
                        Text(
                            text = image.description,
                            color = Color.White.copy(alpha = 0.82f),
                            style = MaterialTheme.typography.bodySmall,
                            textAlign = TextAlign.Center
                        )
                    }
                    if (image.obtainMethod.isNotBlank()) {
                        Text(
                            text = stringResource(R.string.catalog_ui_image_source, image.obtainMethod),
                            color = Color.White.copy(alpha = 0.82f),
                            style = MaterialTheme.typography.labelSmall,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }
    }

}

@Composable
private fun GallerySectionSelector(
    sections: List<GallerySection>,
    sectionKeys: List<String>,
    retryKey: Any,
    selectedIndex: Int,
    onSelectedIndexChange: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    var showSheet by remember { mutableStateOf(false) }
    val selectedSection = sections.getOrNull(selectedIndex) ?: return

    // ── 触发器 ──
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(smoothCornerShape(24.dp))
            .clickable { showSheet = true },
        shape = smoothCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainer
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Surface(
                shape = smoothCornerShape(14.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
            ) {
                GallerySectionThumbnail(
                    imageUrl = selectedSection.images.firstOrNull { it.imageUrl.isNotBlank() }?.imageUrl,
                    retryKey = retryKey,
                    icon = Icons.Outlined.Image,
                    modifier = Modifier.size(42.dp),
                    iconModifier = Modifier.padding(10.dp).size(22.dp)
                )
            }

            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = selectedSection.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = stringResource(R.string.catalog_ui_images, selectedIndex + 1, sections.size, selectedSection.images.size),
                    style = MaterialTheme.typography.labelMedium.tacticalTabular(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Surface(
                shape = smoothCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.5f)
            ) {
                Icon(
                    Icons.Outlined.ExpandMore,
                    contentDescription = null,
                    modifier = Modifier.padding(4.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }

    // ── ModalBottomSheet ──
    if (showSheet) {
        WikiSelectionSheet(title = stringResource(R.string.catalog_ui_choose_section), onDismiss = { showSheet = false }) {
            items(sections.size, key = { sectionKeys[it] }, contentType = { "section" }) { index ->
                val section = sections[index]
                SelectionOptionRow(label = stringResource(R.string.catalog_ui_section_images, section.title, section.images.size), selected = index == selectedIndex,
                    onClick = { onSelectedIndexChange(index); showSheet = false }) {
                    GallerySectionThumbnail(section.images.firstOrNull { it.imageUrl.isNotBlank() }?.imageUrl,
                        retryKey, Icons.Outlined.Image, Modifier.size(42.dp).clip(smoothCornerShape(14.dp)))
                }
            }
        }
    }
}

@Composable
private fun GallerySectionThumbnail(
    imageUrl: String?,
    retryKey: Any,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    iconModifier: Modifier = Modifier
) {
    var failed by remember(imageUrl, retryKey) { mutableStateOf(false) }
    val showImage = !imageUrl.isNullOrBlank() && !failed

    Box(modifier, contentAlignment = Alignment.Center) {
        if (showImage) {
            AsyncImage(
                model = imageUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                onError = { failed = true },
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Icon(
                icon,
                contentDescription = null,
                modifier = iconModifier
            )
        }
    }
}

@Composable
private fun GallerySkeleton(modifier: Modifier, gridMinSize: Dp, imageAspectRatio: Float) = ShimmerGroup {
    val captionHeight = with(LocalDensity.current) { MaterialTheme.typography.bodySmall.lineHeight.toDp() }
    Column(
        modifier = modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            shape = smoothCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceContainer
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                ShimmerBox(
                    modifier = Modifier.size(42.dp),
                    shape = smoothCornerShape(14.dp)
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    ShimmerBox(Modifier.fillMaxWidth(0.46f).height(18.dp))
                    ShimmerBox(Modifier.fillMaxWidth(0.32f).height(12.dp))
                }
                ShimmerBox(
                    modifier = Modifier.size(28.dp),
                    shape = smoothCornerShape(12.dp)
                )
            }
        }

        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = gridMinSize),
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth().weight(1f),
            userScrollEnabled = false
        ) {
            items(8) {
                Card(
                    shape = smoothCornerShape(18.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                    )
                ) {
                    Column {
                        ShimmerBox(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(imageAspectRatio),
                            shape = smoothCornerShape(18.dp)
                        )
                        Spacer(Modifier.height(8.dp))
                        ShimmerBox(
                            modifier = Modifier
                                .fillMaxWidth(0.75f)
                                .height(captionHeight)
                                .padding(start = 12.dp)
                        )
                        Spacer(Modifier.height(8.dp))
                    }
                }
            }
        }
    }
}

// ────────────────────────────────────────────
//  图片卡片
// ────────────────────────────────────────────

@Composable
private fun GalleryImageCard(
    image: GalleryImage,
    imageAspectRatio: Float,
    pending: Boolean,
    retryKey: Any,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    val cardShape = smoothCornerShape(18.dp)
    var failed by remember(image.imageUrl, retryKey) { mutableStateOf(false) }
    var loaded by remember(image.imageUrl) { mutableStateOf(false) }

    Card(
        onClick = onClick,
        shape = cardShape,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column {
            Box(Modifier.fillMaxWidth().aspectRatio(imageAspectRatio).clip(cardShape)
                .background(MaterialTheme.colorScheme.surfaceContainer), contentAlignment = Alignment.Center) {
                if (!loaded) {
                    val unavailable = failed || (image.imageUrl.isBlank() && !pending)
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Outlined.Image, if (unavailable) null else stringResource(R.string.catalog_ui_image_loading),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (unavailable) Text(if (failed) stringResource(R.string.catalog_ui_image_failed) else stringResource(R.string.catalog_ui_image_missing),
                            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                if (!failed && image.imageUrl.isNotBlank()) AsyncImage(
                    model = remember(context, image.imageUrl) {
                        ImageRequest.Builder(context).data(image.imageUrl).crossfade(true).build()
                    },
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                    onSuccess = { loaded = true },
                    onError = { failed = true; loaded = false }
                )
            }
            if (image.caption.isNotBlank()) {
                Column(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text(
                        text = image.caption,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (image.obtainMethod.isNotBlank()) {
                        Text(
                            text = stringResource(R.string.catalog_ui_image_source, image.obtainMethod),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    } else if (image.description.isNotBlank()) {
                        Text(
                            text = image.description,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}
