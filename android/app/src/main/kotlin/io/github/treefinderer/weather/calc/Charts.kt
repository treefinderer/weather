package io.github.treefinderer.weather.calc

import java.time.LocalDate

/** How a line or a row of bars looks. The colours, dashes and markers belong to the screen. */
enum class SeriesStyle { DAY, NIGHT, SEA_DAY, SEA_NIGHT, DAYLIGHT, SUNSHINE, UV, ALDER, BIRCH, GRASS, PRECIPITATION, SNOW }

/**
 * One line or row of bars. [values] go with the chart's dates, in the user's unit, null where there is a gap. [texts] are
 * the values as the readout says them, and [bands] the air quality swatch beside each.
 * A null text leaves the whole line out of the readout. [compared] is a second city's, which looks different (design brief
 * 0029, section 5).
 */
data class Series(
    val name: String,
    val style: SeriesStyle,
    val values: List<Double?>,
    val texts: List<String?>,
    val bands: List<AqiBand?>? = null,
    val compared: Boolean = false,
)

/** One plot of a chart. [label] names what it measures where the axis needs it. */
data class Plot(val series: List<Series>, val axis: List<Tick>, val label: String? = null)

/**
 * A named day, such as the shortest. It stands on the first line. With a [value] it stands there instead, marks a large gap
 * between the sources, and only repeats what the readout says.
 */
data class Mark(val name: String, val index: Int, val highest: Boolean, val value: Double? = null)

/**
 * A chart of one or more plots that share their dates, oldest first. [summary] is the sentence a screen reader hears.
 * [bars] draws bars instead of lines. A second city adds its series to the same plots, or plots of its own.
 * [labels] name the points when they are weeks or months, and [alwaysMarkers] keeps every marker, however many points.
 * [zeroLine] draws the line at 0 stronger.
 */
data class Chart(
    val dates: List<LocalDate>,
    val plots: List<Plot>,
    val summary: String,
    val bars: Boolean = false,
    val marks: List<Mark> = emptyList(),
    val labels: List<String>? = null,
    val alwaysMarkers: Boolean = false,
    val zeroLine: Boolean = false,
) {
    /** What a point is called on the axis and in the readout. */
    fun label(index: Int): String = labels?.get(index) ?: Format.day(dates[index])

    val series: List<Series> get() = plots.flatMap { it.series }

    /** The dates with any value. */
    val recorded: List<LocalDate> by lazy { dates.filterIndexed { i, _ -> series.any { it.values[i] != null } } }

    /** So little is recorded that the points are drawn larger, and the newest day starts selected. */
    val isSparse: Boolean get() = recorded.size in 1..3
}
