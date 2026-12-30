package io.github.treefinderer.weather.data

import io.github.treefinderer.weather.model.CityList
import io.github.treefinderer.weather.model.CityWithLatest
import io.github.treefinderer.weather.model.Reading
import io.github.treefinderer.weather.model.TemperatureUnit
import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.statement.bodyAsText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import java.time.LocalDate

/** The read-only demo: only GETs to the `demo` Edge Function, with only the anon key, as in the website's demo.js. */
internal class DemoRepository(engine: HttpClientEngine) : WeatherRepository {
    private val http = HttpClient(engine) { expectSuccess = false }

    override suspend fun cities(): Loaded<CityList> {
        val reply = get() ?: return Loaded.Failed
        val cities = reply.body?.get("cities").objects().mapNotNull { row ->
            row.toCity()?.let { CityWithLatest(it, row["readings"].toReadings()) }
        }
        return if (reply.status == 200 && cities.isNotEmpty()) Loaded.Success(CityList(TemperatureUnit.C, cities)) else Loaded.Failed
    }

    override suspend fun history(cityId: Long, from: LocalDate, to: LocalDate): Loaded<List<Reading>> {
        val reply = get("city" to cityId, "from" to from, "to" to to) ?: return Loaded.Failed
        val readings = reply.body?.get("readings") as? JsonArray
        return when {
            reply.status == 404 -> Loaded.Gone
            reply.status == 200 && readings != null -> Loaded.Success(readings.toReadings())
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
