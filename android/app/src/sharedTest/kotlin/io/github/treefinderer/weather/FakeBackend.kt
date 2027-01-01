package io.github.treefinderer.weather

import coil3.ImageLoader
import io.github.treefinderer.weather.calc.Activity
import io.github.treefinderer.weather.calc.ExploreMemory
import io.github.treefinderer.weather.calc.GameScore
import io.github.treefinderer.weather.calc.SectionId
import io.github.treefinderer.weather.data.AccountRepository
import io.github.treefinderer.weather.data.Assistant
import io.github.treefinderer.weather.data.Backend
import io.github.treefinderer.weather.data.Change
import io.github.treefinderer.weather.data.ChatReply
import io.github.treefinderer.weather.data.Loaded
import io.github.treefinderer.weather.data.PictureStore
import io.github.treefinderer.weather.data.PictureWriter
import io.github.treefinderer.weather.data.PlaceSearch
import io.github.treefinderer.weather.data.PostcardFiles
import io.github.treefinderer.weather.data.SignInResult
import io.github.treefinderer.weather.data.SignUpResult
import io.github.treefinderer.weather.data.WeatherRepository
import io.github.treefinderer.weather.data.WriteResult
import io.github.treefinderer.weather.model.AirPeriod
import io.github.treefinderer.weather.model.AirReading
import io.github.treefinderer.weather.model.AlertRange
import io.github.treefinderer.weather.model.AlertRule
import io.github.treefinderer.weather.model.CardWeather
import io.github.treefinderer.weather.model.ChatTurn
import io.github.treefinderer.weather.model.City
import io.github.treefinderer.weather.model.CityList
import io.github.treefinderer.weather.model.CityWithLatest
import io.github.treefinderer.weather.model.DailyPrecipitation
import io.github.treefinderer.weather.model.DailySunshine
import io.github.treefinderer.weather.model.EmailAccount
import io.github.treefinderer.weather.model.EmailSettings
import io.github.treefinderer.weather.model.FollowedCity
import io.github.treefinderer.weather.model.HistoryRows
import io.github.treefinderer.weather.model.Latest
import io.github.treefinderer.weather.model.Part
import io.github.treefinderer.weather.model.Picture
import io.github.treefinderer.weather.model.Pictures
import io.github.treefinderer.weather.model.Place
import io.github.treefinderer.weather.model.Provider
import io.github.treefinderer.weather.model.Reading
import io.github.treefinderer.weather.model.SeaReading
import io.github.treefinderer.weather.model.Slot
import io.github.treefinderer.weather.model.TemperatureUnit
import io.github.treefinderer.weather.model.Weather
import io.github.treefinderer.weather.model.Webcam
import io.github.treefinderer.weather.ui.OpenSections
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

/** Made-up data, answered as each test sets it. */
open class FakeRepository : WeatherRepository {
    data class HistoryRequest(val cityId: Long, val from: LocalDate, val to: LocalDate, val pictures: Boolean = false)

    var onCities: suspend () -> Loaded<CityList> = { Loaded.Success(CityList(TemperatureUnit.C, Samples.cities)) }
    var onHistory: suspend (HistoryRequest) -> Loaded<List<Reading>> = { Loaded.Success(Samples.readings(it.from, it.to)) }

    /** The optional parts, which arrive after the readings. Each value is one step. */
    var onWeather: (HistoryRequest) -> Flow<Weather> = { flowOf(Samples.weather(it.from, it.to)) }

    /** The cards' optional rows, which arrive after the list. */
    var onCardWeather: suspend (City) -> CardWeather = { Samples.cardWeather(it) }
    var citiesRequests = 0
    val historyRequests = mutableListOf<HistoryRequest>()

    override fun cities() = flow {
        citiesRequests++
        val reply = onCities()
        emit(reply)
        if (reply is Loaded.Success) {
            emit(Loaded.Success(reply.value.copy(cities = reply.value.cities.map { it.copy(weather = onCardWeather(it.city)) })))
        }
    }

    override fun history(cityId: Long, from: LocalDate, to: LocalDate, pictures: Boolean) = flow {
        val request = HistoryRequest(cityId, from, to, pictures)
        historyRequests += request
        when (val reply = onHistory(request)) {
            is Loaded.Success -> {
                emit(Loaded.Success(HistoryRows(reply.value, Weather(pictures = if (pictures) Part.Loading else Part.NotOffered))))
                emitAll(onWeather(request).map { Loaded.Success(HistoryRows(reply.value, if (pictures) it else it.copy(pictures = Part.NotOffered))) })
            }
            is Loaded.Failed -> emit(Loaded.Failed)
            is Loaded.SessionEnded -> emit(Loaded.SessionEnded)
            is Loaded.Gone -> emit(Loaded.Gone)
        }
    }
}

/** The signed-in account. Every write works unless a test says otherwise. */
class FakeAccount : FakeRepository(), AccountRepository {
    var onWrite: suspend (Change) -> WriteResult = { WriteResult.Success("Done") }
    var onCheck: suspend (Change) -> WriteResult = { WriteResult.Success("Done") }
    val writes = mutableListOf<Change>()
    val checks = mutableListOf<Change>()

    override suspend fun write(change: Change): WriteResult {
        writes += change
        return onWrite(change)
    }

    override suspend fun check(change: Change): WriteResult {
        checks += change
        return onCheck(change)
    }

    var onEmail: suspend () -> Loaded<EmailAccount> = { Loaded.Success(Samples.email) }
    var emailRequests = 0

    override suspend fun emailAccount(): Loaded<EmailAccount> {
        emailRequests++
        return onEmail()
    }

    override fun latest(city: City) = flow {
        emit(Loaded.Success(CityWithLatest(city, emptyList())))
        emit(Loaded.Success(CityWithLatest(city, emptyList(), onCardWeather(city))))
    }
}

/** Loads nothing by itself. The UI tests give it a loader with made-up pictures. */
class FakePictures : PictureStore {
    var onLoader: () -> ImageLoader = { error("No loader in this test") }

    /** Whether the file at this address loads. */
    var onFile: suspend (address: String) -> Boolean = { true }
    val files = mutableListOf<String>()
    var clears = 0
    override val loader get() = onLoader()
    override fun clear() {
        clears++
    }
}

/** The chat, answered as each test sets it. */
class FakeAssistant : Assistant {
    var onAsk: suspend (List<ChatTurn>) -> ChatReply = { ChatReply.Answer("Made up", 4) }
    var onCount: suspend () -> ChatReply = { ChatReply.Left(5, null) }
    val asked = mutableListOf<List<ChatTurn>>()

    /** Whether each request, of both kinds, was for the account. */
    val signedIn = mutableListOf<Boolean>()
    var counts = 0

    override suspend fun ask(turns: List<ChatTurn>, signedIn: Boolean): ChatReply {
        asked += turns
        this.signedIn += signedIn
        return onAsk(turns)
    }

    override suspend fun questionsLeft(signedIn: Boolean): ChatReply {
        counts++
        this.signedIn += signedIn
        return onCount()
    }
}

class FakeBackend : Backend {
    override val pictures = FakePictures()
    override val account = FakeAccount()
    override val demo = FakeRepository()
    var onFind: suspend (String) -> List<Place>? = { emptyList() }
    val searches = mutableListOf<String>()
    override val places = object : PlaceSearch {
        override suspend fun find(query: String): List<Place>? {
            searches += query
            return onFind(query)
        }
    }
    override val assistant = FakeAssistant()
    var email: String? = "test@example.com"
    var onSignUp: suspend () -> SignUpResult = { SignUpResult.Done(WriteResult.Success("Done")) }

    /** Resend, reset request and change password, by name. */
    var onAccountWrite: suspend (String) -> WriteResult = { WriteResult.Success("Done") }
    val accountWrites = mutableListOf<String>()
    var hasSession = false
    var onSignIn: suspend () -> SignInResult = { SignInResult.Success }
    var signInRequests = 0
    var signOutRequests = 0

    override suspend fun restoreSession() = hasSession

    override suspend fun signIn(email: String, password: String): SignInResult {
        signInRequests++
        return onSignIn()
    }

    override suspend fun signOut() {
        signOutRequests++
    }

    override fun email() = email

    override suspend fun signUp(email: String, password: String, confirm: String): SignUpResult {
        accountWrites += "sign up"
        return onSignUp()
    }

    private suspend fun accountWrite(name: String): WriteResult {
        accountWrites += name
        return onAccountWrite(name)
    }

    override suspend fun resendConfirmation(email: String) = accountWrite("resend")
    override suspend fun requestReset(email: String) = accountWrite("reset")
    override suspend fun changePassword(current: String, password: String, confirm: String) = accountWrite("change password")
}

object Samples {
    val oslo = City(3143244, "Oslo", "Oslo", "Norway", "Europe/Oslo", 59.91273, 10.74609, Webcam.Found("Oslo › South: Harbour", "https://webcams.example/oslo", "https://webcams.example/player/oslo"))
    val lisbon = City(2267057, "Lisbon", null, "Portugal", "Europe/Lisbon", 38.71667, -9.13333, Webcam.None)

    /** Emails are on, with two alerts. */
    val email = EmailAccount(
        true, EmailSettings(true, "Europe/Oslo", 7, daily = true, weekly = false, 1, null),
        listOf(
            AlertRule(1, AlertRange(oslo.id, "temperature", "outside", "both", -10.0, 25.0)),
            AlertRule(2, AlertRange(lisbon.id, "wind", "inside", "day", 0.0, 10.0)),
        ),
        listOf(FollowedCity(oslo.id, "Oslo"), FollowedCity(lisbon.id, "Lisbon")),
    )

    /** Two sources, day and night, for every date, except a gap of three dates in each month. */
    fun readings(from: LocalDate, to: LocalDate): List<Reading> =
        generateSequence(from) { it.plusDays(1) }.takeWhile { it <= to }.filter { it.dayOfMonth !in 10..12 }.flatMap { date ->
            Slot.entries.flatMap { slot ->
                Provider.entries.map { provider ->
                    val base = date.dayOfYear % 9 - (if (slot == Slot.NIGHT) 8.0 else 2.0)
                    Reading(
                        provider, slot, date, base, base - 3, 80.0, 3.0, 0.4,
                        if (provider == Provider.OPEN_METEO) "95" else "partlycloudy_${slot.key}",
                    )
                }
            }
        }.toList()

    /** [readings], with Open-Meteo 5°C over MET Norway at noon on [dates]. */
    fun withGaps(readings: List<Reading>, dates: Set<LocalDate>): List<Reading> = readings.map {
        if (it.date in dates && it.slot == Slot.DAY && it.provider == Provider.OPEN_METEO) it.copy(temperatureC = it.temperatureC!! + 5) else it
    }

    /** [readings], with [dates] mild, dry and clear, day and night: good for running. */
    fun mild(readings: List<Reading>, dates: Set<LocalDate>): List<Reading> = readings.map {
        val clear = if (it.provider == Provider.OPEN_METEO) "0" else "clearsky_${it.slot.key}"
        if (it.date in dates) it.copy(temperatureC = 15.0, feelsLikeC = 14.0, humidityPct = 50.0, precipitationMm = 0.0, weatherCode = clear) else it
    }

    private fun days(from: LocalDate, to: LocalDate) = generateSequence(from) { it.plusDays(1) }.takeWhile { it <= to }.toList()

    /** A picture of the area around [city], which is in the middle of it. */
    fun picture(city: City, date: LocalDate, slot: Slot) = "${city.id}/$date/${slot.key}.jpg".let { path ->
        val layer = if (slot == Slot.NIGHT) "VIIRS_NOAA20_Brightness_Temp_BandI5_Night" else "VIIRS_NOAA20_CorrectedReflectance_TrueColor"
        Picture(slot, date, layer, listOf(city.lat!! - 1.35, city.lon!! - 2.7, city.lat + 1.35, city.lon + 2.7), path, "https://pictures.example/$path?token=1")
    }

    /** Every optional part, with gaps in the daily totals and nothing after [to]'s day before. */
    fun weather(from: LocalDate, to: LocalDate): Weather {
        val finished = days(from, to.minusDays(1)).filter { it.dayOfMonth % 7 != 0 }
        return Weather(
            air = Part.Ready(
                AirPeriod(
                    // The same dates as the readings.
                    readings(from, to).map { it.date }.distinct().flatMap { date ->
                        val n = date.dayOfYear
                        listOf(
                            AirReading(Slot.DAY, date, 20.0 + n % 50, 5.0 + n % 9, (n % 7).toDouble(), 0.0, (n % 30) * 8.0, (n % 11) * 2.0),
                            AirReading(Slot.NIGHT, date, 15.0 + n % 40, 4.0 + n % 8, null, 0.0, (n % 30) * 6.0, n % 11 * 1.0),
                        )
                    },
                ),
            ),
            sea = Part.Ready(days(from, to).flatMap { listOf(SeaReading(Slot.DAY, it, 8.0 + it.dayOfYear % 3), SeaReading(Slot.NIGHT, it, 7.5)) }),
            precipitation = Part.Ready(finished.map { DailyPrecipitation(it, (it.dayOfYear % 6) * 1.5, if (it.monthValue in 4..10) 0.0 else (it.dayOfYear % 5) * 0.8) }),
            sunshine = Part.Ready(finished.map { DailySunshine(it, (it.dayOfYear % 5) * 5400.0) }),
            pictures = Part.Ready(Pictures(finished.filter { it.dayOfMonth !in 10..12 }.flatMap { listOf(picture(oslo, it, Slot.NIGHT), picture(oslo, it, Slot.DAY)) })),
        )
    }

    /** Oslo has every line, with the sea's from another time than the headline. Lisbon has no air row yet and no sea. */
    fun cardWeather(city: City): CardWeather {
        val today = LocalDate.of(2026, 12, 29)
        return if (city.id == oslo.id) CardWeather(
            Latest(AirReading(Slot.DAY, today, 32.0, 8.4, 2.0, 0.0, 240.0, 3.0)),
            Latest(SeaReading(Slot.NIGHT, today, 7.6)),
            Latest(DailySunshine(today.minusDays(1), 12240.0)),
            Part.Ready(picture(city, today.minusDays(1), Slot.DAY)),
        ) else CardWeather(Latest(null), Latest(null), Latest(null), Part.Ready(null))
    }

    private val latest = LocalDate.of(2026, 12, 29).let { readings(it, it) }

    val cities = listOf(CityWithLatest(oslo, latest), CityWithLatest(lisbon, emptyList()))
}

/** The remembered sections, in memory. */
class FakeSections(var open: Set<SectionId> = OpenSections.FIRST) : OpenSections {
    override fun read() = open
    override fun write(open: Set<SectionId>) {
        this.open = open
    }
}

/** What the Explore cards remember, in memory. */
class FakeMemory(override var activity: Activity = Activity.RUN, override var score: GameScore? = null) : ExploreMemory

/** Remembers what was asked of the postcards' files, and writes nothing. */
class FakePostcardFiles : PostcardFiles {
    var onSave: suspend (PictureWriter) -> Boolean = { true }
    var onShare: suspend (PictureWriter) -> String? = { "content://postcards/1" }
    val saved = mutableListOf<String>()
    val discarded = mutableListOf<String>()
    var clears = 0

    override suspend fun save(document: String, write: PictureWriter): Boolean {
        saved += document
        return onSave(write)
    }

    override suspend fun discard(document: String) {
        discarded += document
    }

    override suspend fun share(name: String, write: PictureWriter) = onShare(write)

    override fun clear() {
        clears++
    }
}
