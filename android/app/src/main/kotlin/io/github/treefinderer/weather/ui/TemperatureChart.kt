package io.github.treefinderer.weather.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.treefinderer.weather.calc.ChartData
import io.github.treefinderer.weather.calc.Format
import io.github.treefinderer.weather.calc.dateLabels
import io.github.treefinderer.weather.calc.temperatureTicks
import io.github.treefinderer.weather.model.Slot
import java.time.LocalDate
import kotlin.math.roundToInt

@Composable
private fun lineColor(slot: Slot) = if (slot == Slot.DAY) WxTheme.colors.chartDay else WxTheme.colors.chartNight

private fun DrawScope.dash(slot: Slot) =
    if (slot == Slot.DAY) null else PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx()))

/** Day values are circles and night values squares, so the lines differ without colour too. */
private fun DrawScope.marker(slot: Slot, color: Color, at: Offset, across: Dp, ring: Color? = null) {
    val side = across.toPx()
    if (slot == Slot.DAY) {
        drawCircle(color, side / 2, at)
        if (ring != null) drawCircle(ring, side / 2, at, style = Stroke(2.dp.toPx()))
    } else {
        val corner = Offset(at.x - side / 2, at.y - side / 2)
        drawRect(color, corner, Size(side, side))
        if (ring != null) drawRect(ring, corner, Size(side, side), style = Stroke(2.dp.toPx()))
    }
}

/** A sample of a slot's line, with its marker in the legend and without it on a tile. */
@Composable
fun LineSample(slot: Slot, modifier: Modifier = Modifier, width: Dp = 26.dp, withMarker: Boolean = true) {
    val color = lineColor(slot)
    Canvas(modifier.size(width, 10.dp)) {
        drawLine(color, Offset(0f, center.y), Offset(size.width, center.y), 2.5.dp.toPx(), pathEffect = dash(slot))
        if (withMarker) marker(slot, color, center, 6.dp)
    }
}

/**
 * The day and night lines with their axes. One stop for a screen reader and the keyboard; its drawn text is silent.
 * [onSelect] gets the picked date, or null to clear it.
 */
@Composable
fun TemperatureChart(data: ChartData, selected: LocalDate?, onSelect: (LocalDate?) -> Unit, plotHeight: Dp, modifier: Modifier = Modifier) {
    val dates = data.dates
    val measurer = rememberTextMeasurer(cacheSize = 32)
    val axisStyle = MaterialTheme.typography.labelSmall.copy(color = WxTheme.colors.chartText)
    val ticks = remember(data) { temperatureTicks((data.day + data.night).filterNotNull()) }
    val tickTexts = remember(ticks, axisStyle, measurer) { ticks.map { measurer.measure("$it°", axisStyle) } }
    val dateTexts = remember(dates, axisStyle, measurer) { dates.map { measurer.measure(Format.day(it), axisStyle) } }

    val density = LocalDensity.current
    val textHeight = dateTexts.maxOf { it.size.height }
    val labelColumn = with(density) { (tickTexts.maxOfOrNull { it.size.width } ?: 0) + 8.dp.toPx() }
    // Room for a picked marker at either end of the plot.
    val inset = with(density) { 7.dp.toPx() }

    fun x(index: Int, plotWidth: Float) =
        if (dates.size == 1) plotWidth / 2 else inset + index * (plotWidth - 2 * inset) / (dates.size - 1)

    fun dateAt(position: Float, width: Float): LocalDate {
        val plotWidth = width - labelColumn
        val step = if (dates.size == 1) plotWidth else (plotWidth - 2 * inset) / (dates.size - 1)
        return dates[((position - labelColumn - inset) / step).roundToInt().coerceIn(dates.indices)]
    }

    /** The next or previous date from the picked one, or the newest date when none is picked. */
    fun step(by: Int) {
        val index = dates.indexOf(selected)
        onSelect(if (index < 0) dates.last() else dates[(index + by).coerceIn(dates.indices)])
    }

    val picked by rememberUpdatedState(selected)
    val select by rememberUpdatedState(onSelect)
    val onSurface = MaterialTheme.colorScheme.onSurface
    val grid = WxTheme.colors.chartGrid
    val lines = listOf(Triple(Slot.DAY, data.day, lineColor(Slot.DAY)), Triple(Slot.NIGHT, data.night, lineColor(Slot.NIGHT)))

    Canvas(
        modifier
            .fillMaxWidth()
            // The axis text sits outside the plot's own height: half a line above and a line below with a gap.
            .height(plotHeight + with(density) { (textHeight * 1.5f).toDp() } + 6.dp)
            .focusRing(MaterialTheme.shapes.small)
            .onKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
                when (event.key) {
                    Key.DirectionLeft -> step(-1)
                    Key.DirectionRight -> step(1)
                    Key.MoveHome -> onSelect(dates.first())
                    Key.MoveEnd -> onSelect(dates.last())
                    Key.Escape -> if (selected == null) return@onKeyEvent false else onSelect(null)
                    else -> return@onKeyEvent false
                }
                true
            }
            .focusable()
            .semantics {
                contentDescription = data.summary
                customActions = listOf(
                    CustomAccessibilityAction("Next date") { step(1); true },
                    CustomAccessibilityAction("Previous date") { step(-1); true },
                )
            }
            .pointerInput(data) {
                detectTapGestures { at -> dateAt(at.x, size.width.toFloat()).let { select(if (it == picked) null else it) } }
            }
            // Only sideways drags, so a vertical one still scrolls the page.
            .pointerInput(data) {
                detectHorizontalDragGestures { change, _ ->
                    change.consume()
                    select(dateAt(change.position.x, size.width.toFloat()))
                }
            },
    ) {
        val top = textHeight / 2f
        val plotWidth = size.width - labelColumn
        val height = plotHeight.toPx()
        val low = ticks.firstOrNull() ?: 0
        val span = ((ticks.lastOrNull() ?: 1) - low).coerceAtLeast(1)
        fun y(value: Double) = top + height - ((value - low) / span).toFloat() * height

        ticks.forEachIndexed { i, tick ->
            val line = y(tick.toDouble())
            drawLine(grid, Offset(labelColumn, line), Offset(size.width, line), 1.dp.toPx())
            val text = tickTexts[i]
            drawText(text, topLeft = Offset(labelColumn - 8.dp.toPx() - text.size.width, line - text.size.height / 2f))
        }
        dateLabels(dateTexts.map { it.size.width.toFloat() }, { x(it, plotWidth) }, plotWidth, 16.dp.toPx()).forEach {
            drawText(dateTexts[it.index], topLeft = Offset(labelColumn + it.left, top + height + 6.dp.toPx()))
        }

        val pickedIndex = dates.indexOf(selected)
        if (pickedIndex >= 0) {
            val at = labelColumn + x(pickedIndex, plotWidth)
            val dashes = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 3.dp.toPx()))
            drawLine(onSurface, Offset(at, top), Offset(at, top + height), 1.dp.toPx(), pathEffect = dashes)
        }

        val stroke = when {
            dates.size <= 45 -> 2.5.dp
            dates.size <= 120 -> 2.dp
            else -> 1.5.dp
        }
        lines.forEach { (slot, values, color) ->
            fun point(i: Int) = Offset(labelColumn + x(i, plotWidth), y(values[i]!!))
            // One path for each run of values, so a gap is never joined and the dashes restart after it.
            var path: Path? = null
            fun finish() {
                path?.let { drawPath(it, color, style = Stroke(stroke.toPx(), join = StrokeJoin.Round, pathEffect = dash(slot))) }
                path = null
            }
            values.indices.forEach { i ->
                if (values[i] == null) return@forEach finish()
                val at = point(i)
                path?.lineTo(at.x, at.y) ?: run { path = Path().apply { moveTo(at.x, at.y) } }
            }
            finish()
            values.indices.filter { values[it] != null }.forEach { i ->
                val alone = values.getOrNull(i - 1) == null && values.getOrNull(i + 1) == null
                if (i == pickedIndex) marker(slot, color, point(i), 12.dp, onSurface)
                else if (dates.size <= 45 || alone) marker(slot, color, point(i), 6.dp)
            }
        }
    }
}
