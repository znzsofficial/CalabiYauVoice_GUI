package com.nekolaska.calabiyau.feature.character.detail

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.core.ui.SectionTitle
import com.nekolaska.calabiyau.core.ui.smoothCornerShape
import com.nekolaska.calabiyau.feature.character.detail.CharacterDetailApi.CharacterDetail

private val CharacterMediaRadius = 18.dp

internal fun LazyListScope.characterStories(
    detail: CharacterDetail,
    onNeedStories: () -> Unit,
    onOpenWikiUrl: (String) -> Unit
) {
    if (detail.stories.isNotEmpty()) {
        item(key = "stories") {
            LaunchedEffect(Unit) { onNeedStories() }
            Box(Modifier.padding(horizontal = 16.dp)) {
                StoriesCard(
                    stories = detail.stories,
                    onOpenWikiUrl = onOpenWikiUrl
                )
            }
        }
    }

    // ── 观测语录 ──
    if (detail.observerQuote.isNotBlank()) {
        item(key = "observer_quote") {
            Box(Modifier.padding(horizontal = 16.dp)) { ObserverQuoteCard(quote = detail.observerQuote) }
        }
    }
}

@Composable
private fun ObserverQuoteCard(quote: String) {
    val strings = LocalResources.current
    Card(
        shape = characterCardShape(),
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.38f)
        )
    ) {
        Column(Modifier.padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Outlined.Visibility,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                    tint = MaterialTheme.colorScheme.tertiary
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    strings.getString(R.string.page_quote),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.tertiary
                )
            }
            Spacer(Modifier.height(10.dp))
            Text(
                quote,
                style = MaterialTheme.typography.bodyMedium,
                fontStyle = FontStyle.Italic,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun StoriesCard(
    stories: List<CharacterDetailApi.StoryEntry>,
    onOpenWikiUrl: (String) -> Unit
) {
    val strings = LocalResources.current
    val characterStories = stories.filter { it.section == "角色故事" }
    val relatedStories = stories.filter { it.section == "相关剧情" }

    Card(
        shape = characterCardShape(),
        colors = characterCardColors(),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(20.dp)) {
            if (characterStories.isNotEmpty()) {
                SectionTitle(
                    icon = Icons.AutoMirrored.Outlined.MenuBook,
                    title = strings.getString(R.string.page_story)
                )
                Spacer(Modifier.height(10.dp))
                StoryRow(stories = characterStories, onOpenWikiUrl = onOpenWikiUrl)
            }

            if (relatedStories.isNotEmpty()) {
                if (characterStories.isNotEmpty()) {
                    Spacer(Modifier.height(16.dp))
                }
                SectionTitle(
                    icon = Icons.Outlined.AutoStories,
                    title = strings.getString(R.string.page_related)
                )
                Spacer(Modifier.height(10.dp))
                StoryRow(stories = relatedStories, onOpenWikiUrl = onOpenWikiUrl)
            }
        }
    }
}

@Composable
private fun StoryRow(
    stories: List<CharacterDetailApi.StoryEntry>,
    onOpenWikiUrl: (String) -> Unit
) {
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(horizontal = 2.dp)
    ) {
        items(stories, key = { it.pageUrl }) { story ->
            StoryCard(story = story, onClick = { onOpenWikiUrl(story.pageUrl) })
        }
    }
}

@Composable
private fun StoryCard(
    story: CharacterDetailApi.StoryEntry,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = smoothCornerShape(CharacterMediaRadius),
        modifier = Modifier.width(200.dp),
        color = MaterialTheme.colorScheme.surfaceContainer
    ) {
        Box {
            // 封面图
            AsyncImage(
                model = story.imageUrl,
                contentDescription = story.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
            )
            // 底部渐变 + 标题
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(48.dp)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.Transparent,
                                Color.Black.copy(alpha = 0.7f)
                            )
                        )
                    ),
                contentAlignment = Alignment.BottomStart
            ) {
                Text(
                    text = story.title,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Medium,
                    color = Color.White,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                )
            }
        }
    }
}
