package io.github.treefinderer.weather.data

import android.content.SharedPreferences
import androidx.core.content.edit
import io.github.treefinderer.weather.calc.Activity
import io.github.treefinderer.weather.calc.ExploreMemory
import io.github.treefinderer.weather.calc.GameScore

/** On this phone only. A stored value that can't be right counts as none. */
class ExplorePreferences(private val preferences: SharedPreferences) : ExploreMemory {
    override var activity: Activity
        get() = stored { getString(ACTIVITY, null) }.let { key -> Activity.entries.find { it.key == key } } ?: Activity.RUN
        set(value) = preferences.edit { putString(ACTIVITY, value.key) }

    override var score: GameScore?
        get() {
            val streak = stored { getInt(STREAK, -1) } ?: -1
            val best = stored { getInt(BEST, -1) } ?: -1
            return if (streak < 0 || best < 0) null else GameScore(streak, best)
        }
        set(value) = preferences.edit {
            if (value == null) remove(STREAK).remove(BEST) else putInt(STREAK, value.streak).putInt(BEST, value.best)
        }

    /** Null for a value of another type. */
    private fun <T> stored(read: SharedPreferences.() -> T): T? = try {
        preferences.read()
    } catch (_: ClassCastException) {
        null
    }

    private companion object {
        const val ACTIVITY = "activity"
        const val STREAK = "streak"
        const val BEST = "best"
    }
}
