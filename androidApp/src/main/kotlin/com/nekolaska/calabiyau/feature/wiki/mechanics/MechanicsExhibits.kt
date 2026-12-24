package com.nekolaska.calabiyau.feature.wiki.mechanics

import androidx.compose.ui.platform.LocalResources
import com.nekolaska.calabiyau.R
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.nekolaska.calabiyau.core.ui.AppShapes
import com.nekolaska.calabiyau.core.ui.AppSizes
import com.nekolaska.calabiyau.core.ui.AppSpacing
import com.nekolaska.calabiyau.core.ui.smoothCornerShape
import com.nekolaska.calabiyau.feature.wiki.mechanics.model.MechanicsBlock
import com.nekolaska.calabiyau.feature.wiki.mechanics.model.MechanicsSection

internal val MechanicsExhibitRadius = AppShapes.showcaseCardRadius
@Composable
internal fun MechanicsExhibitCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable () -> Unit
) {
    val shape = AppShapes.showcaseCard
    val colors = MaterialTheme.colorScheme
    if (onClick == null) {
        Surface(modifier.fillMaxWidth(), shape = shape, color = colors.surfaceContainerLow, content = content)
    } else {
        Surface(
            onClick = onClick,
            modifier = modifier.fillMaxWidth().semantics { role = Role.Button },
            shape = shape,
            color = colors.surfaceContainerLow,
            content = content
        )
    }
}

@Composable
internal fun MechanicsRoleShortcuts(sections: List<MechanicsSection>, onSelect: (String) -> Unit) {
    MechanicsShortcutGrid(sections.size) { index, modifier ->
        val section = sections[index]
        MechanicsShortcutCard(modifier, onClick = { onSelect(section.id) }) {
            Text(section.title, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
            MechanicsChevron()
        }
    }
}

@Composable
internal fun MechanicsShortcutGrid(count: Int, content: @Composable (Int, Modifier) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
        val gap = AppSpacing.medium
        val minTileWidth = 40.dp + 32.dp * fontScale // Card insets and arrow, plus a two-character label.
        val columns = ((maxWidth + gap) / (minTileWidth + gap)).toInt().coerceIn(1, 3)
        FlowRow(
            Modifier.fillMaxWidth(),
            maxItemsInEachRow = columns,
            horizontalArrangement = Arrangement.spacedBy(gap),
            verticalArrangement = Arrangement.spacedBy(gap)
        ) {
            repeat(count) { index -> content(index, Modifier.weight(1f)) }
        }
    }
}

@Composable
internal fun MechanicsShortcutCard(
    modifier: Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable RowScope.() -> Unit
) {
    MechanicsExhibitCard(modifier, onClick) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = AppSpacing.medium, vertical = AppSpacing.small),
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.small),
            verticalAlignment = Alignment.CenterVertically,
            content = content
        )
    }
}

@Composable
internal fun MechanicsCharacterCard(
    block: MechanicsBlock.Character,
    horizontal: Boolean,
    onOpenCharacter: (String, String?) -> Unit
) {
    MechanicsCharacterLayout(
        horizontal = horizontal,
        onClick = { onOpenCharacter(block.name, block.portrait) },
        artwork = { MechanicsArtwork(block.portrait, Icons.Outlined.Person, it, cornerRadius = if (horizontal) 12.dp else 14.dp) },
        title = {
            Text(
                block.label,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                textAlign = if (horizontal) TextAlign.Start else TextAlign.Center
            )
        },
        trailing = { MechanicsChevron() }
    )
}

@Composable
internal fun MechanicsCharacterLayout(
    horizontal: Boolean,
    onClick: (() -> Unit)? = null,
    artwork: @Composable (Modifier) -> Unit,
    title: @Composable () -> Unit,
    trailing: @Composable () -> Unit
) {
    MechanicsExhibitCard(onClick = onClick) {
        if (horizontal) {
            Row(
                Modifier.fillMaxWidth().padding(AppSpacing.medium),
                horizontalArrangement = Arrangement.spacedBy(AppSpacing.large),
                verticalAlignment = Alignment.CenterVertically
            ) {
                artwork(Modifier.size(50.dp, 64.dp))
                Box(Modifier.weight(1f)) { title() }
                trailing()
            }
        } else {
            Column(
                Modifier.fillMaxWidth().padding(AppSpacing.medium),
                verticalArrangement = Arrangement.spacedBy(AppSpacing.medium),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                artwork(Modifier.fillMaxWidth().height(132.dp))
                Box(Modifier.fillMaxWidth().padding(bottom = AppSpacing.xSmall), contentAlignment = Alignment.Center) {
                    title()
                }
            }
        }
    }
}

@Composable
internal fun MechanicsVideoCard(block: MechanicsBlock.Video, open: (String) -> Unit) {
    val strings = LocalResources.current
    MechanicsMediaLayout(
        onClick = { open(block.url) },
        leading = { MechanicsMediaIcon(Icons.Outlined.PlayCircle) },
        trailing = { MechanicsExternalArrow() }
    ) {
        MechanicsMediaCaption(block.label, strings.getString(R.string.extras_watch))
    }
}

@Composable
internal fun MechanicsImageCard(block: MechanicsBlock.Image, onOpenWikiUrl: (String) -> Unit) {
    val strings = LocalResources.current
    // The illustration is only a thumbnail; opening the card still targets the source file page.
    val thumbnail = block.thumbnail
    MechanicsMediaLayout(
        onClick = block.fileUrl?.let { url -> { onOpenWikiUrl(url) } },
        stage = if (thumbnail == null) null else { modifier ->
            MechanicsArtwork(thumbnail, Icons.Outlined.Image, modifier, cornerRadius = 14.dp)
        },
        leading = { MechanicsMediaIcon(Icons.Outlined.Image) },
        trailing = { if (block.fileUrl != null) MechanicsExternalArrow() }
    ) {
        MechanicsMediaCaption(block.label, strings.getString(R.string.extras_image).takeIf { block.fileUrl != null })
    }
}

@Composable
internal fun MechanicsMediaLayout(
    onClick: (() -> Unit)? = null,
    stage: (@Composable (Modifier) -> Unit)? = null,
    leading: @Composable () -> Unit,
    trailing: @Composable () -> Unit,
    caption: @Composable ColumnScope.() -> Unit
) {
    MechanicsExhibitCard(onClick = onClick) {
        Column {
            if (stage != null) {
                BoxWithConstraints(
                    Modifier.fillMaxWidth().padding(start = AppSpacing.medium, end = AppSpacing.medium, top = AppSpacing.medium)
                ) {
                    stage(Modifier.fillMaxWidth().height((maxWidth * (9f / 16f)).coerceIn(140.dp, 280.dp)))
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(AppSpacing.large),
                horizontalArrangement = Arrangement.spacedBy(AppSpacing.large),
                verticalAlignment = Alignment.CenterVertically
            ) {
                leading()
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(AppSpacing.tiny), content = caption)
                trailing()
            }
        }
    }
}

@Composable
private fun MechanicsMediaCaption(label: String, action: String?) {
    Text(label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
    if (action != null) {
        Text(action, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun MechanicsMediaIcon(imageVector: ImageVector) {
    val colors = MaterialTheme.colorScheme
    Box(
        Modifier.size(40.dp).background(colors.secondaryContainer, AppShapes.sectionIcon),
        contentAlignment = Alignment.Center
    ) {
        Icon(imageVector, null, tint = colors.onSecondaryContainer)
    }
}

@Composable
private fun MechanicsExternalArrow() {
    Icon(
        Icons.AutoMirrored.Outlined.OpenInNew, null,
        Modifier.size(AppSizes.iconSmall), tint = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

@Composable
private fun MechanicsChevron() {
    Icon(
        Icons.AutoMirrored.Filled.KeyboardArrowRight, null,
        Modifier.size(AppSizes.iconSmall), tint = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

private enum class ArtworkImageState { Loading, Ready, Failed }

@Composable
private fun MechanicsArtwork(
    url: String?,
    fallbackIcon: ImageVector,
    modifier: Modifier,
    cornerRadius: Dp = 14.dp
) {
    val validUrl = url?.takeIf(String::isNotBlank)
    var imageState by remember(validUrl) {
        mutableStateOf(if (validUrl == null) ArtworkImageState.Failed else ArtworkImageState.Loading)
    }
    Box(
        modifier.clip(smoothCornerShape(cornerRadius)).background(MaterialTheme.colorScheme.surfaceContainer),
        contentAlignment = Alignment.Center
    ) {
        if (validUrl != null) {
            AsyncImage(
                model = validUrl,
                contentDescription = null, // The adjacent text identifies the artwork within the same card.
                modifier = Modifier.fillMaxSize().padding(AppSpacing.xSmall),
                contentScale = ContentScale.Fit,
                onLoading = { imageState = ArtworkImageState.Loading },
                onSuccess = { imageState = ArtworkImageState.Ready },
                onError = { imageState = ArtworkImageState.Failed }
            )
        }
        if (imageState == ArtworkImageState.Failed) {
            Icon(fallbackIcon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
