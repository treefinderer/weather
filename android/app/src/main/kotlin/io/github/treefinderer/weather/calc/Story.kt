package io.github.treefinderer.weather.calc

import io.github.treefinderer.weather.model.Reading
import io.github.treefinderer.weather.model.Slot
import io.github.treefinderer.weather.model.SourceChoice
import io.github.treefinderer.weather.model.TemperatureUnit
import java.time.LocalDate
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale

enum class StoryFactKind { FROST, SWING, WIND, WARMEST }

/** A piece of a sentence. With a [date] and a [kind] it is a fact, which can show that day in the table. */
data class StoryPart(val text: String, val date: LocalDate? = null, val kind: StoryFactKind? = null)

/** [empty] means there are too few readings, and the only sentence says so. */
data class Story(val sentences: List<List<StoryPart>>, val empty: Boolean) {
    val text: String get() = sentences.joinToString(" ") { sentence -> sentence.joinToString("") { it.text } }
    val firstSentence: String get() = sentences.first().joinToString("") { it.text }

    /** In their order in the text. Two can have the same date. */
    val facts: List<StoryPart> get() = sentences.flatten().filter { it.kind != null }
}

/** The story of one week. [week] counts back from the newest, which is 0. */
data class StoryWeek(
    val week: Int,
    val from: LocalDate,
    val to: LocalDate,
    val story: Story,
    val hasPrevious: Boolean,
    val hasNext: Boolean,
    /** What to do for weeks before the oldest one, or null. */
    val hint: String?,
) {
    /** "Dec 23 – Dec 29". */
    val dates: String get() = "${Format.day(from)} – ${Format.day(to)}"
}

private const val FROST = 0.0
private const val SWING = 5.0
private const val WIND = 10.8
private const val CLOSE = 1.0
private const val MOSTLY = 2.0
private const val MIN_DAYS = 3
private const val LONG = 14
private const val YEAR = 365

private val snowy = listOf("Snow", "Sleet")
private val wet = listOf("Rain", "Drizzle", "Thunderstorm")
private val grey = listOf("Cloudy", "Fog")
private val clear = listOf("Clear", "Mostly clear")

/** To 1 decimal. The noise of adding decimals is dropped first, so a mean of 4.95 held as 4.949999 still rounds up. */
private fun r1(value: Double) = Math.round(Math.round(value * 1e6) / 1e5) / 10.0
private fun r2(value: Double) = Math.round(value * 100) / 100.0

private fun swingText(celsius: Double, unit: TemperatureUnit) =
    Format.whole(if (unit == TemperatureUnit.F) celsius * 9 / 5 else celsius) + "°" + unit.name

/** A gap rounded as Source agreement does: "3.0°C". */
private fun gapText(celsius: Double, unit: TemperatureUnit): String {
    val size = Math.abs(if (unit == TemperatureUnit.F) celsius * 9 / 5 else celsius)
    return Format.tenths(Math.round(Math.round(size * 100) / 10.0)) + "°" + unit.name
}

private fun weekday(date: LocalDate) = date.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.US)
private fun phrase(date: LocalDate, slot: Slot) = if (slot == Slot.DAY) "${weekday(date)} at noon" else "the night into ${weekday(date)}"
private fun String.capitalised() = replaceFirstChar { it.uppercaseChar() }

private fun temperatureWord(celsius: Double) = when {
    celsius < 0 -> "freezing"
    celsius < 5 -> "cold"
    celsius < 10 -> "cool"
    celsius < 18 -> "mild"
    celsius < 25 -> "warm"
    else -> "hot"
}

private fun skyWord(labels: List<String>): String? {
    fun count(of: List<String>) = labels.count { it in of }
    return when {
        labels.isEmpty() -> null
        count(snowy) >= 2 -> "snowy"
        count(wet) >= 0.3 * labels.size -> "wet"
        count(grey) >= 0.5 * labels.size -> "grey"
        count(clear) >= 0.5 * labels.size -> "clear"
        else -> "mixed"
    }
}

/**
 * The story of the week that ends on [weekEnd], as `weekStory` in the website's story.js. [readings] are the whole
 * period's, which starts on [from]: earlier weeks say whether something is the first or the biggest for a while.
 */
fun weekStory(
    readings: List<Reading>,
    source: SourceChoice,
    cityName: String,
    from: LocalDate,
    weekEnd: LocalDate,
    unit: TemperatureUnit,
): Story {
    class Temperature(val date: LocalDate, val slot: Slot, val celsius: Double)

    val group = Grouped(readings, source)
    fun temperature(date: LocalDate, slot: Slot) = group.reading(date, slot, Reading::temperatureC)
    fun recorded(date: LocalDate) = Slot.entries.any { temperature(date, it) != null }

    val start = weekEnd.minusDays(6)
    val week = DateRange(start, weekEnd).dates
    val days = week.count(::recorded)
    if (days < MIN_DAYS) {
        return Story(listOf(listOf(StoryPart("Not enough readings to tell this week's story yet ($days of 7 days recorded)."))), empty = true)
    }
    val slots = week.flatMap { date -> Slot.entries.map { date to it } }
    // Oldest first and Day before Night, so sums add in the website's order and a tie keeps the oldest.
    val shown = slots.mapNotNull { (date, slot) -> temperature(date, slot)?.let { Temperature(date, slot, it) } }
    val dates = readings.map { it.date }.distinct().filter { it >= from }.sorted()
    val before = dates.filter { it < start && recorded(it) }
    val long = before.size >= LONG
    val sentences = mutableListOf<List<StoryPart>>()

    val mean = shown.fold(0.0) { sum, it -> sum + r1(it.celsius) } / shown.size
    val sky = skyWord(slots.map { (date, slot) -> Conditions.label(group.code(date, slot)) }.filter { it != NONE })
    sentences += listOf(StoryPart("A ${if (sky == null) "" else "$sky, "}${temperatureWord(r1(mean))} week in $cityName."))

    // The first two that apply of frost, swing, wind and warmest.
    val highlights = mutableListOf<List<StoryPart>>()
    shown.firstOrNull { r1(it.celsius) < FROST }?.let { first ->
        val day = temperature(first.date, Slot.DAY)
        val night = temperature(first.date, Slot.NIGHT)
        val slot = if (night != null && (day == null || r1(night) <= r1(day))) Slot.NIGHT else Slot.DAY
        val coldest = Format.temperature(if (slot == Slot.NIGHT) night else day, unit)
        val lead = StoryPart(phrase(first.date, slot).capitalised(), first.date, StoryFactKind.FROST)
        val earlier = before.any { date -> Slot.entries.any { s -> temperature(date, s)?.let { r1(it) < FROST } == true } }
        if (!long) {
            highlights += listOf(lead, StoryPart(" dropped below freezing ($coldest)."))
        } else if (!earlier) {
            highlights += listOf(lead, StoryPart(" brought the first frost since ${Format.day(before.first())} ($coldest)."))
        }
    }

    // Compared as the difference of the rounded values, and shown as the rounded difference.
    fun swing(date: LocalDate): Pair<Double, Double>? {
        val day = temperature(date, Slot.DAY) ?: return null
        val night = temperature(date, Slot.NIGHT) ?: return null
        return r1(Math.abs(r1(day) - r1(night))) to r2(Math.abs(day - night))
    }
    week.mapNotNull { date -> swing(date)?.let { date to it } }.maxByOrNull { it.second.first }?.let { (date, swing) ->
        if (swing.first < SWING) return@let
        val earlier = dates.lastOrNull { it < date && (swing(it)?.first ?: -1.0) >= swing.first }
        val tail = when {
            earlier != null && ChronoUnit.DAYS.between(earlier, date) >= 14 -> "the biggest since ${Format.day(earlier)}"
            earlier == null && long -> "the biggest since ${Format.day(before.first())}"
            else -> "the week's biggest"
        }
        highlights += listOf(StoryPart("${weekday(date)}'s", date, StoryFactKind.SWING), StoryPart(" ${swingText(swing.second, unit)} swing was $tail."))
    }

    shown.mapNotNull { at -> group.reading(at.date, at.slot, Reading::windSpeedMs)?.let { at to it } }
        .filter { (_, wind) -> r1(wind) >= WIND }.maxByOrNull { (_, wind) -> r1(wind) }?.let { (at, wind) ->
            val lead = StoryPart(phrase(at.date, at.slot).capitalised(), at.date, StoryFactKind.WIND)
            highlights += listOf(lead, StoryPart(" was the windiest, at ${Format.wind(wind, unit)}."))
        }

    val warmest = shown.maxBy { r1(it.celsius) }
    highlights += listOf(
        StoryPart("The warmest reading was "),
        StoryPart(phrase(warmest.date, warmest.slot), warmest.date, StoryFactKind.WARMEST),
        StoryPart(" (${Format.temperature(warmest.celsius, unit)})."),
    )
    sentences += highlights.take(2)

    // Whatever the source choice.
    val gaps = sourceGaps(readings).filter { it.date in start..weekEnd }
    if (gaps.size >= 4) {
        val gap = gaps.fold(0.0) { sum, it -> sum + Math.abs(it.celsius) } / gaps.size
        sentences += listOf(
            StoryPart(
                when {
                    r2(gap) <= CLOSE -> "The two sources agreed closely."
                    r2(gap) <= MOSTLY -> "The two sources mostly agreed."
                    else -> "The two sources often disagreed, by ${gapText(gap, unit)} on average."
                },
            ),
        )
    }
    return Story(sentences, empty = false)
}

/**
 * The card of the week [week] weeks before the newest one, as `render` in the website's story.js. A week that is too far
 * back becomes the oldest. Null when the period has no temperature at all: then there is no story.
 */
fun storyWeek(input: HistoryInput, cityName: String, week: Int): StoryWeek? {
    val range = input.range
    // From any source, so another source choice stays on the same weeks.
    val newest = input.rows.readings.filter { it.temperatureC != null }.maxOfOrNull { it.date } ?: return null
    // The oldest week is the first that starts on or before the period's start.
    val oldest = ((ChronoUnit.DAYS.between(range.from, newest.minusDays(6)) + 6).coerceAtLeast(0) / 7).toInt()
    val shown = week.coerceIn(0, oldest)
    val end = newest.minusDays(7L * shown)
    val start = end.minusDays(6)
    val hasPrevious = start > range.from
    return StoryWeek(
        shown, start, end,
        weekStory(input.rows.readings, input.source, cityName, range.from, end, input.unit),
        hasPrevious = hasPrevious,
        hasNext = shown > 0,
        hint = if (!hasPrevious && range.days < YEAR) "Choose a longer period to read older weeks." else null,
    )
}
