package com.nekolaska.calabiyau.feature.wiki.history

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.nekolaska.calabiyau.feature.wiki.story.StorySkeleton

@Composable
internal fun GameHistorySkeleton(modifier: Modifier = Modifier) = StorySkeleton(modifier, history = true)
