package io.github.treefinderer.weather.data

import io.github.treefinderer.weather.model.CardWeather
import io.github.treefinderer.weather.model.CityList
import io.github.treefinderer.weather.model.CityWithLatest
import io.github.treefinderer.weather.model.HistoryRows
import io.github.treefinderer.weather.model.Latest
import io.github.treefinderer.weather.model.Part
import io.github.treefinderer.weather.model.Picture
import io.github.treefinderer.weather.model.Pictures
import io.github.treefinderer.weather.model.TemperatureUnit
import io.github.treefinderer.weather.model.Weather
import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.statement.bodyAsText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import java.time.LocalDate

/** The read-only demo: only GETs to the `demo` Edge Function, with only the anon key, as in the website's demo.js. */
internal class DemoRepository(engine: HttpClientEngine) : WeatherRepository {
    private val http = HttpClient(engine) { expectSuccess = false }

    override fun cities() = flow { emit(loadCities()) }

    /** The reply has its pictures either way. */
    override fun history(cityId: Long, from: LocalDate, to: LocalDate, pictures: Boolean) = flow { emit(loadHistory(cityId, from, to)) }

    private suspend fun loadCities(): Loaded<CityList> {
        val reply = get() ?: return Loaded.Failed
        val cities = reply.body?.get("cities").objects().mapNotNull { row ->
            row.toCity()?.let { CityWithLatest(it, row["readings"].toReadings(), row.toCardWeather()) }
        }
        return if (reply.status == 200 && cities.isNotEmpty()) Loaded.Success(CityList(TemperatureUnit.C, cities)) else Loaded.Failed
    }

    /** A field that isn't there is a read that failed on the server. One that is null is a city without a row. */
    private fun JsonObject.toCardWeather(): CardWeather {
        fun <T> latest(key: String, read: (JsonObject) -> T?) = if (key in this) Latest((this[key] as? JsonObject)?.let(read)) else null
        val picture = Part.Ready((this["picture"] as? JsonObject)?.toDemoPicture(long("id")))
        return CardWeather(latest("air") { it.toAir() }, latest("sea") { it.toSea() }, latest("sunshine") { it.toSunshine() }, picture)
    }

    /** The reply has addresses that already work, and no file names. */
    private fun JsonObject.toDemoPicture(cityId: Long?): Picture? = toPicture { date, slot -> "demo/$cityId/$date/${slot.key}" }

    /** Without its list, air has failed, and the other parts show nothing, as in `loadDemo` in the website's history.js. */
    private fun JsonObject.toWeather(cityId: Long): Weather {
        fun <T> part(key: String, read: (JsonObject) -> T?) =
            if (this[key] is JsonArray) Part.Ready(this[key].objects().mapNotNull(read)) else Part.NotOffered
        return Weather(
            air = if (this["air"] is JsonArray) Part.Ready(this["air"].objects().toAirPeriod()) else Part.Failed,
            sea = part("sea") { it.toSea() },
            precipitation = part("precip") { it.toPrecipitation() },
            sunshine = part("sunshine") { it.toSunshine() },
            pictures = Part.Ready(Pictures(this["pictures"].objects().mapNotNull { it.toDemoPicture(cityId) })),
        )
    }

    private suspend fun loadHistory(cityId: Long, from: LocalDate, to: LocalDate): Loaded<HistoryRows> {
        val reply = get("city" to cityId, "from" to from, "to" to to) ?: return Loaded.Failed
        val readings = reply.body?.get("readings") as? JsonArray
        return when {
            reply.status == 404 -> Loaded.Gone
            reply.status == 200 && readings != null -> Loaded.Success(HistoryRows(readings.toReadings(), reply.body.toWeather(cityId)))
            else -> Loaded.Failed
        }
    }

    private class Reply(val status: Int, val body: JsonObject?)

    /** Null when there is no reply. The body is null when it isn't a JSON object. */
    private suspend fun get(vararg query: Pair<String, Any>): Reply? = try {
        withTimeout(REPLY_TIMEOUT) {
            val response = http.get("${SupabaseConfig.URL}/functions/v1/demo") {
                header("apikey", SupabaseConfig.ANON_KEY)
                query.forEach { (name, value) -> parameter(name, value) }
            }
            val text = response.bodyAsText()
            Reply(response.status.value, runCatching { parseJson(text) as? JsonObject }.getOrNull())
        }
    } catch (_: TimeoutCancellationException) {
        null
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }
}
