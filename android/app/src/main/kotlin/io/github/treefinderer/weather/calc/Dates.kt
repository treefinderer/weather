package io.github.treefinderer.weather.calc

import io.github.treefinderer.weather.model.Period
import java.time.DateTimeException
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

/** An inclusive range of city-local dates. */
data class DateRange(val from: LocalDate, val to: LocalDate)

/** The current date in an IANA time zone; UTC's date for a missing or unknown zone. */
fun todayIn(timezone: String?, now: Instant): LocalDate {
    val zone = try {
        if (timezone.isNullOrEmpty()) ZoneOffset.UTC else ZoneId.of(timezone)
    } catch (_: DateTimeException) {
        ZoneOffset.UTC
    }
    return now.atZone(zone).toLocalDate()
}

/** The period's dates, ending today. */
fun Period.endingOn(today: LocalDate) = DateRange(today.minusDays(days - 1), today)
