package io.github.treefinderer.weather.data

import io.github.treefinderer.weather.calc.CityText
import io.github.treefinderer.weather.model.Place
import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.encodeURLParameter
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonPrimitive
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private val SEARCH_TIMEOUT = 10.seconds
private val PAUSE = 300.milliseconds

/** Open-Meteo's geocoding, called directly: no key, no account and nothing but the search text. */
internal class OpenMeteoPlaces(engine: HttpClientEngine) : PlaceSearch {
    private val http = HttpClient(engine) { expectSuccess = false }

    override suspend fun find(query: String): List<Place>? = try {
        withTimeout(SEARCH_TIMEOUT) {
            val response = http.get(
                "https://geocoding-api.open-meteo.com/v1/search?name=${query.encodeURLParameter()}&count=10&language=en&format=json",
            )
            // The parser takes a lone word, such as a login page's first tag, for a value.
            if (response.status.isSuccess()) parseJson(response.bodyAsText()).takeUnless { it is JsonPrimitive }?.toPlaces() else null
        }
    } catch (_: TimeoutCancellationException) {
        null
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }
}

/** What the search shows. [message] is an error; [announcement] is only spoken. */
data class SearchState(
    val text: String = "",
    val places: List<Place> = emptyList(),
    val message: String = "",
    val announcement: String = "",
    val searching: Boolean = false,
)

/**
 * The city search as `cities.js` runs it: from 2 letters, after a pause in the typing, and only the newest search may
 * answer. Call it from one thread, the one [scope] runs on.
 */
class CitySearch(private val scope: CoroutineScope, private val search: PlaceSearch) {
    private val _state = MutableStateFlow(SearchState())
    val state: StateFlow<SearchState> = _state.asStateFlow()

    private var pause: Job? = null
    private var running: Job? = null

    /** The text being searched for, and the text the places are for. */
    private var asked: String? = null
    private var shown: String? = null

    /** The field's text changed. */
    fun type(text: String) {
        if (text.trim().length < 2) {
            clear()
            _state.update { it.copy(text = text) }
            return
        }
        _state.update { it.copy(text = text) }
        pause?.cancel()
        pause = scope.launch {
            delay(PAUSE)
            pause = null
            run()
        }
    }

    /** The keyboard's search key: skips the pause, or asks for more letters. */
    fun submit() {
        if (_state.value.text.trim().length < 2) {
            _state.update { it.copy(message = CityText.SHORT) }
        } else if (pause != null) {
            pause?.cancel()
            pause = null
            run()
        }
    }

    /** Empties the field and the list, and drops a search still running. Also for after a city was added. */
    fun clear() {
        pause?.cancel()
        pause = null
        stop()
        shown = null
        _state.value = SearchState()
    }

    private fun stop() {
        running?.cancel()
        running = null
        asked = null
        _state.update { it.copy(searching = false) }
    }

    private fun run() {
        val query = _state.value.text.trim()
        if (query == asked) return
        stop()
        // Back to the text whose places are on show.
        if (query == shown) return
        asked = query
        _state.update { it.copy(searching = true) }
        running = scope.launch {
            val found = search.find(query)
            asked = null
            shown = query.takeIf { found != null }
            _state.update {
                SearchState(
                    text = it.text,
                    places = found.orEmpty(),
                    message = if (found == null) CityText.SEARCH_FAILED else if (found.isEmpty()) CityText.nothingFound(query) else "",
                    announcement = if (found.isNullOrEmpty()) "" else CityText.suggestions(found.size),
                )
            }
        }
    }
}
