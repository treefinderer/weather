package io.github.treefinderer.weather.calc

import io.github.treefinderer.weather.model.Part
import io.github.treefinderer.weather.model.Reading
import io.github.treefinderer.weather.model.Slot
import io.github.treefinderer.weather.model.TemperatureUnit
import java.time.LocalDate

/** What a day can be good for, in the website's order. [key] is how the choice is stored. */
enum class Activity(val key: String, val label: String, private val one: String, private val many: String) {
    RUN("run", "Run", "running day", "running days"),
    CYCLE("cycle", "Cycle", "cycling day", "cycling days"),
    LAUNDRY("laundry", "Washing line", "drying day", "drying days"),
    STARS("stars", "Starry night", "starry night", "starry nights");

    fun noun(count: Int) = if (count == 1) one else many
}

/** NO_READING means a value the activity needs is missing. */
enum class GoodDay { GOOD, NOT_GOOD, NO_READING }

/** One date of the strip. [label] is "Dec 14", with the year when the dates span two. */
data class DayMark(val date: LocalDate, val label: String, val mark: GoodDay)

/** One rule of "How we count": the activity's [name], then ": " and [text]. */
data class GoodDayRule(val name: String, val text: String)

/**
 * The Good days card for one activity. [sentence] is the website's, also when no day was good. [message] takes its place
 * when no date has the readings the activity needs, and then there is no strip.
 */
data class GoodDays(val activity: Activity, val days: List<DayMark>, val sentence: String?, val message: String?) {
    /** The good days, oldest first, as in the strip. */
    val good: List<DayMark> = days.filter { it.mark == GoodDay.GOOD }

    /** "12 of 28", for the closed row. */
    val key: String get() = if (message != null) NONE else "${good.size} of ${days.count { it.mark != GoodDay.NO_READING }}"

    /** "Good running days", for the closed row. */
    val caption: String get() = message ?: "Good ${activity.noun(0)}"

    /** The dates under the strip's ends. */
    val firstLabel: String? get() = days.firstOrNull()?.label
    val lastLabel: String? get() = days.lastOrNull()?.label

    /** The picked good day: [date] while it is good, or the newest. Null when there is none. */
    fun pick(date: LocalDate?): PickedDay? = good.indexOfFirst { it.date == date }.let { if (it < 0) at(good.lastIndex) else at(it) }

    /** The good day nearest to a place in [days], for a tap on the strip. The newer of two that are as near. */
    fun nearest(index: Int): PickedDay? {
        val near = days.indices.filter { days[it].mark == GoodDay.GOOD }.minWithOrNull(compareBy({ Math.abs(it - index) }, { -it })) ?: return null
        return pick(days[near].date)
    }

    fun previous(picked: PickedDay): PickedDay? = at(picked.position - 2)
    fun next(picked: PickedDay): PickedDay? = at(picked.position)

    private fun at(index: Int): PickedDay? = good.getOrNull(index)?.let {
        PickedDay(it.date, it.label, index + 1, good.size, activity)
    }
}

/** A good day and its [position], counted from the oldest. */
data class PickedDay(val date: LocalDate, val label: String, val position: Int, val count: Int, private val activity: Activity) {
    val hasPrevious: Boolean get() = position > 1
    val hasNext: Boolean get() = position < count

    /** "Dec 14 · 3 of 12". */
    val text: String get() = "$label · $position of $count"

    /** "Dec 14, good running day, 3 of 12". */
    val spoken: String get() = "$name, $position of $count"

    /** "Dec 14, good running day", the website's name for its square. */
    val name: String get() = "$label, good ${activity.noun(1)}"
}

private val wet = listOf("Drizzle", "Rain", "Sleet", "Snow", "Thunderstorm")

/** Dew point in °C (Magnus). A humidity below 1% counts as 1%. */
private fun dewPoint(celsius: Double, humidity: Double): Double {
    val a = 17.62
    val b = 243.12
    val g = Math.log(Math.max(humidity, 1.0) / 100) + a * celsius / (b + celsius)
    return b * g / (a - g)
}

/** The limits of `RULES` in the website's goodday.js, all in metric. */
internal fun goodDay(activity: Activity, group: Grouped, date: LocalDate): GoodDay {
    val slot = if (activity == Activity.STARS) Slot.NIGHT else Slot.DAY
    fun value(field: (Reading) -> Double?) = group.reading(date, slot, field)
    val code = group.code(date, slot)
    val condition = Conditions.label(code)
    val rain = value(Reading::precipitationMm) ?: return GoodDay.NO_READING
    fun mark(good: Boolean) = if (good) GoodDay.GOOD else GoodDay.NOT_GOOD
    if (activity == Activity.STARS) {
        return if (code == null) GoodDay.NO_READING else mark((condition == "Clear" || condition == "Mostly clear") && rain < 0.1)
    }

    val celsius = value(Reading::temperatureC) ?: return GoodDay.NO_READING
    val wind = (value(Reading::windSpeedMs) ?: return GoodDay.NO_READING) * 3.6
    val humidity = value(Reading::humidityPct)
    if (humidity == null && activity != Activity.CYCLE) return GoodDay.NO_READING
    val dry = rain < 0.1 && condition !in wet
    return mark(
        dry && when (activity) {
            Activity.RUN -> celsius in 5.0..20.0 && dewPoint(celsius, humidity!!) <= 15 && wind <= 25
            Activity.CYCLE -> celsius in 10.0..25.0 && wind <= 20
            else -> celsius >= 12 && humidity!! <= 65 && wind in 4.0..35.0 && condition != "Fog"
        },
    )
}

/** Matches `render` and `tally` in the website's goodday.js. A second city counts over the main city's dates. */
fun goodDays(input: HistoryInput, cityName: String, activity: Activity): GoodDays {
    val group = Grouped(input.rows, input.source)
    val dates = group.dates.reversed()
    val years = dates.isNotEmpty() && dates.first().year != dates.last().year
    val days = dates.map { DayMark(it, Format.day(it, years), goodDay(activity, group, it)) }
    fun count(marks: List<GoodDay>) = marks.count { it == GoodDay.GOOD } to marks.count { it != GoodDay.NO_READING }

    val (good, known) = count(days.map { it.mark })
    if (known == 0) {
        return GoodDays(activity, days, null, "Not enough readings to count ${activity.noun(0)} for this source in this period.")
    }
    val start = "$cityName gave you $good good ${activity.noun(good)} in this period"
    val comparison = input.comparison
    val other = (comparison?.rows as? Part.Ready)?.let { rows ->
        val second = Grouped(rows.value, input.source)
        count(dates.map { goodDay(activity, second, it) })
    }
    val sentence = when {
        other == null -> "$start, out of $known with readings."
        other.second == 0 -> "$start, out of $known with readings. ${comparison.name} has no readings for this."
        else -> "$start, ${comparison.name} ${other.first}. Out of $known and ${other.second} days with readings."
    }
    return GoodDays(activity, days, sentence, null)
}

/** "How we count", as `renderRules` in the website's goodday.js. */
fun goodDayRules(unit: TemperatureUnit): List<GoodDayRule> {
    val fahrenheit = unit == TemperatureUnit.F
    fun degrees(celsius: Int) = Format.whole(Format.inUnit(celsius.toDouble(), unit))
    fun wind(kmh: Int) = Format.whole(if (fahrenheit) kmh * 0.621371 else kmh.toDouble())
    val degree = "°${unit.name}"
    val speed = if (fahrenheit) "mph" else "km/h"
    val dry = "precipitation below 0.1 mm"
    val texts = mapOf(
        Activity.RUN to "${degrees(5)} to ${degrees(20)}$degree, dew point ${degrees(15)}$degree or lower, wind ${wind(25)} $speed or less, " +
            "$dry, and no drizzle, rain, sleet, snow or thunderstorm.",
        Activity.CYCLE to "${degrees(10)} to ${degrees(25)}$degree, wind ${wind(20)} $speed or less, $dry, " +
            "and no drizzle, rain, sleet, snow or thunderstorm.",
        Activity.LAUNDRY to "${degrees(12)}$degree or warmer, humidity 65% or lower, wind ${wind(4)} to ${wind(35)} $speed, $dry, " +
            "and no drizzle, rain, sleet, snow, thunderstorm or fog.",
        Activity.STARS to "a clear or mostly clear sky and $dry.",
    )
    return texts.map { (activity, text) -> GoodDayRule(activity.label, text) }
}
