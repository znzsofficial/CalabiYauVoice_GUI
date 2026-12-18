package com.nekolaska.calabiyau.feature.wiki.extraction

import androidx.compose.ui.platform.LocalResources
import com.nekolaska.calabiyau.R
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.nekolaska.calabiyau.core.ui.TacticalBadge
import com.nekolaska.calabiyau.core.ui.TacticalStyle

/** Color known codes without changing the current or historical source label. */
@Composable
internal fun extractionDropQualityColor(code: Int, label: String? = null): Color {
    return catalogQualityMark(code, MaterialTheme.colorScheme.surfaceContainerLow, label = label)
}

@Composable
internal fun ExtractionDropQualityBadge(label: String, code: Int) {
    val texts = LocalResources.current
    val color = extractionDropQualityColor(code, label)
    val colors = MaterialTheme.colorScheme
    val tint = color.copy(alpha = 0.10f)
    TacticalBadge(
        text = texts.extractionLabel(label).ifBlank { if (code > 0) "Q$code" else texts.getString(R.string.combat_unknown_rarity) },
        tabular = true,
        dotColor = catalogQualityMark(code, tint.compositeOver(colors.surfaceContainerLow), label = label),
        containerColor = tint,
        contentColor = colors.onSurface,
        borderColor = color.copy(alpha = 0.28f)
    )
}

@Composable
internal fun ExtractionDropThumbnail(
    qualityCode: Int, imageUrl: String?, modifier: Modifier = Modifier, qualityLabel: String? = null
) {
    val shape = TacticalStyle.iconFrameShape
    val color = extractionDropQualityColor(qualityCode, qualityLabel)
    val borderColor = if (qualityVisualSlot(qualityCode, qualityLabel) != null) {
        color.copy(alpha = 0.45f)
    } else {
        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
    }
    var loaded by remember(imageUrl) { mutableStateOf(false) }
    val imageAlpha by animateFloatAsState(if (loaded) 1f else 0f, tween(DropMotion.reveal), label = "drop-artwork")
    val isPreview = LocalInspectionMode.current
    Box(
        modifier
            .size(56.dp)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .border(1.dp, borderColor, shape),
        contentAlignment = Alignment.Center
    ) {
        if (!loaded) Icon(
            Icons.Outlined.Inventory2,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(24.dp)
        )
        if (!imageUrl.isNullOrBlank()) AsyncImage(
            model = imageUrl,
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize().padding(5.dp).graphicsLayer { alpha = if (isPreview) 1f else imageAlpha },
            onLoading = { loaded = false },
            onSuccess = { loaded = true },
            onError = { loaded = false }
        )
    }
}
