package com.nekolaska.calabiyau.feature.wiki.balance

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToInt

internal class BalanceTrendScale private constructor(val ticks: List<Double>) {
    fun fraction(value: Double): Float = ((ticks.first() - value) / (ticks.first() - ticks.last())).toFloat()

    companion object {
        fun fromValues(values: List<Double>, precision: Double): BalanceTrendScale {
            val min = values.min()
            val max = values.max()
            val padding = if (min == max) maxOf(abs(min) * 0.025, precision * 2) else (max - min) * 0.08
            val lower = if (min >= 0) (min - padding).coerceAtLeast(0.0) else min - padding
            val upper = max + padding
            // Choose the scale before thinning the visible ticks. A nearby comparison line
            // should not make us jump to an axis step nearly twice as large.
            val target = maxOf(precision, (upper - lower) / 4)
            val magnitude = 10.0.pow(floor(log10(target)))
            val step = maxOf(precision, listOf(1.0, 2.0, 2.5, 5.0, 10.0).first { it * magnitude >= target } * magnitude)
            val start = floor(lower / step)
            val end = ceil(upper / step)
            val ticks = List((end - start).roundToInt() + 1) { index -> (end - index) * step }
            return BalanceTrendScale(ticks)
        }
    }
}
