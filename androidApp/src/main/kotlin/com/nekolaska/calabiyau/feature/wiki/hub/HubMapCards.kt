package com.nekolaska.calabiyau.feature.wiki.hub

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.nekolaska.calabiyau.core.wiki.ARTWORK_TRANSITION_MS
import com.nekolaska.calabiyau.core.wiki.LocalSharedArtwork
import com.nekolaska.calabiyau.core.i18n.gameName
import com.nekolaska.calabiyau.core.ui.AppSpacing
import com.nekolaska.calabiyau.core.ui.smoothCornerShape
import com.nekolaska.calabiyau.feature.wiki.map.model.MapInfo

private val mapGradient = Brush.verticalGradient(
    colorStops = arrayOf(
        0f to Color.Transparent,
        0.52f to Color.Black.copy(alpha = 0.34f),
        1f to Color.Black.copy(alpha = 0.74f)
    )
)

@Composable
internal fun MapCard(
    map: MapInfo,
    onClick: () -> Unit,
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null
) {
    val cardShape = smoothCornerShape(PreviewCardRadius)
    Surface(
        onClick = onClick,
        shape = cardShape,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.width(226.dp)
    ) {
        Box {
            MapSharedArtwork(map, "home-map-image-${map.name}", sharedTransitionScope, animatedVisibilityScope, cardShape)
            MapCaption(gameName(map.name), Modifier.align(Alignment.BottomCenter))
        }
    }
}

@Composable
internal fun MapCaption(name: String, modifier: Modifier = Modifier) {
    Box(
        modifier
            .fillMaxWidth()
            .heightIn(min = 46.dp)
            .background(mapGradient)
            .padding(start = AppSpacing.large, end = AppSpacing.large, top = AppSpacing.large, bottom = 9.dp),
        contentAlignment = Alignment.BottomStart
    ) {
        Text(
            name,
            style = MaterialTheme.typography.labelLarge.copy(shadow = homeCaptionShadow),
            fontWeight = FontWeight.Medium,
            color = Color.White
        )
    }
}

/** Match the image-only detail header; the card background and placeholder stay in the list. */
@Composable
internal fun MapSharedArtwork(
    map: MapInfo,
    key: String,
    sharedScope: SharedTransitionScope?,
    visibilityScope: AnimatedVisibilityScope?,
    clipShape: Shape
) {
    var failed by remember(map.imageUrl) { mutableStateOf(false) }
    val artwork = LocalSharedArtwork.current
    val shared = if (sharedScope != null && visibilityScope != null) with(sharedScope) {
        Modifier.sharedElement(
            rememberSharedContentState(key),
            visibilityScope,
            boundsTransform = { _, _ -> tween(ARTWORK_TRANSITION_MS) },
            clipInOverlayDuringTransition = remember(sharedScope, clipShape) { OverlayClip(clipShape) }
        )
    } else Modifier
    Box(
        Modifier
            .fillMaxWidth()
            .aspectRatio(16f / 9f)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
    ) {
        if (map.imageUrl.isNotBlank() && !failed) {
            AsyncImage(
                model = map.imageUrl,
                onSuccess = { artwork?.record(map.imageUrl, it.result.memoryCacheKey) },
                contentDescription = null,
                contentScale = ContentScale.Crop,
                onError = { failed = true },
                modifier = Modifier.fillMaxSize().then(shared)
            )
        } else {
            Box(
                Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Outlined.Map,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(28.dp)
                )
            }
        }
    }
}
