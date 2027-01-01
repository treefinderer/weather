package io.github.treefinderer.weather

import android.app.Activity
import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.os.Bundle
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import androidx.test.runner.AndroidJUnitRunner
import coil3.ImageLoader
import coil3.Uri
import coil3.asImage
import coil3.decode.DataSource
import coil3.fetch.Fetcher
import coil3.fetch.ImageFetchResult
import coil3.serviceLoaderEnabled
import io.github.treefinderer.weather.calc.PostcardColors
import io.github.treefinderer.weather.calc.PostcardWords
import io.github.treefinderer.weather.calc.Spot
import io.github.treefinderer.weather.ui.PostcardArtist
import java.io.IOException
import java.time.Instant

/** The app with made-up data: the UI tests never reach a server. */
class FakeBackendApplication : WeatherApplication() {
    override var backend: io.github.treefinderer.weather.data.Backend = FakeBackend()
        set(value) {
            field = value.also { if (it is FakeBackend) it.pictures.onLoader = { it.pictures.loaderOf(this) } }
        }
    override val now = { Instant.parse("2026-12-29T10:30:00Z") }

    /** Called before each postcard is drawn, away from the main thread. It can wait, or fail. */
    @Volatile
    var onDraw: (PostcardWords) -> Unit = {}
    override val postcardArtist = object : PostcardArtist(this@FakeBackendApplication) {
        override fun draw(card: Bitmap, words: PostcardWords, picture: Bitmap?, spot: Spot?, colors: PostcardColors) {
            onDraw(words)
            super.draw(card, words, picture, spot, colors)
        }
    }
}

/** Every picture is blue by day and grey by night, and lighter in the north west. */
private fun FakePictures.loaderOf(context: Context) = ImageLoader.Builder(context)
    .serviceLoaderEnabled(false)
    .components {
        add(Fetcher.Factory<Uri> { address, _, _ ->
            Fetcher {
                files += address.toString()
                if (!onFile(address.toString())) throw IOException("Made up")
                val bitmap = Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888)
                val colors = if ("night" in address.toString()) Color.LTGRAY to Color.DKGRAY else Color.rgb(120, 170, 210) to Color.rgb(20, 50, 90)
                Canvas(bitmap).drawPaint(Paint().apply { shader = LinearGradient(0f, 0f, 512f, 512f, colors.first, colors.second, Shader.TileMode.CLAMP) })
                ImageFetchResult(bitmap.asImage(), isSampled = false, DataSource.NETWORK)
            }
        })
    }
    .build()

class FakeBackendRunner : AndroidJUnitRunner() {
    /** What Android kept of a screen that it closed. The next one starts with it, once. */
    var kept: Bundle? = null

    override fun callActivityOnCreate(activity: Activity, icicle: Bundle?) {
        val state = kept.takeIf { activity is MainActivity } ?: return super.callActivityOnCreate(activity, icicle)
        kept = null
        super.callActivityOnCreate(activity, state)
    }

    override fun newApplication(loader: ClassLoader, name: String, context: Context): Application =
        super.newApplication(loader, FakeBackendApplication::class.java.name, context)
}
