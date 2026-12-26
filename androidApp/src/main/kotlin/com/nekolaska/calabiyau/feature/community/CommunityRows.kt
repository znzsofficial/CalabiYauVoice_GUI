package com.nekolaska.calabiyau.feature.community

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

internal class CommunityRows(val modifier: Modifier, val showSkeleton: Boolean)

/** One transition per selection. Late content fades in without sliding a second time. */
@Composable
internal fun rememberCommunityRows(tab: CommunityTab, second: Boolean, ready: Boolean): CommunityRows {
    val entrance = remember(tab, second) { Animatable(0f) }
    var skeleton by remember(entrance) { mutableStateOf(false) }
    LaunchedEffect(entrance) { entrance.animateTo(1f, tween(190)) }
    LaunchedEffect(entrance, ready) {
        if (!ready) {
            delay(120)
            skeleton = true
        } else skeleton = false
    }
    val reveal = remember(entrance, ready) { Animatable(if (ready && skeleton) 0f else 1f) }
    LaunchedEffect(reveal) {
        if (reveal.value == 0f) reveal.animateTo(1f, tween(150))
    }
    return CommunityRows(Modifier.graphicsLayer {
        alpha = entrance.value * reveal.value
        translationX = (1f - entrance.value) * 14.dp.toPx() * (if (second) 1 else -1)
    }, !ready && skeleton)
}
