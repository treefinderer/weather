package io.github.treefinderer.weather.calc

import io.github.treefinderer.weather.model.Part
import io.github.treefinderer.weather.model.Reading
import io.github.treefinderer.weather.model.Slot
import io.github.treefinderer.weather.model.SourceChoice
import io.github.treefinderer.weather.model.TemperatureUnit
import java.time.LocalDate

/** Cards in a full round. */
private const val ROUND = 10

/** A city as the game names it: [name] is its short name, with its country when it has a twin. */
data class GameCity(val id: Long, val name: String)

/** One past reading whose city is to be guessed. */
data class GameCard(val cityId: Long, val date: LocalDate, val slot: Slot)

/** What History shows. Another [cityId], [range] or list of [cities] ends the game; another [source] deals again. */
data class GameView(val cityId: Long, val range: DateRange, val source: SourceChoice, val cities: List<GameCity>)

/** READY is a card on show, or too few cities with readings. */
enum class GamePhase { BEFORE, LOADING, READY, OVER }

/** Everything about a game, as plain values. [readings] are each city's for the period, and stay until the game ends. */
data class GameState(
    val phase: GamePhase = GamePhase.BEFORE,
    val readings: Map<Long, Part<List<Reading>>> = emptyMap(),
    /** The source the round was dealt with. */
    val source: SourceChoice = SourceChoice.AVERAGE,
    /** The cities in the round, in the list's order. */
    val players: List<GameCity> = emptyList(),
    /** "Rome (no readings)". */
    val leftOut: List<String> = emptyList(),
    val cards: List<GameCard> = emptyList(),
    /** The card on show. */
    val at: Int = 0,
    /** The city picked for the card on show. */
    val pick: Long? = null,
    /** Right answers in this round. */
    val right: Int = 0,
    val score: GameScore? = null,
) {
    val card: GameCard? get() = if (phase == GamePhase.READY) cards.getOrNull(at) else null
}

/** The cities whose readings a game waits for. */
class GameRequest internal constructor(val cityIds: List<Long>, val range: DateRange)

/**
 * Which city was it? Matches the website's guess.js. It loads nothing itself: [play] says which cities it needs, and
 * [loaded] takes their readings. [random] gives numbers from 0 up to 1, one for each card dealt.
 */
class CityGame(private val memory: ExploreMemory, private val random: () -> Double = Math::random) {
    var state = GameState(score = memory.score)
        private set

    private var view: GameView? = null
    private var waiting: GameRequest? = null

    /** History shows [new], for the first time or again. */
    fun show(new: GameView) {
        val old = view
        view = new
        val same = old != null && old.cityId == new.cityId && old.range == new.range && old.cities.map { it.id } == new.cities.map { it.id }
        if (!same) reset() else if ((state.phase == GamePhase.READY || state.phase == GamePhase.OVER) && state.source != new.source) deal(new)
        // Another city's History can have played since.
        state = state.copy(score = memory.score)
    }

    /** Back to before Play. An answer to an earlier [play] no longer counts. */
    fun reset() {
        waiting = null
        state = GameState(score = memory.score)
    }

    /** Null when there is nothing to start. Otherwise [loaded] must follow, also when no city is needed. */
    fun play(): GameRequest? {
        val view = view ?: return null
        val phase = state.phase
        val tooFew = phase == GamePhase.READY && state.players.size < 2
        if (view.cities.size < 2 || phase != GamePhase.BEFORE && !tooFew) return null
        state = state.copy(phase = GamePhase.LOADING)
        return GameRequest(view.cities.map { it.id }.filter { state.readings[it] !is Part.Ready }, view.range).also { waiting = it }
    }

    /** Deals the first round. A city that [readings] doesn't have counts as failed. */
    fun loaded(request: GameRequest, readings: Map<Long, Part<List<Reading>>>) {
        val view = view ?: return
        if (request !== waiting) return
        waiting = null
        state = state.copy(readings = state.readings + request.cityIds.associateWith { readings[it] ?: Part.Failed })
        deal(view)
    }

    /** The readings for [request] won't come. Nothing happens when it no longer waits for them. */
    fun abandon(request: GameRequest) {
        if (request === waiting) reset()
    }

    fun answer(cityId: Long) {
        val card = state.card ?: return
        if (state.pick != null || state.players.none { it.id == cityId }) return
        val right = cityId == card.cityId
        val before = memory.score ?: GameScore()
        val score = if (right) GameScore(before.streak + 1, maxOf(before.best, before.streak + 1)) else before.copy(streak = 0)
        memory.score = score
        state = state.copy(pick = cityId, right = state.right + if (right) 1 else 0, score = score)
    }

    /** The button after an answer and after the round: the next card, the round's end, or a new round. */
    fun next() {
        val view = view ?: return
        when {
            state.phase == GamePhase.OVER -> deal(view)
            state.card == null || state.pick == null -> return
            state.at < state.cards.lastIndex -> state = state.copy(at = state.at + 1, pick = null)
            else -> state = state.copy(phase = GamePhase.OVER)
        }
    }

    /** Works out the cities in the round, and deals up to 10 of their readings, none twice. */
    private fun deal(view: GameView) {
        val players = mutableListOf<GameCity>()
        val leftOut = mutableListOf<String>()
        val pool = mutableListOf<GameCard>()
        view.cities.forEach { city ->
            val readings = (state.readings[city.id] as? Part.Ready)?.value
            val cards = readings?.let { cardsOf(city.id, it, view.source) }
            when {
                cards == null -> leftOut += "${city.name} (couldn't load)"
                cards.isEmpty() -> leftOut += "${city.name} (no readings)"
                else -> {
                    players += city
                    pool += cards
                }
            }
        }
        val cards = mutableListOf<GameCard>()
        if (players.size >= 2) {
            while (cards.size < ROUND && pool.isNotEmpty()) cards += pool.removeAt(minOf(pool.lastIndex, Math.floor(random() * pool.size).toInt()))
        }
        state = GameState(GamePhase.READY, state.readings, view.source, players, leftOut, cards, score = memory.score)
    }

    /** Every date, newest first, and slot with a temperature from the source. */
    private fun cardsOf(cityId: Long, readings: List<Reading>, source: SourceChoice): List<GameCard> {
        val group = Grouped(readings, source)
        return group.dates.flatMap { date ->
            Slot.entries.filter { group.reading(date, it, Reading::temperatureC) != null }.map { GameCard(cityId, date, it) }
        }
    }
}

/** NONE until the card is answered. OTHER is neither the right answer nor the pick. */
enum class AnswerMark(val note: String?) { NONE(null), RIGHT("(right answer)"), WRONG("(your pick)"), OTHER(null) }

data class GameAnswer(val city: GameCity, val mark: AnswerMark)

/** "Show Dec 14 in Oslo's table". */
data class GameLink(val text: String, val cityId: Long, val date: LocalDate)

/** The card on show: [time] is "Dec 14 · Day (12pm)", and [values] its four readings by name. */
data class GameReading(val time: String, val values: List<Pair<String, String>>)

/** What the game's card says. A null isn't shown. */
data class GameTexts(
    /** The intro, or that cities are loading. */
    val intro: String? = null,
    /** Why there is no round. */
    val problem: String? = null,
    val showPlay: Boolean = false,
    val playEnabled: Boolean = false,
    val reading: GameReading? = null,
    val answers: List<GameAnswer> = emptyList(),
    /** The answer's sentence, or the round's result. */
    val result: String? = null,
    val link: GameLink? = null,
    /** "Next", "See score" or "Play again". */
    val next: String? = null,
    /** "Card 3 of 10 · Streak 3 · Best 7". */
    val score: String? = null,
    val leftOut: String? = null,
)

const val GAME_INTRO = "Guess which of your cities a past reading came from."

/** "Streak 3 · Best 7", or null before the first answer ever. */
fun GameState.scoreText(): String? = score?.let { "Streak ${it.streak} · Best ${it.best}" }

/** Matches `draw` in the website's guess.js. */
fun GameState.texts(view: GameView, unit: TemperatureUnit): GameTexts {
    if (view.cities.size < 2) return GameTexts(problem = "Follow at least 2 cities to play.")
    if (phase == GamePhase.BEFORE) return GameTexts(intro = GAME_INTRO, showPlay = true, playEnabled = true)
    if (phase == GamePhase.LOADING) return GameTexts(intro = "Loading your cities' readings…", showPlay = true)
    val left = if (leftOut.isEmpty()) null else "Left out: ${leftOut.joinToString(", ")}."
    if (players.size < 2) {
        return GameTexts(problem = "Needs readings from at least 2 of your cities in this period.", showPlay = true, playEnabled = true, leftOut = left)
    }
    val now = score ?: GameScore()
    val base = GameTexts(score = "Card ${at + 1} of ${cards.size} · Streak ${now.streak} · Best ${now.best}", leftOut = left)
    val card = card ?: return base.copy(result = "Round over: $right of ${cards.size} right.", next = "Play again")

    val owner = players.first { it.id == card.cityId }.name
    val day = Format.day(card.date, view.range.from.year != view.range.to.year)
    val group = Grouped((readings.getValue(card.cityId) as Part.Ready).value, source)
    fun value(field: (Reading) -> Double?) = group.reading(card.date, card.slot, field)
    val shown = base.copy(
        reading = GameReading(
            "$day · ${card.slot.label}",
            listOf(
                "Temperature" to Format.temperature(value(Reading::temperatureC), unit),
                "Wind" to Format.wind(value(Reading::windSpeedMs), unit),
                "Humidity" to Format.humidity(value(Reading::humidityPct)),
                "Sky" to Conditions.label(group.code(card.date, card.slot)),
            ),
        ),
        answers = players.map {
            val mark = when {
                pick == null -> AnswerMark.NONE
                it.id == card.cityId -> AnswerMark.RIGHT
                it.id == pick -> AnswerMark.WRONG
                else -> AnswerMark.OTHER
            }
            GameAnswer(it, mark)
        },
    )
    if (pick == null) return shown
    return shown.copy(
        result = "${if (pick == card.cityId) "Right" else "Not quite"}, it was $owner.",
        link = GameLink("Show $day in $owner's table", card.cityId, card.date),
        next = if (at < cards.lastIndex) "Next" else "See score",
    )
}
