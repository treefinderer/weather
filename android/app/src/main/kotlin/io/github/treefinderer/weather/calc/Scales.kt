package io.github.treefinderer.weather.calc

import io.github.treefinderer.weather.model.AirReading

// The bands of the website's common.js (Wx.aqi, Wx.uv, Wx.pollen). A value is rounded before its band is looked up, so
// the number and the band always agree.

/** The European Environment Agency's bands, each up to its highest index. */
enum class AqiBand(val label: String, private val upTo: Long) {
    GOOD("Good", 20),
    FAIR("Fair", 40),
    MODERATE("Moderate", 60),
    POOR("Poor", 80),
    VERY_POOR("Very poor", 100),
    EXTREMELY_POOR("Extremely poor", Long.MAX_VALUE);

    companion object {
        fun of(aqi: Double): AqiBand = Math.round(aqi).let { value -> entries.first { value <= it.upTo } }
    }
}

private fun band(value: Double, bands: List<Pair<Long, String>>, above: String) =
    Math.round(value).let { rounded -> bands.firstOrNull { rounded <= it.first }?.second ?: above }

fun uvBand(uv: Double): String = band(uv, listOf(2L to "Low", 5L to "Moderate", 7L to "High", 10L to "Very high"), "Extreme")

enum class Pollen(val label: String, val of: (AirReading) -> Double?, private val low: Long, private val moderate: Long, private val high: Long) {
    ALDER("Alder", AirReading::alder, 14, 89, 1499),
    BIRCH("Birch", AirReading::birch, 14, 89, 1499),
    GRASS("Grass", AirReading::grass, 4, 19, 199);

    /** Call it only for a value that [counts]. */
    fun band(value: Double): String = band(value, listOf(low to LEVELS[0], moderate to LEVELS[1], high to LEVELS[2]), LEVELS[3])

    companion object {
        /** The bands, lowest first. */
        val LEVELS = listOf("Low", "Moderate", "High", "Very high")

        /** Pollen shows only when it rounds to at least 1. */
        fun counts(value: Double?): Boolean = value != null && Math.round(value) >= 1
    }
}
