package com.nekolaska.calabiyau.feature.wiki.achievement

import androidx.compose.ui.res.stringResource
import com.nekolaska.calabiyau.R
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.MilitaryTech
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.nekolaska.calabiyau.core.ui.AppShapes
import com.nekolaska.calabiyau.core.ui.AppSizes
import com.nekolaska.calabiyau.core.ui.AppSpacing
import com.nekolaska.calabiyau.core.ui.ShimmerBox
import com.nekolaska.calabiyau.core.ui.shimmerEffect
import com.nekolaska.calabiyau.core.ui.smoothCornerShape
import com.nekolaska.calabiyau.core.ui.tacticalTabular
import com.nekolaska.calabiyau.feature.wiki.achievement.model.AchievementItem

private val listMaxWidth = 720.dp
private val cardRadius = 18.dp
private val medalSize = 64.dp

private enum class MedalImageState { Loading, Ready, Failed }

@Composable
internal fun AchievementList(
    modifier: Modifier = Modifier,
    state: LazyListState = rememberLazyListState(),
    userScrollEnabled: Boolean = true,
    controls: @Composable (compact: Boolean) -> Unit,
    content: LazyListScope.(compact: Boolean) -> Unit
) {
    BoxWithConstraints(modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        val sideTextWidth = maxWidth.coerceAtMost(listMaxWidth) -
            (AppSpacing.screen + AppSpacing.large) * 2 - medalSize - AppSpacing.iconGap
        val bodyFontSize = MaterialTheme.typography.bodyMedium.fontSize
        // If the text column is too narrow beside the medal, let the condition use the full width.
        val compact = sideTextWidth < with(LocalDensity.current) { bodyFontSize.toDp() * 13 }
        Column(Modifier.widthIn(max = listMaxWidth).fillMaxSize()) {
            controls(compact)
            LazyColumn(
                modifier = Modifier.fillMaxWidth().weight(1f),
                state = state,
                contentPadding = PaddingValues(
                    start = AppSpacing.screen,
                    end = AppSpacing.screen,
                    bottom = AppSpacing.xxxLarge
                ),
                verticalArrangement = Arrangement.spacedBy(AppSpacing.itemGap),
                userScrollEnabled = userScrollEnabled
            ) { content(compact) }
        }
    }
}

@Composable
internal fun AchievementHeading(category: String? = null, count: Int? = null) {
    val loading = category == null
    val colors = MaterialTheme.colorScheme
    FlowRow(
        modifier = Modifier.fillMaxWidth()
            .padding(start = 4.dp, end = 4.dp, top = AppSpacing.large, bottom = AppSpacing.tiny)
            .semantics(mergeDescendants = true) { heading() },
        horizontalArrangement = Arrangement.spacedBy(AppSpacing.medium),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.xSmall),
        itemVerticalAlignment = Alignment.CenterVertically
    ) {
        AchievementShimmerText(
            text = AnnotatedString(category ?: "分类名称"),
            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
            loading = loading,
            color = colors.onSurface
        )
        AchievementShimmerText(
            text = AnnotatedString(stringResource(R.string.catalog_ui_items, count?.toString() ?: "00")),
            style = MaterialTheme.typography.labelMedium.tacticalTabular(),
            loading = loading,
            color = colors.onSurfaceVariant
        )
    }
}

@Composable
internal fun AchievementItemCard(
    item: AchievementItem?,
    compact: Boolean,
    onPreviewImage: (String, String) -> Unit = { _, _ -> }
) {
    val loading = item == null
    val level = if (item == null) "等级1成就" else item.level?.takeIf(String::isNotBlank)
    val accent = achievementLevelColor(level)
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = smoothCornerShape(cardRadius),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = MaterialTheme.colorScheme.onSurface
    ) {
        Column(Modifier.padding(AppSpacing.large), verticalArrangement = Arrangement.spacedBy(AppSpacing.itemGap)) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(AppSpacing.iconGap),
                verticalAlignment = if (compact) Alignment.CenterVertically else Alignment.Top
            ) {
                AchievementArtwork(item, accent, onPreviewImage)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(AppSpacing.small)) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(AppSpacing.medium),
                        verticalArrangement = Arrangement.spacedBy(AppSpacing.xSmall),
                        itemVerticalAlignment = Alignment.CenterVertically
                    ) {
                        AchievementShimmerText(
                            text = AnnotatedString(item?.name ?: "成就名称占位符"),
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            loading = loading
                        )
                        if (level != null) AchievementLevelBadge(level, loading, accent)
                    }
                    if (!compact) AchievementDetails(item)
                }
            }
            if (compact) AchievementDetails(item)
        }
    }
}

@Composable
private fun AchievementArtwork(item: AchievementItem?, accent: Color, onPreviewImage: (String, String) -> Unit) {
    val shape = AppShapes.sectionIcon
    val slot = Modifier.size(medalSize)
    if (item == null) {
        ShimmerBox(slot, shape = shape)
        return
    }

    val url = item.imageUrl?.takeIf(String::isNotBlank)
    var imageState by remember(url) { mutableStateOf(MedalImageState.Loading) }
    val colors = MaterialTheme.colorScheme
    val glow = remember(accent) { Brush.radialGradient(listOf(accent.copy(alpha = 0.14f), Color.Transparent)) }
    val imageFailed = stringResource(R.string.catalog_ui_image_failed)
    val imageLoading = stringResource(R.string.catalog_ui_image_loading)
    val medalDescription = stringResource(R.string.catalog_ui_medal, item.name)
    val preview = if (url == null) Modifier else Modifier
        .clickable(role = Role.Button, onClickLabel = stringResource(R.string.catalog_ui_view_large)) { onPreviewImage(url, item.name) }
        .semantics {
            contentDescription = medalDescription
            when (imageState) {
                MedalImageState.Loading -> stateDescription = imageLoading
                MedalImageState.Failed -> stateDescription = imageFailed
                MedalImageState.Ready -> Unit
            }
        }
    Box(
        slot.clip(shape).background(colors.surfaceContainer).background(glow).then(preview),
        contentAlignment = Alignment.Center
    ) {
        if (url != null) {
            AsyncImage(
                model = url,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize().padding(AppSpacing.xSmall),
                onLoading = { imageState = MedalImageState.Loading },
                onSuccess = { imageState = MedalImageState.Ready },
                onError = { imageState = MedalImageState.Failed }
            )
        }
        if (url == null || imageState == MedalImageState.Failed) {
            Icon(
                Icons.Outlined.MilitaryTech,
                contentDescription = null,
                modifier = Modifier.size(AppSizes.iconLarge),
                tint = colors.onSurfaceVariant
            )
        } else if (imageState == MedalImageState.Loading) {
            CircularProgressIndicator(
                modifier = Modifier.size(AppSizes.iconXSmall).clearAndSetSemantics {},
                strokeWidth = AppSpacing.tiny,
                color = colors.primary
            )
        }
    }
}

/** These are achievement tiers, independent of item rarity. Unknown labels use a neutral marker. */
@Composable
internal fun achievementLevelColor(level: String?): Color {
    val colors = MaterialTheme.colorScheme
    val dark = colors.surface.luminance() < 0.5f
    return when (level) {
        "等级1成就" -> if (dark) Color(0xFFA9B9CE) else Color(0xFF586678)
        "等级2成就" -> if (dark) Color(0xFF78C2BE) else Color(0xFF326F70)
        "等级3成就" -> if (dark) Color(0xFFC0A9E3) else Color(0xFF735D93)
        "等级4成就" -> if (dark) Color(0xFFE3BF78) else Color(0xFF8A5C21)
        else -> colors.onSurfaceVariant
    }
}

@Composable
internal fun AchievementLevelDot(color: Color) {
    Box(Modifier.size(AppSpacing.small).background(color, CircleShape))
}

@Composable
internal fun AchievementLevelBadge(label: String, loading: Boolean = false, accent: Color = achievementLevelColor(label)) {
    val colors = MaterialTheme.colorScheme
    val tint = accent.copy(alpha = 0.10f).compositeOver(colors.surfaceContainer)
    Surface(shape = AppShapes.capsule, color = if (loading) Color.Transparent else tint) {
        val shimmer = if (loading) Modifier.shimmerEffect() else Modifier
        Row(
            modifier = shimmer.padding(horizontal = AppSpacing.medium, vertical = AppSpacing.xSmall),
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.small),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AchievementLevelDot(if (loading) Color.Transparent else accent)
            Text(
                achievementLabel(label),
                style = MaterialTheme.typography.labelSmall.tacticalTabular(),
                fontWeight = FontWeight.SemiBold,
                color = if (loading) Color.Transparent else colors.onSurface
            )
        }
    }
}

@Composable
private fun AchievementDetails(item: AchievementItem?) {
    val loading = item == null
    val colors = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography
    val condition = item?.condition ?: "在任意匹配比赛中，全场总伤害高于100，且全场第一达成5次"
    val quote = item?.flavorText ?: "【……因为不战斗就无法生存！】"
    if (condition.isBlank() && quote.isBlank()) return

    Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.xSmall)) {
        if (condition.isNotBlank()) {
            val unlockLabel = stringResource(R.string.catalog_ui_unlock)
            val labelledCondition = buildAnnotatedString {
                withStyle(
                    SpanStyle(
                        color = if (loading) Color.Transparent else colors.onSurfaceVariant,
                        fontSize = typography.labelMedium.fontSize,
                        fontWeight = FontWeight.SemiBold
                    )
                ) {
                    append(unlockLabel)
                }
                append(condition)
            }
            AchievementShimmerText(labelledCondition, typography.bodyMedium.tacticalTabular(), loading, color = colors.onSurface)
        }
        if (quote.isNotBlank()) {
            AchievementShimmerText(AnnotatedString(quote), typography.bodySmall, loading, color = colors.onSurfaceVariant)
        }
    }
}

/** Use the same text layout for the skeleton, including wrapping and scaled line heights. */
@Composable
private fun AchievementShimmerText(
    text: AnnotatedString,
    style: TextStyle,
    loading: Boolean,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified
) {
    val layout = if (loading) remember { mutableStateOf<TextLayoutResult?>(null) } else null
    val placeholder = if (layout == null) Modifier else Modifier.drawWithCache {
        val lines = Path()
        layout.value?.let { result ->
            repeat(result.lineCount) { line ->
                val top = result.getLineTop(line)
                val bottom = result.getLineBottom(line)
                val inset = (bottom - top) * 0.2f
                lines.addRoundRect(
                    RoundRect(
                        left = result.getLineLeft(line),
                        top = top + inset,
                        right = result.getLineRight(line),
                        bottom = bottom - inset,
                        radiusX = inset,
                        radiusY = inset
                    )
                )
            }
        }
        onDrawWithContent { clipPath(lines) { this@onDrawWithContent.drawContent() } }
    }.shimmerEffect()
    Text(
        text = text,
        style = style,
        modifier = modifier.then(placeholder),
        color = if (loading) Color.Transparent else color,
        onTextLayout = { result -> layout?.value = result }
    )
}
