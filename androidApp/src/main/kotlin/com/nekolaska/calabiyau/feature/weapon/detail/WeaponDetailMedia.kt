package com.nekolaska.calabiyau.feature.weapon.detail

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.GpsFixed
import androidx.compose.material.icons.outlined.ZoomIn
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.core.i18n.gameName
import com.nekolaska.calabiyau.core.ui.FrostedOverlayPill
import com.nekolaska.calabiyau.core.ui.ImagePreviewDialog
import com.nekolaska.calabiyau.core.ui.LoadState
import com.nekolaska.calabiyau.core.ui.PreviewImage
import com.nekolaska.calabiyau.feature.weapon.detail.WeaponDetailApi.WeaponDetail
import com.nekolaska.calabiyau.feature.weapon.detail.model.WeaponDiagram

private val WeaponMediaHeight = 176.dp
private val WeaponMediaInset = 16.dp

@Composable
internal fun Modifier.weaponArtworkStage(): Modifier = fillMaxWidth().height(WeaponMediaHeight).clip(weaponMediaShape())
    .background(
        Brush.verticalGradient(
            listOf(
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.22f),
                MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.78f)
            )
        )
    )

@Composable
internal fun rememberWeaponMainImage(weaponName: String, state: LoadState<WeaponDetail?>, imageRetry: MutableIntState): String? {
    val detailForImage = state.data
    val imageFiles = detailForImage?.mainImageFiles
    val directImageUrl = detailForImage?.imageUrl
    val imageThumbnailUrl = detailForImage?.imageThumbnailUrl
    var resolvedMainImage by remember(weaponName, imageFiles, directImageUrl, imageThumbnailUrl) { mutableStateOf<String?>(null) }
    val detailLoading = state.isLoading
    val retry = imageRetry.intValue
    LaunchedEffect(weaponName, imageFiles, directImageUrl, imageThumbnailUrl, retry, detailLoading) {
        if (detailLoading || detailForImage == null) return@LaunchedEffect
        WeaponDetailApi.fetchMainImage(detailForImage, forceRefresh = retry != 0) { url ->
            if (!state.isLoading && retry == imageRetry.intValue && state.data === detailForImage) resolvedMainImage = url
        }
    }
    return resolvedMainImage
}

internal class WeaponMedia(
    val images: List<WeaponDisplayImage>,
    val imageIndex: MutableIntState,
    val isCurrentImageIndex: () -> Boolean,
    val mainImageUrl: String?,
    val fallbackImageUrl: String?,
    val loadedArtwork: MutableState<Painter?>,
    val loadedOriginalUrl: MutableState<String?>,
    val preview: MutableState<PreviewImage?>
)

// Own the decoded image and preview above the lazy items, including while another tab is visible.
@Composable
internal fun rememberWeaponMedia(
    detail: WeaponDetail, listImageUrl: String?, resolvedMainImage: String?,
    imageRetry: Int, loadedArtwork: MutableState<Painter?>
): WeaponMedia {
    val images = remember(detail.imageUrl, detail.imageThumbnailUrl, listImageUrl, resolvedMainImage) {
        weaponDisplayImages(detail, listImageUrl, resolvedMainImage)
    }
    val imageIndex = remember(detail.name, images, imageRetry) { mutableIntStateOf(0) }
    val activeImageIndex = rememberUpdatedState(imageIndex)
    val loadedOriginalUrl = remember(detail.name) { mutableStateOf<String?>(null) }
    return WeaponMedia(
        images, imageIndex, { activeImageIndex.value === imageIndex },
        detail.imageUrl ?: resolvedMainImage, detail.imageThumbnailUrl ?: listImageUrl,
        loadedArtwork, loadedOriginalUrl, remember(detail.name) { mutableStateOf(null) }
    )
}

@Composable
internal fun WeaponMediaPreview(media: WeaponMedia) {
    media.preview.value?.let { preview ->
        ImagePreviewDialog(model = preview.url, contentDescription = preview.title, onDismiss = { media.preview.value = null })
    }
}

@Composable
internal fun WeaponMediaStage(
    detail: WeaponDetail, media: WeaponMedia,
    sharedTransitionScope: SharedTransitionScope?, animatedVisibilityScope: AnimatedVisibilityScope?
) = with(media) {
    val displayName = gameName(detail.name)
    val texts = LocalResources.current
    val index = imageIndex.intValue
    val image = images.getOrNull(index)
    val visibleArtwork = loadedArtwork.value
    val previewUrl = loadedOriginalUrl.value.takeIf { visibleArtwork != null }
    Box(
        modifier = Modifier.weaponArtworkStage()
            .let { mod ->
                if (previewUrl != null) {
                    mod.clickable(onClickLabel = texts.getString(R.string.page_view), role = Role.Button) {
                        preview.value = PreviewImage(previewUrl, displayName)
                    }
                } else mod
            },
        contentAlignment = Alignment.Center
    ) {
        if (visibleArtwork != null) {
            WeaponArtworkImage(visibleArtwork, detail.name, sharedTransitionScope, animatedVisibilityScope)
        } else {
            Icon(
                Icons.Outlined.GpsFixed,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(40.dp)
            )
        }
        if (image != null) {
            key(imageIndex, index) {
                LoadWeaponArtwork(image.url, onError = {
                    if (isCurrentImageIndex() && imageIndex.intValue == index) imageIndex.intValue++
                }) { painter ->
                    if (isCurrentImageIndex() && imageIndex.intValue == index &&
                        (image.url == mainImageUrl || loadedOriginalUrl.value == null)
                    ) {
                        loadedArtwork.value = painter
                        loadedOriginalUrl.value = image.url.takeIf { image.isOriginal }
                    }
                }
            }
        }
        // Show a thumbnail while the original decodes, including on a body memory hit.
        if (visibleArtwork == null && fallbackImageUrl != null && image != null && image.url != fallbackImageUrl) {
            key(imageIndex, fallbackImageUrl) {
                LoadWeaponArtwork(fallbackImageUrl) { painter ->
                    if (isCurrentImageIndex() && loadedArtwork.value == null) loadedArtwork.value = painter
                }
            }
        }
        if (previewUrl != null) {
            FrostedOverlayPill(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(10.dp)
                    .clearAndSetSemantics {}
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        Icons.Outlined.ZoomIn,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        texts.getString(R.string.page_view),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }
    }
}

@Composable
internal fun Modifier.weaponSharedImage(
    name: String,
    sharedScope: SharedTransitionScope?,
    visibilityScope: AnimatedVisibilityScope?
): Modifier {
    return if (sharedScope != null && visibilityScope != null) with(sharedScope) {
        this@weaponSharedImage.sharedElement(
            rememberSharedContentState(key = "weapon-image-$name"), visibilityScope,
            boundsTransform = { _, _ -> tween(500) }
        )
    } else this
}

@Composable
internal fun WeaponArtworkImage(
    painter: Painter,
    name: String,
    sharedScope: SharedTransitionScope?,
    visibilityScope: AnimatedVisibilityScope?
) {
    Image(
        painter = painter,
        contentDescription = gameName(name),
        modifier = Modifier.fillMaxSize().padding(WeaponMediaInset).weaponSharedImage(name, sharedScope, visibilityScope),
        contentScale = ContentScale.Fit
    )
}

@Composable
internal fun LoadWeaponArtwork(url: String, onError: () -> Unit = {}, onLoaded: (Painter) -> Unit) {
    val context = LocalContext.current
    val request = remember(context, url) { ImageRequest.Builder(context).data(url).crossfade(false).build() }
    // Keep decoding at the same size as the visible image; only the decoded painter is shared.
    AsyncImage(
        model = request,
        modifier = Modifier.fillMaxSize().padding(WeaponMediaInset),
        contentDescription = null,
        contentScale = ContentScale.Fit,
        alpha = 0f,
        onSuccess = { onLoaded(it.painter) },
        onError = { onError() }
    )
}

@Composable
internal fun WeaponDiagramPreview(diagram: WeaponDiagram, onPreview: (PreviewImage) -> Unit) {
    val texts = LocalResources.current
    var failed by remember(diagram.previewUrl) { mutableStateOf(false) }
    Surface(
        onClick = { onPreview(PreviewImage(diagram.previewUrl, texts.getString(R.string.combat_png_preview, diagram.title))) },
        shape = weaponMediaShape(),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(diagram.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            if (!failed) {
                AsyncImage(
                    model = diagram.previewUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    onError = { failed = true },
                    modifier = Modifier.fillMaxWidth().heightIn(max = 240.dp).aspectRatio(diagram.aspectRatio)
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Icon(Icons.Outlined.ZoomIn, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                Text(
                    if (failed) texts.getString(R.string.combat_open_png_preview) else texts.getString(R.string.combat_enlarge_png_preview),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}
