package com.nekolaska.calabiyau.feature.character.detail

import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.core.i18n.gameName
import com.nekolaska.calabiyau.core.ui.InfoChip
import com.nekolaska.calabiyau.core.ui.PreviewImage
import com.nekolaska.calabiyau.core.ui.ShimmerBox
import com.nekolaska.calabiyau.core.ui.smoothCapsuleShape
import com.nekolaska.calabiyau.core.wiki.wikiPortraitRequest
import com.nekolaska.calabiyau.core.wiki.ARTWORK_TRANSITION_MS
import com.nekolaska.calabiyau.core.wiki.LocalSharedArtwork
import com.nekolaska.calabiyau.core.wiki.wikiPortraitUrl
import com.nekolaska.calabiyau.feature.character.detail.CharacterDetailApi.CharacterDetail
import com.nekolaska.calabiyau.feature.character.rememberCharacterPortrait

private val CharacterHeaderPortraitHeight = 440.dp
private val CharacterHeaderAvatarHeight = 240.dp

/** Original full-bleed portrait framing, shared by loaded and loading content. */
@Composable
internal fun CharacterPortraitStage(
    preferredUrl: String?,
    name: String,
    hasPortrait: Boolean,
    sharedElementKey: String,
    sharedTransitionScope: SharedTransitionScope?,
    animatedVisibilityScope: AnimatedVisibilityScope?,
    alternateUrl: String? = null,
    refreshId: Int = 0,
    loading: Boolean = false,
    onPreviewImage: ((PreviewImage) -> Unit)? = null
) {
    val strings = LocalResources.current
    val context = LocalContext.current
    val displayName = gameName(name)
    val portrait = rememberCharacterPortrait(preferredUrl, alternateUrl, refreshId)
    val currentRefresh = rememberUpdatedState(refreshId)
    val imageUrl = portrait.current
    val artwork = LocalSharedArtwork.current
    val request = remember(context, imageUrl, alternateUrl, loading, artwork) {
        val placeholder = artwork?.get(imageUrl) ?: artwork?.get(wikiPortraitUrl(alternateUrl))
        wikiPortraitRequest(context, imageUrl, crossfade = !loading && placeholder == null, placeholder = placeholder)
    }
    val canPreview = !loading && imageUrl != null && onPreviewImage != null
    Box(Modifier.fillMaxWidth()) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(if (hasPortrait) CharacterHeaderPortraitHeight else CharacterHeaderAvatarHeight)
                .let { mod ->
                    if (canPreview) mod.clickable(onClickLabel = strings.getString(R.string.page_view)) { onPreviewImage.invoke(PreviewImage(imageUrl, displayName)) }
                    else mod
                }
        ) {
            if (imageUrl != null) {
                AsyncImage(
                    model = request,
                    contentDescription = displayName,
                    contentScale = ContentScale.Crop,
                    alignment = if (hasPortrait) BiasAlignment(0f, -0.85f) else Alignment.Center,
                    onError = { if (currentRefresh.value == refreshId) portrait.failed(imageUrl) },
                    modifier = Modifier.fillMaxSize().then(
                        if (sharedTransitionScope != null && animatedVisibilityScope != null) {
                            with(sharedTransitionScope) {
                                Modifier.sharedElement(
                                    sharedContentState = rememberSharedContentState(key = sharedElementKey),
                                    animatedVisibilityScope = animatedVisibilityScope,
                                    boundsTransform = { _, _ -> tween(ARTWORK_TRANSITION_MS) }
                                )
                            }
                        } else Modifier
                    )
                )
            } else if (loading) {
                ShimmerBox(Modifier.fillMaxSize(), shape = RectangleShape)
            } else {
                Surface(
                    modifier = Modifier.align(Alignment.Center).size(96.dp),
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surface,
                    contentColor = MaterialTheme.colorScheme.onSurface
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Outlined.Person, contentDescription = strings.getString(R.string.page_no_image), modifier = Modifier.size(40.dp))
                    }
                }
            }
            if (!loading) Box(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(60.dp)
                    .background(Brush.verticalGradient(listOf(Color.Transparent, MaterialTheme.colorScheme.background)))
            )
            if (canPreview) {
                Surface(
                    shape = smoothCapsuleShape(),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.86f),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(horizontal = 16.dp, vertical = 14.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            Icons.Outlined.ZoomIn,
                            contentDescription = null,
                            modifier = Modifier.size(14.dp),
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            strings.getString(R.string.page_view),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun CharacterHeader(
    detail: CharacterDetail,
    refreshId: Int,
    portraitUrl: String? = null,
    sharedElementKey: String = "char-image-${detail.name}",
    onPreviewImage: ((PreviewImage) -> Unit)? = null,
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null
) {
    val headerImage = detail.portraitUrl ?: portraitUrl ?: detail.avatarUrl
    val hasPortrait = detail.portraitUrl != null || portraitUrl != null

    Column(
        modifier = Modifier.fillMaxWidth()
    ) {
        if (headerImage != null) CharacterPortraitStage(
            preferredUrl = headerImage, alternateUrl = portraitUrl, name = detail.name, hasPortrait = hasPortrait,
            refreshId = refreshId,
            sharedElementKey = sharedElementKey,
            sharedTransitionScope = sharedTransitionScope, animatedVisibilityScope = animatedVisibilityScope,
            onPreviewImage = onPreviewImage
        )

        Column(
            modifier = Modifier.padding(
                start = 24.dp,
                end = 24.dp,
                top = if (headerImage == null) 24.dp else 8.dp,
                bottom = 8.dp
            )
        ) {
            // 角色名
            val displayName = gameName(detail.name)
            Text(
                displayName,
                style = MaterialTheme.typography.displaySmall,
                fontWeight = FontWeight.Black
            )

            // 英文名 / 日文名
            val alternate = if (displayName != detail.name) detail.name else detail.englishName
            if (alternate.isNotBlank() || detail.japaneseName.isNotBlank()) {
                val subName = buildString {
                    if (alternate.isNotBlank()) append(alternate)
                    if (detail.japaneseName.isNotBlank()) {
                        if (isNotEmpty()) append(" / ")
                        append(detail.japaneseName)
                    }
                }
                Text(
                    subName,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontStyle = FontStyle.Italic
                )
            }

            Spacer(Modifier.height(16.dp))

            // 标签行
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (detail.faction.isNotBlank()) {
                    InfoChip(
                        label = gameName(detail.faction),
                        icon = Icons.Outlined.Shield,
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
                if (detail.positionName.isNotBlank()) {
                    InfoChip(
                        label = gameName(detail.positionName),
                        icon = Icons.Outlined.WorkOutline,
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                } else if (detail.role.isNotBlank()) {
                    InfoChip(
                        label = gameName(detail.role),
                        icon = Icons.Outlined.WorkOutline,
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
                if (detail.identity.isNotBlank()) {
                    InfoChip(
                        label = gameName(detail.identity),
                        icon = Icons.Outlined.Badge,
                        containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                        contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                    )
                }
                if (detail.activeArea.isNotBlank()) {
                    InfoChip(
                        label = gameName(detail.activeArea),
                        icon = Icons.Outlined.LocationOn,
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
    }
}

@Composable
internal fun QuoteCard(quote: String) {
    Card(
        shape = characterCardShape(),
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f)
        )
    ) {
        Row(
            modifier = Modifier.padding(20.dp),
            verticalAlignment = Alignment.Top
        ) {
            Icon(Icons.Outlined.FormatQuote, contentDescription = null,
                modifier = Modifier.size(28.dp), tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(12.dp))
            Text(
                quote,
                style = MaterialTheme.typography.bodyLarge,
                fontStyle = FontStyle.Italic,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
        }
    }
}
