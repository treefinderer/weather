package io.github.treefinderer.weather.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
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
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import io.github.treefinderer.weather.calc.Chart
import io.github.treefinderer.weather.calc.Mark
import io.github.treefinderer.weather.calc.Moment
import io.github.treefinderer.weather.calc.Plot
import io.github.treefinderer.weather.calc.Series
import io.github.treefinderer.weather.calc.SeriesStyle
import io.github.treefinderer.weather.calc.WEEK_OF
import io.github.treefinderer.weather.calc.dateLabels
import io.github.treefinderer.weather.calc.endsFit
import io.github.treefinderer.weather.model.Slot
import java.time.LocalDate
import kotlin.math.ceil
import kotlin.math.roundToInt

private enum class Marker { CIRCLE, SQUARE, TRIANGLE, DIAMOND }

/** A series' colour, dash and marker. Each pair differs without colour too. */
private class Look(
    val color: Color,
    val dash: List<Dp> = emptyList(),
    val marker: Marker? = Marker.CIRCLE,
    val width: Dp = 2.5.dp,
    val hollow: Boolean = false,
    val fill: Boolean = false,
    val bar: Boolean = false,
)

private val DASHED = listOf(6.dp, 4.dp)

/** [compared] is the second city's line or bars. Its line is dotted, with triangles where the main one has markers. */
@Composable
private fun look(style: SeriesStyle, compared: Boolean): Look {
    val colors = WxTheme.colors
    if (compared) {
        val bar = style == SeriesStyle.PRECIPITATION || style == SeriesStyle.SNOW
        return Look(colors.chartCompare, listOf(2.dp, 3.dp), if (style == SeriesStyle.DAYLIGHT) null else Marker.TRIANGLE, bar = bar)
    }
    return when (style) {
        SeriesStyle.DAY -> Look(colors.chartDay)
        SeriesStyle.NIGHT -> Look(colors.chartNight, DASHED, Marker.SQUARE)
        SeriesStyle.SEA_DAY -> Look(colors.chartDay, width = 2.dp, hollow = true)
        SeriesStyle.SEA_NIGHT -> Look(colors.chartNight, DASHED, Marker.SQUARE, 2.dp, hollow = true)
        SeriesStyle.DAYLIGHT -> Look(colors.chartDaylight, marker = null)
        SeriesStyle.SUNSHINE -> Look(colors.chartSunshine, width = 2.dp, fill = true)
        SeriesStyle.UV -> Look(colors.chartDay)
        SeriesStyle.ALDER -> Look(colors.chartNight, listOf(3.dp, 3.dp), Marker.SQUARE)
        SeriesStyle.BIRCH -> Look(colors.birch, listOf(8.dp, 4.dp), Marker.TRIANGLE)
        SeriesStyle.GRASS -> Look(colors.ok, listOf(10.dp, 3.dp, 3.dp, 3.dp), Marker.DIAMOND)
        SeriesStyle.PRECIPITATION -> Look(colors.chartNight, bar = true)
        SeriesStyle.SNOW -> Look(MaterialTheme.colorScheme.onSurface, bar = true)
    }
}

private fun DrawScope.dash(look: Look) =
    if (look.dash.isEmpty()) null else PathEffect.dashPathEffect(look.dash.map { it.toPx() }.toFloatArray())

/** [ring] is an edge in another colour, [edge] wide. A hollow marker is filled with [surface]. */
private fun DrawScope.marker(shape: Marker, color: Color, at: Offset, across: Dp, ring: Color? = null, surface: Color? = null, edge: Dp = 2.dp) {
    val half = across.toPx() / 2
    val path = Path().apply {
        val box = Rect(at.x - half, at.y - half, at.x + half, at.y + half)
        when (shape) {
            Marker.CIRCLE -> addOval(box)
            Marker.SQUARE -> addRect(box)
            Marker.TRIANGLE -> {
                moveTo(at.x, box.top)
                lineTo(box.right, box.bottom)
                lineTo(box.left, box.bottom)
                close()
            }
            Marker.DIAMOND -> {
                moveTo(at.x, box.top)
                lineTo(box.right, at.y)
                lineTo(at.x, box.bottom)
                lineTo(box.left, at.y)
                close()
            }
        }
    }
    drawPath(path, if (surface != null && ring == null) surface else color)
    val edgeColor = ring ?: if (surface != null) color else return
    drawPath(path, edgeColor, style = Stroke(edge.toPx(), join = StrokeJoin.Round))
}

/** A sample of a series, with its marker in the legend and without it on a tile. */
@Composable
fun SeriesSample(style: SeriesStyle, compared: Boolean = false, width: Dp = 26.dp, withMarker: Boolean = true) {
    val look = look(style, compared)
    val surface = MaterialTheme.colorScheme.surface
    Canvas(Modifier.size(if (look.bar) 12.dp else width, 10.dp)) {
        if (look.bar) return@Canvas drawRect(look.color)
        drawLine(look.color, Offset(0f, center.y), Offset(size.width, center.y), look.width.toPx(), pathEffect = dash(look))
        if (withMarker && look.marker != null) marker(look.marker, look.color, center, 6.dp, surface = if (look.hollow) surface else null)
    }
}

private val Mark.shape: Marker get() = if (highest) Marker.TRIANGLE else Marker.DIAMOND

/** A large gap has a colour of its own. The other marks have their line's. */
@Composable
private fun markColor(mark: Mark): Color = if (mark.value != null) WxTheme.colors.chartGap else WxTheme.colors.chartDaylight

@Composable
fun MarkSample(mark: Mark) {
    val color = markColor(mark)
    Canvas(Modifier.size(12.dp)) { marker(mark.shape, color, center, 12.dp) }
}

/** The mark of a day with a large gap, on its button. */
@Composable
fun GapSample() {
    val color = WxTheme.colors.chartGap
    Canvas(Modifier.size(12.dp)) { marker(Marker.DIAMOND, color, center, 12.dp) }
}

/** Measures a text only when it is asked for: a year has 365 dates and names 7. */
private class Texts(private val texts: List<String>, private val measure: (String) -> TextLayoutResult) : AbstractList<TextLayoutResult>() {
    private val done = arrayOfNulls<TextLayoutResult>(texts.size)
    override val size get() = texts.size
    override fun get(index: Int) = done[index] ?: measure(texts[index]).also { done[index] = it }
}

private class Widths(private val texts: List<TextLayoutResult>) : AbstractList<Float>() {
    override val size get() = texts.size
    override fun get(index: Int) = texts[index].size.width.toFloat()
}

private val PLOT_GAP = 12.dp

/** Between two dates on the axis. */
private val LABEL_GAP = 16.dp

/** The height of each plot, by how many the chart has. */
@Composable
fun plotHeight(chart: Chart, single: Dp = 180.dp): Dp {
    val short = LocalWindowInfo.current.containerDpSize.height < 480.dp
    val height = when (chart.plots.size) {
        1 -> single
        2 -> 140.dp
        else -> 110.dp
    }
    return if (short) height - 40.dp else height
}

/**
 * For a chart where one point is picked, by day or by night, instead of a date. It always has one, [step], and [steps] are
 * all that can be picked, oldest first. One without a value on the chart can only be reached step by step.
 */
class PointPick(val step: Moment, val steps: List<Moment>, val onPick: (Moment) -> Unit)

/** The slot that the main city's own temperatures are for. Null for every other line. */
internal val Series.slot: Slot?
    get() = when (style) {
        SeriesStyle.DAY -> Slot.DAY
        SeriesStyle.NIGHT -> Slot.NIGHT
        else -> null
    }.takeIf { !compared }

/**
 * One to four plots that share their dates and one guide line. One stop for a screen reader and the keyboard; the drawn
 * text is silent. [onSelect] gets the picked date, or null to clear it. It is drawn only when it is within a screen's
 * height of the visible part of the page; until then it is an empty box of the same height. With [points], those are
 * picked instead of dates.
 */
@Composable
fun WeatherChart(chart: Chart, selected: LocalDate?, onSelect: (LocalDate?) -> Unit, plotHeight: Dp, modifier: Modifier = Modifier, points: PointPick? = null) {
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val dates = chart.dates
        val density = LocalDensity.current
        val measurer = rememberTextMeasurer(cacheSize = 32)
        val axisStyle = MaterialTheme.typography.labelSmall.copy(color = WxTheme.colors.chartText)
        val labelStyle = MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.Medium)
        val width = constraints.maxWidth
        val layout = remember(chart, width, density, axisStyle, labelStyle, plotHeight) {
            ChartLayout(chart, width, with(density) { plotHeight.toPx() }, density.density, measurer, axisStyle, labelStyle)
        }

        /** The next or previous date from the picked one, or the newest date when none is picked. */
        fun step(by: Int) {
            if (points != null) return points.onPick(points.steps[(points.steps.indexOf(points.step) + by).coerceIn(points.steps.indices)])
            val index = dates.indexOf(selected)
            onSelect(if (index < 0) dates.last() else dates[(index + by).coerceIn(dates.indices)])
        }

        val picked by rememberUpdatedState(selected)
        val select by rememberUpdatedState(onSelect)
        val pick by rememberUpdatedState(points)
        /** What a finger at this place picks. [again] clears a date that is picked already. */
        fun touch(at: Offset, layout: ChartLayout, again: Boolean) {
            pick?.let { points -> return layout.pointAt(at, points.steps)?.let(points.onPick) ?: Unit }
            val date = layout.dateAt(at.x)
            select(if (again && date == picked) null else date)
        }
        var near by remember { mutableStateOf(false) }

        Box(
            Modifier
                .fillMaxWidth()
                .height(with(density) { layout.height.toDp() })
                .nearScreen { near = it }
                .focusRing(MaterialTheme.shapes.small)
                .onKeyEvent { event ->
                    if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
                    when (event.key) {
                        Key.DirectionLeft -> step(-1)
                        Key.DirectionRight -> step(1)
                        Key.MoveHome -> if (points != null) points.onPick(points.steps.first()) else onSelect(dates.first())
                        Key.MoveEnd -> if (points != null) points.onPick(points.steps.last()) else onSelect(dates.last())
                        Key.Escape -> if (selected == null || points != null) return@onKeyEvent false else onSelect(null)
                        else -> return@onKeyEvent false
                    }
                    true
                }
                .focusable()
                .semantics {
                    contentDescription = chart.summary
                    customActions = listOf(
                        CustomAccessibilityAction(if (points != null) "Newer" else "Next date") { step(1); true },
                        CustomAccessibilityAction(if (points != null) "Older" else "Previous date") { step(-1); true },
                    )
                }
                .pointerInput(layout) {
                    detectTapGestures { at -> touch(at, layout, again = true) }
                }
                // Only sideways drags, so a vertical one still scrolls the page.
                .pointerInput(layout) {
                    detectHorizontalDragGestures { change, _ ->
                        change.consume()
                        touch(change.position, layout, again = false)
                    }
                },
        ) {
            if (near) Drawing(layout, dates.indexOf(points?.step?.date ?: selected), points?.step?.slot)
        }
    }
}

/** Where everything goes, in pixels. */
private class ChartLayout(
    val chart: Chart,
    width: Int,
    val plotHeight: Float,
    density: Float,
    measurer: TextMeasurer,
    axisStyle: TextStyle,
    labelStyle: TextStyle,
) {
    /** One plot: its label's top, and the top of its own area. */
    class Place(val plot: Plot, val label: TextLayoutResult?, val labelTop: Float, val top: Float, val ticks: List<TextLayoutResult>)

    val dates = chart.dates
    val textHeight = measurer.measure("Dec 28", axisStyle).size.height
    val places: List<Place>
    val height: Float

    init {
        var y = 0f
        places = chart.plots.mapIndexed { i, plot ->
            if (i > 0) y += PLOT_GAP.value * density + textHeight / 2f
            val label = plot.label?.let { measurer.measure(it, labelStyle, constraints = Constraints(maxWidth = width.coerceAtLeast(1))) }
            val labelTop = y
            if (label != null) y += label.size.height + 4 * density
            // Axis text sits outside the plot's own height: half a line above it.
            val top = y + textHeight / 2f
            y = top + plotHeight
            Place(plot, label, labelTop, top, plot.axis.map { measurer.measure(it.text, axisStyle) })
        }
        height = y + 6 * density + textHeight
    }

    /** The width of the axis labels, shared so the plots line up. */
    val left = (places.maxOf { place -> place.ticks.maxOfOrNull { it.size.width } ?: 0 }) + 8 * density
    val plotWidth = width - left
    val dateTexts = dates.indices.map(chart::label).let { labels ->
        fun texts(of: List<String>) = Texts(of) { measurer.measure(it, axisStyle) }
        texts(labels).takeIf { endsFit(Widths(it), plotWidth, LABEL_GAP.value * density) } ?: texts(labels.map { it.removePrefix(WEEK_OF) })
    }

    /** Room for a picked marker at either end. Bars have their own space instead. */
    private val inset = 7 * density
    val daySpace = plotWidth / dates.size
    private val step = if (dates.size == 1) plotWidth else (plotWidth - 2 * inset) / (dates.size - 1)

    /** A date's place, from the plot's left edge. */
    fun x(index: Int): Float = when {
        chart.bars || dates.size == 1 -> (index + 0.5f) * daySpace
        else -> inset + index * step
    }

    fun dateAt(position: Float): LocalDate {
        val index = if (chart.bars) ((position - left) / daySpace - 0.5f).roundToInt() else ((position - left - inset) / step).roundToInt()
        return dates[index.coerceIn(dates.indices)]
    }

    /**
     * The one of [steps] whose point is nearest to [at], in any direction, in the plot that was touched. Halfway through
     * the space between two plots the next one begins, so its label is part of it.
     */
    fun pointAt(at: Offset, steps: List<Moment>): Moment? = places.filter { place -> place.plot.series.any { it.slot != null } }.let { own ->
        val place = own.withIndex().lastOrNull { (i, place) -> i > 0 && at.y >= (own[i - 1].top + plotHeight + place.labelTop) / 2 }?.value ?: own.firstOrNull() ?: return null
        place.plot.series.filter { it.slot != null }.flatMap { series ->
            series.values.mapIndexedNotNull { i, value ->
                value?.let { Moment(dates[i], series.slot!!) to (Offset(left + x(i), y(this, place, it)) - at).getDistanceSquared() }
            }
        }.filter { it.first in steps }.minByOrNull { it.second }?.first
    }
}

/** [picked] is a date's number. With a [slot], only that line's marker is ringed. */
@Composable
private fun Drawing(layout: ChartLayout, picked: Int, slot: Slot?) {
    val chart = layout.chart
    val looks = chart.series.associateWith { look(it.style, it.compared) }
    val markColors = chart.marks.map { markColor(it) }
    val onSurface = MaterialTheme.colorScheme.onSurface
    val surface = MaterialTheme.colorScheme.surface
    val grid = WxTheme.colors.chartGrid
    val zero = if (chart.zeroLine) WxTheme.colors.chartText else null
    Canvas(Modifier.fillMaxSize()) {
        layout.places.forEach { place ->
            place.label?.let { drawText(it, topLeft = Offset(0f, place.labelTop)) }
            gridlines(layout, place, grid, zero)
        }
        dateLabels(Widths(layout.dateTexts), layout::x, layout.plotWidth, LABEL_GAP.toPx()).forEach {
            drawText(layout.dateTexts[it.index], topLeft = Offset(layout.left + it.left, layout.height - layout.textHeight))
        }
        fun guide() {
            if (picked < 0) return
            val at = layout.left + layout.x(picked)
            val dashes = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 3.dp.toPx()))
            drawLine(onSurface, Offset(at, layout.places.first().top), Offset(at, layout.places.last().top + layout.plotHeight), 1.dp.toPx(), pathEffect = dashes)
        }
        if (!chart.bars) guide()
        layout.places.forEach { place ->
            // The first series is drawn last, on top.
            place.plot.series.asReversed().forEach { series ->
                val look = looks.getValue(series)
                if (look.bar) bars(layout, place, series, look) else line(layout, place, series, look, if (slot == null || series.slot == slot) picked else -1, onSurface, surface)
            }
        }
        val points = chart.marks.map { mark ->
            val place = layout.places.first()
            Offset(layout.left + layout.x(mark.index), y(layout, place, mark.value ?: place.plot.series.first().values[mark.index]!!))
        }
        chart.marks.forEachIndexed { i, mark ->
            // Neighbours that would cover each other are smaller, but larger than the line's own markers.
            val nearest = points.filterIndexed { j, _ -> j != i }.minOfOrNull { (it - points[i]).getDistance() } ?: Float.MAX_VALUE
            val room = nearest.toDp().coerceIn(8.dp, 12.dp)
            marker(mark.shape, markColors[i], points[i], room, if (mark.index == picked) onSurface else surface, edge = if (room < 12.dp) 1.dp else 2.dp)
        }
        // Over the bars, which would hide it.
        if (chart.bars) guide()
    }
}

private fun y(layout: ChartLayout, place: ChartLayout.Place, value: Double): Float {
    val low = place.plot.axis.firstOrNull()?.value ?: 0.0
    val high = place.plot.axis.lastOrNull()?.value ?: 1.0
    return place.top + layout.plotHeight - ((value - low) / (high - low)).toFloat() * layout.plotHeight
}

private fun DrawScope.gridlines(layout: ChartLayout, place: ChartLayout.Place, color: Color, zero: Color?) {
    val ticks = place.plot.axis
    if (ticks.isEmpty()) return
    // With large text, only as many labels as fit under each other, from the bottom.
    val every = if (ticks.size < 2) 1 else ceil(layout.textHeight / (layout.plotHeight / (ticks.size - 1))).toInt().coerceAtLeast(1)
    ticks.forEachIndexed { i, tick ->
        val line = y(layout, place, tick.value)
        val strong = zero != null && tick.value == 0.0
        drawLine(if (strong) zero else color, Offset(layout.left, line), Offset(size.width, line), (if (strong) 1.5.dp else 1.dp).toPx())
        val text = place.ticks[i]
        if (i % every == 0) drawText(text, topLeft = Offset(layout.left - 8.dp.toPx() - text.size.width, line - text.size.height / 2f))
    }
}

private fun DrawScope.line(layout: ChartLayout, place: ChartLayout.Place, series: Series, look: Look, picked: Int, onSurface: Color, surface: Color) {
    val dates = layout.dates.size
    val values = series.values
    val stroke = min(
        look.width,
        when {
            dates <= 45 -> 2.5.dp
            dates <= 120 -> 2.dp
            else -> 1.5.dp
        },
    )
    val floor = place.top + layout.plotHeight
    fun point(i: Int) = Offset(layout.left + layout.x(i), y(layout, place, values[i]!!))
    fun alone(i: Int) = values.getOrNull(i - 1) == null && values.getOrNull(i + 1) == null

    // One path for each run of values, so a gap is never joined and the dashes restart after it.
    var run = mutableListOf<Offset>()
    fun finish() {
        if (run.size > 1) {
            val path = Path().apply { run.forEachIndexed { i, at -> if (i == 0) moveTo(at.x, at.y) else lineTo(at.x, at.y) } }
            if (look.fill) {
                val area = Path().apply {
                    addPath(path)
                    lineTo(run.last().x, floor)
                    lineTo(run.first().x, floor)
                    close()
                }
                drawPath(area, look.color.copy(alpha = 0.16f))
            }
            drawPath(path, look.color, style = Stroke(stroke.toPx(), join = StrokeJoin.Round, pathEffect = dash(look)))
        }
        run = mutableListOf()
    }
    values.indices.forEach { i -> if (values[i] == null) finish() else run += point(i) }
    finish()

    val sparse = layout.chart.isSparse
    values.indices.filter { values[it] != null }.forEach { i ->
        val at = point(i)
        // A stem ties a point with no line to its date.
        if (sparse && alone(i)) drawLine(look.color, at, Offset(at.x, floor), 1.dp.toPx())
        val fill = if (look.hollow) surface else null
        val shape = look.marker ?: Marker.CIRCLE
        when {
            i == picked -> marker(shape, look.color, at, 12.dp, onSurface)
            sparse -> marker(shape, look.color, at, 8.dp, surface = fill)
            alone(i) || look.marker != null && (dates <= 45 || layout.chart.alwaysMarkers) -> marker(shape, look.color, at, 6.dp, surface = fill)
        }
    }
}

private fun DrawScope.bars(layout: ChartLayout, place: ChartLayout.Place, series: Series, look: Look) {
    val width = (layout.daySpace * 0.75f).coerceAtMost(28.dp.toPx()).coerceAtLeast(1.5.dp.toPx())
    val corner = if (layout.dates.size <= 31) CornerRadius(2.dp.toPx()) else CornerRadius.Zero
    val floor = place.top + layout.plotHeight
    series.values.forEachIndexed { i, value ->
        if (value == null) return@forEachIndexed
        // A recorded 0 still shows, so it differs from a missing day.
        val top = minOf(y(layout, place, value), floor - 2.dp.toPx())
        val middle = layout.left + layout.x(i)
        val bar = Path().apply { addRoundRect(RoundRect(Rect(Offset(middle - width / 2, top), Size(width, floor - top)), corner, corner)) }
        drawPath(bar, look.color)
    }
}
