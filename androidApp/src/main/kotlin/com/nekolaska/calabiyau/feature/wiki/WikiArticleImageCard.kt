package com.nekolaska.calabiyau.feature.wiki

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.network.HttpException
import com.nekolaska.calabiyau.core.ui.AppShapes
import com.nekolaska.calabiyau.core.ui.AppSpacing
import com.nekolaska.calabiyau.core.ui.ShimmerBox
import com.nekolaska.calabiyau.core.ui.SkeletonTextLine
import com.nekolaska.calabiyau.core.ui.smoothCornerShape
import com.nekolaska.calabiyau.core.wiki.WikiEngine
import com.nekolaska.calabiyau.core.wiki.WikiImageUrls
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

private const val ARTICLE_IMAGE_CDN = "https://patchwiki.biligame.com"
private const val ARTICLE_IMAGE_PATH = "/images/klbq/"
private const val ARTICLE_THUMBNAIL_PREFIX = "$ARTICLE_IMAGE_CDN${ARTICLE_IMAGE_PATH}thumb/"

internal fun hasWikiArticleImage(imageUrl: String?, imageFileName: String?, articleFromCache: Boolean): Boolean =
    !imageUrl.isNullOrBlank() || (!articleFromCache && !imageFileName.isNullOrBlank())

internal fun wikiArticleImageUrls(imageUrl: String?): List<String> {
    val source = imageUrl?.trim()?.takeIf { it.isNotEmpty() } ?: return emptyList()
    val absolute = when {
        source.startsWith("//") -> "https:$source"
        source.startsWith(ARTICLE_IMAGE_PATH) -> "$ARTICLE_IMAGE_CDN$source"
        source.startsWith('/') -> "https://wiki.biligame.com$source"
        else -> source
    }
    val articleUrl = absolute.toHttpUrlOrNull()?.toString() ?: return emptyList()
    return listOfNotNull(articleCdnOriginal(articleUrl), articleUrl)
}

private fun articleCdnOriginal(url: String): String? {
    if (!url.startsWith(ARTICLE_THUMBNAIL_PREFIX)) return null
    // BWiki thumbnail paths include the stored original filename before the resize segment.
    val path = url.removePrefix(ARTICLE_THUMBNAIL_PREFIX).substringBefore('?').substringBefore('#').split('/')
    if (path.size != 4 || path.any { it.isBlank() }) return null
    val width = path.last().substringBefore("px-", "").toIntOrNull() ?: return null
    return if (width > 0) WikiImageUrls.originalFromThumbnail(url) else null
}

@Composable
internal fun WikiArticleImageCard(
    title: String,
    imageUrl: String?,
    imageFileName: String?,
    allowImageLookup: Boolean,
    imageRetry: Int,
    horizontal: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val urls = remember(imageUrl) { wikiArticleImageUrls(imageUrl) }
    Card(
        onClick = onClick,
        shape = smoothCornerShape(20.dp),
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        ArticleCardContent(horizontal, title) {
            key(urls, imageFileName) {
                // A refresh can restart failed attempts without remounting an image already on screen.
                var loadedUrl by remember { mutableStateOf<String?>(null) }
                var imageIndex by remember(imageRetry) { mutableIntStateOf(0) }
                var resolvedUrl by remember(imageRetry) { mutableStateOf<String?>(null) }
                var lookupByFile by remember(imageRetry) { mutableStateOf(urls.isEmpty()) }
                val directUrl = urls.getOrNull(imageIndex)
                if (allowImageLookup && directUrl == null && lookupByFile && !imageFileName.isNullOrBlank()) {
                    LaunchedEffect(imageRetry) {
                        if (loadedUrl == null) {
                            val images = WikiEngine.fetchImageUrls(listOf(imageFileName))
                            resolvedUrl = images[imageFileName]?.takeUnless { it in urls }
                        }
                    }
                }
                val displayUrl = loadedUrl ?: directUrl ?: resolvedUrl
                val currentUrl by rememberUpdatedState(displayUrl)
                if (loadedUrl == null) {
                    Icon(Icons.Outlined.Image, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (displayUrl != null) {
                    key(displayUrl) {
                        AsyncImage(
                            model = displayUrl,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            onSuccess = { if (currentUrl == displayUrl) loadedUrl = displayUrl },
                            onError = { error ->
                                if (currentUrl == displayUrl) {
                                    loadedUrl = null
                                    if (resolvedUrl == displayUrl) resolvedUrl = null
                                    if (urls.getOrNull(imageIndex) == displayUrl) {
                                        if (imageIndex == urls.lastIndex) {
                                            val status = (error.result.throwable as? HttpException)?.response?.code
                                            // A timeout or CDN outage is unlikely to be fixed by looking up the same file.
                                            lookupByFile = status == 404 || status == 410
                                        }
                                        imageIndex++
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun WikiArticleImageSkeleton(horizontal: Boolean, modifier: Modifier = Modifier) {
    Surface(modifier = modifier, shape = smoothCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) {
        ArticleCardContent(horizontal, title = null) { ShimmerBox(Modifier.fillMaxSize(), AppShapes.chip) }
    }
}

@Composable
private fun ArticleCardContent(horizontal: Boolean, title: String?, image: @Composable () -> Unit) {
    val cover: @Composable () -> Unit = {
        val width = if (horizontal) Modifier.width(90.dp) else Modifier.fillMaxWidth()
        Box(
            width.aspectRatio(1.5f).clip(AppShapes.chip).background(MaterialTheme.colorScheme.surfaceContainer),
            contentAlignment = Alignment.Center
        ) { image() }
    }
    val caption: @Composable () -> Unit = {
        val style = MaterialTheme.typography.titleSmall
        if (title == null) {
            val lineHeight = with(LocalDensity.current) { style.lineHeight.toDp() }
            Column {
                SkeletonTextLine(widthFraction = 0.95f, height = lineHeight)
                SkeletonTextLine(widthFraction = 0.65f, height = lineHeight)
            }
        } else {
            Text(title, style = style, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
        }
    }
    if (horizontal) {
        Row(
            Modifier.fillMaxWidth().padding(AppSpacing.large),
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.large),
            verticalAlignment = Alignment.CenterVertically
        ) {
            cover()
            Box(Modifier.weight(1f)) { caption() }
        }
    } else {
        Column(Modifier.fillMaxWidth().padding(AppSpacing.medium), verticalArrangement = Arrangement.spacedBy(AppSpacing.medium)) {
            cover()
            Box(Modifier.padding(horizontal = 4.dp, vertical = 2.dp)) { caption() }
        }
    }
}
