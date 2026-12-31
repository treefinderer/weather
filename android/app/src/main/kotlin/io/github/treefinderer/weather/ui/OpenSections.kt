package io.github.treefinderer.weather.ui

import android.content.SharedPreferences
import androidx.core.content.edit
import io.github.treefinderer.weather.calc.SectionId

/** Remembers which of History's sections are open. */
interface OpenSections {
    fun read(): Set<SectionId>
    fun write(open: Set<SectionId>)

    companion object {
        /** What is open the first time. */
        val FIRST = setOf(SectionId.TEMPERATURE)

        /** On this phone only. Nothing personal: just the sections' names. */
        fun inPreferences(preferences: SharedPreferences) = object : OpenSections {
            override fun read() =
                preferences.getStringSet(KEY, null)?.let { names -> SectionId.entries.filter { it.name in names }.toSet() } ?: FIRST

            override fun write(open: Set<SectionId>) = preferences.edit { putStringSet(KEY, open.map { it.name }.toSet()) }
        }

        private const val KEY = "open"
    }
}
