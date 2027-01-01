package io.github.treefinderer.weather.calc

import io.github.treefinderer.weather.model.City
import io.github.treefinderer.weather.model.HistoryRows
import io.github.treefinderer.weather.model.Part
import io.github.treefinderer.weather.model.Picture
import io.github.treefinderer.weather.model.Provider
import io.github.treefinderer.weather.model.Reading
import io.github.treefinderer.weather.model.Slot
import io.github.treefinderer.weather.model.SourceChoice
import io.github.treefinderer.weather.model.TemperatureUnit
import java.text.Normalizer
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** The words of the website's postcard.js, and the ones the app adds. */
object PostcardText {
    const val MAKE = "Make a postcard"
    const val TITLE = "Postcard"
    const val FIELD = "Your line (optional)"
    const val SAVE = "Save image"
    const val SAVING = "Saving…"
    const val SHARE = "Share…"
    const val MAKING = "Making your postcard…"
    const val NOT_MADE = "Couldn't make the postcard."
    const val NO_PICTURE = "No satellite picture for this day, so the postcard has none."
    const val PICTURE_FAILED = "The satellite picture couldn't be added."
    const val SAVED = "Postcard saved."
    const val NOT_SAVED = "Couldn't save the postcard. Try again."
    const val NOT_SHARED = "Couldn't share. Use Save image instead."
    const val GONE = "This postcard is gone. Make it again from History."
    const val BACK = "Back to History"

    /** The most characters of the user's line, counted as the website counts them. */
    const val LINE_LENGTH = 80

    fun count(line: String) = "${line.length} / $LINE_LENGTH"
    fun spokenCount(line: String) = "${line.length} of $LINE_LENGTH characters"
}

/** The card's own colours: the website's `--postcard-*` tokens, in 0xAARRGGBB. */
enum class PostcardColors(val paper: Long, val ink: Long, val muted: Long) {
    LIGHT(0xFFFBF8F1, 0xFF1D1D1F, 0xFF6B6760),
    DARK(0xFF1E1D1B, 0xFFF5F2EB, 0xFFA8A49C),
}

/** One Day or Night row. [values] is the temperature, the sky and the wind, or null without a temperature. */
class PostcardRow(val label: String, val values: List<String>?)

/** Everything a card says. */
class PostcardWords(val place: String, val date: String, val rows: List<PostcardRow>, val line: String, val credits: List<String>) {
    val brand: String get() = "Weather Insights"

    /** From the top to the bottom, as `lines` in postcard.js. */
    val all: List<String>
        get() = listOf(place, date) + rows.map { "${it.label} · ${it.values?.joinToString(" · ") ?: NONE}" } + listOfNotNull(line.ifEmpty { null }, brand) + credits
}

/** One day of a city's History, fixed when the user asked for its postcard. */
class Postcard(
    private val place: String,
    private val name: String,
    private val date: LocalDate,
    private val source: SourceChoice,
    private val rows: List<PostcardRow>,
    /** The step's picture, or else the date's other one. */
    val picture: Picture?,
    /** Where the city is in it. */
    val spot: Spot?,
    /** The list of pictures couldn't be read, so nobody knows whether there is one. */
    val picturesUnknown: Boolean,
) {
    private val longDate: String get() = LONG_DATE.format(date)

    /** "Oslo, Wednesday, Dec 3, 2025". */
    val title: String get() = "$name, $longDate"

    /** "postcard-sao-paulo-2025-12-03.png". */
    val fileName: String
        get() {
            val plain = Normalizer.normalize(name, Normalizer.Form.NFD).replace(ACCENTS, "").lowercase(Locale.ROOT).replace(BETWEEN_WORDS, "-").trim('-')
            return "postcard-${plain.ifEmpty { "city" }}-$date.png"
        }

    /** [drawn] when the picture is on the card. */
    fun words(line: String, drawn: Boolean): PostcardWords {
        val weather = "Weather: " + (source.provider?.label ?: Provider.entries.joinToString(" and ") { it.label })
        return PostcardWords(place, longDate, rows, postcardLine(line), listOf(weather) + listOfNotNull(PictureText.CREDIT.takeIf { drawn }))
    }

    private companion object {
        val LONG_DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("EEEE, MMM d, yyyy", Locale.US)
        val ACCENTS = Regex("[\u0300-\u036f]")
        val BETWEEN_WORDS = Regex("[^\\p{L}\\p{N}]+")
    }
}

/** What the user typed, as it goes on the card: without line breaks and control characters, trimmed, and cut like `clean` in postcard.js. */
internal fun postcardLine(text: String): String {
    fun String.trimmed() = trim { it.isWhitespace() || it == '\uFEFF' }
    return text.replace(CONTROLS, " ").trimmed().take(PostcardText.LINE_LENGTH).let { if (it.lastOrNull()?.isHighSurrogate() == true) it.dropLast(1) else it }.trimmed()
}

private val CONTROLS = Regex("[\\u0000-\\u001f\\u007f-\\u009f\\u2028\\u2029]+")

/** The [step]'s day, as `Wx.historyPostcard` in the website's history.js. [name] is the city's short name. */
fun postcard(rows: HistoryRows, source: SourceChoice, unit: TemperatureUnit, step: Moment, city: City, name: String): Postcard {
    val group = Grouped(rows, source)
    val lines = Slot.entries.map { slot ->
        val temperature = group.reading(step.date, slot, Reading::temperatureC)
        PostcardRow(
            slot.label,
            if (temperature == null) null else listOf(
                Format.temperature(temperature, unit), Conditions.label(group.code(step.date, slot)),
                "Wind " + Format.wind(group.reading(step.date, slot, Reading::windSpeedMs), unit),
            ),
        )
    }
    val pictures = rows.weather.pictures
    val ofDate = (pictures as? Part.Ready)?.value?.rows.orEmpty().filter { it.date == step.date }
    val picture = ofDate.find { it.slot == step.slot } ?: ofDate.firstOrNull()
    return Postcard(city.place, name, step.date, source, lines, picture, picture?.spot(city), picturesUnknown = pictures !is Part.Ready)
}
