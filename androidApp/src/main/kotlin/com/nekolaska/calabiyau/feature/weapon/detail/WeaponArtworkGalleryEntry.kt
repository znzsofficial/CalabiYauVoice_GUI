package com.nekolaska.calabiyau.feature.weapon.detail

import androidx.compose.ui.platform.LocalResources
import com.nekolaska.calabiyau.R
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.ZoomIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.nekolaska.calabiyau.core.ui.AppShapes
import com.nekolaska.calabiyau.core.ui.ImagePreviewDialog
import com.nekolaska.calabiyau.core.ui.SectionTitle
import com.nekolaska.calabiyau.core.ui.WikiSheetFrame
import com.nekolaska.calabiyau.core.wiki.WikiEngine
import com.nekolaska.calabiyau.feature.weapon.detail.model.WEAPON_ARTWORK_HEADING
import com.nekolaska.calabiyau.feature.weapon.detail.model.WeaponArtwork
import com.nekolaska.calabiyau.feature.weapon.detail.model.WeaponArtworkGallery

@Composable
internal fun WeaponArtworkGalleryEntry(gallery: WeaponArtworkGallery, onOpenWikiUrl: (String) -> Unit) {
    var opened by rememberSaveable(gallery.wikiUrl) { mutableStateOf(false) }
    val openOriginal = {
        opened = false
        onOpenWikiUrl(gallery.wikiUrl)
    }
    WeaponDetailAction(Icons.Outlined.PhotoLibrary, WEAPON_ARTWORK_HEADING) {
        if (gallery.artworks.isEmpty()) openOriginal() else opened = true
    }
    if (opened && gallery.artworks.isNotEmpty()) {
        WeaponArtworkSheet(gallery.artworks, openOriginal, onDismiss = { opened = false })
    }
}

@Composable
private fun WeaponArtworkSheet(artworks: List<WeaponArtwork>, onOpenOriginal: () -> Unit, onDismiss: () -> Unit) {
    val texts = LocalResources.current
    var selectedFile by rememberSaveable { mutableStateOf<String?>(null) }
    WikiSheetFrame(onDismiss) {
        Column(Modifier.fillMaxWidth().heightIn(max = 680.dp)) {
            Box(Modifier.padding(horizontal = 18.dp)) {
                SectionTitle(Icons.Outlined.PhotoLibrary, WEAPON_ARTWORK_HEADING)
            }
            LazyColumn(
                modifier = Modifier.weight(1f, fill = false),
                contentPadding = PaddingValues(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(artworks, key = { it.fileName }) { artwork ->
                    WeaponArtworkCard(artwork, onClick = { selectedFile = artwork.fileName })
                }
            }
            HorizontalDivider()
            Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onOpenOriginal, shape = AppShapes.capsule,
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                    Text(texts.getString(R.string.combat_chinese_wiki))
                }
                FilledTonalButton(onClick = onDismiss, shape = AppShapes.capsule,
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                    Text(texts.getString(R.string.core_ui_close))
                }
            }
        }
    }
    artworks.firstOrNull { it.fileName == selectedFile }?.let { artwork ->
        WeaponArtworkPreview(artwork, onOpenOriginal, onDismiss = { selectedFile = null })
    }
}

@Composable
private fun WeaponArtworkCard(artwork: WeaponArtwork, onClick: () -> Unit) {
    val texts = LocalResources.current
    Surface(onClick = onClick, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        shape = AppShapes.showcaseCard, color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val previewUrl = artwork.previewUrl ?: artwork.originalUrl
            if (previewUrl != null) {
                var ready by remember(previewUrl) { mutableStateOf(false) }
                Surface(shape = AppShapes.chip, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                    Box(Modifier.fillMaxWidth().heightIn(max = 240.dp).aspectRatio(16f / 9f),
                        contentAlignment = Alignment.Center) {
                        if (!ready) Icon(Icons.Outlined.PhotoLibrary, contentDescription = null)
                        AsyncImage(model = previewUrl, contentDescription = null, modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Fit, onSuccess = { ready = true }, onError = { ready = false })
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.ZoomIn, contentDescription = texts.getString(R.string.combat_view_original), tint = MaterialTheme.colorScheme.primary)
                Text(artwork.title, style = MaterialTheme.typography.titleSmall)
            }
        }
    }
}

@Composable
private fun WeaponArtworkPreview(artwork: WeaponArtwork, onOpenOriginal: () -> Unit, onDismiss: () -> Unit) {
    val texts = LocalResources.current
    var originalUrl by remember(artwork) { mutableStateOf(artwork.originalUrl) }
    var loading by remember(artwork) { mutableStateOf(artwork.originalUrl == null) }
    if (artwork.originalUrl == null) {
        LaunchedEffect(artwork) {
            val urls = WikiEngine.fetchImageUrls(listOf(artwork.fileName))
            originalUrl = originalWeaponImageUrl(urls[artwork.fileName])
            loading = false
        }
    }
    val url = originalUrl
    if (url != null) {
        ImagePreviewDialog(model = url, contentDescription = artwork.title, onDismiss = onDismiss, bottomContent = {
            FilledTonalButton(onClick = onOpenOriginal, shape = AppShapes.capsule,
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 16.dp).heightIn(min = 48.dp)) {
                Text(texts.getString(R.string.combat_chinese_wiki))
            }
        })
    } else {
        AlertDialog(
            onDismissRequest = onDismiss,
            shape = AppShapes.dialog,
            title = { Text(artwork.title) },
            text = {
                if (loading) Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                    Text(texts.getString(R.string.combat_finding_original))
                } else Text(texts.getString(R.string.combat_original_image_unavailable_check_the_chinese_wiki))
            },
            dismissButton = { TextButton(onClick = onDismiss) { Text(texts.getString(R.string.core_ui_close)) } },
            confirmButton = {
                FilledTonalButton(onClick = onOpenOriginal, shape = AppShapes.capsule) {
                    Text(texts.getString(R.string.combat_chinese_wiki))
                }
            }
        )
    }
}
