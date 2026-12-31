package io.github.treefinderer.weather.calc

import java.math.BigDecimal
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

/** Round temperature gridlines covering every value: 4 to 6 of them, lowest first. */
fun temperatureTicks(values: List<Double>): List<Int> {
    if (values.isEmpty()) return emptyList()
    var low = values.min()
    var high = values.max()
    if (low == high) {
        low -= 2
        high += 2
    }
    // 50 is only for a year of extremes in °F.
    for (step in listOf(1, 2, 5, 10, 20, 50)) {
        var first = floor(low / step).toInt()
        var last = ceil(high / step).toInt()
        if (last - first > 5) continue
        // Too few lines: add one on the side where the values come closest to the edge.
        while (last - first < 3) if (high / step - last > first - low / step) last++ else first--
        return (first..last).map { it * step }
    }
    return listOf(floor(low).toInt(), ceil(high).toInt())
}

/** A gridline and its text. */
data class Tick(val value: Double, val text: String)

/** Gridlines from 0 up to the first of [steps] that covers [max] in at most [most] of them, or the largest step. */
fun ticksFromZero(max: Double, steps: List<Double>, most: Int = 6, text: (BigDecimal) -> String): List<Tick> {
    val step = steps.firstOrNull { max / it <= most } ?: steps.last()
    val exact = BigDecimal.valueOf(step)
    return (0..maxOf(1, ceil(max / step).toInt())).map { i ->
        val value = exact * BigDecimal(i)
        Tick(value.toDouble(), text(value))
    }
}

/** 1, 2, 5, 10, 20, 50 and so on, from [smallest], which can be a decimal one such as 0.05. */
fun roundSteps(smallest: Double): List<Double> =
    (-3..5).flatMap { power -> listOf(1, 2, 5).map { "${it}E$power".toDouble() } }.filter { it >= smallest }

/** A gridline's number without trailing zeros. */
fun plainNumber(value: BigDecimal): String = if (value.signum() == 0) "0" else value.stripTrailingZeros().toPlainString()

/** Whether the first and the last date's texts fit beside each other. The dates between them can go. */
fun endsFit(widths: List<Float>, right: Float, gap: Float): Boolean = widths.size < 2 || widths.first() + gap + widths.last() <= right

/** A date label's index and where its text starts. */
data class DateLabel(val index: Int, val left: Float)

/**
 * Which dates to name under the chart: always the last, the first where it fits beside it, and between them as many evenly spaced ones as
 * fit with [gap] between texts. [x] is a date's centre, [widths] each date's text width, and texts stay within 0..[right].
 */
fun dateLabels(widths: List<Float>, x: (Int) -> Float, right: Float, gap: Float, most: Int = 7): List<DateLabel> {
    val last = widths.lastIndex
    if (last < 0) return emptyList()
    if (last == 0) return listOf(DateLabel(0, 0f))
    for (count in minOf(most, widths.size) downTo 3) {
        val labels = (0 until count).map { i ->
            val index = (i.toDouble() * last / (count - 1)).roundToInt()
            val left = when (index) {
                0 -> 0f
                last -> right - widths[last]
                else -> x(index) - widths[index] / 2
            }
            DateLabel(index, left)
        }
        if (labels.zipWithNext().all { (a, b) -> a.left + widths[a.index] + gap <= b.left }) return labels
    }
    return listOfNotNull(DateLabel(0, 0f).takeIf { endsFit(widths, right, gap) }, DateLabel(last, right - widths[last]))
}
