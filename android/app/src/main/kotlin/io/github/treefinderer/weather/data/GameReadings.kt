package io.github.treefinderer.weather.data

import io.github.treefinderer.weather.calc.GameRequest
import io.github.treefinderer.weather.model.Part
import io.github.treefinderer.weather.model.Reading
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first

/**
 * The readings a game asks for, all cities at once, as `play` in the website's guess.js. A city that can't be loaded
 * fails alone. [already] gives a city's readings without a request, waiting for a load that is still running, or null when
 * there is neither. Returns null when the session has ended.
 */
suspend fun WeatherRepository.gameReadings(
    request: GameRequest,
    already: suspend (cityId: Long) -> Part<List<Reading>>? = { null },
): Map<Long, Part<List<Reading>>>? = coroutineScope {
    val replies = request.cityIds.map { id ->
        async {
            already(id)?.let { return@async id to it }
            // The first value has the readings. Leaving the flow then cancels the optional parts, usually before they are asked for.
            when (val reply = history(id, request.range.from, request.range.to).first()) {
                is Loaded.Success -> id to Part.Ready(reply.value.readings)
                is Loaded.SessionEnded -> null
                is Loaded.Failed, is Loaded.Gone -> id to Part.Failed
            }
        }
    }.awaitAll()
    if (null in replies) null else replies.filterNotNull().toMap()
}
