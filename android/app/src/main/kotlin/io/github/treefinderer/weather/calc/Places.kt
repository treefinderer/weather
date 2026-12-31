package io.github.treefinderer.weather.calc

import io.github.treefinderer.weather.model.Place

/** The most cities an account can follow. The database enforces it too. */
const val CITY_LIMIT = 10

/** The website's messages for searching, adding and removing (`cities.js`), and the ones the app adds. */
object CityText {
    const val SHORT = "Type at least 2 letters."
    const val SEARCH_FAILED = "Can't search right now. Check your connection and try again."
    const val LIMIT = "You can follow up to 10 cities. Remove one to add another."
    const val ADD_FAILED = "Can't add the city. Check your connection and try again."
    const val REMOVE_FAILED = "Can't remove the city. Try again."
    const val EMPTY = "No cities yet. Search for a city to add it."

    // The app's own, from the design brief.
    const val CHECKING = "The connection was lost. Checking whether that worked…"
    const val CHECK_FAILED = "Couldn't check whether that worked. Try again when you're online."

    fun count(cities: Int) = "$cities of $CITY_LIMIT cities"
    fun nothingFound(query: String) = "No places found for \"$query\"."
    fun suggestions(count: Int) = if (count == 1) "1 suggestion available." else "$count suggestions available."
    fun added(name: String) = "Added $name."
    fun removed(name: String) = "Removed $name."
    fun alreadyListed(name: String) = "$name is already in your list."
}

/** What a suggestion says beside its name. [spoken] follows the place in its spoken name. */
enum class PlaceStatus(val label: String, val spoken: String) {
    NONE("", ""),
    ADDING("Adding…", ", adding"),
    ADDED("Added", ", already added"),
}

/** One suggestion as `syncResults` in cities.js shows it. */
data class Suggestion(val place: Place, val status: PlaceStatus, val canAdd: Boolean) {
    val spoken: String get() = place.label + status.spoken
}

/** [followed] is null until the city list has loaded, and nothing can be added before that. [adding] is the city being added. */
fun suggestions(places: List<Place>, followed: Set<Long>?, adding: Long?): List<Suggestion> = places.map {
    val isFollowed = followed != null && it.id in followed
    val status = if (isFollowed) PlaceStatus.ADDED else if (it.id == adding) PlaceStatus.ADDING else PlaceStatus.NONE
    Suggestion(it, status, followed != null && adding == null && !isFollowed && followed.size < CITY_LIMIT)
}
