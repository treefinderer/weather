package io.github.treefinderer.weather

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.treefinderer.weather.ui.AppViewModel
import io.github.treefinderer.weather.ui.WeatherApp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val application = application as WeatherApplication
        setContent { WeatherApp(viewModel { AppViewModel(application.backend, createSavedStateHandle(), application.openSections, application.now) }) }
    }
}
