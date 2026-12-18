package com.nekolaska.calabiyau.feature.wiki.balance

import androidx.compose.ui.platform.LocalResources
import com.nekolaska.calabiyau.R
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.absolutePadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.DrawStyle
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.nekolaska.calabiyau.core.ui.LocalShimmerPhase
import com.nekolaska.calabiyau.core.ui.TacticalStyle
import com.nekolaska.calabiyau.core.ui.tacticalTabular
import com.nekolaska.calabiyau.feature.wiki.balance.model.BalanceMetric
import com.nekolaska.calabiyau.feature.wiki.balance.model.FilterOption
import kotlin.math.abs

internal data class BalanceTrendSeries(
    val name: String,
    val color: Color,
    val marker: Int,
    val values: List<Double?>
)

private class TrendPlotLayout(width: Dp, tickWidth: Dp, tickHalfHeight: Dp) {
    val showTicks = tickWidth + 8.dp <= width * 0.28f
    val leftInset = if (showTicks) tickWidth + 8.dp else 4.dp
    val rightInset = 4.dp
    val topInset = maxOf(12.dp, tickHalfHeight)
    val plotHeight = ((width - leftInset - rightInset) * 0.48f).coerceIn(122.dp, 180.dp)
    val canvasHeight = topInset + plotHeight + maxOf(14.dp, tickHalfHeight)
}

@Composable
internal fun BalanceTrendChartSkeleton(metric: BalanceMetric, seasonCount: Int, palette: BalanceTrendPalette) {
    val strings = LocalResources.current
    val axisStyle = MaterialTheme.typography.labelSmall
    val colors = MaterialTheme.colorScheme
    val shimmer = LocalShimmerPhase.current
    val count = if (seasonCount == 0) DEFAULT_TREND_SEASON_COUNT else seasonCount.coerceAtMost(DEFAULT_TREND_SEASON_COUNT)
    with(LocalDensity.current) {
        val tickWidth = axisStyle.fontSize.toDp() * (if (metric.isPercent) 2.2f else 2.6f)
        val tickHalfHeight = axisStyle.lineHeight.toDp() / 2f
        val seasonLabelWidth = axisStyle.fontSize.toDp() * 1.85f
        val axisHeight = axisStyle.lineHeight.toDp() + 9.dp
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val layout = TrendPlotLayout(maxWidth, tickWidth, tickHalfHeight)
            Canvas(Modifier.fillMaxWidth().height(layout.canvasHeight + axisHeight)
                .clearAndSetSemantics {
                    contentDescription = strings.getString(R.string.page_loading_seasons)
                    liveRegion = LiveRegionMode.Polite
                }) {
                val left = layout.leftInset.roundToPx().toFloat()
                val right = size.width - layout.rightInset.roundToPx()
                val barHeight = 5.dp.toPx()
                val corner = CornerRadius(barHeight / 2)
                if (right <= left) return@Canvas
                val phase = shimmer?.value ?: 0f
                fun drawPlaceholder(x: Float, y: Float, width: Float) {
                    val highlight = (1f - abs(phase * (size.width + 100.dp.toPx()) - x - 50.dp.toPx()) / 50.dp.toPx())
                        .coerceIn(0f, 1f)
                    drawRoundRect(
                        lerp(colors.surfaceContainerHigh, colors.surfaceContainerHighest, highlight),
                        Offset(x, y), Size(width, barHeight), corner
                    )
                }
                repeat(3) { index ->
                    val y = layout.topInset.toPx() + layout.plotHeight.toPx() * index / 2
                    drawLine(palette.grid, Offset(left, y), Offset(right, y), 1.dp.toPx())
                    if (layout.showTicks) {
                        drawPlaceholder(0f, y - barHeight / 2, tickWidth.toPx())
                    }
                }
                val labelWidth = minOf(seasonLabelWidth.toPx(), (right - left) / count * 0.7f)
                repeat(count) { index ->
                    val x = seasonX(index, count, left, right - left)
                    val start = (x - labelWidth / 2).coerceIn(0f, size.width - labelWidth)
                    drawPlaceholder(start, layout.canvasHeight.toPx() + 4.dp.toPx(), labelWidth)
                }
            }
        }
    }
}

@Composable
internal fun BalanceTrendChart(
    seasons: List<FilterOption>,
    series: List<BalanceTrendSeries>,
    scale: BalanceTrendScale,
    baseline: Double?,
    metric: BalanceMetric,
    selected: Int,
    failures: List<FilterOption>,
    palette: BalanceTrendPalette,
    onSelect: (String) -> Unit
) {
    if (seasons.isEmpty()) return

    val colors = MaterialTheme.colorScheme
    val isDark = colors.surface.luminance() < 0.5f
    val axisStyle = MaterialTheme.typography.labelSmall.tacticalTabular().copy(letterSpacing = 0.sp)
    val valueStyle = axisStyle.copy(fontSize = 10.sp, lineHeight = 1.2.em, fontWeight = FontWeight.Bold)
    val baselineStyle = axisStyle.copy(fontSize = 9.sp, lineHeight = 1.1.em, fontWeight = FontWeight.Medium)
    val measurer = rememberTextMeasurer()
    val ticks = remember(scale, metric, axisStyle, measurer) {
        val high = scale.ticks.first()
        val low = scale.ticks.last()
        val chartTicks = if (scale.ticks.size <= 3) scale.ticks else listOf(high, low + (high - low) / 2, low)
        chartTicks.map { tick ->
            tick to measurer.measure(metric.formatTick(tick), axisStyle, maxLines = 1, softWrap = false)
        }
    }
    val reference = baseline?.takeIf { it in scale.ticks.last()..scale.ticks.first() }
    val referenceLabel = remember(reference, metric, baselineStyle, measurer) {
        reference?.let { measurer.measure(metric.formatTick(it), baselineStyle, maxLines = 1, softWrap = false) }
    }
    val primaryIndex = series.indexOfFirst { line -> line.values.any { it != null } }
    val primary = series.getOrNull(primaryIndex)?.values.orEmpty()
    val callouts = remember(primary, selected, seasons.size, metric, valueStyle, measurer) {
        val values = primary.take(seasons.size).mapIndexedNotNull { index, value ->
            value?.takeIf(Double::isFinite)?.let { index to it }
        }
        val active = values.firstOrNull { it.first == selected }
        val minimum = values.minByOrNull { it.second }?.takeIf { [_, value] ->
            value != active?.second && values.any { it.second > value }
        }
        listOfNotNull(active, minimum).map { [index, value] ->
            index to measurer.measure(metric.format(value), valueStyle, maxLines = 1, softWrap = false)
        }
    }

    val density = LocalDensity.current
    val tickWidth = with(density) { ticks.maxOf { it.second.size.width }.toDp() }
    val tickHalfHeight = with(density) { ticks.maxOf { it.second.size.height }.toDp() / 2f }
    BoxWithConstraints(Modifier.fillMaxWidth().background(palette.board)) {
        val layout = TrendPlotLayout(maxWidth, tickWidth, tickHalfHeight)
        val leftInset = layout.leftInset
        val rightInset = layout.rightInset
        val topInset = layout.topInset
        val plotHeight = layout.plotHeight
        val canvasHeight = layout.canvasHeight

        Canvas(Modifier.fillMaxWidth().height(canvasHeight)) {
            val plot = Rect(
                leftInset.roundToPx().toFloat(), topInset.toPx(),
                size.width - rightInset.roundToPx(), topInset.toPx() + plotHeight.toPx()
            )
            if (plot.width <= 0f) return@Canvas
            fun x(index: Int) = seasonX(index, seasons.size, plot.left, plot.width)
            fun y(value: Double) = plot.top + plot.height * scale.fraction(value)
            val referenceY = reference?.let(::y)

            ticks.forEach { [tick, label] ->
                val lineY = y(tick)
                if (referenceY == null || abs(lineY - referenceY) >= 0.5.dp.toPx()) {
                    drawLine(palette.grid, Offset(plot.left, lineY), Offset(plot.right, lineY), 1.dp.toPx())
                }
                if (layout.showTicks) {
                    val labelLeft = plot.left - 6.dp.toPx() - label.size.width
                    drawText(label, color = colors.onSurfaceVariant, topLeft = Offset(labelLeft, lineY - label.size.height / 2f))
                }
            }
            if (referenceY != null) {
                drawLine(
                    colors.onSurfaceVariant.copy(alpha = 0.50f), Offset(plot.left, referenceY), Offset(plot.right, referenceY),
                    strokeWidth = 1.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx()))
                )
            }
            if (selected in seasons.indices) {
                val center = x(selected)
                val slotWidth = plot.width / seasons.size
                val bandWidth = minOf(slotWidth * 0.72f, 34.dp.toPx()).coerceAtLeast(16.dp.toPx()).coerceAtMost(plot.width)
                val bandLeft = (center - bandWidth / 2f).coerceIn(plot.left, plot.right - bandWidth)
                drawRoundRect(
                    color = colors.primary.copy(alpha = if (isDark) 0.09f else 0.06f),
                    topLeft = Offset(bandLeft, plot.top),
                    size = Size(bandWidth, plot.height),
                    cornerRadius = CornerRadius(TacticalStyle.pillRadius.toPx())
                )
                drawLine(
                    color = colors.primary.copy(alpha = 0.35f),
                    start = Offset(center, plot.top),
                    end = Offset(center, plot.bottom),
                    strokeWidth = 1.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 3.dp.toPx()))
                )
                val cursor = Path().apply {
                    moveTo(center, plot.top - 2.dp.toPx())
                    lineTo(center - 3.5.dp.toPx(), plot.top - 7.dp.toPx())
                    lineTo(center + 3.5.dp.toPx(), plot.top - 7.dp.toPx())
                    close()
                }
                drawPath(cursor, colors.primary)
            }

            val points = series.map { line ->
                List(seasons.size) { index ->
                    line.values.getOrNull(index)?.takeIf(Double::isFinite)?.let { Offset(x(index), y(it)) }
                }
            }
            if (primaryIndex in series.indices) {
                drawTrendArea(
                    color = series[primaryIndex].color,
                    points = points[primaryIndex],
                    plot = plot,
                    topAlpha = if (isDark) 0.20f else 0.14f
                )
            }
            for (index in series.indices.reversed()) {
                drawTrendLine(
                    series = series[index],
                    points = points[index],
                    selected = selected,
                    primary = index == primaryIndex,
                    boardColor = palette.board
                )
            }

            // The selected label claims space first. The readout below still has the value if it cannot fit.
            val nodes = points.flatten().filterNotNull()
            val occupiedRects = mutableListOf<Rect>()
            val calloutBounds = Rect(plot.left, plot.top, size.width, size.height)
            val pillCorner = CornerRadius(TacticalStyle.pillRadius.toPx())
            callouts.forEach { [index, label] ->
                val point = points.getOrNull(primaryIndex)?.get(index) ?: return@forEach
                val active = index == selected
                val rect = trendCalloutRect(point, label, calloutBounds, occupiedRects, nodes, active) ?: return@forEach
                occupiedRects += rect
                if (!active) {
                    val line = series[primaryIndex]
                    val radius = 3.5.dp.toPx()
                    drawBalanceTrendMarker(line.marker, palette.board, point, radius + 1.dp.toPx())
                    drawBalanceTrendMarker(line.marker, line.color, point, radius, style = Stroke(width = 1.6.dp.toPx()))
                }
                drawRoundRect(
                    color = if (active) colors.primary else colors.secondaryContainer,
                    topLeft = rect.topLeft, size = rect.size,
                    cornerRadius = pillCorner
                )
                drawRoundRect(
                    color = palette.board,
                    topLeft = rect.topLeft, size = rect.size,
                    cornerRadius = pillCorner,
                    style = Stroke(width = 1.dp.toPx())
                )
                drawText(
                    label, color = if (active) colors.onPrimary else colors.onSecondaryContainer,
                    topLeft = Offset(
                        rect.left + (rect.width - label.size.width) / 2f,
                        rect.top + (rect.height - label.size.height) / 2f
                    )
                )
            }
            if (referenceY != null && referenceLabel != null) {
                val tagPadH = 3.dp.toPx()
                val tagLeft = (plot.right - referenceLabel.size.width - tagPadH).coerceAtLeast(plot.left)
                val aboveTop = referenceY - referenceLabel.size.height - 2.dp.toPx()
                val tagTop = if (aboveTop >= plot.top) aboveTop else (referenceY + 2.dp.toPx()).coerceAtMost(plot.bottom - referenceLabel.size.height)
                val tagRect = Rect(tagLeft, tagTop, tagLeft + referenceLabel.size.width, tagTop + referenceLabel.size.height)
                if (occupiedRects.none { it.inflate(2.dp.toPx()).overlaps(tagRect) }) {
                    drawText(
                        referenceLabel,
                        color = colors.onSurfaceVariant.copy(alpha = 0.72f),
                        topLeft = Offset(tagLeft, tagTop)
                    )
                }
            }
        }

        BalanceTrendSeasonAxis(
            seasons, selected, failures,
            leftInset = leftInset, rightInset = rightInset, canvasHeight = canvasHeight, onSelect = onSelect
        )
    }
}

@Composable
private fun BalanceTrendSeasonAxis(
    seasons: List<FilterOption>,
    selected: Int,
    failures: List<FilterOption>,
    leftInset: Dp,
    rightInset: Dp,
    canvasHeight: Dp,
    onSelect: (String) -> Unit
) {
    val strings = LocalResources.current
    if (seasons.isEmpty()) return

    val colors = MaterialTheme.colorScheme
    val style = MaterialTheme.typography.labelSmall.tacticalTabular().copy(letterSpacing = 0.sp)
    val measurer = rememberTextMeasurer()
    val labels = remember(seasons, selected, style, measurer) {
        seasons.mapIndexed { index, season ->
            val labelStyle = if (index == selected) style.copy(fontWeight = FontWeight.Bold) else style
            measurer.measure("S${season.code}", labelStyle, maxLines = 1, softWrap = false)
        }
    }
    val failedCodes = remember(failures) { failures.mapTo(mutableSetOf(), FilterOption::code) }
    val axisHeight = with(LocalDensity.current) { labels.maxOf { it.size.height }.toDp() } + 9.dp
    Box(Modifier.fillMaxWidth()) {
        Canvas(Modifier.fillMaxWidth().padding(top = canvasHeight).height(axisHeight)) {
            val left = leftInset.roundToPx().toFloat()
            val width = size.width - left - rightInset.roundToPx()
            val labelTop = 1.dp.toPx()
            val gap = 3.dp.toPx()
            val drawn = mutableListOf<ClosedFloatingPointRange<Float>>()
            val order = (listOf(selected, 0, seasons.lastIndex) + seasons.indices.toList()).distinct()
            for (index in order) {
                val label = labels.getOrNull(index) ?: continue
                val center = seasonX(index, seasons.size, left, width)
                val start = center - label.size.width / 2f
                val end = start + label.size.width
                if (start < 0f || end > size.width || drawn.any { start < it.endInclusive + gap && end > it.start - gap }) {
                    continue
                }
                val color = when {
                    index == selected -> colors.primary
                    seasons[index].code in failedCodes -> colors.error
                    else -> colors.onSurfaceVariant
                }
                drawText(label, color = color, topLeft = Offset(start, labelTop))
                drawn += start..end
            }
            seasons.forEachIndexed { index, season ->
                if (season.code in failedCodes) {
                    val center = seasonX(index, seasons.size, left, width)
                    drawCircle(colors.error, 1.5.dp.toPx(), Offset(center, labelTop + axisHeight.toPx() - 4.dp.toPx()))
                }
            }
        }

        val latestSeasons by rememberUpdatedState(seasons)
        val latestSelected by rememberUpdatedState(selected)
        val latestOnSelect by rememberUpdatedState(onSelect)
        val haptics = LocalHapticFeedback.current

        // Keep the compact axis and the plot in the same native tap/focus columns, plus smooth horizontal scrub.
        Row(
            Modifier.fillMaxWidth().absolutePadding(left = leftInset, right = rightInset)
                .height(canvasHeight + axisHeight)
                .pointerInput(leftInset, rightInset) {
                    fun selectAt(x: Float) {
                        val list = latestSeasons
                        if (list.isEmpty() || size.width <= 0) return
                        val target = ((x / size.width.toFloat()) * list.size).toInt().coerceIn(0, list.lastIndex)
                        if (target != latestSelected) {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            latestOnSelect(list[target].code)
                        }
                    }
                    detectHorizontalDragGestures(
                        onDragStart = { offset -> selectAt(offset.x) },
                        onHorizontalDrag = { change, _ ->
                            change.consume()
                            selectAt(change.position.x)
                        }
                    )
                }
                .selectableGroup(),
            horizontalArrangement = Arrangement.Absolute.Left
        ) {
            seasons.forEachIndexed { index, season ->
                Box(
                    Modifier.weight(1f).fillMaxHeight()
                        .selectable(selected = index == selected, role = Role.Tab, onClick = { onSelect(season.code) })
                        .semantics {
                            contentDescription = strings.getString(R.string.page_season_name, season.code, season.name)
                            if (season.code in failedCodes) stateDescription = strings.getString(R.string.page_not_updated)
                        }
                )
            }
        }
    }
}

private fun seasonX(index: Int, count: Int, left: Float, width: Float): Float =
    left + width * (index + 0.5f) / count

private fun DrawScope.drawTrendArea(
    color: Color,
    points: List<Offset?>,
    plot: Rect,
    topAlpha: Float
) {
    val brush = Brush.verticalGradient(
        colors = listOf(color.copy(alpha = topAlpha), color.copy(alpha = 0f)),
        startY = plot.top,
        endY = plot.bottom
    )
    var index = 0
    while (index < points.size) {
        if (points[index] == null) {
            index++
            continue
        }
        val segment = mutableListOf<Offset>()
        while (index < points.size && points[index] != null) {
            segment += points[index]!!
            index++
        }
        if (segment.size >= 2) {
            val fillPath = Path().apply {
                moveTo(segment.first().x, plot.bottom)
                segment.forEach { lineTo(it.x, it.y) }
                lineTo(segment.last().x, plot.bottom)
                close()
            }
            drawPath(fillPath, brush = brush)
        }
    }
}

private fun DrawScope.drawTrendLine(
    series: BalanceTrendSeries,
    points: List<Offset?>,
    selected: Int,
    primary: Boolean,
    boardColor: Color
) {
    val path = Path()
    var previous: Offset? = null
    points.forEach { point ->
        if (point != null) {
            if (previous == null) path.moveTo(point.x, point.y) else path.lineTo(point.x, point.y)
        }
        previous = point
    }
    drawPath(path, series.color, style = Stroke(
        width = (if (primary) 2.5.dp else 1.6.dp).toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round
    ))

    val first = points.indexOfFirst { it != null }
    val last = points.indexOfLast { it != null }
    points.forEachIndexed { index, point ->
        if (point == null) return@forEachIndexed
        val isolated = points.getOrNull(index - 1) == null && points.getOrNull(index + 1) == null
        if (index == selected) {
            val radius = (if (primary) 4.2.dp else 3.4.dp).toPx()
            drawBalanceTrendMarker(series.marker, series.color.copy(alpha = 0.24f), point, radius + 3.dp.toPx())
            drawBalanceTrendMarker(series.marker, boardColor, point, radius + 1.4.dp.toPx())
            drawBalanceTrendMarker(series.marker, series.color, point, radius)
        } else if (index == first || index == last || isolated) {
            val radius = 2.8.dp.toPx()
            drawBalanceTrendMarker(series.marker, boardColor, point, radius + 1.dp.toPx())
            drawBalanceTrendMarker(series.marker, series.color, point, radius)
        }
    }
}

private fun DrawScope.trendCalloutRect(
    point: Offset,
    label: TextLayoutResult,
    plot: Rect,
    occupied: List<Rect>,
    nodes: List<Offset>,
    active: Boolean
): Rect? {
    val width = label.size.width + 10.dp.toPx()
    val height = label.size.height + 4.dp.toPx()
    if (width > plot.width || height > plot.height) return null

    val gap = 6.dp.toPx()
    val left = (point.x - width / 2f).coerceIn(plot.left, plot.right - width)
    fun rect(x: Float, y: Float) = Rect(x, y, x + width, y + height)
    val above = rect(left, point.y - gap - height)
    val below = rect(left, point.y + gap)
    val sideY = point.y - height / 2f
    val sides = listOf(rect(point.x - width - gap, sideY), rect(point.x + gap, sideY))
    val candidates = ((if (active) listOf(above, below) else listOf(below, above)) + sides).filter { candidate ->
        candidate.left >= plot.left && candidate.right <= plot.right &&
            candidate.top >= plot.top && candidate.bottom <= plot.bottom &&
            occupied.none { it.inflate(2.dp.toPx()).overlaps(candidate) }
    }
    val best = candidates.map { candidate ->
        val clearance = candidate.inflate(4.dp.toPx())
        candidate to nodes.count { clearance.contains(it) }
    }.minByOrNull { it.second }
    return best?.takeIf { active || it.second == 0 }?.first
}

internal fun DrawScope.drawBalanceTrendMarker(
    marker: Int,
    color: Color,
    point: Offset,
    radius: Float,
    style: DrawStyle = Fill
) {
    if (marker == 0) {
        drawCircle(color, radius, point, style = style)
        return
    }
    val [x, y] = point
    val shape = Path().apply {
        when (marker) {
            1 -> {
                moveTo(x, y - radius)
                lineTo(x + radius, y)
                lineTo(x, y + radius)
                lineTo(x - radius, y)
            }
            2 -> {
                val half = radius * 0.8f
                moveTo(x - half, y - half)
                lineTo(x + half, y - half)
                lineTo(x + half, y + half)
                lineTo(x - half, y + half)
            }
            else -> {
                moveTo(x, y - radius)
                lineTo(x + radius, y + radius * 0.8f)
                lineTo(x - radius, y + radius * 0.8f)
            }
        }
        close()
    }
    drawPath(shape, color, style = style)
}
