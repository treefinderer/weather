package io.github.treefinderer.weather.data

import android.content.Context
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.annotations.SupabaseInternal
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.auth.MemoryCodeVerifierCache
import io.github.jan.supabase.auth.SessionManager
import io.github.jan.supabase.auth.SignOutScope
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.exception.AuthErrorCode
import io.github.jan.supabase.auth.exception.AuthRestException
import io.github.jan.supabase.auth.providers.builtin.Email
import io.github.jan.supabase.auth.user.UserSession
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.exceptions.RestException
import io.github.jan.supabase.logging.LogLevel
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.postgrest.exception.PostgrestRestException
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.query.Columns
import io.github.jan.supabase.postgrest.query.Order
import io.github.jan.supabase.postgrest.query.request.SelectRequestBuilder
import io.github.jan.supabase.postgrest.rpc
import io.github.jan.supabase.storage.Storage
import io.github.jan.supabase.storage.resumable.MemoryResumableCache
import io.github.jan.supabase.storage.storage
import io.github.treefinderer.weather.calc.AccountText
import io.github.treefinderer.weather.calc.CityText
import io.github.treefinderer.weather.calc.EmailText
import io.github.treefinderer.weather.calc.emailProblem
import io.github.treefinderer.weather.calc.passwordProblem
import io.github.treefinderer.weather.model.AlertRule
import io.github.treefinderer.weather.model.CardWeather
import io.github.treefinderer.weather.model.ChatTurn
import io.github.treefinderer.weather.model.City
import io.github.treefinderer.weather.model.CityList
import io.github.treefinderer.weather.model.CityWithLatest
import io.github.treefinderer.weather.model.EmailAccount
import io.github.treefinderer.weather.model.EmailSettings
import io.github.treefinderer.weather.model.FollowedCity
import io.github.treefinderer.weather.model.HistoryRows
import io.github.treefinderer.weather.model.Latest
import io.github.treefinderer.weather.model.Part
import io.github.treefinderer.weather.model.Picture
import io.github.treefinderer.weather.model.Pictures
import io.github.treefinderer.weather.model.TemperatureUnit
import io.github.treefinderer.weather.model.Weather
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpMethod
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.floor
import kotlin.time.Duration.Companion.seconds

/** How long the app waits for any reply. */
internal val REPLY_TIMEOUT = 20.seconds

private const val READING_COLUMNS =
    "source, slot, local_date, temperature_c, feels_like_c, humidity_pct, wind_speed_ms, precipitation_mm, weather_code"
private const val AIR_COLUMNS = "local_date, slot, european_aqi, pm2_5_ugm3, uv_index, alder_pollen, birch_pollen, grass_pollen"
private const val SEA_COLUMNS = "local_date, slot, sea_surface_temperature_c"
private const val PRECIPITATION_COLUMNS = "local_date, precip_mm, snow_cm"
private const val SUNSHINE_COLUMNS = "local_date, sunshine_s"
private const val PICTURE_COLUMNS = "local_date, slot, layer, bbox, storage_path"
private const val CITY_COLUMNS = "id, name, admin1, country, lat, lon, timezone"
private const val EMAIL_COLUMNS = "enabled, timezone, send_hour, daily, weekly, weekly_day, digest_city_ids"
private const val ALERT_COLUMNS = "id, city_id, metric, condition, slot, min_value, max_value, created_at"
private const val WEBCAM_COLUMNS = "webcam_id, webcam_title, webcam_page_url, webcam_player_url, webcam_status"

/** An answer can take longer than any other reply. */
private val CHAT_TIMEOUT = 30.seconds

/** The private bucket with the pictures' files, and how many seconds the address of one works. */
private const val PICTURE_BUCKET = "city-pictures"
private const val PICTURE_SECONDS = 3600

/** PostgREST's and Postgres's codes for a table that isn't there. */
private val MISSING_TABLE = setOf("PGRST205", "42P01")
private const val PAGE_SIZE = 1000
private const val MAX_PAGES = 10

/** The most a sign-out may take once it is its turn. A sign-in waits for it, so it is shorter than [REPLY_TIMEOUT]. */
private val SIGN_OUT_TIMEOUT = 10.seconds

private val REDIRECT = "redirect_to" to SupabaseConfig.WEBSITE

/** Supabase Auth's codes, sent with a 403, for a token whose session is gone. */
private val ENDED_CODES = setOf("session_not_found", "session_expired", "bad_jwt")
private val SESSION_JSON = Json { ignoreUnknownKeys = true }

/** A session this close to its end is refreshed before it is used. */
private const val REFRESH_SECONDS_BEFORE_END = 60L

fun createBackend(context: Context): Backend {
    val engine = OkHttp.create()
    val pictures = CachedPictures(context.applicationContext, engine)
    return SupabaseBackend(engine, SessionStore.inPreferences(context.applicationContext), writeEngine = writeEngine(), pictures = pictures)
}

/**
 * supabase-kt with its background session handling turned off. Left on, it reads and refreshes the session by itself,
 * ends a rejected session silently, and keeps the session when sign-out can't reach the server. Here the session is
 * refreshed just before a request that needs it, so every outcome has a caller to report it to.
 */
internal class SupabaseBackend(
    engine: HttpClientEngine,
    private val sessions: SessionManager,
    private val now: () -> Instant = Instant::now,
    background: CoroutineDispatcher = Dispatchers.Default,
    /** One that never sends again by itself. No default, so that nothing takes [engine] for it unnoticed. */
    writeEngine: HttpClientEngine,
    override val pictures: PictureStore,
) : Backend {
    /** Set from the moment of signing out until it is done: a session that arrives in between isn't stored. */
    @Volatile
    private var signingOut = false

    /** Counts refreshes that got no usable reply, so callers that waited for one don't each wait for their own. */
    @Volatile
    private var failedRefreshes = 0

    /**
     * Counts sign-ins and sign-outs. A write belongs to the number it started with: once that has changed, it isn't sent,
     * its late reply shows nothing, and no session it got is stored.
     */
    private val generation = AtomicInteger()

    /** The writes that are running, each with its generation, so a write left by an earlier account blocks nobody. */
    private val running = ConcurrentHashMap.newKeySet<Pair<Int, String>>()
    private val writer = WriteClient(writeEngine)

    /** Outlives whoever asked: a request on its way can't be taken back, so it goes on to its outcome. */
    private val writes = CoroutineScope(SupervisorJob() + background)

    private val storage = object : SessionManager by sessions {
        override suspend fun saveSession(session: UserSession) {
            if (!signingOut) sessions.saveSession(session)
        }
    }
    private val client: SupabaseClient = createSupabaseClient(SupabaseConfig.URL, SupabaseConfig.ANON_KEY) {
        httpEngine = engine
        coroutineDispatcher = background
        requestTimeout = REPLY_TIMEOUT
        // Its error messages can include the user's email address.
        defaultLogLevel = LogLevel.NONE
        install(Auth) {
            sessionManager = storage
            codeVerifierCache = MemoryCodeVerifierCache()
            autoLoadFromStorage = false
            alwaysAutoRefresh = false
            enableLifecycleCallbacks = false
        }
        install(Postgrest) { maxRetries = 0 }
        // It only signs addresses. The setting is for uploads, whose own store would be a file on the phone.
        install(Storage) { resumable { cache = MemoryResumableCache() } }
    }
    private val auth = client.auth
    private val sessionLock = Mutex()

    override val demo: WeatherRepository = DemoRepository(engine)
    override val account: AccountRepository = SignedInRepository()
    override val places: PlaceSearch = OpenMeteoPlaces(engine)
    override val assistant: Assistant = ChatFunction()

    override suspend fun restoreSession(): Boolean = sessionLock.withLock {
        // supabase-kt marks itself signed out once it has started, which mustn't happen after the session is in place.
        auth.awaitInitialization()
        auth.loadFromStorage(autoRefresh = false)
    }

    override suspend fun signIn(email: String, password: String): SignInResult = try {
        // The time starts after the wait, so a sign-out that is still running doesn't use it up.
        sessionLock.withLock {
            withTimeout(REPLY_TIMEOUT) {
                auth.signInWith(Email) {
                    this.email = email
                    this.password = password
                }
            }
            generation.incrementAndGet()
        }
        SignInResult.Success
    } catch (e: RestException) {
        signInError(e)
    } catch (_: TimeoutCancellationException) {
        SignInResult.Unreachable
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        SignInResult.Unreachable
    }

    private suspend fun signInError(e: RestException): SignInResult {
        val code = (e as? AuthRestException)?.errorCode
        val message = serverMessage(e)
        return when {
            code == AuthErrorCode.EmailNotConfirmed || message?.contains("not confirmed", ignoreCase = true) == true ->
                SignInResult.Unconfirmed
            code == AuthErrorCode.InvalidCredentials || message?.contains("invalid login credentials", ignoreCase = true) == true ->
                SignInResult.WrongDetails
            // The website's client counts these as network errors too.
            e.statusCode in 502..504 || message == null -> SignInResult.Unreachable
            else -> SignInResult.ServerError(message)
        }
    }

    /** The message in the reply itself: supabase-kt adds the error code to it, or drops it when there is no code. */
    private suspend fun serverMessage(e: RestException): String? {
        val body = runCatching { parseJson(e.response.bodyAsText()) as? JsonObject }.getOrNull() ?: return null
        return listOf("msg", "message", "error_description", "error").firstNotNullOfOrNull { body.text(it) }
    }

    override suspend fun signOut() = withContext(NonCancellable) {
        signingOut = true
        generation.incrementAndGet()
        // Off the disk first, so the session is gone even if the app is closed during the call.
        runCatching { sessions.deleteSession() }
        // One lock for all of it: a sign-in made meanwhile comes after, and keeps its session.
        sessionLock.withLock {
            try {
                // Again, for a refresh that was already saving.
                runCatching { sessions.deleteSession() }
                withTimeout(SIGN_OUT_TIMEOUT) {
                    // An ended token can't sign out the website's sessions.
                    val session = auth.currentSessionOrNull()
                    if (session != null && !session.isUsable()) refresh(session)
                    auth.signOut(SignOutScope.GLOBAL)
                }
            } catch (_: Exception) {
                // The phone's session is removed below either way.
            } finally {
                try {
                    auth.clearSession()
                } finally {
                    signingOut = false
                }
            }
        }
    }

    private fun UserSession.isUsable(): Boolean =
        Instant.ofEpochMilli(expiresAt.toEpochMilliseconds()).isAfter(now().plusSeconds(REFRESH_SECONDS_BEFORE_END))

    /**
     * Makes sure there is a session that hasn't ended, refreshing it when needed. [rejected] is an access token the
     * server has just refused.
     */
    private suspend fun freshen(rejected: String? = null): Loaded<Unit> {
        val failedBefore = failedRefreshes
        return sessionLock.withLock {
            val session = auth.currentSessionOrNull()
            when {
                session == null -> Loaded.SessionEnded
                session.accessToken != rejected && session.isUsable() -> Loaded.Success(Unit)
                // The refresh this caller was waiting for failed. A later call tries again.
                failedRefreshes != failedBefore -> Loaded.Failed
                // Not cancellable: leaving a screen mid-refresh would lose the new token after the old one was used up.
                else -> withContext(NonCancellable) { refresh(session) }
            }
        }
    }

    /** Swaps the session for a new one. Call it with [sessionLock] held. */
    private suspend fun refresh(session: UserSession): Loaded<Unit> = try {
        withTimeout(REPLY_TIMEOUT) { auth.importSession(auth.refreshSession(session.refreshToken), autoRefresh = false) }
        Loaded.Success(Unit)
    } catch (e: Exception) {
        if (e is RestException && e.statusCode in 400..499 && e.statusCode != 408 && e.statusCode != 429) {
            auth.clearSession()
            Loaded.SessionEnded
        } else {
            failedRefreshes++
            Loaded.Failed
        }
    }

    /** Runs a request with a live session. A 401 gets one refresh and one more try. */
    private suspend fun <T> authorized(request: suspend (userId: String) -> T): Loaded<T> {
        var rejected: String? = null
        repeat(2) {
            when (val state = freshen(rejected)) {
                is Loaded.Success -> Unit
                is Loaded.Failed, is Loaded.SessionEnded, is Loaded.Gone -> return state
            }
            val session = auth.currentSessionOrNull() ?: return Loaded.SessionEnded
            val userId = session.user?.id ?: return Loaded.Failed
            try {
                return Loaded.Success(withTimeout(REPLY_TIMEOUT) { request(userId) })
            } catch (e: RestException) {
                if (e.statusCode != 401) return Loaded.Failed
                rejected = session.accessToken
            } catch (_: TimeoutCancellationException) {
                return Loaded.Failed
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                return Loaded.Failed
            }
        }
        return Loaded.Failed
    }

    // --- Writes ---

    /**
     * Runs [write] unless the same [action] is already running, also when the caller of that one has gone. It is handed the
     * generation it belongs to, and its outcome is dropped when that has passed.
     */
    private suspend fun once(action: String, write: suspend (account: Int) -> WriteResult): WriteResult {
        val account = generation.get()
        if (!running.add(account to action)) return WriteResult.Ignored
        val result = writes.async {
            try {
                write(account)
            } finally {
                running.remove(account to action)
            }
        }
        return result.await().takeIf { generation.get() == account } ?: WriteResult.Ignored
    }

    /** A live session of the account that asked, never of one that signed in since. */
    private suspend fun sessionOf(account: Int): Loaded<UserSession> {
        when (val state = freshen()) {
            is Loaded.Success -> Unit
            is Loaded.Failed, is Loaded.SessionEnded, is Loaded.Gone -> return state
        }
        return sessionLock.withLock {
            auth.currentSessionOrNull()?.takeIf { generation.get() == account }?.let { Loaded.Success(it) } ?: Loaded.SessionEnded
        }
    }

    /**
     * After a refused token: true when the session has ended. Otherwise it was refreshed, for the user's next try. The
     * write itself isn't sent again.
     */
    private suspend fun hasEnded(refused: UserSession) = freshen(rejected = refused.accessToken) is Loaded.SessionEnded

    /** Keeps a session from a sign-in or sign-up reply. Call it with [sessionLock] held. Not cancellable, as for a refresh. */
    private suspend fun keep(session: UserSession) = withContext(NonCancellable) { auth.importSession(session, autoRefresh = false) }

    override fun email(): String? = auth.currentSessionOrNull()?.user?.email

    override suspend fun signUp(email: String, password: String, confirm: String): SignUpResult {
        val address = email.trim()
        (emailProblem(address) ?: passwordProblem(password, confirm))?.let { return SignUpResult.Done(WriteResult.Failed(it)) }
        var signedIn = false
        val result = once("sign up") { account ->
            sessionLock.withLock {
                val reply = writer.auth(HttpMethod.Post, "signup", REDIRECT, buildJsonObject {
                    put("email", address)
                    put("password", password)
                    putJsonObject("data") {}
                    putJsonObject("gotrue_meta_security") {}
                })
                when {
                    reply is Reply.Lost -> WriteResult.Unknown("${AccountText.NETWORK} ${AccountText.ACCOUNT_MAY_EXIST}")
                    reply !is Reply.Answered || !reply.ok -> authFailure(reply)
                    else -> {
                        val session = reply.session()
                        if (session != null && generation.get() == account) {
                            keep(session)
                            generation.incrementAndGet()
                            signedIn = true
                        }
                        WriteResult.Success(AccountText.CHECK_EMAIL)
                    }
                }
            }
        }
        return if (signedIn) SignUpResult.SignedIn else SignUpResult.Done(result)
    }

    override suspend fun resendConfirmation(email: String): WriteResult {
        val address = email.trim()
        emailProblem(address)?.let { return WriteResult.Failed(it) }
        return once("resend") {
            val reply = writer.auth(HttpMethod.Post, "resend", REDIRECT, buildJsonObject {
                put("email", address)
                put("type", "signup")
                putJsonObject("gotrue_meta_security") {}
            })
            when {
                reply is Reply.Lost -> WriteResult.Unknown(AccountText.NETWORK)
                reply is Reply.Answered && reply.ok -> WriteResult.Success(AccountText.RESENT)
                else -> authFailure(reply)
            }
        }
    }

    override suspend fun requestReset(email: String): WriteResult {
        val address = email.trim()
        emailProblem(address)?.let { return WriteResult.Failed(it) }
        return once("reset") {
            val reply = writer.auth(HttpMethod.Post, "recover", REDIRECT, buildJsonObject {
                put("email", address)
                putJsonObject("gotrue_meta_security") {}
            })
            when (reply) {
                is Reply.Lost -> WriteResult.Unknown(AccountText.NETWORK)
                is Reply.NotSent -> WriteResult.Failed(AccountText.NETWORK)
                // The same for every answer, so it doesn't tell whether the address has an account.
                is Reply.Answered -> WriteResult.Success(AccountText.RESET_SENT)
            }
        }
    }

    /**
     * The new session replaces the old one before the password changes, because the server then ends every session but the
     * one that asked. A lost reply so leaves the phone with the session that works either way.
     */
    override suspend fun changePassword(current: String, password: String, confirm: String): WriteResult {
        if (current.isEmpty()) return WriteResult.Failed(AccountText.CURRENT_NEEDED)
        passwordProblem(password, confirm)?.let { return WriteResult.Failed(it) }
        return once("change password") { account ->
            // One lock for the check and its session: a sign-out made meanwhile comes after, and ends both on the server.
            val session = sessionLock.withLock {
                val email = auth.currentSessionOrNull()?.takeIf { generation.get() == account }?.user?.email
                    ?: return@once WriteResult.SessionEnded
                val reply = writer.auth(HttpMethod.Post, "token", "grant_type" to "password", buildJsonObject {
                    put("email", email)
                    put("password", current)
                    putJsonObject("gotrue_meta_security") {}
                })
                if (reply !is Reply.Answered) return@once WriteResult.Failed(AccountText.NETWORK)
                if (!reply.ok) return@once if (reply.isWrongPassword) WriteResult.Failed(AccountText.WRONG_CURRENT) else authFailure(reply)
                val session = reply.session() ?: return@once WriteResult.Failed(AccountText.NETWORK)
                if (generation.get() != account) return@once WriteResult.Ignored
                keep(session)
                session
            }
            if (generation.get() != account) return@once WriteResult.Ignored
            val reply = writer.auth(HttpMethod.Put, "user", null, buildJsonObject { put("password", password) }, session.accessToken)
            when {
                reply is Reply.Lost -> WriteResult.Unknown("${AccountText.NETWORK} ${AccountText.PASSWORD_MAY_HAVE_CHANGED}")
                reply is Reply.Answered && reply.ok -> WriteResult.Success(AccountText.PASSWORD_CHANGED)
                reply is Reply.Answered && (reply.status == 401 || reply.code in ENDED_CODES) && hasEnded(session) -> WriteResult.SessionEnded
                else -> authFailure(reply)
            }
        }
    }

    /** The website shows the server's own words, and its connection message when there are none. */
    private fun authFailure(reply: Reply) = WriteResult.Failed((reply as? Reply.Answered)?.message ?: AccountText.NETWORK)

    private val Reply.Answered.isWrongPassword: Boolean
        get() = code == "invalid_credentials" || message?.contains("invalid login credentials", ignoreCase = true) == true

    /** The session in an auth reply. Null without one, or when it is incomplete. */
    private fun Reply.Answered.session(): UserSession? =
        runCatching { SESSION_JSON.decodeFromJsonElement(UserSession.serializer(), body!!) }.getOrNull()
            ?.takeIf { it.accessToken.isNotEmpty() && it.refreshToken.isNotEmpty() && it.user != null }

    private val Change.action: String
        get() = when (this) {
            is Change.Add -> "add"
            is Change.Remove -> "remove ${city.id}"
            is Change.SetUnit -> "unit"
            is Change.SaveEmail -> "email"
            is Change.AddAlert -> "add alert"
            is Change.DeleteAlert -> "delete alert $id"
        }

    private val Change.done: String
        get() = when (this) {
            is Change.Add -> CityText.added(place.name)
            is Change.Remove -> CityText.removed(city.name)
            is Change.SetUnit -> AccountText.UNIT_SAVED
            is Change.SaveEmail -> EmailText.SAVED
            is Change.AddAlert -> EmailText.ADDED
            // The website says nothing: the alert is gone.
            is Change.DeleteAlert -> ""
        }

    /** The website's message for a change that didn't happen. [reply] is null when the server didn't hear of it. */
    private fun Change.failure(reply: Reply.Answered?): WriteResult = WriteResult.Failed(
        when (this) {
            is Change.Add -> when {
                reply?.code == "23505" -> CityText.alreadyListed(place.name)
                reply?.message?.contains("city_limit") == true -> CityText.LIMIT
                else -> CityText.ADD_FAILED
            }
            is Change.Remove -> CityText.REMOVE_FAILED
            is Change.SetUnit -> if (reply == null) AccountText.NETWORK else AccountText.UNIT_FAILED
            is Change.SaveEmail -> EmailText.SAVE_FAILED
            is Change.AddAlert ->
                if (listOf(reply?.message, reply?.body?.text("hint")).any { it?.contains("alert_limit") == true }) EmailText.LIMIT else EmailText.ADD_FAILED
            is Change.DeleteAlert -> EmailText.DELETE_FAILED
        },
    )

    private suspend fun send(change: Change, userId: String, token: String): Reply = when (change) {
        is Change.Add -> writer.rest(HttpMethod.Post, "rpc/follow_city", emptyList(), buildJsonObject {
            val place = change.place
            put("p_id", place.id)
            put("p_name", place.name)
            put("p_admin1", place.admin1)
            put("p_country", place.country.orEmpty())
            put("p_lat", place.lat)
            put("p_lon", place.lon)
            put("p_timezone", place.timezone)
        }, token)
        is Change.Remove ->
            writer.rest(HttpMethod.Delete, "user_cities", listOf("user_id" to "eq.$userId", "city_id" to "eq.${change.city.id}"), null, token)
        is Change.SetUnit -> writer.rest(HttpMethod.Post, "profiles", emptyList(), buildJsonObject {
            put("id", userId)
            put("unit", change.unit.name)
        }, token, prefer = "resolution=merge-duplicates")
        is Change.SaveEmail -> writer.rest(HttpMethod.Post, "notification_settings", listOf("on_conflict" to "user_id"), buildJsonObject {
            val settings = change.settings
            put("user_id", userId)
            put("enabled", settings.enabled)
            put("send_hour", settings.sendHour)
            put("timezone", settings.timezone)
            put("daily", settings.daily)
            put("weekly", settings.weekly)
            put("weekly_day", settings.weeklyDay)
            if (settings.cityIds == null) put("digest_city_ids", JsonNull) else putJsonArray("digest_city_ids") { settings.cityIds.forEach(::add) }
        }, token, prefer = "resolution=merge-duplicates")
        // One object back instead of a list, as the website asks for it.
        is Change.AddAlert -> writer.rest(HttpMethod.Post, "alert_rules", listOf("select" to ALERT_COLUMNS.replace(" ", "")), buildJsonObject {
            val alert = change.alert
            put("user_id", userId)
            put("city_id", alert.cityId)
            put("metric", alert.metric)
            put("condition", alert.condition)
            put("slot", alert.slot)
            put("min_value", alert.min)
            put("max_value", alert.max)
        }, token, prefer = "return=representation", accept = "application/vnd.pgrst.object+json")
        is Change.DeleteAlert ->
            writer.rest(HttpMethod.Delete, "alert_rules", listOf("id" to "eq.${change.id}", "user_id" to "eq.$userId"), null, token)
    }

    /** The signed-in user's own rows, protected by RLS. */
    private inner class SignedInRepository : AccountRepository {
        override suspend fun write(change: Change): WriteResult = once(change.action) { account ->
            val session = when (val state = sessionOf(account)) {
                is Loaded.Success -> state.value
                is Loaded.SessionEnded -> return@once WriteResult.SessionEnded
                is Loaded.Failed, is Loaded.Gone -> return@once change.failure(null)
            }
            val userId = session.user?.id ?: return@once change.failure(null)
            when (val reply = send(change, userId, session.accessToken)) {
                is Reply.NotSent -> change.failure(null)
                is Reply.Lost -> WriteResult.Unknown(CityText.CHECKING)
                is Reply.Answered -> when {
                    reply.ok -> WriteResult.Success(change.done, if (change is Change.AddAlert) reply.body?.toAlert() ?: added(change) else null)
                    reply.status == 401 && hasEnded(session) -> WriteResult.SessionEnded
                    else -> change.failure(reply)
                }
            }
        }

        // The same turn as the write, so nothing can be sent while its outcome is being checked.
        override suspend fun check(change: Change): WriteResult = once(change.action) {
            if (change is Change.AddAlert) return@once when (val alerts = alerts()) {
                is Loaded.Success -> change.madeIn(alerts.value)?.let { WriteResult.Success(change.done, it) } ?: change.failure(null)
                is Loaded.SessionEnded -> WriteResult.SessionEnded
                is Loaded.Failed, is Loaded.Gone -> WriteResult.Unknown(CityText.CHECK_FAILED)
            }
            val happened = when (change) {
                is Change.SaveEmail -> emailSettings().map { it == change.settings }
                is Change.DeleteAlert -> alerts().map { rows -> rows.none { it.id == change.id } }
                is Change.AddAlert -> error("Answered above")
                is Change.Add -> isFollowed(change.place.id)
                is Change.Remove -> isFollowed(change.city.id).map { !it }
                is Change.SetUnit -> savedUnit().map { it == change.unit }
            }
            when (happened) {
                is Loaded.Success -> if (happened.value) WriteResult.Success(change.done) else change.failure(null)
                is Loaded.SessionEnded -> WriteResult.SessionEnded
                is Loaded.Failed, is Loaded.Gone -> WriteResult.Unknown(CityText.CHECK_FAILED)
            }
        }

        private fun <T, R> Loaded<T>.map(transform: (T) -> R): Loaded<R> = when (this) {
            is Loaded.Success -> Loaded.Success(transform(value))
            is Loaded.Failed -> Loaded.Failed
            is Loaded.SessionEnded -> Loaded.SessionEnded
            is Loaded.Gone -> Loaded.Gone
        }

        /** For a reply without the new alert. Null when the list can't be read now either; it is read again with the screen. */
        private suspend fun added(change: Change.AddAlert): AlertRule? = (alerts() as? Loaded.Success)?.value?.let(change::madeIn)

        private suspend fun emailSettings(): Loaded<EmailSettings?> =
            authorized { userId -> select("notification_settings", EMAIL_COLUMNS) { filter { eq("user_id", userId) } } }.map { it.firstOrNull()?.toEmailSettings() }

        private suspend fun alerts(): Loaded<List<AlertRule>> = authorized { userId ->
            select("alert_rules", ALERT_COLUMNS) {
                filter { eq("user_id", userId) }
                order("created_at", Order.ASCENDING)
                order("id", Order.ASCENDING)
            }
        }.map { rows -> rows.mapNotNull { it.toAlert() } }

        override suspend fun emailAccount(): Loaded<EmailAccount> = coroutineScope {
            // Anything but true means not allowed.
            val allowed = async { authorized { (parseJson(client.postgrest.rpc("notify_allowed").data) as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull == true } }
            val settings = async { emailSettings() }
            val alerts = async { alerts() }
            val cities = async {
                authorized { userId ->
                    select("user_cities", "city_id, added_at, cities(id, name)") {
                        filter { eq("user_id", userId) }
                        order("added_at", Order.ASCENDING)
                    }
                }.map { rows -> rows.mapNotNull { (it["cities"] as? JsonObject)?.toCity() }.map { FollowedCity(it.id, it.name) } }
            }
            val isAllowed = allowed.await()
            val stored = settings.await()
            val rules = alerts.await()
            val followed = cities.await()
            when {
                isAllowed is Loaded.Success && stored is Loaded.Success && rules is Loaded.Success && followed is Loaded.Success ->
                    Loaded.Success(EmailAccount(isAllowed.value, stored.value, rules.value, followed.value))
                listOf(isAllowed, stored, rules, followed).any { it is Loaded.SessionEnded } -> Loaded.SessionEnded
                else -> Loaded.Failed
            }
        }

        private suspend fun isFollowed(cityId: Long): Loaded<Boolean> =
            authorized { userId -> select("user_cities", "city_id") { filter { eq("user_id", userId) } } }
                .map { rows -> rows.any { it.long("city_id") == cityId } }

        override fun latest(city: City): Flow<Loaded<CityWithLatest>> = channelFlow {
            var card = CityWithLatest(city, emptyList())
            send(Loaded.Success(card))
            val lock = Mutex()
            fun read(table: String, columns: String, place: (List<JsonObject>) -> CityWithLatest) = launch {
                val rows = authorized { select(table, "city_id, $columns") { filter { eq("city_id", city.id) } } }
                if (rows is Loaded.SessionEnded) return@launch send(rows)
                if (rows !is Loaded.Success) return@launch
                lock.withLock {
                    card = place(rows.value)
                    send(Loaded.Success(card))
                }
            }
            read("latest_readings", READING_COLUMNS) { rows -> card.copy(latest = rows.mapNotNull { it.toReading() }) }
            read("latest_air_quality", AIR_COLUMNS) { rows -> card.copy(weather = card.weather.copy(air = Latest(rows.firstOrNull()?.toAir()))) }
            read("latest_sea_temperature", SEA_COLUMNS) { rows -> card.copy(weather = card.weather.copy(sea = Latest(rows.firstOrNull()?.toSea()))) }
            read("latest_sunshine", SUNSHINE_COLUMNS) { rows -> card.copy(weather = card.weather.copy(sunshine = Latest(rows.firstOrNull()?.toSunshine()))) }
            launch {
                val pictures = latestPictures { filter { eq("city_id", city.id) } } ?: return@launch send(Loaded.SessionEnded)
                lock.withLock {
                    card = card.copy(weather = card.weather.copy(picture = pictures(city.id)))
                    send(Loaded.Success(card))
                }
            }
        }

        /** Each city's newest picture, or null when the session has ended. When the list or its addresses fail, every city's has. */
        private suspend fun latestPictures(query: SelectRequestBuilder.() -> Unit = {}): ((cityId: Long) -> Part<Picture?>)? {
            val rows = when (val reply = authorized { select("latest_pictures", "city_id, $PICTURE_COLUMNS", query) }) {
                is Loaded.Success -> reply.value.mapNotNull { row -> row.long("city_id")?.let { id -> row.toPicture()?.let { id to it } } }
                is Loaded.SessionEnded -> return null
                is Loaded.Failed, is Loaded.Gone -> return { Part.Failed }
            }
            val signed = signed(rows.map { it.second }) ?: return null
            if (signed.failed) return { Part.Failed }
            val byCity = rows.map { it.first }.zip(signed.rows).toMap()
            return { Part.Ready(byCity[it]) }
        }

        /** [rows] in their order, with addresses that work for an hour, all asked for at once. Null when the session has ended. */
        private suspend fun signed(rows: List<Picture>): Pictures? {
            if (rows.isEmpty()) return Pictures(rows)
            return when (val reply = authorized { addresses(rows.map { it.path }) }) {
                is Loaded.Success -> Pictures(rows.map { it.copy(address = reply.value[it.path]) })
                is Loaded.SessionEnded -> null
                is Loaded.Failed, is Loaded.Gone -> Pictures(rows, failed = true)
            }
        }

        /** Not storage-kt's own call, which fails for every file when one of them is missing. */
        @OptIn(SupabaseInternal::class)
        private suspend fun addresses(paths: List<String>): Map<String?, String> {
            val body = buildJsonObject {
                put("expiresIn", PICTURE_SECONDS)
                putJsonArray("paths") { paths.forEach(::add) }
            }
            val files = parseJson(client.storage.api.postJson("object/sign/$PICTURE_BUCKET", body).bodyAsText()) as JsonArray
            return files.objects().mapNotNull { file ->
                file.text("signedURL")?.takeIf { it.startsWith("/object/sign/") }?.let { file.text("path") to "${SupabaseConfig.URL}/storage/v1$it" }
            }.toMap()
        }

        private suspend fun select(table: String, columns: String, query: SelectRequestBuilder.() -> Unit = {}) =
            parseJson(client.postgrest.from(table).select(Columns.raw(columns), query).data).objects()

        /**
         * The optional reads start once the required ones have worked. Their session is then known to be good, so they
         * don't each try to refresh it, and nothing extra is asked when the screen can't show it.
         */
        override fun cities(): Flow<Loaded<CityList>> = channelFlow {
            val reply = loadCities()
            send(reply)
            if (reply !is Loaded.Success) return@channelFlow
            var list = reply.value
            val lock = Mutex()
            fun read(table: String, columns: String, place: (CityWithLatest, JsonObject?) -> CardWeather) = launch {
                val rows = authorized { select(table, "city_id, $columns") }
                if (rows is Loaded.SessionEnded) return@launch send(rows)
                if (rows !is Loaded.Success) return@launch
                val byCity = rows.value.associateBy { it.long("city_id") }
                lock.withLock {
                    list = list.copy(cities = list.cities.map { it.copy(weather = place(it, byCity[it.city.id])) })
                    send(Loaded.Success(list))
                }
            }
            read("latest_air_quality", AIR_COLUMNS) { card, row -> card.weather.copy(air = Latest(row?.toAir())) }
            read("latest_sea_temperature", SEA_COLUMNS) { card, row -> card.weather.copy(sea = Latest(row?.toSea())) }
            read("latest_sunshine", SUNSHINE_COLUMNS) { card, row -> card.weather.copy(sunshine = Latest(row?.toSunshine())) }
            launch {
                val pictures = latestPictures() ?: return@launch send(Loaded.SessionEnded)
                lock.withLock {
                    list = list.copy(cities = list.cities.map { it.copy(weather = it.weather.copy(picture = pictures(it.city.id))) })
                    send(Loaded.Success(list))
                }
            }
        }

        /** The cities in the order they were added. Without the webcams when the server can't give those. */
        private suspend fun followed(userId: String): List<JsonObject> {
            suspend fun rows(columns: String) = select("user_cities", "city_id, added_at, cities($columns)") {
                filter { eq("user_id", userId) }
                order("added_at", Order.ASCENDING)
            }
            return try {
                rows("$CITY_COLUMNS, $WEBCAM_COLUMNS")
            } catch (e: PostgrestRestException) {
                if (e.statusCode == 401) throw e
                rows(CITY_COLUMNS)
            }
        }

        private suspend fun loadCities(): Loaded<CityList> = coroutineScope {
            val unit = async { savedUnit() }
            val followed = async { authorized { userId -> followed(userId) } }
            val latest = async { authorized { select("latest_readings", "city_id, $READING_COLUMNS") } }
            val cityRows = followed.await()
            val readingRows = latest.await()
            val unitReply = unit.await()
            when {
                cityRows is Loaded.Success && readingRows is Loaded.Success -> {
                    val byCity = readingRows.value.groupBy({ it.long("city_id") }, { it.toReading() })
                    val cities = cityRows.value.mapNotNull { (it["cities"] as? JsonObject)?.toCity() }
                    Loaded.Success(
                        CityList(
                            (unitReply as? Loaded.Success)?.value ?: TemperatureUnit.C,
                            cities.map { CityWithLatest(it, byCity[it.id].orEmpty().filterNotNull()) }, unitRead = unitReply is Loaded.Success,
                        ),
                    )
                }
                cityRows is Loaded.SessionEnded || readingRows is Loaded.SessionEnded -> Loaded.SessionEnded
                else -> Loaded.Failed
            }
        }

        /** °F only when the profile says so. A missing row means °C. */
        private suspend fun savedUnit(): Loaded<TemperatureUnit> =
            authorized { userId -> select("profiles", "unit") { filter { eq("id", userId) } } }
                .map { rows -> if (rows.firstOrNull()?.text("unit") == "F") TemperatureUnit.F else TemperatureUnit.C }

        /** The optional reads start after the readings, for the same reason as in [cities]. */
        override fun history(cityId: Long, from: LocalDate, to: LocalDate, pictures: Boolean): Flow<Loaded<HistoryRows>> = channelFlow {
            val period = CityPeriod(cityId, from, to)
            val readings = when (val reply = period.rows("readings", READING_COLUMNS, "source", "slot")) {
                is Loaded.Success -> reply.value.mapNotNull { it.toReading() }
                is Loaded.Failed, is Loaded.SessionEnded, is Loaded.Gone -> return@channelFlow send(reply)
            }
            var weather = Weather(pictures = if (pictures) Part.Loading else Part.NotOffered)
            send(Loaded.Success(HistoryRows(readings, weather)))
            val lock = Mutex()
            fun <T> read(table: String, columns: String, vararg thenBy: String, map: (List<JsonObject>) -> T, place: (Part<T>) -> Weather) = launch {
                var missing = false
                val part = when (val reply = period.rows(table, columns, *thenBy) { missing = true }) {
                    is Loaded.Success -> Part.Ready(map(reply.value))
                    is Loaded.SessionEnded -> return@launch send(reply)
                    is Loaded.Failed, is Loaded.Gone -> if (missing) Part.NotOffered else Part.Failed
                }
                lock.withLock {
                    weather = place(part)
                    send(Loaded.Success(HistoryRows(readings, weather)))
                }
            }
            read("air_quality", AIR_COLUMNS, "slot", map = { it.toAirPeriod() }) { weather.copy(air = it) }
            read("sea_temperature", SEA_COLUMNS, "slot", map = { rows -> rows.mapNotNull { it.toSea() } }) { weather.copy(sea = it) }
            read("daily_precip", PRECIPITATION_COLUMNS, map = { rows -> rows.mapNotNull { it.toPrecipitation() } }) { weather.copy(precipitation = it) }
            read("daily_sunshine", SUNSHINE_COLUMNS, map = { rows -> rows.mapNotNull { it.toSunshine() } }) { weather.copy(sunshine = it) }
            if (pictures) launch {
                val rows = when (val reply = period.rows("city_pictures", PICTURE_COLUMNS, "slot")) {
                    is Loaded.Success -> Part.Ready(signed(reply.value.mapNotNull { it.toPicture() }) ?: return@launch send(Loaded.SessionEnded))
                    is Loaded.SessionEnded -> return@launch send(reply)
                    is Loaded.Failed, is Loaded.Gone -> Part.Failed
                }
                lock.withLock {
                    weather = weather.copy(pictures = rows)
                    send(Loaded.Success(HistoryRows(readings, weather)))
                }
            }
        }

        private inner class CityPeriod(val cityId: Long, val from: LocalDate, val to: LocalDate) {
            /**
             * Every row of [table] in the period, newest date first. [thenBy] names the columns that, after the date, make
             * the order total, so pages can't overlap. [onMissing] hears that the server has no such table.
             */
            suspend fun rows(table: String, columns: String, vararg thenBy: String, onMissing: () -> Unit = {}): Loaded<List<JsonObject>> {
                val all = mutableListOf<JsonObject>()
                for (page in 0 until MAX_PAGES) {
                    val start = page.toLong() * PAGE_SIZE
                    val rows = authorized {
                        try {
                            select(table, columns) {
                                filter {
                                    eq("city_id", cityId)
                                    gte("local_date", from.toString())
                                    lte("local_date", to.toString())
                                }
                                order("local_date", Order.DESCENDING)
                                thenBy.forEach { order(it, Order.ASCENDING) }
                                range(start, start + PAGE_SIZE - 1)
                            }
                        } catch (e: PostgrestRestException) {
                            if (e.code in MISSING_TABLE) onMissing()
                            throw e
                        }
                    }
                    when (rows) {
                        is Loaded.Success -> all += rows.value
                        is Loaded.Failed, is Loaded.SessionEnded, is Loaded.Gone -> return rows
                    }
                    if (rows.value.size < PAGE_SIZE) break
                }
                return Loaded.Success(all)
            }
        }
    }

    /** The website's chat function. A signed-in user's questions count for the account, a visitor's for the network address. */
    private inner class ChatFunction : Assistant {
        override suspend fun ask(turns: List<ChatTurn>, signedIn: Boolean): ChatReply {
            val body = call(turns, signedIn) { return it }
            val answer = body.text("reply")?.takeIf { it.isNotBlank() }
            return when {
                answer != null -> ChatReply.Answer(answer, body.left())
                body.text("error") == "limit" -> ChatReply.Limit(body.resetsAt())
                body.text("error") == "busy" -> ChatReply.Busy(body.resetsAt())
                else -> ChatReply.Unavailable
            }
        }

        override suspend fun questionsLeft(signedIn: Boolean): ChatReply {
            val body = call(emptyList(), signedIn) { return it }
            val left = body.left().takeIf { body.text("error") == null } ?: return ChatReply.Unavailable
            return ChatReply.Left(left, body.resetsAt())
        }

        private suspend inline fun call(turns: List<ChatTurn>, signedIn: Boolean, otherwise: (ChatReply) -> Nothing): JsonObject {
            // Never a visitor's question for a user whose session can't be used just now.
            val token = if (!signedIn) SupabaseConfig.ANON_KEY else when (val session = sessionOf(generation.get())) {
                is Loaded.Success -> session.value.accessToken
                is Loaded.SessionEnded -> otherwise(ChatReply.SessionEnded)
                is Loaded.Failed, is Loaded.Gone -> otherwise(ChatReply.Unavailable)
            }
            val body = buildJsonObject {
                putJsonArray("messages") {
                    turns.forEach { turn ->
                        addJsonObject {
                            put("role", if (turn.byUser) "user" else "assistant")
                            put("content", turn.text)
                        }
                    }
                }
            }
            val reply = writer.function("chat", body, token, CHAT_TIMEOUT)
            return (reply as? Reply.Answered)?.body ?: otherwise(ChatReply.Unavailable)
        }

        private fun JsonObject.left(): Int? = (this["remaining"] as? JsonPrimitive)?.takeIf { !it.isString }?.doubleOrNull?.let { floor(it).toInt().coerceAtLeast(0) }
        private fun JsonObject.resetsAt(): Instant? = text("resets_at")?.let { runCatching { OffsetDateTime.parse(it).toInstant() }.getOrNull() }
    }
}
