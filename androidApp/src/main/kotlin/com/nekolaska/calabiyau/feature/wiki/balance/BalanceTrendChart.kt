package com.nekolaska.calabiyau.feature.wiki.balance

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.DrawStyle
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
    val axisStyle = MaterialTheme.typography.labelSmall.tacticalTabular().copy(letterSpacing = 0.sp)
    val valueStyle = axisStyle.copy(fontSize = 10.sp, lineHeight = 12.sp, fontWeight = FontWeight.Bold)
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
    val primaryIndex = series.indexOfFirst { line -> line.values.any { it != null } }
    val primary = series.getOrNull(primaryIndex)?.values.orEmpty()
    val callouts = remember(primary, selected, seasons.size, metric, valueStyle, measurer) {
        val values = primary.take(seasons.size).mapIndexedNotNull { index, value ->
            value?.takeIf(Double::isFinite)?.let { index to it }
        }
        val active = values.firstOrNull { it.first == selected }
        val minimum = values.minByOrNull { it.second }?.takeIf { (_, value) ->
            value != active?.second && values.any { it.second > value }
        }
        listOfNotNull(active, minimum).map { (index, value) ->
            index to measurer.measure(metric.format(value), valueStyle, maxLines = 1, softWrap = false)
        }
    }

    val density = LocalDensity.current
    val tickWidth = with(density) { ticks.maxOf { it.second.size.width }.toDp() }
    val tickHalfHeight = with(density) { ticks.maxOf { it.second.size.height }.toDp() / 2f }
    BoxWithConstraints(Modifier.fillMaxWidth().background(palette.board)) {
        val showTicks = tickWidth + 8.dp <= maxWidth * 0.28f
        val leftInset = if (showTicks) tickWidth + 8.dp else 4.dp
        val rightInset = 4.dp
        val topInset = maxOf(12.dp, tickHalfHeight)
        val bottomInset = maxOf(14.dp, tickHalfHeight)
        val plotHeight = ((maxWidth - leftInset - rightInset) * 0.48f).coerceIn(122.dp, 180.dp)
        val canvasHeight = topInset + plotHeight + bottomInset

        Canvas(Modifier.fillMaxWidth().height(canvasHeight)) {
            val plot = Rect(
                leftInset.roundToPx().toFloat(), topInset.toPx(),
                size.width - rightInset.roundToPx(), topInset.toPx() + plotHeight.toPx()
            )
            if (plot.width <= 0f) return@Canvas
            fun x(index: Int) = seasonX(index, seasons.size, plot.left, plot.width)
            fun y(value: Double) = plot.top + plot.height * scale.fraction(value)
            val referenceY = reference?.let(::y)

            ticks.forEach { (tick, label) ->
                val lineY = y(tick)
                if (referenceY == null || abs(lineY - referenceY) >= 0.5.dp.toPx()) {
                    drawLine(palette.grid, Offset(plot.left, lineY), Offset(plot.right, lineY), 1.dp.toPx())
                }
                if (showTicks) {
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
                drawLine(
                    colors.primary.copy(alpha = 0.25f), Offset(center, plot.top), Offset(center, plot.bottom), 1.dp.toPx()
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
            for (index in series.indices.reversed()) {
                drawTrendLine(series[index], points[index], selected, primary = index == primaryIndex)
            }

            // The selected label claims space first. The readout below still has the value if it cannot fit.
            val nodes = points.flatten().filterNotNull()
            var occupied: Rect? = null
            val calloutBounds = Rect(plot.left, plot.top, size.width, size.height)
            callouts.forEach { (index, label) ->
                val point = points.getOrNull(primaryIndex)?.get(index) ?: return@forEach
                val active = index == selected
                val rect = trendCalloutRect(point, label, calloutBounds, occupied, nodes, active) ?: return@forEach
                occupied = rect
                if (!active) {
                    val line = series[primaryIndex]
                    val radius = 3.5.dp.toPx()
                    drawBalanceTrendMarker(line.marker, palette.board, point, radius)
                    drawBalanceTrendMarker(line.marker, line.color, point, radius, style = Stroke(width = 1.5.dp.toPx()))
                }
                drawRoundRect(
                    color = if (active) colors.primary else colors.secondaryContainer,
                    topLeft = rect.topLeft, size = rect.size,
                    cornerRadius = CornerRadius(TacticalStyle.pillRadius.toPx() / 2f)
                )
                drawText(
                    label, color = if (active) colors.onPrimary else colors.onSecondaryContainer,
                    topLeft = Offset(rect.left + (rect.width - label.size.width) / 2f, rect.top + 1.dp.toPx())
                )
            }
        }

        BalanceTrendSeasonAxis(
            seasons, selected, failures,
            leftInset = leftInset, rightInset = rightInset, canvasHeight = canvasHeight, onSelect = onSelect
        )
    }
}

@Composable
internal fun BalanceTrendSeasonLabels(
    seasons: List<FilterOption>,
    selected: Int,
    failures: List<FilterOption>,
    modifier: Modifier = Modifier,
    onSelect: (String) -> Unit
) {
    BalanceTrendSeasonAxis(seasons, selected, failures, modifier, onSelect = onSelect)
}

@Composable
private fun BalanceTrendSeasonAxis(
    seasons: List<FilterOption>,
    selected: Int,
    failures: List<FilterOption>,
    modifier: Modifier = Modifier,
    leftInset: Dp = 0.dp,
    rightInset: Dp = 0.dp,
    canvasHeight: Dp = 0.dp,
    onSelect: (String) -> Unit
) {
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
    val height = if (canvasHeight == 0.dp) maxOf(48.dp, axisHeight) else axisHeight
    Box(modifier.fillMaxWidth()) {
        Canvas(Modifier.fillMaxWidth().padding(top = canvasHeight).height(height)) {
            val left = leftInset.roundToPx().toFloat()
            val width = size.width - left - rightInset.roundToPx()
            val labelTop = if (canvasHeight == 0.dp) (size.height - axisHeight.toPx()) / 2f else 1.dp.toPx()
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

        // Keep the compact axis and the plot in the same native tap/focus columns.
        Row(
            Modifier.fillMaxWidth().absolutePadding(left = leftInset, right = rightInset)
                .height(canvasHeight + height).selectableGroup(),
            horizontalArrangement = Arrangement.Absolute.Left
        ) {
            seasons.forEachIndexed { index, season ->
                Box(
                    Modifier.weight(1f).fillMaxHeight()
                        .selectable(selected = index == selected, role = Role.Tab, onClick = { onSelect(season.code) })
                        .semantics {
                            contentDescription = "S${season.code} ${season.name}" +
                                if (season.code in failedCodes) "，加载失败" else ""
                        }
                )
            }
        }
    }
}

private fun seasonX(index: Int, count: Int, left: Float, width: Float): Float =
    left + width * (index + 0.5f) / count

private fun DrawScope.drawTrendLine(series: BalanceTrendSeries, points: List<Offset?>, selected: Int, primary: Boolean) {
    val path = Path()
    var previous: Offset? = null
    points.forEach { point ->
        if (point != null) {
            if (previous == null) path.moveTo(point.x, point.y) else path.lineTo(point.x, point.y)
        }
        previous = point
    }
    drawPath(path, series.color, style = Stroke(
        width = (if (primary) 2.4.dp else 1.5.dp).toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round
    ))

    val first = points.indexOfFirst { it != null }
    val last = points.indexOfLast { it != null }
    points.forEachIndexed { index, point ->
        if (point == null) return@forEachIndexed
        val isolated = points.getOrNull(index - 1) == null && points.getOrNull(index + 1) == null
        if (index == selected || index == first || index == last || isolated) {
            val radius = if (index == selected) (if (primary) 4.dp else 3.dp) else 2.5.dp
            drawBalanceTrendMarker(series.marker, series.color, point, radius.toPx())
        }
    }
}

private fun DrawScope.trendCalloutRect(
    point: Offset,
    label: TextLayoutResult,
    plot: Rect,
    occupied: Rect?,
    nodes: List<Offset>,
    active: Boolean
): Rect? {
    val width = label.size.width + 6.dp.toPx()
    val height = label.size.height + 2.dp.toPx()
    if (width > plot.width || height > plot.height) return null

    val gap = 5.dp.toPx()
    val left = (point.x - width / 2f).coerceIn(plot.left, plot.right - width)
    fun rect(x: Float, y: Float) = Rect(x, y, x + width, y + height)
    val above = rect(left, point.y - gap - height)
    val below = rect(left, point.y + gap)
    val sideY = point.y - height / 2f
    val sides = listOf(rect(point.x - width - gap, sideY), rect(point.x + gap, sideY))
    val candidates = ((if (active) listOf(above, below) else listOf(below, above)) + sides).filter { candidate ->
        candidate.left >= plot.left && candidate.right <= plot.right &&
            candidate.top >= plot.top && candidate.bottom <= plot.bottom &&
            occupied?.inflate(2.dp.toPx())?.overlaps(candidate) != true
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
    val (x, y) = point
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
