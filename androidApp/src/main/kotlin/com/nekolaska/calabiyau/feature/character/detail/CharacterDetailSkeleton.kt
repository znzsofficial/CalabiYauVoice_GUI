package com.nekolaska.calabiyau.feature.character.detail

import androidx.compose.animation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.core.ui.ShimmerBox
import com.nekolaska.calabiyau.core.ui.ShimmerGroup
import com.nekolaska.calabiyau.core.ui.SkeletonChipRow
import com.nekolaska.calabiyau.core.ui.SkeletonSectionTitle
import com.nekolaska.calabiyau.core.ui.SkeletonTextLine
import com.nekolaska.calabiyau.core.ui.smoothCornerShape

@Composable
internal fun CharacterDetailSkeleton(
    modifier: Modifier = Modifier,
    portraitUrl: String? = null,
    characterName: String = "",
    sharedElementKey: String = "char-image-$characterName",
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null
) = ShimmerGroup {
    val strings = LocalResources.current
    val skeletonListState = rememberLazyListState()
    val cardShape = characterCardShape()
    val cardColors = characterCardColors()
    LazyColumn(
        state = skeletonListState,
        modifier = modifier
            .fillMaxSize()
            .clearAndSetSemantics { contentDescription = strings.getString(R.string.page_loading_agent) },
        userScrollEnabled = false,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // 头部骨架：立绘 + 基本信息
        item {
            Column(modifier = Modifier.fillMaxWidth()) {
                CharacterPortraitStage(
                    preferredUrl = portraitUrl, name = characterName, hasPortrait = true,
                    sharedElementKey = sharedElementKey,
                    sharedTransitionScope = sharedTransitionScope, animatedVisibilityScope = animatedVisibilityScope,
                    loading = true
                )
                Column(Modifier.padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 8.dp)) {
                    ShimmerBox(Modifier.width(120.dp).height(32.dp))
                    Spacer(Modifier.height(8.dp))
                    SkeletonTextLine(widthFraction = 0.7f)
                    Spacer(Modifier.height(16.dp))
                    SkeletonChipRow(count = 3)
                }
            }
        }
        // 语录卡片骨架
        item {
            Box(Modifier.padding(horizontal = 16.dp)) {
                Card(shape = cardShape, colors = cardColors, modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(20.dp)) {
                        ShimmerBox(
                            Modifier.size(28.dp),
                            shape = smoothCornerShape(6.dp)
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            SkeletonTextLine()
                            Spacer(Modifier.height(6.dp))
                            SkeletonTextLine(widthFraction = 0.7f)
                        }
                    }
                }
            }
        }
        item {
            Box(Modifier.padding(horizontal = 20.dp, vertical = 4.dp)) { SkeletonSectionTitle() }
        }
        items(3) {
            Box(Modifier.padding(horizontal = 16.dp)) {
                Card(shape = cardShape, colors = cardColors, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(horizontal = 18.dp, vertical = 16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            ShimmerBox(Modifier.size(44.dp), shape = smoothCornerShape(12.dp))
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                SkeletonTextLine(widthFraction = 0.2f)
                                Spacer(Modifier.height(4.dp))
                                SkeletonTextLine(widthFraction = 0.6f)
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        SkeletonTextLine()
                        Spacer(Modifier.height(4.dp))
                        SkeletonTextLine(widthFraction = 0.75f)
                    }
                }
            }
        }
    }
}
