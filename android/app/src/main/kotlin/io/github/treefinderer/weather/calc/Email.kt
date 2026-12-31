package io.github.treefinderer.weather.calc

import io.github.treefinderer.weather.model.AlertRange
import io.github.treefinderer.weather.model.EmailSettings
import io.github.treefinderer.weather.model.FollowedCity
import io.github.treefinderer.weather.model.TemperatureUnit
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.TimeZone

/** The most range alerts an account can have. The database enforces it too. */
const val ALERT_LIMIT = 20

/** The website's messages for email settings and range alerts (`notifications.js`), and the ones the app adds. */
object EmailText {
    const val LOADING = "Loading notification settings…"
    const val LOAD_FAILED = "Couldn't load notification settings. Check your connection and try again."
    const val NOT_ALLOWED =
        "Email notifications aren't available for your account yet. While the app is in testing, emails can only go to approved addresses."
    const val NO_CITIES = "Add a city first to choose digest cities and alerts."
    const val SAVED = "Saved."
    const val SAVE_FAILED = "Couldn't save. Check your connection and try again."
    const val CHOOSE_CITY = "Choose at least one city for your digests."
    const val NUMBER = "Enter a number."
    const val ORDER = "Min must be less than Max."
    const val LIMIT = "You can have up to 20 alerts. Delete one to add another."
    const val ADDED = "Alert added."
    const val ADD_FAILED = "Couldn't add the alert. Check your connection and try again."
    const val DELETE_FAILED = "Couldn't delete the alert. Try again."

    fun unknownZone(stored: String) = "Your saved timezone ($stored) isn't recognized, so this device's timezone is selected. Save to use it."
    fun unusableZone(phone: String) = "This device's timezone (${zoneName(phone)}) can't be used here. Choose one from the list."
    fun neitherZone(stored: String, phone: String) =
        "Your saved timezone ($stored) isn't recognized, and this device's timezone (${zoneName(phone)}) can't be used here. Choose one from the list."
    fun otherZone(device: String) = "This isn't this device's timezone (${zoneName(device)})."
}

private enum class Kind { TEMPERATURE, WIND, RAIN, PERCENT }

/** What an alert can watch, with the range of each unit's values. */
enum class AlertMetric(val key: String, val label: String, private val kind: Kind, private val inC: Pair<Double, Double>, private val inF: Pair<Double, Double>) {
    TEMPERATURE("temperature", "Temperature", Kind.TEMPERATURE, -90.0 to 60.0, -130.0 to 140.0),
    FEELS_LIKE("feels_like", "Feels like", Kind.TEMPERATURE, -100.0 to 70.0, -148.0 to 158.0),
    WIND("wind", "Wind", Kind.WIND, 0.0 to 360.0, 0.0 to 224.0),
    PRECIPITATION("precipitation", "Precipitation", Kind.RAIN, 0.0 to 500.0, 0.0 to 19.7),
    HUMIDITY("humidity", "Humidity", Kind.PERCENT, 0.0 to 100.0, 0.0 to 100.0);

    fun range(unit: TemperatureUnit) = if (unit == TemperatureUnit.F) inF else inC

    fun unitLabel(unit: TemperatureUnit): String {
        val f = unit == TemperatureUnit.F
        return when (kind) {
            Kind.TEMPERATURE -> "°${unit.name}"
            Kind.WIND -> if (f) "mph" else "km/h"
            Kind.RAIN -> if (f) "in" else "mm"
            Kind.PERCENT -> "%"
        }
    }

    // The steps are in the website's order, so both store the same digits. Adding 0.0 turns -0.0 into 0.0.
    fun toMetric(value: Double, unit: TemperatureUnit): Double {
        val f = unit == TemperatureUnit.F
        return 0.0 + when (kind) {
            Kind.TEMPERATURE -> if (f) (value - 32) * 5 / 9 else value
            Kind.WIND -> if (f) value * 0.44704 else value / 3.6
            Kind.RAIN -> if (f) value * 25.4 else value
            Kind.PERCENT -> value
        }
    }

    /** A stored value in the user's unit, with 1 decimal, or 2 for inches. */
    fun shown(metric: Double, unit: TemperatureUnit): String {
        val f = unit == TemperatureUnit.F
        val value = when (kind) {
            Kind.TEMPERATURE -> if (f) metric * 9 / 5 + 32 else metric
            Kind.WIND -> if (f) metric / 0.44704 else metric * 3.6
            Kind.RAIN -> if (f) metric / 25.4 else metric
            Kind.PERCENT -> metric
        }
        return BigDecimal(value).setScale(if (kind == Kind.RAIN && f) 2 else 1, RoundingMode.HALF_UP).toPlainString()
    }

    companion object {
        /** As on the website, a name it doesn't know counts as Temperature. */
        fun of(key: String) = entries.find { it.key == key } ?: TEMPERATURE
    }
}

enum class AlertCondition(val key: String, val label: String) {
    OUTSIDE("outside", "outside the range"),
    INSIDE("inside", "inside the range"),
}

enum class AlertSlot(val key: String, val short: String, val label: String) {
    DAY("day", "Day", "Day (12pm)"),
    NIGHT("night", "Night", "Night (12am)"),
    BOTH("both", "Both", "Both"),
}

fun cityName(cities: List<FollowedCity>, id: Long): String = cities.find { it.id == id }?.name ?: "Removed city"

/** "Oslo · Temperature outside 0.0–30.0 °C · Both". */
fun alertText(alert: AlertRange, cities: List<FollowedCity>, unit: TemperatureUnit): String {
    val metric = AlertMetric.of(alert.metric)
    val slot = AlertSlot.entries.find { it.key == alert.slot }?.short ?: alert.slot
    return "${cityName(cities, alert.cityId)} · ${metric.label} ${alert.condition} ${metric.shown(alert.min, unit)}–${metric.shown(alert.max, unit)} " +
        "${metric.unitLabel(unit)} · $slot"
}

fun deleteAlertName(alert: AlertRange, cities: List<FollowedCity>) =
    "Delete alert: ${cityName(cities, alert.cityId)}, ${AlertMetric.of(alert.metric).label}"

/** What the two number fields say. [range] is set when both can be used. */
data class AlertCheck(val minError: String? = null, val maxError: String? = null, val range: Pair<Double, Double>? = null)

/** The website's checks of [min] and [max] as typed in the user's [unit]. The result is metric. */
fun checkAlert(metric: AlertMetric, min: String, max: String, unit: TemperatureUnit): AlertCheck {
    val (lowest, highest) = metric.range(unit)
    fun problem(value: Double?) = when {
        value == null -> EmailText.NUMBER
        value < lowest || value > highest -> "Enter a value from ${limit(lowest)} to ${limit(highest)} ${metric.unitLabel(unit)}."
        else -> null
    }
    val from = typedNumber(min)
    val to = typedNumber(max)
    val minError = problem(from)
    val maxError = problem(to)
    return when {
        minError != null || maxError != null -> AlertCheck(minError, maxError)
        from!! >= to!! -> AlertCheck(EmailText.ORDER)
        else -> AlertCheck(range = metric.toMetric(from, unit) to metric.toMetric(to, unit))
    }
}

private fun limit(value: Double) = BigDecimal.valueOf(value).stripTrailingZeros().toPlainString().replace("-", "−")

private val NUMBER = Regex("""[+-]?(\d+\.?\d*|\.\d+)([eE][+-]?\d+)?""")

/** A phone's keyboard can have a comma for the decimals, and the messages above have the longer minus. */
private fun typedNumber(text: String): Double? =
    text.trim().replace('−', '-').replace(',', '.').takeIf { NUMBER.matches(it) }?.toDouble()?.takeIf { it.isFinite() }

/** The email form. [cityIds] are the ticked cities. */
data class EmailForm(
    val enabled: Boolean,
    val timezone: String,
    val sendHour: Int,
    val daily: Boolean,
    val weekly: Boolean,
    val weeklyDay: Int,
    val cityIds: Set<Long>,
) {
    companion object {
        /** `fillForm` in notifications.js: the stored settings, or the defaults. */
        fun of(stored: EmailSettings?, cities: List<FollowedCity>, deviceZone: String) = EmailForm(
            stored?.enabled ?: false,
            stored?.timezone?.takeIf(::isZone) ?: deviceZone,
            stored?.sendHour ?: 7,
            stored?.daily ?: false,
            stored?.weekly ?: false,
            stored?.weeklyDay ?: 1,
            cities.map { it.id }.filter { stored?.cityIds == null || it in stored.cityIds }.toSet(),
        )
    }
}

/** What Save sends, or null when a digest has no city. [stored] keeps its cities while there are none to choose. */
fun EmailForm.toSettings(stored: EmailSettings?, cities: List<FollowedCity>): EmailSettings? {
    val ticked = cities.map { it.id }.filter { it in cityIds }
    if (cities.isNotEmpty() && ticked.isEmpty() && (daily || weekly)) return null
    val ids = if (cities.isEmpty()) stored?.cityIds else ticked.takeIf { it.size < cities.size }
    return EmailSettings(enabled, timezone, sendHour, daily, weekly, weeklyDay, ids)
}

/** "07:00". */
fun hourLabel(hour: Int) = hour.toString().padStart(2, '0') + ":00"

val WEEKDAYS = listOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday")

const val UTC = "UTC"
private val REGIONS = setOf("Africa", "America", "Antarctica", "Arctic", "Asia", "Atlantic", "Australia", "Europe", "Indian", "Pacific")

/** A name such as Europe/Oslo, or UTC. The server doesn't know all of Android's older names. */
private fun isOffered(zone: String) = zone == UTC || '/' in zone && zone.substringBefore('/') in REGIONS

/** Whether this phone knows [zone]. */
fun isZone(zone: String) = zone in TimeZone.getAvailableIDs()

/** Older names of zones that are offered under another, from the time zone database's own list of links. */
private val ALIASES = """
    Brazil/Acre=America/Rio_Branco Brazil/DeNoronha=America/Noronha Brazil/East=America/Sao_Paulo Brazil/West=America/Manaus
    Canada/Atlantic=America/Halifax Canada/Central=America/Winnipeg Canada/Eastern=America/Toronto Canada/Mountain=America/Edmonton
    Canada/Newfoundland=America/St_Johns Canada/Pacific=America/Vancouver Canada/Saskatchewan=America/Regina Canada/Yukon=America/Whitehorse
    Chile/Continental=America/Santiago Chile/EasterIsland=Pacific/Easter Cuba=America/Havana Egypt=Africa/Cairo Eire=Europe/Dublin
    GB=Europe/London GB-Eire=Europe/London Hongkong=Asia/Hong_Kong Iceland=Atlantic/Reykjavik Iran=Asia/Tehran Israel=Asia/Jerusalem
    Jamaica=America/Jamaica Japan=Asia/Tokyo Kwajalein=Pacific/Kwajalein Libya=Africa/Tripoli Mexico/BajaNorte=America/Tijuana
    Mexico/BajaSur=America/Mazatlan Mexico/General=America/Mexico_City NZ=Pacific/Auckland NZ-CHAT=Pacific/Chatham Navajo=America/Denver
    PRC=Asia/Shanghai Poland=Europe/Warsaw Portugal=Europe/Lisbon ROC=Asia/Taipei ROK=Asia/Seoul Singapore=Asia/Singapore
    Turkey=Europe/Istanbul US/Alaska=America/Anchorage US/Aleutian=America/Adak US/Arizona=America/Phoenix US/Central=America/Chicago
    US/East-Indiana=America/Indiana/Indianapolis US/Eastern=America/New_York US/Hawaii=Pacific/Honolulu
    US/Indiana-Starke=America/Indiana/Knox US/Michigan=America/Detroit US/Mountain=America/Denver US/Pacific=America/Los_Angeles
    US/Samoa=Pacific/Pago_Pago W-SU=Europe/Moscow CET=Europe/Brussels MET=Europe/Brussels EET=Europe/Athens WET=Europe/Lisbon
    EST=America/Panama MST=America/Phoenix HST=Pacific/Honolulu EST5EDT=America/New_York CST6CDT=America/Chicago
    MST7MDT=America/Denver PST8PDT=America/Los_Angeles Etc/UTC=UTC Etc/UCT=UTC Etc/Universal=UTC Etc/Zulu=UTC Etc/GMT=UTC
    Etc/GMT+0=UTC Etc/GMT-0=UTC Etc/GMT0=UTC Etc/Greenwich=UTC UCT=UTC Universal=UTC Zulu=UTC GMT=UTC GMT+0=UTC GMT-0=UTC
    GMT0=UTC Greenwich=UTC
""".trim().split(Regex("\\s+")).associate { it.substringBefore('=') to it.substringAfter('=') }

/** The name that the timezone list has for [zone], or null for one that isn't in it, such as GMT+05:00. */
fun offeredZone(zone: String): String? = if (isOffered(zone)) zone else ALIASES[zone]

/** What the timezone list offers for [filter], with the [selected] one, which can be a name from the website. */
fun zoneList(selected: String, filter: String = "", known: List<String> = TimeZone.getAvailableIDs().toList()): List<String> {
    val words = zoneName(filter.trim())
    return (known.filter(::isOffered) + UTC + selected).distinct().sorted().filter { zoneName(it).contains(words, ignoreCase = true) }
}

/** "America/New York". */
fun zoneName(zone: String) = zone.replace('_', ' ')

/**
 * The line under the timezone, if any, and whether to offer the phone's own instead. [stored] is the saved one, which this
 * phone may not know, [phone] the phone's own and [device] what the list calls it.
 */
data class ZoneHint(val text: String, val offersDevice: Boolean)

fun zoneHint(selected: String, stored: String?, device: String?, phone: String): ZoneHint? = when {
    device == null -> when {
        // Chosen by the user, or already saved.
        selected != UTC || stored == UTC -> null
        stored != null && !isZone(stored) -> ZoneHint(EmailText.neitherZone(stored, phone), false)
        else -> ZoneHint(EmailText.unusableZone(phone), false)
    }
    selected == device && stored != null && !isZone(stored) -> ZoneHint(EmailText.unknownZone(stored), false)
    // The website can have saved the same zone by an older name.
    (offeredZone(selected) ?: selected) != device -> ZoneHint(EmailText.otherZone(device), true)
    else -> null
}
