package io.github.treefinderer.weather

import android.app.Application
import io.github.treefinderer.weather.calc.ExploreMemory
import io.github.treefinderer.weather.data.Backend
import io.github.treefinderer.weather.data.ExplorePreferences
import io.github.treefinderer.weather.data.PhonePostcardFiles
import io.github.treefinderer.weather.data.PostcardFiles
import io.github.treefinderer.weather.data.createBackend
import io.github.treefinderer.weather.ui.OpenSections
import io.github.treefinderer.weather.ui.PostcardArtist
import java.time.Instant

/** Holds the one [Backend], the clock and what is remembered on the phone. The UI tests replace the first two. */
open class WeatherApplication : Application() {
    open val backend: Backend by lazy { createBackend(this) }
    open val now: () -> Instant = Instant::now
    val openSections: OpenSections by lazy { OpenSections.inPreferences(getSharedPreferences("sections", MODE_PRIVATE)) }
    val postcardFiles: PostcardFiles by lazy { PhonePostcardFiles(this) }
    open val postcardArtist: PostcardArtist by lazy { PostcardArtist(this) }
    val exploreMemory: ExploreMemory by lazy { ExplorePreferences(getSharedPreferences("explore", MODE_PRIVATE)) }
}
