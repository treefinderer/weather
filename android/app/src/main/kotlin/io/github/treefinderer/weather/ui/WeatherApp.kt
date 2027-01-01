package io.github.treefinderer.weather.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalWindowInfo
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
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import io.github.treefinderer.weather.R
import io.github.treefinderer.weather.data.fullSize
import io.github.treefinderer.weather.model.TemperatureUnit

private const val WELCOME = "welcome"
private const val SIGN_IN = "signin"
private const val CITIES = "cities"
private const val HISTORY = "history"
private const val ABOUT = "about"
private const val SIGN_UP = "signup"
private const val FORGOT = "forgot"
private const val SEARCH_CITY = "search"
private const val SETTINGS = "settings"
private const val PASSWORD = "password"
private const val EMAIL_SETTINGS = "email"
private const val TIMEZONE = "timezone"
private const val NEW_ALERT = "alert"
private const val CHAT = "chat"
private const val POSTCARD = "postcard"

/** The screens that show how a task stands in its own place. On any other it is a notice. */
private val TaskId.screens: List<String>
    get() = when (this) {
        TaskId.Add -> listOf(SEARCH_CITY, CITIES)
        is TaskId.Remove -> listOf(CITIES)
        TaskId.SetUnit -> listOf(SETTINGS)
        TaskId.ChangePassword -> listOf(PASSWORD)
        TaskId.SignUp -> listOf(SIGN_UP)
        TaskId.Resend -> listOf(SIGN_IN)
        TaskId.Reset -> listOf(FORGOT)
        TaskId.SaveEmail, is TaskId.DeleteAlert -> listOf(EMAIL_SETTINGS)
        TaskId.AddAlert -> listOf(NEW_ALERT, EMAIL_SETTINGS)
    }

private fun Map<TaskId, Task>.messageOn(screen: String, id: TaskId): Message? = this[id]?.messageOn(screen, screen in id.screens)

/** A form's task without a message that another screen has shown. */
private fun Map<TaskId, Task>.on(screen: String, id: TaskId): Task? = this[id]?.copy(message = messageOn(screen, id))

@Composable
fun WeatherApp(app: AppViewModel, artist: PostcardArtist) = WeatherTheme {
    // Here and not on the postcard's screen: the file can come back when that is gone, and is then deleted.
    val chooser = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/png")) { app.postcards.documentChosen(it?.toString()) }
    val session by app.session.collectAsStateWithLifecycle()
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background, contentColor = MaterialTheme.colorScheme.onBackground) {
        when (val current = session) {
            Session.Starting -> StartingScreen()
            Session.SignedOut -> SignedOut(app)
            // A new session is a new key, so its screens and back stack start afresh.
            is Session.Open -> key(current.id) { SignedIn(app, current.demo, artist) { name -> runCatching { chooser.launch(name) }.isSuccess } }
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
    // A session that ended needs signing in again, so it skips Welcome.
    val start = rememberSaveable { if (app.signIn.value.error == SignInError.SESSION_ENDED) SIGN_IN else WELCOME }
    var typed by rememberSaveable { mutableStateOf("") }
    Screens(nav, start, app.tasks) {
        composable(WELCOME) {
            val ui by app.signIn.collectAsStateWithLifecycle()
            WelcomeScreen(
                ui, onSignIn = { app.signInOpened(); nav.open(SIGN_IN) }, onDemo = app::openDemo,
                onGetStarted = { nav.open(SIGN_UP) }, onAbout = { nav.open(ABOUT) }, onLink = open,
            )
        }
        composable(SIGN_IN) {
            val ui by app.signIn.collectAsStateWithLifecycle()
            // Only once, even when Back is tapped twice.
            fun back() {
                if (nav.currentDestination?.route != SIGN_IN) return
                if (nav.previousBackStackEntry != null) nav.popBackStack() else nav.navigate(WELCOME) { popUpTo(SIGN_IN) { inclusive = true } }
            }
            BackHandler(onBack = ::back)
            val tasks by app.tasks.all.collectAsStateWithLifecycle()
            SignInScreen(
                ui, tasks.on(SIGN_IN, TaskId.Resend), app::signIn, app::resendConfirmation, onCreate = { nav.open(SIGN_UP) },
                onForgot = { typed = it; nav.open(FORGOT) }, onChat = { nav.open(CHAT) }, onBack = ::back,
            )
        }
        // To the Sign in that this was opened from, or to a new one.
        fun toSignIn() {
            if (!nav.popBackStack(SIGN_IN, inclusive = false)) nav.navigate(SIGN_IN) { popUpTo(WELCOME) }
        }
        composable(SIGN_UP) {
            val tasks by app.tasks.all.collectAsStateWithLifecycle()
            SignUpScreen(tasks.on(SIGN_UP, TaskId.SignUp), app::signUp, ::toSignIn, nav::back)
        }
        composable(FORGOT) {
            val tasks by app.tasks.all.collectAsStateWithLifecycle()
            ForgotScreen(typed, tasks.on(FORGOT, TaskId.Reset), app::requestReset, ::toSignIn, nav::back)
        }
        chatScreen(app, nav)
        composable(ABOUT) { AboutScreen(nav::back, open) }
    }
}

@Composable
private fun SignedIn(app: AppViewModel, demo: Boolean, artist: PostcardArtist, chooseDocument: (String) -> Boolean) {
    val nav = rememberNavController()
    val open = browser()
    val cities by app.cities.collectAsStateWithLifecycle()
    // Kept, so that a screen that is still leaving can't ask for the next session's.
    val pictures = remember { app.pictureLoader }
    val controls = if (demo) DemoControls(cities.list?.unit ?: TemperatureUnit.C, app::setUnit, app::exitDemo) else null
    fun bar(refreshing: Boolean, onRefresh: () -> Unit, onBack: (() -> Unit)? = null) = BarActions(
        onBack = onBack, onRefresh = onRefresh, refreshing = refreshing, onAbout = { nav.open(ABOUT) },
        onChat = if (demo) null else ({ nav.open(CHAT) }),
        onSettings = if (demo) null else ({ nav.open(SETTINGS) }), leaveLabel = if (demo) "Exit demo" else "Sign out", onLeave = if (demo) app::exitDemo else app::signOut,
    )
    CompositionLocalProvider(LocalPictureLoader provides pictures) { Screens(nav, CITIES, app.tasks) {
        composable(CITIES) {
            val ui = cities
            val tasks by app.tasks.all.collectAsStateWithLifecycle()
            val edits = if (demo) null else CityEdits(tasks, { tasks.messageOn(CITIES, it) }, { nav.open(SEARCH_CITY) }, app::remove, app.tasks::check)
            LifecycleStartEffect(app) {
                app.citiesShown()
                onStopOrDispose {}
            }
            BackHandler(enabled = demo) { app.exitDemo() }
            CitiesScreen(
                ui, app.now, bar(ui.loading && ui.list != null, { app.loadCities() }), controls, edits,
                viewModel { LiveViewModel() }, onRefresh = { app.loadCities() }, onDetails = app::citiesShown, onCity = { nav.open("$HISTORY/$it") }, onLink = open,
            )
        }
        // The demo doesn't have these screens at all, so nothing leads to them.
        if (!demo) accountScreens(app, nav)
        // Every argument but the city is only for History opened from another city's game. They go into its saved state.
        val opening = listOf(HistoryViewModel.PERIOD, HistoryViewModel.SOURCE, HistoryViewModel.FROM, HistoryViewModel.TO, HistoryViewModel.DATE)
        composable(
            "$HISTORY/{city}?" + opening.joinToString("&") { "$it={$it}" },
            listOf(navArgument("city") { type = NavType.LongType }) + opening.map { navArgument(it) { nullable = true } },
        ) { entry ->
            val cityId = entry.arguments?.getLong("city") ?: 0
            val history = viewModel { HistoryViewModel(app, cityId, createSavedStateHandle()) }
            val ui by history.ui.collectAsStateWithLifecycle()
            LifecycleStartEffect(history) {
                history.shown()
                onStopOrDispose {}
            }
            // Only once, even when it is tapped twice.
            fun openPostcard() {
                app.postcards.made(history.postcard()?.takeIf { nav.currentBackStackEntry == entry } ?: return)
                // In here it outlives Android closing the app. What the screen itself remembers doesn't, once it is covered.
                entry.savedStateHandle[POSTCARD] = true
                nav.open(POSTCARD)
            }
            fun backFromPostcard() = entry.savedStateHandle.remove<Boolean>(POSTCARD) == true
            HistoryScreen(ui, history, bar(ui.refreshing, history::refresh, nav::back), controls, ::openPostcard, ::backFromPostcard) { cityId, date ->
                val values = listOf(ui.period.name, ui.source.name, ui.custom?.from, ui.custom?.to, date)
                val route = "$HISTORY/$cityId?" + opening.zip(values).mapNotNull { (name, value) -> value?.let { "$name=$it" } }.joinToString("&")
                // On top of this one, which keeps its round. Only once, even when it is tapped twice.
                if (nav.currentBackStackEntry == entry) nav.navigate(route)
            }
        }
        composable(POSTCARD) {
            val context = LocalContext.current.applicationContext
            val postcard = viewModel { PostcardViewModel(app, app.postcards.take(), artist) { pictures.fullSize(context, it) } }
            PostcardScreen(postcard, { postcard.save(chooseDocument) }) { nav.backFrom(POSTCARD) }
        }
        composable(ABOUT) { AboutScreen(nav::back, open) }
    } }
}

@Composable
private fun Screens(nav: NavHostController, start: String, tasks: AccountTasks, builder: NavGraphBuilder.() -> Unit) = Column(Modifier.fillMaxSize()) {
    val entry by nav.currentBackStackEntryAsState()
    val all by tasks.all.collectAsStateWithLifecycle()
    val screen = entry?.destination?.route
    // A notice waits while the keyboard leaves no room for it and what is being typed.
    val density = LocalDensity.current
    val keyboard = WindowInsets.ime.getBottom(density)
    val left = with(density) { (LocalWindowInfo.current.containerSize.height - keyboard).toDp() } / density.fontScale
    val wait = keyboard > 0 && left < 400.dp
    LaunchedEffect(screen, all, wait) { if (screen != null) tasks.shownOn(screen) { wait && screen !in it.screens } }
    val notices = if (screen == null || wait) emptyList() else {
        all.keys.filter { screen !in it.screens }.mapNotNull { id -> all.messageOn(screen, id)?.let { id to it } }
    }
    // The screen gets shorter while a notice shows, so nothing on it is ever covered. The system's bar is then under the notice.
    val taken = if (notices.isEmpty()) WindowInsets(0) else WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom)
    Box(Modifier.weight(1f).consumeWindowInsets(taken)) {
        if (animated) {
            NavHost(nav, start, builder = builder)
        } else {
            NavHost(nav, start, enterTransition = { EnterTransition.None }, exitTransition = { ExitTransition.None }, builder = builder)
        }
    }
    if (notices.isNotEmpty()) Column(
        Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)).padding(16.dp),
        Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally,
    ) {
        notices.forEach { (id, message) -> Notice(message, { tasks.check(id) }, { tasks.dismiss(id) }) }
    }
}

private fun NavGraphBuilder.chatScreen(app: AppViewModel, nav: NavHostController) = composable(CHAT) {
    val chat = app.chat
    val ui by chat.ui.collectAsStateWithLifecycle()
    LifecycleStartEffect(chat) {
        chat.shown()
        onStopOrDispose {}
    }
    ChatScreen(ui, chat.field, chat::type, chat::send) { nav.backFrom(CHAT) }
}

private fun NavGraphBuilder.accountScreens(app: AppViewModel, nav: NavHostController) {
    chatScreen(app, nav)
    emailScreens(app, nav)
    composable(SEARCH_CITY) {
        val search = viewModel { SearchViewModel(app) }
        val ui by search.state.collectAsStateWithLifecycle()
        val cities by app.cities.collectAsStateWithLifecycle()
        val tasks by app.tasks.all.collectAsStateWithLifecycle()
        SearchScreen(
            search.text, ui, cities.list, tasks[TaskId.Add], tasks.messageOn(SEARCH_CITY, TaskId.Add),
            { app.tasks.dismiss(TaskId.Add); search.type(it) }, search::submit, app::add, { app.tasks.check(TaskId.Add) }, nav::back,
        )
    }
    composable(SETTINGS) {
        val cities by app.cities.collectAsStateWithLifecycle()
        val tasks by app.tasks.all.collectAsStateWithLifecycle()
        // The unit comes with the list.
        LaunchedEffect(Unit) { if (app.cities.value.failed) app.loadCities() }
        SettingsScreen(
            app.email, cities.list?.unit, tasks[TaskId.SetUnit], tasks.messageOn(SETTINGS, TaskId.SetUnit),
            app::setUnit, { app.tasks.check(TaskId.SetUnit) }, { nav.open(EMAIL_SETTINGS) }, { nav.open(PASSWORD) }, nav::back,
        )
    }
    composable(PASSWORD) {
        val tasks by app.tasks.all.collectAsStateWithLifecycle()
        ChangePasswordScreen(tasks.on(PASSWORD, TaskId.ChangePassword), app::changePassword, nav::back)
    }
}

private fun NavGraphBuilder.emailScreens(app: AppViewModel, nav: NavHostController) {
    composable(EMAIL_SETTINGS) {
        val email = viewModel { EmailViewModel(app) }
        val ui by email.ui.collectAsStateWithLifecycle()
        val tasks by app.tasks.all.collectAsStateWithLifecycle()
        LaunchedEffect(Unit) { if (app.cities.value.failed) app.loadCities() }
        val actions = EmailActions(
            email::edit, email::save, { nav.open(TIMEZONE) }, email::useDeviceZone, { nav.open(NEW_ALERT) }, email::delete, email::load, email::discard, app.tasks::check,
            tasks, { tasks.messageOn(EMAIL_SETTINGS, it) },
        )
        EmailScreen(ui, app.shownUnit(), actions) { nav.backFrom(EMAIL_SETTINGS) }
    }
    // The two below are only ever on top of the email screen, and share its form.
    composable(TIMEZONE) { entry ->
        val email = entry.emailViewModel(app, nav)
        val ui by email.ui.collectAsStateWithLifecycle()
        val form = (ui as? EmailUi.Ready)?.form
        val back = { nav.backFrom(TIMEZONE) }
        if (form != null) return@composable TimezoneScreen(form.timezone, { zone ->
            if (nav.currentDestination?.route == TIMEZONE) email.edit { copy(timezone = zone) }
            back()
        }, back)
        // The app was closed meanwhile, so the form is being loaded.
        Page(BarActions(onBack = back), rememberScrollState()) { EmailStatus(ui, email::load) }
    }
    composable(NEW_ALERT) { entry ->
        val email = entry.emailViewModel(app, nav)
        val ui by email.ui.collectAsStateWithLifecycle()
        val tasks by app.tasks.all.collectAsStateWithLifecycle()
        AlertScreen(
            ui, app.shownUnit(), tasks[TaskId.AddAlert], tasks.messageOn(NEW_ALERT, TaskId.AddAlert), email::add, { app.tasks.check(TaskId.AddAlert) },
            email::load, { nav.backFrom(NEW_ALERT) },
        )
    }
}

@Composable
private fun NavBackStackEntry.emailViewModel(app: AppViewModel, nav: NavHostController): EmailViewModel {
    val owner = remember(this) { nav.getBackStackEntry(EMAIL_SETTINGS) }
    return viewModel(owner) { EmailViewModel(app) }
}

/** °C until the list has loaded, as on the website. */
@Composable
private fun AppViewModel.shownUnit(): TemperatureUnit {
    val cities by cities.collectAsStateWithLifecycle()
    return cities.list?.unit ?: TemperatureUnit.C
}

private fun NavHostController.open(route: String) = navigate(route) { launchSingleTop = true }

/** Never leaves the first screen, even when Back is tapped twice. */
private fun NavHostController.back() {
    if (previousBackStackEntry != null) popBackStack()
}

/** Only while [screen] is the current one: a second tap while it is leaving would close the one below it as well. */
private fun NavHostController.backFrom(screen: String) {
    if (currentDestination?.route == screen) back()
}
