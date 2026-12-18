package com.nekolaska.calabiyau.feature.tools

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.nekolaska.calabiyau.core.ui.AppShapes
import kotlin.math.*

@Composable
internal fun AudioTimelineViewport(
    audio: LoadedWavAudio,
    playheadMs: Long,
    viewportStartMs: Float,
    viewportDurationMs: Float,
    onPlayheadChange: (Long) -> Unit,
    onPanViewport: (Float) -> Unit,
    onZoomViewport: (Float, Float) -> Unit
) {
    val bg = MaterialTheme.colorScheme.surfaceContainerHighest
    val waveformColor = MaterialTheme.colorScheme.primary
    val rightWaveformColor = MaterialTheme.colorScheme.tertiary
    val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
    val playheadColor = MaterialTheme.colorScheme.error
    val textColor = MaterialTheme.colorScheme.onSurfaceVariant
    val latestDuration by rememberUpdatedState(audio.durationMs)
    val latestViewportStart by rememberUpdatedState(viewportStartMs)
    val latestViewportDuration by rememberUpdatedState(viewportDurationMs)
    val latestOnPlayheadChange by rememberUpdatedState(onPlayheadChange)
    val latestOnPanViewport by rememberUpdatedState(onPanViewport)
    val latestOnZoomViewport by rememberUpdatedState(onZoomViewport)
    val gridStep = remember(viewportDurationMs) { chooseAudioGridStepMs(viewportDurationMs.toLong()) }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(360.dp)
            .background(bg, AppShapes.compactCard)
            .pointerInput(audio.file) {
                detectTapGestures { offset ->
                    if (size.width <= 0f) return@detectTapGestures
                    val ratio = (offset.x / size.width.toDouble()).coerceIn(0.0, 1.0)
                    val tappedMs = latestViewportStart.toDouble() + latestViewportDuration.toDouble() * ratio
                    latestOnPlayheadChange(tappedMs.roundToLong().coerceIn(0L, max(1L, latestDuration)))
                }
            }
            .pointerInput(audio.file) {
                // A vertical drag belongs to the editor list, even when it starts on the waveform.
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    var distance = Offset.Zero
                    var horizontal = false
                    do {
                        val event = awaitPointerEvent()
                        if (event.changes.any { it.isConsumed } || size.width == 0) break
                        val fingers = event.changes.filter { it.pressed }
                        if (fingers.isEmpty()) break
                        val pan = event.calculatePan()
                        if (fingers.size > 1) {
                            val zoom = event.calculateZoom()
                            val center = fingers.sumOf { it.position.x.toDouble() }.toFloat() / fingers.size
                            if (abs(zoom - 1f) >= 0.001f) {
                                latestOnZoomViewport(zoom, (center / size.width).coerceIn(0f, 1f))
                            } else {
                                latestOnPanViewport(-pan.x / size.width * latestViewportDuration)
                            }
                        } else {
                            if (!horizontal) {
                                distance += pan
                                if (abs(distance.y) > viewConfiguration.touchSlop && abs(distance.y) >= abs(distance.x)) break
                                if (abs(distance.x) <= viewConfiguration.touchSlop) continue
                                horizontal = true
                            }
                            latestOnPanViewport(-pan.x / size.width * latestViewportDuration)
                        }
                        event.changes.forEach { if (it.positionChanged()) it.consume() }
                    } while (event.changes.any { it.pressed })
                }
            }
            .padding(10.dp)
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val start = viewportStartMs
            val end = viewportStartMs + viewportDurationMs
            val labelHeight = 18f
            val waveformTop = labelHeight + 8f
            val waveformHeight = size.height * 0.38f
            val specTop = waveformTop + waveformHeight + 14f
            val specHeight = size.height - specTop - 4f

            drawRoundRect(Color.Gray.copy(alpha = 0.22f), cornerRadius = CornerRadius(12f, 12f), style = Stroke(2f))
            drawTimeGrid(start, end, viewportDurationMs, gridStep, gridColor)
            drawWaveformTracks(audio, start, viewportDurationMs, waveformTop, waveformHeight, waveformColor, rightWaveformColor)
            drawSpectrogramBitmap(audio, start, viewportDurationMs, specTop, specHeight)
            drawLine(
                color = textColor.copy(alpha = 0.45f),
                start = Offset(0f, specTop - 7f),
                end = Offset(size.width, specTop - 7f),
                strokeWidth = 1f
            )
            if (playheadMs.toFloat() in start..end) {
                val x = ((playheadMs - start) / viewportDurationMs) * size.width
                drawLine(playheadColor, Offset(x, 0f), Offset(x, size.height), 2.4f)
                drawCircle(playheadColor, radius = 6.dp.toPx(), center = Offset(x, 6.dp.toPx()))
                drawCircle(Color.White, radius = 2.dp.toPx(), center = Offset(x, 6.dp.toPx()))
            }
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawTimeGrid(
    start: Float,
    end: Float,
    duration: Float,
    gridStep: Long,
    gridColor: Color
) {
    var t = (start.toLong() / gridStep) * gridStep
    if (t < start.toLong()) t += gridStep
    while (t <= end.toLong()) {
        val x = ((t - start) / duration) * size.width
        drawLine(gridColor, Offset(x, 0f), Offset(x, size.height), if ((t / gridStep) % 5L == 0L) 1.5f else 1f)
        t += gridStep
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawWaveformTracks(
    audio: LoadedWavAudio,
    startMs: Float,
    durationMs: Float,
    top: Float,
    height: Float,
    leftColor: Color,
    rightColor: Color
) {
    val channels = audio.waveform.size
    val trackHeight = height / channels.coerceAtLeast(1)
    audio.waveform.forEachIndexed { channel, samples ->
        if (samples.isEmpty()) return@forEachIndexed
        val centerY = top + channel * trackHeight + trackHeight / 2f
        val ampScale = trackHeight * 0.42f
        val from = ((startMs / audio.durationMs) * samples.size).toInt().coerceIn(0, samples.lastIndex)
        val to = (((startMs + durationMs) / audio.durationMs) * samples.size).toInt().coerceIn(from + 1, samples.size)
        val count = max(1, to - from)
        var previous: Offset? = null
        for (i in from until to) {
            val x = ((i - from).toFloat() / count) * size.width
            val y = centerY - samples[i] * ampScale
            previous?.let { drawLine(if (channel == 0) leftColor else rightColor, it, Offset(x, y), 1.8f) }
            drawLine(if (channel == 0) leftColor else rightColor, Offset(x, centerY), Offset(x, centerY + samples[i] * ampScale), 1.2f)
            previous = Offset(x, y)
        }
        drawLine(Color.Gray.copy(alpha = 0.35f), Offset(0f, centerY), Offset(size.width, centerY), 1f)
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawSpectrogramBitmap(
    audio: LoadedWavAudio,
    startMs: Float,
    durationMs: Float,
    top: Float,
    height: Float
) {
    val bitmap = audio.spectrogramBitmap
    if (bitmap == null) {
        drawRoundRect(
            color = Color.Gray.copy(alpha = 0.12f),
            topLeft = Offset(0f, top),
            size = Size(size.width, height),
            cornerRadius = CornerRadius(12f, 12f)
        )
        return
    }

    val image = bitmap.asImageBitmap()
    val sourceWidth = max(1, (bitmap.width * (durationMs / audio.durationMs)).roundToInt())
    val sourceX = (bitmap.width * (startMs / audio.durationMs)).roundToInt().coerceIn(0, max(0, bitmap.width - sourceWidth))
    drawImage(
        image = image,
        srcOffset = IntOffset(sourceX, 0),
        srcSize = IntSize(sourceWidth, bitmap.height),
        dstOffset = IntOffset(0, top.toInt()),
        dstSize = IntSize(size.width.toInt(), height.toInt()),
        filterQuality = FilterQuality.Low
    )
}

private fun chooseAudioGridStepMs(viewportDurationMs: Long): Long = when {
    viewportDurationMs <= 5_000L -> 100L
    viewportDurationMs <= 10_000L -> 200L
    viewportDurationMs <= 20_000L -> 500L
    viewportDurationMs <= 60_000L -> 1_000L
    viewportDurationMs <= 180_000L -> 2_000L
    else -> 5_000L
}
