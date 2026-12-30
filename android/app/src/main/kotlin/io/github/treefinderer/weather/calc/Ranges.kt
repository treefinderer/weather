package io.github.treefinderer.weather.calc

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import java.util.Locale

/** The most dates a custom range can have. */
const val MAX_RANGE_DAYS = 366

/** How many dates the range has. */
val DateRange.days: Long get() = ChronoUnit.DAYS.between(from, to) + 1

/** Every date of the range, oldest first. */
val DateRange.dates: List<LocalDate> get() = generateSequence(from) { it.plusDays(1) }.takeWhile { it <= to }.toList()

/** How many of the range's days are finished where it is [today]. Only those can have a daily total. */
fun DateRange.finishedDays(today: LocalDate): Long =
    (ChronoUnit.DAYS.between(from, minOf(to, today.minusDays(1))) + 1).coerceAtLeast(0)

sealed interface RangeCheck {
    data class Valid(val range: DateRange) : RangeCheck
    data class Problem(val message: String) : RangeCheck
}

/** Checks a custom range as the website's form does, naming the first problem. [today] is the city's date. */
fun checkRange(from: LocalDate?, to: LocalDate?, today: LocalDate): RangeCheck = when {
    from == null || to == null -> RangeCheck.Problem("Choose both a start and an end date.")
    from > to -> RangeCheck.Problem("The start date must be on or before the end date.")
    to > today -> RangeCheck.Problem("The end date can't be after today in this city (${Format.day(today)}).")
    DateRange(from, to).days > MAX_RANGE_DAYS -> RangeCheck.Problem("Choose a range of at most $MAX_RANGE_DAYS days.")
    else -> RangeCheck.Valid(DateRange(from, to))
}

/** Before a week's first date. The axis leaves it out where it doesn't fit. */
const val WEEK_OF = "Week of "

private val monthFormat = DateTimeFormatter.ofPattern("MMM yyyy", Locale.US)

/** One week or month of an averages chart. [start] can be before the period, whose own dates are [dates]. */
internal class Bucket(val start: LocalDate, val label: String, val dates: List<LocalDate>)

/** The averages of a period: weeks from Monday up to 120 days, and calendar months beyond. */
internal class Buckets(range: DateRange) {
    val weekly = range.days <= 120
    val list: List<Bucket> = range.dates
        .groupBy { if (weekly) it.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)) else it.withDayOfMonth(1) }
        .map { (start, dates) -> Bucket(start, if (weekly) "$WEEK_OF${Format.day(start)}" else monthFormat.format(start), dates) }

    companion object {
        /** Shorter periods have no averages. */
        fun of(range: DateRange): Buckets? = if (range.days > 31) Buckets(range) else null
    }
}
