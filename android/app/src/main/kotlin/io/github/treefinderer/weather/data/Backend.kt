package io.github.treefinderer.weather.data

import coil3.ImageLoader
import io.github.treefinderer.weather.model.AlertRange
import io.github.treefinderer.weather.model.AlertRule
import io.github.treefinderer.weather.model.ChatTurn
import io.github.treefinderer.weather.model.City
import io.github.treefinderer.weather.model.CityList
import io.github.treefinderer.weather.model.CityWithLatest
import io.github.treefinderer.weather.model.EmailAccount
import io.github.treefinderer.weather.model.EmailSettings
import io.github.treefinderer.weather.model.HistoryRows
import io.github.treefinderer.weather.model.Place
import io.github.treefinderer.weather.model.TemperatureUnit
import kotlinx.coroutines.flow.Flow
import java.time.Instant
import java.time.LocalDate
import kotlin.math.abs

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

/**
 * Reads cities and their weather. The signed-in account and the demo each have an implementation.
 *
 * Both flows give what the screen needs first. After a success they give the same value again as its optional parts
 * arrive, and end when every part has arrived or failed. A failed part never fails the whole.
 */
interface WeatherRepository {
    /** The unit and the cities in the order they were added, each with its latest readings. */
    fun cities(): Flow<Loaded<CityList>>

    /**
     * A city's readings from both sources, and its other weather, from [from] to [to], inclusive. Its satellite pictures
     * are only read when asked for, and are otherwise a part that isn't offered.
     */
    fun history(cityId: Long, from: LocalDate, to: LocalDate, pictures: Boolean = false): Flow<Loaded<HistoryRows>>
}

/** One change to the signed-in account's list or settings. */
sealed interface Change {
    data class Add(val place: Place) : Change
    data class Remove(val city: City) : Change
    data class SetUnit(val unit: TemperatureUnit) : Change

    /** The ones of the email screen, which has its own list and settings. */
    sealed interface Email : Change
    data class SaveEmail(val settings: EmailSettings) : Email

    /** [known] are the ids of the alerts from before: the same alert can be there twice. */
    data class AddAlert(val alert: AlertRange, val known: Set<Long>) : Email
    data class DeleteAlert(val id: Long) : Email
}

/** The alert that an [Change.AddAlert] made, if it is among [alerts]. */
fun Change.AddAlert.madeIn(alerts: List<AlertRule>): AlertRule? = alerts.find { it.id !in known && it.range.isSameAs(alert) }

/** The server can return fewer digits than were sent. */
private fun AlertRange.isSameAs(other: AlertRange) =
    copy(min = other.min, max = other.max) == other && isNear(min, other.min) && isNear(max, other.max)

private fun isNear(a: Double, b: Double) = abs(a - b) <= 1e-9 * maxOf(abs(a), abs(b))

/** Whether [account] shows that this has happened. */
fun Change.Email.isIn(account: EmailAccount): Boolean = when (this) {
    is Change.SaveEmail -> account.settings == settings
    is Change.AddAlert -> madeIn(account.alerts) != null
    is Change.DeleteAlert -> account.alerts.none { it.id == id }
}

/** The outcome of a write. Every message is ready to show. */
sealed interface WriteResult {
    /** [alert] is the one that was added. An empty [message] says nothing. */
    data class Success(val message: String, val alert: AlertRule? = null) : WriteResult

    /** The write didn't happen. */
    data class Failed(val message: String) : WriteResult

    /** The server no longer accepts the session, which is now removed. The write didn't happen and isn't sent again. */
    data object SessionEnded : WriteResult

    /** The write was sent, but no answer came back, so it may have happened. */
    data class Unknown(val message: String) : WriteResult

    /** Nothing to show: the same write is already running, or its account has signed out since. */
    data object Ignored : WriteResult
}

/** The signed-in account: its weather, and the only way to change it. The demo has no such type. */
interface AccountRepository : WeatherRepository {
    /** Sends [change] once. After [WriteResult.Unknown], call [check] before offering to send it again. */
    suspend fun write(change: Change): WriteResult

    /**
     * Reads the list or setting that [change] was for, and says whether it happened: Success, Failed when it can be sent
     * again, or Unknown when that couldn't be read either. It never sends the change.
     */
    suspend fun check(change: Change): WriteResult

    /** A newly added city, first without its latest rows and then again as each kind arrives. Rows that fail stay out. */
    fun latest(city: City): Flow<Loaded<CityWithLatest>>

    /** Whether the account can have emails, its settings, alerts and cities. It fails as a whole, as on the website. */
    suspend fun emailAccount(): Loaded<EmailAccount>
}

sealed interface ChatReply {
    /** Today's questions that are left, and when there are new ones. */
    data class Left(val questions: Int, val resetsAt: Instant?) : ChatReply

    /** [left] is null when the reply didn't say. */
    class Answer(val text: String, val left: Int?) : ChatReply
    data class Limit(val resetsAt: Instant?) : ChatReply

    /** The app's whole share for today is used up. */
    data class Busy(val resetsAt: Instant?) : ChatReply

    /** No usable reply. The question can have been counted all the same. */
    data object Unavailable : ChatReply
    data object SessionEnded : ChatReply
}

/** The chat assistant. Nothing it is sent or answers is stored or logged. */
interface Assistant {
    /**
     * Sends [turns], which end with the question, once and never again. [signedIn] asks for the account; otherwise it is a
     * visitor's.
     */
    suspend fun ask(turns: List<ChatTurn>, signedIn: Boolean): ChatReply

    /** How many questions are left today: [ChatReply.Left], or why that isn't known. It uses none. */
    suspend fun questionsLeft(signedIn: Boolean): ChatReply
}

/** Finds places by name. */
interface PlaceSearch {
    /** The places the website would offer for [query], or null when the search failed. Only [query] leaves the phone. */
    suspend fun find(query: String): List<Place>?
}

sealed interface SignUpResult {
    /** The server signed the new account in at once, which it does only when it asks for no confirmation. */
    data object SignedIn : SignUpResult

    /** The usual end is Success, asking to check the email. */
    data class Done(val result: WriteResult) : SignUpResult
}

sealed interface SignInResult {
    data object Success : SignInResult
    data object WrongDetails : SignInResult
    data object Unconfirmed : SignInResult
    data object Unreachable : SignInResult

    /** Any other server error, in the server's words. */
    data class ServerError(val message: String) : SignInResult
}

/** Loads the satellite pictures' files and keeps them for the open session only. */
interface PictureStore {
    /** Works until the next [clear], and then loads nothing more. */
    val loader: ImageLoader

    /** Removes every kept picture, from memory and from the phone's storage. */
    fun clear()
}

/** The app's only way to a server. Nothing outside this package knows Supabase, HTTP or the addresses. */
interface Backend {
    val account: AccountRepository

    /** Read-only by its type. */
    val demo: WeatherRepository
    val places: PlaceSearch
    val assistant: Assistant
    val pictures: PictureStore

    /** Reads the stored session without using the network. True when there is one. */
    suspend fun restoreSession(): Boolean

    suspend fun signIn(email: String, password: String): SignInResult

    /** Ends every session of the account, website included. The phone's own session is removed even when the call fails. */
    suspend fun signOut()

    /** The signed-in account's address, from the stored session. */
    fun email(): String?

    // The four below check what was typed as the website does, and send nothing when it can't be used. An Unknown result
    // has nothing to check, so its message says what to do. Passwords go into the request and nowhere else.

    suspend fun signUp(email: String, password: String, confirm: String): SignUpResult

    /** Sends the email that confirms a new account again. */
    suspend fun resendConfirmation(email: String): WriteResult

    /** Sends a link that opens the website, where a new password is chosen. */
    suspend fun requestReset(email: String): WriteResult

    /** Signs in with [current] to check it, then sets [password]. The phone goes on with that sign-in's session. */
    suspend fun changePassword(current: String, password: String, confirm: String): WriteResult
}
