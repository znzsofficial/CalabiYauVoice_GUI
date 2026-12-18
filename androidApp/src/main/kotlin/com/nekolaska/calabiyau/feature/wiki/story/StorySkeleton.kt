package com.nekolaska.calabiyau.feature.wiki.story

import androidx.compose.ui.platform.LocalResources
import com.nekolaska.calabiyau.R
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.nekolaska.calabiyau.core.ui.AppShapes
import com.nekolaska.calabiyau.core.ui.AppSpacing
import com.nekolaska.calabiyau.core.ui.ShimmerBox
import com.nekolaska.calabiyau.core.ui.ShimmerGroup
import com.nekolaska.calabiyau.feature.wiki.WikiArticleImageSkeleton

@Composable
internal fun StorySkeleton(modifier: Modifier = Modifier, history: Boolean = false) = ShimmerGroup {
    val strings = LocalResources.current
    val loading = if (history) strings.getString(R.string.extras_load_history) else strings.getString(R.string.extras_load_story)
    val linkHeight = with(LocalDensity.current) { MaterialTheme.typography.labelLarge.lineHeight.toDp() } + 32.dp
    StoryIndexLayout(modifier, loadingDescription = loading) { columns ->
        repeat(3) { section ->
            item { StorySectionCard(section = null, history = history) }
            val covers = section == 0 || (!history && section == 2)
            items((if (covers) 6 else 4) / columns) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AppSpacing.large)) {
                    repeat(columns) {
                        if (covers) WikiArticleImageSkeleton(horizontal = columns == 1, modifier = Modifier.weight(1f))
                        else ShimmerBox(Modifier.weight(1f).height(linkHeight), AppShapes.compactCard)
                    }
                }
            }
        }
    }
}
