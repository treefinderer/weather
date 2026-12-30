package io.github.treefinderer.weather

import io.github.treefinderer.weather.data.Backend
import io.github.treefinderer.weather.data.Loaded
import io.github.treefinderer.weather.data.SignInResult
import io.github.treefinderer.weather.data.WeatherRepository
import io.github.treefinderer.weather.model.City
import io.github.treefinderer.weather.model.CityList
import io.github.treefinderer.weather.model.CityWithLatest
import io.github.treefinderer.weather.model.Provider
import io.github.treefinderer.weather.model.Reading
import io.github.treefinderer.weather.model.Slot
import io.github.treefinderer.weather.model.TemperatureUnit
import java.time.LocalDate

/** Made-up data, answered as each test sets it. */
class FakeRepository : WeatherRepository {
    data class HistoryRequest(val cityId: Long, val from: LocalDate, val to: LocalDate)

    var onCities: suspend () -> Loaded<CityList> = { Loaded.Success(CityList(TemperatureUnit.C, Samples.cities)) }
    var onHistory: suspend (HistoryRequest) -> Loaded<List<Reading>> = { Loaded.Success(Samples.readings(it.from, it.to)) }
    var citiesRequests = 0
    val historyRequests = mutableListOf<HistoryRequest>()

    override suspend fun cities(): Loaded<CityList> {
        citiesRequests++
        return onCities()
    }

    override suspend fun history(cityId: Long, from: LocalDate, to: LocalDate): Loaded<List<Reading>> {
        val request = HistoryRequest(cityId, from, to)
        historyRequests += request
        return onHistory(request)
    }
}

class FakeBackend : Backend {
    override val account = FakeRepository()
    override val demo = FakeRepository()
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
}

object Samples {
    val oslo = City(3143244, "Oslo", "Oslo", "Norway", "Europe/Oslo")
    val lisbon = City(2267057, "Lisbon", null, "Portugal", "Europe/Lisbon")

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

    private val latest = LocalDate.of(2026, 12, 29).let { readings(it, it) }

    val cities = listOf(CityWithLatest(oslo, latest), CityWithLatest(lisbon, emptyList()))
}
