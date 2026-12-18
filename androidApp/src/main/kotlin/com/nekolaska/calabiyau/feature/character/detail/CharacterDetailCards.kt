package com.nekolaska.calabiyau.feature.character.detail

import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.unit.dp
import com.nekolaska.calabiyau.core.ui.smoothCornerShape

private val CharacterCardRadius = 22.dp

@Composable
internal fun characterCardShape() = smoothCornerShape(CharacterCardRadius)

@Composable
internal fun characterCardColors() = CardDefaults.cardColors(
    containerColor = MaterialTheme.colorScheme.surfaceContainerLow
)
