package com.nekolaska.calabiyau.feature.wiki.hub

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.tween
import com.nekolaska.calabiyau.core.wiki.ARTWORK_TRANSITION_MS
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.LayoutBoundsHolder
import androidx.compose.ui.layout.onVisibilityChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.core.i18n.gameName
import com.nekolaska.calabiyau.core.ui.AppShapes
import com.nekolaska.calabiyau.core.ui.AppSpacing
import com.nekolaska.calabiyau.core.ui.ShimmerBox
import com.nekolaska.calabiyau.core.ui.ShimmerGroup
import com.nekolaska.calabiyau.core.ui.expressivePressScale
import com.nekolaska.calabiyau.feature.character.list.CharacterListApi
import com.nekolaska.calabiyau.feature.character.list.CharacterListPortrait
import com.nekolaska.calabiyau.feature.character.rememberCharacterPortrait

private fun factionAccentColor(faction: String): Color? = when (faction) {
    "欧泊" -> Color(0xFF4B77DC)
    "剪刀手" -> Color(0xFFBC3B47)
    "乌尔比诺" -> Color(0xFFDEB639)
    "晶源体" -> Color(0xFF8B5CF6)
    else -> null
}

@Composable
internal fun CharacterPreviewSection(
    state: HubCharacterState,
    onRetry: () -> Unit,
    selectedFaction: Int,
    onSelectedFactionChanged: (Int) -> Unit,
    rowState: LazyListState,
    onOpenCharacterDetail: (name: String, portraitUrl: String?) -> Unit,
    listState: LazyListState,
    viewport: LayoutBoundsHolder,
    prefetchEnabled: Boolean,
    sharedTransitionScope: SharedTransitionScope?,
    animatedVisibilityScope: AnimatedVisibilityScope?
) {
    val factions = state.factions
    val isLoading = state.pending
    val currentIndex = selectedFaction.coerceIn(0, factions.lastIndex.coerceAtLeast(0))
    val faction = factions.getOrNull(currentIndex)
    val issue = state.issueFor(faction)
    if (faction == null) {
        if (isLoading) ShimmerGroup {
            PreviewFiltersSkeleton()
            PreviewArtworkSkeleton(count = 4, width = 94.dp, ratio = 5f / 12f)
        } else if (issue != null) {
            PreviewLoadIssue(issue, onRetry)
        } else {
            PreviewMessage(stringResource(R.string.hub_no_agent_data_available))
        }
        return
    }

    val colors = MaterialTheme.colorScheme
    FlowRow(
        modifier = Modifier
            .fillMaxWidth()
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(AppSpacing.medium),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        factions.forEachIndexed { index, faction ->
            val selected = currentIndex == index
            val accent = factionAccentColor(faction.faction)
            val dotColor = accent ?: colors.primary
            val pillBg = if (selected) {
                accent?.copy(alpha = 0.16f) ?: colors.primaryContainer
            } else {
                colors.surfaceContainerHigh.copy(alpha = 0.72f)
            }
            val pillFg = when {
                !selected -> colors.onSurfaceVariant
                accent != null -> colors.onSurface
                else -> colors.onPrimaryContainer
            }
            val interactionSource = remember { MutableInteractionSource() }
            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .selectable(
                        selected = selected,
                        interactionSource = interactionSource,
                        indication = null,
                        role = Role.Tab,
                        onClick = { onSelectedFactionChanged(index) }
                    ),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    modifier = Modifier
                        .heightIn(min = 34.dp)
                        .clip(AppShapes.capsule)
                        .background(pillBg)
                        .indication(interactionSource, LocalIndication.current)
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(if (selected) 7.dp else 6.dp)
                            .clip(CircleShape)
                            .background(if (selected) dotColor else dotColor.copy(alpha = 0.55f))
                    )
                    Text(
                        gameName(faction.faction),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        color = pillFg
                    )
                }
            }
        }
    }
    issue?.let { PreviewLoadIssue(it, onRetry) }
    if (faction.characters.isEmpty()) {
        if (isLoading) ShimmerGroup {
            PreviewArtworkSkeleton(count = 4, width = 94.dp, ratio = 5f / 12f)
        } else if (issue == null) {
            PreviewMessage(stringResource(R.string.hub_no_agents_in_this_faction))
        }
        return
    }
    val factionColor = factionAccentColor(faction.faction)
    var portraitsVisible by remember { mutableStateOf(false) }
    LazyRow(
        state = rowState,
        modifier = Modifier.onVisibilityChanged(viewportBounds = viewport, minFractionVisible = 0f) { portraitsVisible = it },
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(horizontal = 2.dp)
    ) {
        items(faction.characters, key = { it.name }) { character ->
            CharacterPortraitCard(
                character,
                state.refreshId,
                factionColor,
                { onOpenCharacterDetail(character.name, it) },
                sharedTransitionScope,
                animatedVisibilityScope
            )
        }
    }
    HomePortraitPrefetch(
        faction.characters, { portraitsVisible }, listState, rowState, prefetchEnabled,
        sharedTransitionScope, animatedVisibilityScope
    )
}

/** 角色立绘卡片，阵营渐变随名字换行增高。 */
@Composable
private fun CharacterPortraitCard(
    character: CharacterListApi.CharacterInfo,
    refreshId: Int,
    factionBaseColor: Color? = null,
    onClick: (String?) -> Unit,
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null
) {
    val portrait = rememberCharacterPortrait(character.portraitUrl, character.imageUrl, refreshId)
    val cardShape = AppShapes.showcaseCard
    val cardBgColor = MaterialTheme.colorScheme.surfaceContainerLow
    val interactionSource = remember { MutableInteractionSource() }
    val captionGradient = remember(factionBaseColor) {
        val base = factionBaseColor ?: Color.Black
        val deep = lerp(base, Color.Black, 0.45f)
        Brush.verticalGradient(
            colorStops = arrayOf(
                0f to Color.Transparent,
                0.42f to base.copy(alpha = 0.24f),
                1f to deep.copy(alpha = 0.88f)
            )
        )
    }

    Surface(
        onClick = { onClick(portrait.current) },
        interactionSource = interactionSource,
        shape = cardShape,
        color = cardBgColor,
        modifier = Modifier
            .width(94.dp)
            .expressivePressScale(interactionSource)
    ) {
        Box {
            // 立绘图片：使用原始比例 (280x680 ≈ 5:12)
            CharacterListPortrait(
                name = character.name,
                portrait = portrait,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(5f / 12f),
                imageModifier = if (sharedTransitionScope != null && animatedVisibilityScope != null) {
                    with(sharedTransitionScope) {
                        Modifier.sharedElement(
                            sharedContentState = rememberSharedContentState(key = "home-char-image-${character.name}"),
                            animatedVisibilityScope = animatedVisibilityScope,
                            boundsTransform = { _, _ -> tween(ARTWORK_TRANSITION_MS) }
                        )
                    }
                } else Modifier,
                crossfade = false
            )

            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .heightIn(min = 42.dp)
                    .background(captionGradient)
                    .padding(start = 5.dp, end = 5.dp, top = 14.dp, bottom = 7.dp),
                contentAlignment = Alignment.BottomCenter
            ) {
                Text(
                    gameName(character.name),
                    style = MaterialTheme.typography.labelSmall.copy(shadow = homeCaptionShadow),
                    fontWeight = FontWeight.Medium,
                    color = Color.White,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

@Composable
private fun PreviewFiltersSkeleton() {
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(AppSpacing.medium),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.medium)
    ) {
        repeat(4) {
            ShimmerBox(
                Modifier
                    .width(72.dp)
                    .height(34.dp),
                shape = AppShapes.capsule
            )
        }
    }
}
