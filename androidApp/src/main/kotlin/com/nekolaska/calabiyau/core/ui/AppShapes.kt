package com.nekolaska.calabiyau.core.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp

object AppShapes {
    val pillRadius = 6.dp
    val badgeRadius = 8.dp
    val tileRadius = 10.dp
    val chipRadius = 12.dp
    val sectionIconRadius = 14.dp
    val compactCardRadius = 16.dp
    val showcaseCardRadius = 18.dp
    val mediaCardRadius = 20.dp
    val detailCardRadius = 22.dp
    val cardRadius = 24.dp
    val sheetRadius = 28.dp
    val dialogRadius = 28.dp

    val pill: Shape
        @Composable get() = smoothCornerShape(pillRadius)

    val badge: Shape
        @Composable get() = smoothCornerShape(badgeRadius)

    val tile: Shape
        @Composable get() = smoothCornerShape(tileRadius)

    val chip: Shape
        @Composable get() = smoothCornerShape(chipRadius)

    val sectionIcon: Shape
        @Composable get() = smoothCornerShape(sectionIconRadius)

    val compactCard: Shape
        @Composable get() = smoothCornerShape(compactCardRadius)

    val showcaseCard: Shape
        @Composable get() = smoothCornerShape(showcaseCardRadius)

    val mediaCard: Shape
        @Composable get() = smoothCornerShape(mediaCardRadius)

    val detailCard: Shape
        @Composable get() = smoothCornerShape(detailCardRadius)

    val card: Shape
        @Composable get() = smoothCornerShape(cardRadius)

    val sheet: Shape
        @Composable get() = smoothCornerShape(sheetRadius)

    val dialog: Shape
        @Composable get() = smoothCornerShape(dialogRadius)

    val capsule: Shape
        @Composable get() = smoothCapsuleShape()
}
