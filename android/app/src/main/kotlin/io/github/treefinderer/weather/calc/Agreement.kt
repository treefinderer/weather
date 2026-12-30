package io.github.treefinderer.weather.calc

import io.github.treefinderer.weather.model.Provider
import io.github.treefinderer.weather.model.Reading
import io.github.treefinderer.weather.model.Slot
import io.github.treefinderer.weather.model.TemperatureUnit
import java.time.LocalDate

/** Open-Meteo minus MET Norway in °C, where both have a temperature. */
data class SourceGap(val date: LocalDate, val slot: Slot, val celsius: Double) {
    /** Its size in hundredths, which drops the noise of subtracting decimals. */
    internal val size: Long get() = Math.round(Math.abs(celsius) * 100)

    /** Over 3°C, whatever the unit. */
    val isLarge: Boolean get() = size > 300
}

/** Every pair, newest first and Day before Night on a date, as `sourceGaps` in the website's history.js. */
fun sourceGaps(readings: List<Reading>): List<SourceGap> {
    val byKey = readings.filter { it.temperatureC != null }.associateBy { Triple(it.date, it.slot, it.provider) }
    return byKey.keys.map { it.first }.distinct().sortedDescending().flatMap { date ->
        Slot.entries.mapNotNull { slot ->
            fun of(provider: Provider) = byKey[Triple(date, slot, provider)]?.temperatureC
            val a = of(Provider.OPEN_METEO)
            val b = of(Provider.MET_NORWAY)
            if (a == null || b == null) null else SourceGap(date, slot, a - b)
        }
    }
}

/** A day over the limit, as its button says it: "Oct 24 · 3.6°C". */
data class LargeGapDay(val date: LocalDate, val text: String)

/**
 * Source agreement: its [section], and the buttons under the chart. [heading] is "Days over 3°C", null when there is no
 * pair at all, and [noDays] what to say when [days] is empty. [paired] is the website's "Over 52 paired readings".
 */
data class SourceAgreement(
    val section: Section,
    val paired: String? = null,
    val heading: String? = null,
    val days: List<LargeGapDay> = emptyList(),
    val noDays: String? = null,
) {
    /** The days to show at first, newest first. */
    val newest: List<LargeGapDay> get() = days.take(FIRST_DAYS)

    /** "Show all 14", or null when all of them already show. */
    val showAll: String? get() = if (days.size > FIRST_DAYS) "Show all ${days.size}" else null

    companion object {
        private const val FIRST_DAYS = 10
    }
}

/** Matches `agreeStats`, `renderAgree` and `agreeChart` in the website's history.js. The source choice changes nothing. */
internal fun sourceAgreement(input: HistoryInput, newestFirst: List<LocalDate>): SourceAgreement {
    val unit = input.unit
    val fahrenheit = unit == TemperatureUnit.F
    val notes = listOf("Open-Meteo minus MET Norway, for every reading both recorded. Ignores the Source choice.")
    val gaps = sourceGaps(input.rows.readings)
    if (gaps.isEmpty()) {
        val message = "No reading in this period has both Open-Meteo and MET Norway."
        return SourceAgreement(Section(SectionId.AGREEMENT, key = NONE, captions = listOf(message), notes = notes, message = message))
    }

    // Tenths in the user's unit, halves away from zero. Hundredths first, to drop the noise of the subtraction.
    fun tenths(celsius: Double): Long {
        val value = if (fahrenheit) celsius * 9 / 5 else celsius
        val size = Math.round(Math.round(Math.abs(value) * 100) / 10.0)
        return if (value < 0) -size else size
    }
    fun size(celsius: Double) = "${Format.tenths(Math.abs(tenths(celsius)))}°${unit.name}"

    val average = size(gaps.fold(0.0) { sum, gap -> sum + Math.abs(gap.celsius) } / gaps.size)
    val signed = gaps.fold(0.0) { sum, gap -> sum + gap.celsius } / gaps.size
    // The first of equal ones: the newest, and Day on the same date.
    val largest = gaps.maxBy { it.size }
    val large = gaps.groupBy { it.date }.values.map { day -> day.maxBy { it.size } }.filter { it.isLarge }
    val warmer = tenths(signed).let { if (it == 0L) null else if (it > 0) Provider.OPEN_METEO.label else Provider.MET_NORWAY.label }
    val limit = if (fahrenheit) "5.4°F" else "3°C"
    val over = if (large.isEmpty()) "No day over $limit" else "${large.size} ${if (large.size == 1) "day" else "days"} over $limit"
    val paired = if (gaps.size == 1) "1 paired reading" else "${gaps.size} paired readings"

    val dates = newestFirst.reversed()
    val byKey = gaps.associateBy { it.date to it.slot }
    fun series(slot: Slot, style: SeriesStyle): Series {
        val line = dates.map { date -> byKey[date to slot]?.let { tenths(it.celsius) } }
        return Series(
            slot.label, style, line.map { it?.div(10.0) },
            line.map {
                when {
                    it == null -> NONE
                    it == 0L -> "Same"
                    else -> "${(if (it > 0) Provider.OPEN_METEO else Provider.MET_NORWAY).label} ${Format.tenths(Math.abs(it))}°${unit.name} warmer"
                }
            },
        )
    }
    val lines = listOf(series(Slot.DAY, SeriesStyle.DAY), series(Slot.NIGHT, SeriesStyle.NIGHT))
    val edge = if (fahrenheit) 4.0 else 2.0
    // The website writes this axis with a real minus sign.
    val axis = temperatureTicks(lines.flatMap { it.values }.filterNotNull() + listOf(-edge, edge)).map {
        Tick(it.toDouble(), "${if (it > 0) "+" else if (it < 0) "−" else ""}${Math.abs(it)}°")
    }
    val index = dates.withIndex().associate { (i, date) -> date to i }
    val section = Section(
        SectionId.AGREEMENT,
        key = average,
        captions = listOf("Average gap · $over"),
        notes = notes,
        facts = listOf(
            Fact("Largest gap", size(largest.celsius), "${Format.day(largest.date)}, ${if (largest.slot == Slot.DAY) "Day" else "Night"}"),
            Fact("Warmer source", warmer ?: "Neither", if (warmer == null) "They balanced out on average" else "by ${size(signed)} on average"),
        ),
        chart = Chart(
            dates,
            listOf(Plot(lines, axis)),
            "Source agreement, ${Format.day(input.range.from)} to ${Format.day(input.range.to)}. $paired. Average gap $average, " +
                "largest ${size(largest.celsius)} on ${Format.day(largest.date)} at ${if (largest.slot == Slot.DAY) "noon" else "night"}. " +
                (if (warmer == null) "Neither source ran warmer on average." else "$warmer ran warmer.") + " $over.",
            marks = large.reversed().map { Mark("Over $limit", index.getValue(it.date), highest = false, value = tenths(it.celsius) / 10.0) },
            zeroLine = true,
        ),
    )
    return SourceAgreement(
        section,
        paired = if (gaps.size == 1) paired else "Over $paired",
        heading = "Days over $limit",
        days = large.map { LargeGapDay(it.date, "${Format.day(it.date)} · ${size(it.celsius)}") },
        noDays = if (large.isEmpty()) "No day over $limit in this period." else null,
    )
}
