package io.github.treefinderer.weather.data

import android.content.Context
import io.github.jan.supabase.SupabaseClient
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
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.query.Columns
import io.github.jan.supabase.postgrest.query.Order
import io.github.jan.supabase.postgrest.query.request.SelectRequestBuilder
import io.github.treefinderer.weather.model.CityList
import io.github.treefinderer.weather.model.CityWithLatest
import io.github.treefinderer.weather.model.Reading
import io.github.treefinderer.weather.model.TemperatureUnit
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.statement.bodyAsText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonObject
import java.time.Instant
import java.time.LocalDate
import kotlin.time.Duration.Companion.seconds

/** How long the app waits for any reply. */
internal val REPLY_TIMEOUT = 20.seconds

private const val READING_COLUMNS =
    "source, slot, local_date, temperature_c, feels_like_c, humidity_pct, wind_speed_ms, precipitation_mm, weather_code"
private const val PAGE_SIZE = 1000
private const val MAX_PAGES = 10

/** The most a sign-out may take once it is its turn. A sign-in waits for it, so it is shorter than [REPLY_TIMEOUT]. */
private val SIGN_OUT_TIMEOUT = 10.seconds

/** A session this close to its end is refreshed before it is used. */
private const val REFRESH_SECONDS_BEFORE_END = 60L

fun createBackend(context: Context): Backend =
    SupabaseBackend(OkHttp.create(), SessionStore.inPreferences(context.applicationContext))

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
) : Backend {
    /** Set from the moment of signing out until it is done: a session that arrives in between isn't stored. */
    @Volatile
    private var signingOut = false

    /** Counts refreshes that got no usable reply, so callers that waited for one don't each wait for their own. */
    @Volatile
    private var failedRefreshes = 0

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
    }
    private val auth = client.auth
    private val sessionLock = Mutex()

    override val demo: WeatherRepository = DemoRepository(engine)
    override val account: WeatherRepository = AccountRepository()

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

    /** The signed-in user's own rows, protected by RLS. Only selects. */
    private inner class AccountRepository : WeatherRepository {
        private suspend fun select(table: String, columns: String, query: SelectRequestBuilder.() -> Unit = {}) =
            parseJson(client.postgrest.from(table).select(Columns.raw(columns), query).data).objects()

        override suspend fun cities(): Loaded<CityList> = coroutineScope {
            val unit = async { unit() }
            val followed = async {
                authorized { userId ->
                    select("user_cities", "city_id, added_at, cities(id, name, admin1, country, lat, lon, timezone)") {
                        filter { eq("user_id", userId) }
                        order("added_at", Order.ASCENDING)
                    }
                }
            }
            val latest = async { authorized { select("latest_readings", "city_id, $READING_COLUMNS") } }
            val cityRows = followed.await()
            val readingRows = latest.await()
            val chosenUnit = unit.await()
            when {
                cityRows is Loaded.Success && readingRows is Loaded.Success -> {
                    val byCity = readingRows.value.groupBy({ it.long("city_id") }, { it.toReading() })
                    val cities = cityRows.value.mapNotNull { (it["cities"] as? JsonObject)?.toCity() }
                    Loaded.Success(CityList(chosenUnit, cities.map { CityWithLatest(it, byCity[it.id].orEmpty().filterNotNull()) }))
                }
                cityRows is Loaded.SessionEnded || readingRows is Loaded.SessionEnded -> Loaded.SessionEnded
                else -> Loaded.Failed
            }
        }

        /** °F only when the profile says so; a missing row or a failed read means °C. */
        private suspend fun unit(): TemperatureUnit {
            val rows = authorized { userId -> select("profiles", "unit") { filter { eq("id", userId) } } }
            val unit = (rows as? Loaded.Success)?.value?.firstOrNull()?.text("unit")
            return if (unit == "F") TemperatureUnit.F else TemperatureUnit.C
        }

        override suspend fun history(cityId: Long, from: LocalDate, to: LocalDate): Loaded<List<Reading>> {
            val all = mutableListOf<Reading>()
            for (page in 0 until MAX_PAGES) {
                val start = page.toLong() * PAGE_SIZE
                val rows = authorized {
                    select("readings", READING_COLUMNS) {
                        filter {
                            eq("city_id", cityId)
                            gte("local_date", from.toString())
                            lte("local_date", to.toString())
                        }
                        // source and slot make the order total, so pages can't overlap.
                        order("local_date", Order.DESCENDING)
                        order("source", Order.ASCENDING)
                        order("slot", Order.ASCENDING)
                        range(start, start + PAGE_SIZE - 1)
                    }
                }
                when (rows) {
                    is Loaded.Success -> all += rows.value.mapNotNull { it.toReading() }
                    is Loaded.Failed, is Loaded.SessionEnded, is Loaded.Gone -> return rows
                }
                if (rows.value.size < PAGE_SIZE) break
            }
            return Loaded.Success(all)
        }
    }
}
