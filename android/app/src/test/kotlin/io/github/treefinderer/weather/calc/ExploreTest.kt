package io.github.treefinderer.weather.calc

import io.github.treefinderer.weather.FakeMemory
import io.github.treefinderer.weather.Samples
import io.github.treefinderer.weather.model.HistoryRows
import io.github.treefinderer.weather.model.Part
import io.github.treefinderer.weather.model.Period
import io.github.treefinderer.weather.model.Provider
import io.github.treefinderer.weather.model.Reading
import io.github.treefinderer.weather.model.Slot
import io.github.treefinderer.weather.model.SourceChoice
import io.github.treefinderer.weather.model.TemperatureUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** What the shared fixture doesn't cover of the story, good days and the game: limits, picking a day, late replies and scores. */
class ExploreTest {
    private val today = LocalDate.of(2026, 12, 29)
    private val month = Period.MONTH.endingOn(today)
    private val unit = TemperatureUnit.C

    private fun input(readings: List<Reading>, range: DateRange = month) =
        HistoryInput(HistoryRows(readings), SourceChoice.AVERAGE, unit, range, today, null)

    private fun both(date: LocalDate, day: Double, night: Double) = Provider.entries.flatMap {
        listOf(Reading(it, Slot.DAY, date, day, weatherCode = "3"), Reading(it, Slot.NIGHT, date, night, weatherCode = "3"))
    }

    // --- Week in a story ---

    @Test
    fun `a mean and a swing that only miss by floating point round up`() {
        // The website's own test: these add up to 4.949999, and 4.95 is cool.
        val values = listOf(5.1, 4.6, 4.8, 5.0, 4.8, 5.1, 5.3, 4.8, 5.3, 5.3, 4.5, 5.1, 5.0, 4.6)
        assertTrue(values.sum() / 14 < 4.95)
        val week = values.chunked(2).flatMapIndexed { i, (day, night) -> both(today.minusDays(6L - i), day, night) }
        assertEquals("A grey, cool week in Oslo.", storyWeek(input(week), "Oslo", 0)!!.story.firstSentence)

        val swing = (0L..6L).flatMap { if (it == 3L) both(today.minusDays(it), 16.4, 7.9) else both(today.minusDays(it), 9.0, 8.0) }
        assertTrue("9°C swing" in storyWeek(input(swing), "Oslo", 0)!!.story.text)
    }

    @Test
    fun `weeks start from the newest temperature and end with the period`() {
        val readings = Samples.readings(month.from, today.minusDays(2)) + Reading(Provider.OPEN_METEO, Slot.DAY, today, null, humidityPct = 60.0)
        val newest = storyWeek(input(readings), "Oslo", 0)!!
        assertEquals("Dec 21 – Dec 27", newest.dates)
        assertEquals(false to true, newest.hasNext to newest.hasPrevious)
        assertNull(newest.hint)
        assertEquals(newest, storyWeek(input(readings), "Oslo", -1))
        val oldest = storyWeek(input(readings), "Oslo", 99)!!
        assertEquals(3 to "Nov 30 – Dec 6", oldest.week to oldest.dates)
        assertEquals("Choose a longer period to read older weeks.", oldest.hint)

        // 364 days still have a longer period. 365 don't.
        fun hint(days: Long) = storyWeek(input(readings, DateRange(today.minusDays(days - 1), today)), "Oslo", 99)!!.hint
        assertNotNull(hint(364))
        assertNull(hint(365))
        assertNull(storyWeek(input(emptyList()), "Oslo", 0))
    }

    // --- Good days ---

    private fun good(days: Set<Int>, count: Int = 10) = goodDays(
        input((0 until count).map { Reading(Provider.OPEN_METEO, Slot.DAY, today.minusDays(count - 1L - it), if (it in days) 15.0 else 30.0, null, 50.0, 2.0, 0.0, "1") }),
        "Oslo", Activity.RUN,
    )

    @Test
    fun `the newest good day is picked, and the arrows reach every one`() {
        val shown = good(setOf(1, 4, 5))
        assertEquals("3 of 10" to "Good running days", shown.key to shown.caption)
        val newest = shown.pick(null)!!
        assertEquals("Dec 25 · 3 of 3", newest.text)
        assertEquals("Dec 25, good running day, 3 of 3", newest.spoken)
        assertEquals(true to false, newest.hasPrevious to newest.hasNext)
        assertNull(shown.next(newest))
        val all = generateSequence(newest) { shown.previous(it) }.toList()
        assertEquals(listOf("Dec 25 · 3 of 3", "Dec 24 · 2 of 3", "Dec 21 · 1 of 3"), all.map { it.text })
        assertEquals(false, all.last().hasPrevious)
        assertEquals(all[1], shown.next(all[2]))
        assertEquals("a day that is still good stays picked", all[2], shown.pick(all[2].date))
        assertEquals("one that isn't gives way to the newest", newest, shown.pick(today))
    }

    @Test
    fun `a tap picks the nearest good day, the newer of two`() {
        val shown = good(setOf(1, 5))
        assertEquals(listOf(1, 1, 1, 2, 2, 2, 2), listOf(0, 1, 2, 3, 4, 5, 9).map { shown.nearest(it)!!.position })
        assertNull(good(emptySet()).nearest(3))
    }

    @Test
    fun `no good days, and no readings at all`() {
        val none = good(emptySet())
        assertEquals("Oslo gave you 0 good running days in this period, out of 10 with readings.", none.sentence)
        assertEquals("0 of 10", none.key)
        assertNull(none.pick(null))
        val empty = good(emptySet(), 0)
        assertEquals("Not enough readings to count running days for this source in this period.", empty.message)
        assertEquals(NONE to empty.message, empty.key to empty.caption)
    }

    @Test
    fun `a second city that is loading or failed isn't in the sentence`() {
        val readings = listOf(Reading(Provider.OPEN_METEO, Slot.DAY, today, 15.0, null, 50.0, 2.0, 0.0, "1"))
        listOf(Part.Loading, Part.Failed).forEach { rows ->
            val comparing = input(readings).copy(comparison = Comparison("Oslo", "Lisbon", null, today, rows))
            assertEquals("Oslo gave you 1 good running day in this period, out of 1 with readings.", goodDays(comparing, "Oslo", Activity.RUN).sentence)
        }
    }

    // --- Which city was it? ---

    private val oslo = GameCity(1, "Oslo")
    private val lisbon = GameCity(2, "Lisbon")
    private val rome = GameCity(3, "Rome")
    private val view = GameView(1, month, SourceChoice.AVERAGE, listOf(oslo, lisbon, rome))
    private val readings = Samples.readings(month.from, month.to)
    private fun all(request: GameRequest) = request.cityIds.associateWith { Part.Ready(readings) }

    private fun CityGame.start() = play()!!.let { loaded(it, all(it)) }

    @Test
    fun `replies for an earlier period, city, list or game are ignored`() {
        listOf(view.copy(range = Period.WEEK.endingOn(today)), view.copy(cityId = 2), view.copy(cities = listOf(oslo, lisbon))).forEach { other ->
            val game = CityGame(FakeMemory()) { 0.0 }
            game.show(view)
            val late = game.play()!!
            assertNull("one Play at a time", game.play())
            game.show(other)
            assertEquals(GamePhase.BEFORE, game.state.phase)
            game.loaded(late, all(late))
            assertEquals(GameState(), game.state)
            // Also while the new choice loads.
            val current = game.play()!!
            game.loaded(late, all(late))
            assertEquals(GamePhase.LOADING, game.state.phase)
            game.loaded(current, all(current))
            assertEquals(GamePhase.READY, game.state.phase)
            game.loaded(current, emptyMap())
            assertEquals("a reply counts once", other.cities, game.state.players)
        }
    }

    @Test
    fun `a source chosen while loading is the one dealt with`() {
        val game = CityGame(FakeMemory()) { 0.0 }
        game.show(view)
        val request = game.play()!!
        game.show(view.copy(source = SourceChoice.MET_NORWAY))
        game.loaded(request, all(request))
        assertEquals(SourceChoice.MET_NORWAY, game.state.source)
    }

    @Test
    fun `showing the same History again keeps the round, and a renamed city too`() {
        val game = CityGame(FakeMemory()) { 0.5 }
        game.show(view)
        game.start()
        game.answer(2)
        val before = game.state
        game.show(view.copy(cities = listOf(oslo, lisbon, GameCity(3, "Rome, Italy"))))
        assertEquals(before, game.state)
        game.reset()
        assertEquals(GamePhase.BEFORE, game.state.phase)
    }

    @Test
    fun `Play asks again only for the city that failed`() {
        val game = CityGame(FakeMemory()) { 0.0 }
        val two = view.copy(cities = listOf(oslo, lisbon))
        game.show(two)
        val first = game.play()!!
        assertEquals(listOf(1L, 2L), first.cityIds)
        // A city without a reply has failed too.
        game.loaded(first, mapOf(1L to Part.Ready(readings)))
        assertEquals("Left out: Lisbon (couldn't load).", game.state.texts(two, unit).leftOut)
        val second = game.play()!!
        assertEquals(listOf(2L), second.cityIds)
        game.loaded(second, all(second))
        assertEquals(listOf(oslo, lisbon), game.state.players)
        assertNull("a round is on", game.play())
    }

    @Test
    fun `only the first answer counts, and Next needs one`() {
        val game = CityGame(FakeMemory()) { 0.0 }
        game.show(view)
        game.answer(1)
        game.next()
        assertEquals(GameState(), game.state)
        game.start()
        game.next()
        assertEquals(0, game.state.at)
        game.answer(99)
        assertNull("not a city in the round", game.state.pick)
        game.answer(1)
        game.answer(2)
        assertEquals(1L to GameScore(1, 1), game.state.pick to game.state.score)
    }

    @Test
    fun `every game goes on from the same stored score`() {
        val memory = FakeMemory(score = GameScore(2, 5))
        val first = CityGame(memory) { 0.0 }.apply { show(view); start() }
        val second = CityGame(memory) { 0.0 }.apply { show(view.copy(cityId = 2)); start() }
        second.answer(1)
        assertEquals(GameScore(3, 5), memory.score)
        first.show(view)
        assertEquals("Card 1 of 10 · Streak 3 · Best 5", first.state.texts(view, unit).score)
        first.answer(2)
        assertEquals(GameScore(0, 5), memory.score)
        assertEquals("Streak 0 · Best 5", first.state.scoreText())
        assertNull("never played", CityGame(FakeMemory()).state.scoreText())
    }

    @Test
    fun `the highest random number still deals`() {
        val game = CityGame(FakeMemory()) { Math.nextDown(1.0) }
        game.show(view)
        game.start()
        assertEquals(10, game.state.cards.distinct().size)
        assertTrue(game.state.cards.all { it.cityId == 3L })
    }
}
