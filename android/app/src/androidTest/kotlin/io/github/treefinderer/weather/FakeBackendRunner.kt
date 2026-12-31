package io.github.treefinderer.weather

import android.app.Application
import android.content.Context
import androidx.test.runner.AndroidJUnitRunner
import java.time.Instant

/** The app with made-up data: the UI tests never reach a server. */
class FakeBackendApplication : WeatherApplication() {
    override var backend = FakeBackend()
    override val now = { Instant.parse("2026-12-29T10:30:00Z") }
}

class FakeBackendRunner : AndroidJUnitRunner() {
    override fun newApplication(loader: ClassLoader, name: String, context: Context): Application =
        super.newApplication(loader, FakeBackendApplication::class.java.name, context)
}
