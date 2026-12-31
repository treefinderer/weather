package io.github.treefinderer.weather.data

import io.github.treefinderer.weather.calc.CityText
import io.github.treefinderer.weather.model.Place
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.Url
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.IOException

/** Spec 0029, phase 4: `search` and `runSearch` in cities.js. */
@OptIn(ExperimentalCoroutinesApi::class)
class CitySearchTest {
    private fun place(id: Long, name: String) = Place(id, name, null, "Norway", 1.0, 2.0, "Europe/Oslo")

    /** Answers with one place named after the query, when [answers] says so. */
    private class Finder(val answers: suspend (String) -> List<Place>?) : PlaceSearch {
        val asked = mutableListOf<String>()
        override suspend fun find(query: String): List<Place>? {
            asked += query
            return answers(query)
        }
    }

    private fun TestScope.search(answers: suspend (String) -> List<Place>? = { listOf(place(1, it)) }): Pair<CitySearch, Finder> {
        val finder = Finder(answers)
        return CitySearch(this, finder) to finder
    }

    @Test
    fun `the request and the website's messages`() = runTest {
        val server = MockServer(StandardTestDispatcher(testScheduler))
        val search = CitySearch(this, OpenMeteoPlaces(server.engine))
        val rows = parseJson(File(System.getProperty("parityFixture")!!).readText()).jsonObject.getValue("phase4").jsonObject["searches"].objects()
        rows.forEach { row ->
            val text = row.getValue("text").jsonPrimitive.content
            val reply = row["reply"]
            server.requests.clear()
            server.respondTo = {
                when {
                    reply is JsonObject -> json(reply.toString())
                    row.text("reply") == "offline" -> throw IOException("offline")
                    else -> json("{}", row.long("reply")!!.toInt())
                }
            }
            search.type(text)
            search.submit()
            advanceUntilIdle()
            val asked = row.text("asked")
            if (asked == null) assertEquals(emptyList<String>(), server.paths()) else {
                val request = server.requests.single()
                assertEquals(HttpMethod.Get, request.method)
                assertEquals(Url(asked).host to Url(asked).encodedPath, request.url.host to request.url.encodedPath)
                assertEquals(text, Url(asked).parameters.entries(), request.url.parameters.entries())
                assertFalse("spaces as the website sends them", "+" in request.url.encodedQuery)
                assertNull(request.headers["apikey"])
                assertNull(request.headers[HttpHeaders.Authorization])
            }
            assertEquals(text, row.getValue("message").jsonPrimitive.content, search.state.value.message)
            assertEquals(text, row.getValue("announcement").jsonPrimitive.content, search.state.value.announcement)
            assertEquals(text, (row["places"] as List<*>).size, search.state.value.places.size)
        }
        assertEquals(7, rows.size)
    }

    @Test
    fun `replies that aren't results`() = runTest {
        val server = MockServer(StandardTestDispatcher(testScheduler))
        val places = OpenMeteoPlaces(server.engine)
        listOf("[]", "{}", """{"results":null}""", """{"results":{}}""").forEach { body ->
            server.respondTo = { json(body) }
            assertEquals(body, emptyList<Place>(), places.find("oslo"))
        }
        server.respondTo = { json("<html>") }
        assertNull(places.find("oslo"))
        server.respondTo = { awaitCancellation() }
        val start = currentTime
        assertNull(places.find("oslo"))
        assertEquals(10_000, currentTime - start)
    }

    @Test
    fun `fast typing is one search, after a pause of 300 ms`() = runTest {
        val (search, finder) = search()
        listOf("B", "Be", "Ber", "Berg").forEach { search.type(it); advanceTimeBy(100) }
        advanceTimeBy(199)
        assertEquals(emptyList<String>(), finder.asked)
        advanceTimeBy(2)
        assertEquals(listOf("Berg"), finder.asked)
        advanceUntilIdle()
        search.submit()
        search.type("Berg ")
        advanceUntilIdle()
        assertEquals("the same text again sends nothing", listOf("Berg"), finder.asked)
    }

    @Test
    fun `a late reply for an earlier text is ignored`() = runTest {
        val (search, finder) = search { delay(if (it == "Be") 5_000 else 100); listOf(place(1, it)) }
        search.type("Be")
        advanceTimeBy(400)
        assertTrue(search.state.value.searching)
        search.type("Ber")
        advanceUntilIdle()
        assertEquals(listOf("Be", "Ber"), finder.asked)
        assertEquals(listOf("Ber"), search.state.value.places.map { it.name })

        // Back to the text on show while a longer one is still being searched for.
        search.type("Be")
        advanceTimeBy(400)
        search.type("Ber")
        advanceUntilIdle()
        assertEquals(listOf("Be", "Ber", "Be"), finder.asked)
        assertEquals(listOf("Ber"), search.state.value.places.map { it.name })
        assertFalse(search.state.value.searching)
    }

    @Test
    fun `a short text or clearing drops the places, the message and the running search`() = runTest {
        val (search, finder) = search { delay(1_000); if (it == "zz") emptyList() else listOf(place(1, it)) }
        search.type("Oslo")
        advanceUntilIdle()
        assertEquals("1 suggestion available.", search.state.value.announcement)
        search.type("O")
        assertEquals(SearchState("O"), search.state.value)
        advanceUntilIdle()
        assertEquals("no message while typing", SearchState("O"), search.state.value)
        search.submit()
        assertEquals(CityText.SHORT, search.state.value.message)

        search.type("zz")
        search.submit()
        runCurrent()
        search.clear()
        advanceUntilIdle()
        assertEquals(SearchState(), search.state.value)
        assertEquals(listOf("Oslo", "zz"), finder.asked)
    }
}
