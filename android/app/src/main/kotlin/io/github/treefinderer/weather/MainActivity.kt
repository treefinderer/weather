package io.github.treefinderer.weather

import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.treefinderer.weather.ui.AppViewModel
import io.github.treefinderer.weather.ui.LocalUserActs
import io.github.treefinderer.weather.ui.WeatherApp
import kotlinx.coroutines.flow.MutableSharedFlow

class MainActivity : ComponentActivity() {
    private val userActs = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) holdAutomaticFocus()
        val application = application as WeatherApplication
        // Opened afresh. Not at every start of the app: Android also starts it just to hand over the shared postcard.
        if (savedInstanceState == null) application.postcardFiles.clear()
        setContent {
            CompositionLocalProvider(LocalUserActs provides userActs) {
                WeatherApp(
                    viewModel {
                        AppViewModel(application.backend, createSavedStateHandle(), application.openSections, application.exploreMemory, application.postcardFiles, application.now)
                    },
                    application.postcardArtist,
                )
            }
        }
    }

    /** Every key and touch, also one that nothing on the screen answers. */
    override fun onUserInteraction() {
        super.onUserInteraction()
        userActs.tryEmit(Unit)
    }

    /**
     * Before Android 9, a screen that opens, turns or comes back focuses its first control, even by touch, and scrolls
     * to it. This gives that focus to the frame around the screen, where it shows and moves nothing.
     */
    private fun holdAutomaticFocus() = findViewById<ViewGroup>(android.R.id.content).run {
        descendantFocusability = ViewGroup.FOCUS_BEFORE_DESCENDANTS
        isFocusableInTouchMode = true
        defaultFocusHighlightEnabled = false
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }
}
