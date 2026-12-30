package io.github.treefinderer.weather.data

import io.github.treefinderer.weather.model.CityList
import io.github.treefinderer.weather.model.Reading
import java.time.LocalDate

/** The outcome of a read. */
sealed interface Loaded<out T> {
    data class Success<T>(val value: T) : Loaded<T>

    /** No connection, no reply in time, or a server error. */
    data object Failed : Loaded<Nothing>

    /** The server no longer accepts the stored session, which is now removed. */
    data object SessionEnded : Loaded<Nothing>

    /** The city isn't in the list any more. */
    data object Gone : Loaded<Nothing>
}

/** Reads cities and readings. The signed-in account and the demo each have an implementation. */
interface WeatherRepository {
    /** The unit and the cities in the order they were added, each with its latest readings. */
    suspend fun cities(): Loaded<CityList>

    /** Both sources' readings for a city from [from] to [to], inclusive. */
    suspend fun history(cityId: Long, from: LocalDate, to: LocalDate): Loaded<List<Reading>>
}

sealed interface SignInResult {
    data object Success : SignInResult
    data object WrongDetails : SignInResult
    data object Unconfirmed : SignInResult
    data object Unreachable : SignInResult

    /** Any other server error, in the server's words. */
    data class ServerError(val message: String) : SignInResult
}

/** The app's only way to a server. Nothing outside this package knows Supabase, HTTP or the addresses. */
interface Backend {
    val account: WeatherRepository
    val demo: WeatherRepository

    /** Reads the stored session without using the network. True when there is one. */
    suspend fun restoreSession(): Boolean

    suspend fun signIn(email: String, password: String): SignInResult

    /** Ends every session of the account, website included. The phone's own session is removed even when the call fails. */
    suspend fun signOut()
}
