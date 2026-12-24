package com.nekolaska.calabiyau.feature.character.detail

import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.unit.dp
import com.nekolaska.calabiyau.core.ui.AppShapes

private val CharacterCardRadius = AppShapes.detailCardRadius
@Composable
internal fun characterCardShape() = AppShapes.detailCard

@Composable
internal fun characterCardColors() = CardDefaults.cardColors(
    containerColor = MaterialTheme.colorScheme.surfaceContainerLow
)
