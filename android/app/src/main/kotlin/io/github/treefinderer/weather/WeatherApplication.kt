package io.github.treefinderer.weather

import android.app.Application
import io.github.treefinderer.weather.data.Backend
import io.github.treefinderer.weather.data.createBackend
import java.time.Instant

/** Holds the one [Backend] and the clock. The UI tests replace both. */
open class WeatherApplication : Application() {
    open val backend: Backend by lazy { createBackend(this) }
    open val now: () -> Instant = Instant::now
}
