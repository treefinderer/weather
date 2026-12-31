package io.github.treefinderer.weather.calc

import java.time.LocalDate

/** The three Explore sections. There is no [story] in a period without a temperature. */
data class Explore(
    val story: StoryWeek?,
    val goodDays: GoodDays,
    /** The good day the arrows are on. */
    val picked: PickedDay?,
    val rules: List<GoodDayRule>,
    val game: GameTexts,
    /** "Streak 3 · Best 7", once played. */
    val score: String?,
) {
    /** What their closed rows show (docs/design/0029-android-parity.md). */
    val sections: List<Section> = listOfNotNull(
        story?.let { Section(SectionId.STORY, captions = listOf(it.story.firstSentence)) },
        Section(SectionId.GOOD_DAYS, key = goodDays.key, captions = listOf(goodDays.caption)),
        Section(SectionId.GAME, captions = listOfNotNull(GAME_INTRO, score)),
    )
}

fun explore(
    input: HistoryInput,
    cityName: String,
    week: Int,
    activity: Activity,
    goodDay: LocalDate?,
    game: GameState,
    view: GameView,
): Explore {
    val days = goodDays(input, cityName, activity)
    return Explore(storyWeek(input, cityName, week), days, days.pick(goodDay), goodDayRules(input.unit), game.texts(view, input.unit), game.scoreText())
}
