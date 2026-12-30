package io.github.treefinderer.weather.data

import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockEngineConfig
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.CoroutineDispatcher
import java.time.Instant

/** A made-up server. Unanswered requests get an empty list. */
class MockServer(dispatcher: CoroutineDispatcher) {
    var respondTo: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData = { json("[]") }

    /** Every request as it arrives. The engine's own history leaves out the ones still waiting for a reply. */
    val requests = mutableListOf<HttpRequestData>()

    val engine = MockEngine(
        MockEngineConfig().apply {
            this.dispatcher = dispatcher
            addHandler {
                requests += it
                respondTo(it)
            }
        },
    )

    fun paths() = requests.map { it.url.encodedPath }
}

fun MockRequestHandleScope.json(body: String, status: Int = 200) =
    respond(body, HttpStatusCode.fromValue(status), headersOf(HttpHeaders.ContentType, "application/json"))

val HttpRequestData.isRefresh get() = url.encodedPath.endsWith("/token") && url.parameters["grant_type"] == "refresh_token"
val HttpRequestData.isRead get() = method == HttpMethod.Get

const val USER = "11111111-2222-3333-4444-555555555555"

/** A token reply as Supabase Auth sends it. The tokens aren't real. */
fun sessionJson(access: String = "access-1", refresh: String = "refresh-1", expiresIn: Int = 3600) =
    """{"access_token":"$access","refresh_token":"$refresh","expires_in":$expiresIn,"token_type":"bearer",
       "user":{"id":"$USER","aud":"authenticated","email":"person@example.com"}}"""

/** Session storage in memory, holding the text the app would write. */
class MemoryStore(var text: String? = null) {
    internal val sessions = SessionStore({ text }, { text = it })
}

/** What an earlier launch would have stored. */
fun storedSession(expires: Instant) =
    sessionJson().dropLast(1) + ""","expiresAt":"$expires"}"""
