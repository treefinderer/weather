package io.github.treefinderer.weather.data

import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.content.ByteArrayContent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonObject
import okhttp3.ConnectionPool
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLHandshakeException
import kotlin.time.Duration

/** What became of a request that changes something. */
internal sealed interface Reply {
    /** No toString of its own: a body can hold tokens. */
    class Answered(val status: Int, val body: JsonObject?) : Reply {
        val ok: Boolean get() = status in 200..299

        /** The server's error code, in the older or the newer form of Supabase Auth's replies, or PostgREST's. */
        val code: String? get() = body?.text("error_code") ?: body?.text("code")
        val message: String? get() = body?.let { b -> listOf("msg", "message", "error_description", "error").firstNotNullOfOrNull(b::text) }
    }

    /** No connection was made, so the server can't have seen it. */
    data object NotSent : Reply

    /** Sent, or perhaps sent, without an answer from the server itself. */
    data object Lost : Reply
}

/** These come from a gateway that got no answer from the server behind it. */
private val NO_ANSWER = setOf(408) + (502..504) + (520..527)

/**
 * Sends each request exactly once. It isn't supabase-kt, whose calls take whichever session is current when they are sent
 * and can store one when they end: here the caller names the token, and nothing is stored.
 */
internal class WriteClient(engine: HttpClientEngine) {
    private val http = HttpClient(engine) {
        expectSuccess = false
        followRedirects = false
    }

    /** To Supabase Auth, as the website's supabase-js does it, except that it never sends a PKCE challenge. */
    suspend fun auth(method: HttpMethod, path: String, query: Pair<String, String>?, body: JsonObject, token: String = SupabaseConfig.ANON_KEY) =
        send(method, "auth/v1/$path", listOfNotNull(query), body, token, listOf("X-Supabase-Api-Version" to "2024-01-01"))

    /** To the database, as [token]'s user. */
    suspend fun rest(
        method: HttpMethod, path: String, query: List<Pair<String, String>>, body: JsonObject?, token: String, prefer: String? = null, accept: String? = null,
    ) = send(method, "rest/v1/$path", query, body, token, listOfNotNull(prefer?.let { "Prefer" to it }, accept?.let { HttpHeaders.Accept to it }))

    /** To the function [name]. */
    suspend fun function(name: String, body: JsonObject, token: String, timeout: Duration) =
        send(HttpMethod.Post, "functions/v1/$name", emptyList(), body, token, timeout = timeout)

    private suspend fun send(
        method: HttpMethod, path: String, query: List<Pair<String, String>>, body: JsonObject?, token: String,
        extra: List<Pair<String, String>> = emptyList(), timeout: Duration = REPLY_TIMEOUT,
    ): Reply = try {
        withTimeout(timeout) {
            val response = http.request("${SupabaseConfig.URL}/$path") {
                this.method = method
                header("apikey", SupabaseConfig.ANON_KEY)
                header(HttpHeaders.Authorization, "Bearer $token")
                extra.forEach { (name, value) -> header(name, value) }
                query.forEach { (name, value) -> parameter(name, value) }
                // Bytes, because Ktor's text content shows the start of its text in toString.
                body?.let { setBody(ByteArrayContent(it.toString().toByteArray(), ContentType.Application.Json)) }
            }
            val status = response.status.value
            if (status in NO_ANSWER) Reply.Lost else Reply.Answered(status, readObject(response.bodyAsText()))
        }
    } catch (_: TimeoutCancellationException) {
        Reply.Lost
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        if (e.isBeforeSending()) Reply.NotSent else Reply.Lost
    }

    private fun readObject(text: String): JsonObject? = runCatching { parseJson(text) as? JsonObject }.getOrNull()

    /** Ktor's connect timeout is a ConnectException too. */
    private fun Throwable.isBeforeSending(): Boolean = generateSequence(this) { it.cause }.take(5).any {
        it is UnknownHostException || it is ConnectException || it is NoRouteToHostException || it is SSLHandshakeException
    }
}

/**
 * OkHttp sends a request again by itself when a connection breaks, or when a 503 says to, even one that changes something.
 * This engine doesn't. Without kept connections, a write also never starts on one the server has already closed.
 */
internal fun writeEngine(): HttpClientEngine = OkHttp.create {
    config {
        retryOnConnectionFailure(false)
        connectionPool(ConnectionPool(0, 1, TimeUnit.SECONDS))
        // The client's own limit covers the whole request. OkHttp's would give up on a slow answer after 10 seconds.
        readTimeout(0, TimeUnit.MILLISECONDS)
        writeTimeout(0, TimeUnit.MILLISECONDS)
        // "Retry-After: 0" on a 503 is OkHttp's other reason to send again.
        addNetworkInterceptor { chain -> chain.proceed(chain.request()).newBuilder().removeHeader("Retry-After").build() }
    }
}
