package io.github.treefinderer.weather.calc

/** Right answers in a row, and the most there have been. */
data class GameScore(val streak: Int = 0, val best: Int = 0)

/**
 * What the Explore cards remember on this phone. Nothing personal and no readings. As in the website's browser storage,
 * it is one memory for every account and the demo, and signing out leaves it.
 */
interface ExploreMemory {
    var activity: Activity

    /** Null until the game's first answer. */
    var score: GameScore?
}
