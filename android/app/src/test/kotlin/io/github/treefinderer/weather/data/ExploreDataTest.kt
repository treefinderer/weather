package io.github.treefinderer.weather.data

import android.content.SharedPreferences
import io.github.treefinderer.weather.FakeMemory
import io.github.treefinderer.weather.FakePictures
import io.github.treefinderer.weather.FakeRepository
import io.github.treefinderer.weather.Samples
import io.github.treefinderer.weather.calc.Activity
import io.github.treefinderer.weather.calc.CityGame
import io.github.treefinderer.weather.calc.GameCity
import io.github.treefinderer.weather.calc.GameRequest
import io.github.treefinderer.weather.calc.GameScore
import io.github.treefinderer.weather.calc.GameView
import io.github.treefinderer.weather.calc.endingOn
import io.github.treefinderer.weather.model.Part
import io.github.treefinderer.weather.model.Period
import io.github.treefinderer.weather.model.SourceChoice
import java.time.Instant
import java.time.LocalDate
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The game's readings from the existing calls, and what the Explore cards store. */
@OptIn(ExperimentalCoroutinesApi::class)
class ExploreDataTest {
    private val range = Period.WEEK.endingOn(LocalDate.of(2026, 12, 29))

    private fun request(vararg ids: Long): GameRequest {
        val game = CityGame(FakeMemory())
        game.show(GameView(ids[0], range, SourceChoice.AVERAGE, ids.map { GameCity(it, "City $it") }))
        return game.play()!!
    }

    @Test
    fun `cities load at once, and one that fails or is gone leaves the others`() = runTest {
        val repository = FakeRepository()
        repository.onHistory = {
            delay(1000)
            when (it.cityId) { 2L -> Loaded.Failed; 3L -> Loaded.Gone; else -> Loaded.Success(Samples.readings(it.from, it.to)) }
        }
        val ready = Part.Ready(Samples.readings(range.from, range.to))
        val own = Part.Ready(ready.value.take(1))
        val shown = repository.gameReadings(request(1, 2, 3, 4)) { if (it == 1L) own else null }
        assertEquals(mapOf(1L to own, 2L to Part.Failed, 3L to Part.Failed, 4L to ready), shown)
        assertEquals("the city on show isn't asked for", listOf(2L, 3L, 4L), repository.historyRequests.map { it.cityId })
        assertEquals(setOf(range.from to range.to), repository.historyRequests.map { it.from to it.to }.toSet())
        assertEquals(1000, currentTime)
    }

    @Test
    fun `an ended session gives nothing`() = runTest {
        val repository = FakeRepository()
        repository.onHistory = { if (it.cityId == 2L) Loaded.SessionEnded else Loaded.Success(emptyList()) }
        assertNull(repository.gameReadings(request(1, 2)))
    }

    @Test
    fun `signed in, only readings are asked for`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val server = MockServer(dispatcher)
        val backend = SupabaseBackend(server.engine, MemoryStore(storedSession(Instant.now().plusSeconds(3000))).sessions, Instant::now, dispatcher, server.engine, FakePictures())
        backend.restoreSession()
        assertEquals(mapOf(1L to Part.Ready(emptyList<Nothing>()), 2L to Part.Ready(emptyList())), backend.account.gameReadings(request(1, 2)))
        advanceUntilIdle()
        assertEquals(listOf("/rest/v1/readings", "/rest/v1/readings"), server.paths())
    }

    @Test
    fun `in the demo, only the demo function is asked`() = runTest {
        val server = MockServer(StandardTestDispatcher(testScheduler))
        server.respondTo = { if (it.url.parameters["city"] == "2") json("{}", 404) else json("""{"readings":[]}""") }
        assertEquals(mapOf(1L to Part.Ready(emptyList<Nothing>()), 2L to Part.Failed), DemoRepository(server.engine).gameReadings(request(1, 2)))
        assertEquals(listOf("/functions/v1/demo", "/functions/v1/demo"), server.paths())
    }

    @Test
    fun `the activity and the score are stored, and odd values count as none`() {
        val stored = mutableMapOf<String, Any?>()
        fun memory() = ExplorePreferences(MapPreferences(stored))
        assertEquals(Activity.RUN to null, memory().activity to memory().score)
        memory().activity = Activity.STARS
        memory().score = GameScore(0, 7)
        assertEquals("after a restart", Activity.STARS to GameScore(0, 7), memory().activity to memory().score)
        assertEquals("nothing else is stored", mapOf("activity" to "stars", "streak" to 0, "best" to 7), stored)

        stored["activity"] = "swim"
        stored["streak"] = -1
        assertEquals(Activity.RUN to null, memory().activity to memory().score)
        stored["activity"] = 3
        stored["streak"] = "3"
        assertEquals(Activity.RUN to null, memory().activity to memory().score)
        memory().score = null
        assertEquals(setOf("activity"), stored.keys)
    }

    /** Only what [ExplorePreferences] uses. A value of another type throws, as on the phone. */
    private class MapPreferences(private val map: MutableMap<String, Any?>) : SharedPreferences {
        override fun getAll() = map
        override fun getString(key: String, defValue: String?) = if (key in map) map[key] as String? else defValue
        override fun getInt(key: String, defValue: Int) = if (key in map) map[key] as Int else defValue
        override fun contains(key: String) = key in map
        override fun getStringSet(key: String, defValues: MutableSet<String>?) = throw UnsupportedOperationException()
        override fun getLong(key: String, defValue: Long) = throw UnsupportedOperationException()
        override fun getFloat(key: String, defValue: Float) = throw UnsupportedOperationException()
        override fun getBoolean(key: String, defValue: Boolean) = throw UnsupportedOperationException()
        override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
        override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
        override fun edit() = object : SharedPreferences.Editor {
            private fun set(key: String, value: Any?) = apply { map[key] = value }
            override fun putString(key: String, value: String?) = set(key, value)
            override fun putInt(key: String, value: Int) = set(key, value)
            override fun putStringSet(key: String, values: MutableSet<String>?) = throw UnsupportedOperationException()
            override fun putLong(key: String, value: Long) = throw UnsupportedOperationException()
            override fun putFloat(key: String, value: Float) = throw UnsupportedOperationException()
            override fun putBoolean(key: String, value: Boolean) = throw UnsupportedOperationException()
            override fun remove(key: String) = apply { map.remove(key) }
            override fun clear() = apply { map.clear() }
            override fun commit() = true
            override fun apply() = Unit
        }
    }
}
