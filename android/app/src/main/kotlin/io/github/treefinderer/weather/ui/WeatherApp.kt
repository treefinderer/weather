package io.github.treefinderer.weather.ui

import android.animation.ValueAnimator
import androidx.activity.compose.BackHandler
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import io.github.treefinderer.weather.R

private const val WEBSITE = "https://treefinderer.github.io/weather/"

private const val SIGN_IN = "signin"
private const val CITIES = "cities"
private const val HISTORY = "history"
private const val ABOUT = "about"

@Composable
fun WeatherApp(app: AppViewModel) = WeatherTheme {
    val session by app.session.collectAsStateWithLifecycle()
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background, contentColor = MaterialTheme.colorScheme.onBackground) {
        when (val current = session) {
            Session.Starting -> StartingScreen()
            Session.SignedOut -> SignedOut(app)
            // A new session is a new key, so its screens and back stack start afresh.
            is Session.Open -> key(current.id) { SignedIn(app, current.demo) }
        }
    }
}

@Composable
private fun StartingScreen() = Column(
    Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).semantics(mergeDescendants = true) {
        contentDescription = "Loading"
        liveRegion = LiveRegionMode.Polite
    },
    verticalArrangement = Arrangement.spacedBy(24.dp, Alignment.CenterVertically),
    horizontalAlignment = Alignment.CenterHorizontally,
) {
    Image(painterResource(R.drawable.ic_logo), null, Modifier.size(56.dp))
    ProgressRing()
}

/** Opens an address in the browser. A phone without a browser stays where it is. */
@Composable
private fun browser(): (String) -> Unit {
    val handler = LocalUriHandler.current
    return { address -> runCatching { handler.openUri(address) } }
}

@Composable
private fun SignedOut(app: AppViewModel) {
    val nav = rememberNavController()
    val open = browser()
    Screens(nav, SIGN_IN) {
        composable(SIGN_IN) {
            val ui by app.signIn.collectAsStateWithLifecycle()
            SignInScreen(ui, app::signIn, app::openDemo, { open(WEBSITE) }, { nav.open(ABOUT) })
        }
        composable(ABOUT) { AboutScreen(nav::back, open) }
    }
}

@Composable
private fun SignedIn(app: AppViewModel, demo: Boolean) {
    val nav = rememberNavController()
    val open = browser()
    val exitDemo = if (demo) app::exitDemo else null
    fun bar(refreshing: Boolean, onRefresh: () -> Unit, onBack: (() -> Unit)? = null) = BarActions(
        onBack = onBack, onRefresh = onRefresh, refreshing = refreshing, onAbout = { nav.open(ABOUT) },
        leaveLabel = if (demo) "Exit demo" else "Sign out", onLeave = exitDemo ?: app::signOut,
    )
    Screens(nav, CITIES) {
        composable(CITIES) {
            val ui by app.cities.collectAsStateWithLifecycle()
            LifecycleStartEffect(app) {
                app.citiesShown()
                onStopOrDispose {}
            }
            BackHandler(enabled = demo) { app.exitDemo() }
            CitiesScreen(
                ui, bar(ui.loading && ui.list != null, { app.loadCities() }), exitDemo,
                onRefresh = { app.loadCities() }, onCity = { nav.open("$HISTORY/$it") }, onWebsite = { open(WEBSITE) },
            )
        }
        composable("$HISTORY/{city}", listOf(navArgument("city") { type = NavType.LongType })) { entry ->
            val cityId = entry.arguments?.getLong("city") ?: 0
            val history = viewModel { HistoryViewModel(app, cityId, createSavedStateHandle()) }
            val ui by history.ui.collectAsStateWithLifecycle()
            LifecycleStartEffect(history) {
                history.shown()
                onStopOrDispose {}
            }
            HistoryScreen(ui, history, bar(ui.refreshing, history::refresh, nav::back), exitDemo)
        }
        composable(ABOUT) { AboutScreen(nav::back, open) }
    }
}

@Composable
private fun Screens(nav: NavHostController, start: String, builder: NavGraphBuilder.() -> Unit) {
    if (ValueAnimator.areAnimatorsEnabled()) {
        NavHost(nav, start, builder = builder)
    } else {
        NavHost(nav, start, enterTransition = { EnterTransition.None }, exitTransition = { ExitTransition.None }, builder = builder)
    }
}

private fun NavHostController.open(route: String) = navigate(route) { launchSingleTop = true }

/** Never leaves the first screen, even when Back is tapped twice. */
private fun NavHostController.back() {
    if (previousBackStackEntry != null) popBackStack()
}
