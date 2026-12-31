package io.github.treefinderer.weather.ui

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.treefinderer.weather.calc.ExploreMemory
import io.github.treefinderer.weather.calc.SectionId
import io.github.treefinderer.weather.data.Backend
import io.github.treefinderer.weather.data.Loaded
import io.github.treefinderer.weather.data.SignInResult
import io.github.treefinderer.weather.data.WeatherRepository
import io.github.treefinderer.weather.model.CardWeather
import io.github.treefinderer.weather.model.City
import io.github.treefinderer.weather.model.CityList
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.Instant

sealed interface Session {
    /** The stored session is being read. */
    data object Starting : Session

    data object SignedOut : Session

    /** [id] is new for every sign-in and demo, so screens and their state never carry over from one to the next. */
    data class Open(val demo: Boolean, val id: Int) : Session
}

enum class SignInError(val text: String) {
    EMPTY("Enter your email and password."),
    WRONG_DETAILS("Email or password is incorrect."),
    UNCONFIRMED("Please confirm your email first."),
    UNREACHABLE("Can't reach the server. Check your connection and try again."),
    SESSION_ENDED("Please sign in again."),

    /** The text comes from the server instead. */
    SERVER(""),
}

data class SignInUi(
    val signingIn: Boolean = false,
    val openingDemo: Boolean = false,
    val error: SignInError? = null,
    val errorText: String = "",
    val demoFailed: Boolean = false,
) {
    val busy: Boolean get() = signingIn || openingDemo
}

/** [failed] with a [list] is a failed refresh: the list stays on screen. */
data class CitiesUi(val list: CityList? = null, val loading: Boolean = false, val failed: Boolean = false)

/** Data older than this is loaded again when its screen comes back. */
val STALE_AFTER: Duration = Duration.ofHours(1)

/** The session, the sign-in form and the city list, shared by every screen. */
class AppViewModel(
    private val backend: Backend,
    private val saved: SavedStateHandle,
    /** Which of History's sections are open, for every city and period. It outlives the app and the session. */
    private val sections: OpenSections,
    /** The chosen activity and the game's score. They outlive both too. */
    val memory: ExploreMemory,
    val now: () -> Instant = Instant::now,
) : ViewModel() {
    private val _openSections = MutableStateFlow(sections.read())
    val openSections: StateFlow<Set<SectionId>> = _openSections.asStateFlow()

    fun setSectionOpen(id: SectionId, open: Boolean) {
        _openSections.update { if (open) it + id else it - id }
        sections.write(_openSections.value)
    }

    private val _session = MutableStateFlow<Session>(Session.Starting)
    val session: StateFlow<Session> = _session.asStateFlow()

    private val _signIn = MutableStateFlow(SignInUi())
    val signIn: StateFlow<SignInUi> = _signIn.asStateFlow()

    private val _cities = MutableStateFlow(CitiesUi())
    val cities: StateFlow<CitiesUi> = _cities.asStateFlow()

    /** The load that is running, with its optional parts, and the reply that the list itself gives. */
    private var citiesJob: Job? = null
    private var citiesReply: Deferred<Loaded<CityList>>? = null
    private var citiesAt: Instant = Instant.MIN
    private var entryJob: Job? = null

    /** The open session's repository. */
    val repository: WeatherRepository
        get() = if ((_session.value as? Session.Open)?.demo == true) backend.demo else backend.account

    init {
        viewModelScope.launch {
            if (backend.restoreSession()) {
                // The same id as before the app was closed, so its screens can be restored.
                _session.value = Session.Open(demo = false, id = saved[SESSION_ID] ?: nextId())
                loadCities()
            } else {
                _session.value = Session.SignedOut
            }
        }
    }

    private fun nextId(): Int = ((saved.get<Int>(SESSION_ID) ?: 0) + 1).also { saved[SESSION_ID] = it }

    fun signIn(email: String, password: String) {
        if (_signIn.value.busy || _session.value != Session.SignedOut) return
        if (email.isBlank() || password.isEmpty()) {
            _signIn.value = SignInUi(error = SignInError.EMPTY, errorText = SignInError.EMPTY.text)
            return
        }
        _signIn.value = SignInUi(signingIn = true)
        entryJob = viewModelScope.launch {
            val error = when (val result = backend.signIn(email.trim(), password)) {
                SignInResult.Success -> null
                SignInResult.WrongDetails -> SignInError.WRONG_DETAILS
                SignInResult.Unconfirmed -> SignInError.UNCONFIRMED
                SignInResult.Unreachable -> SignInError.UNREACHABLE
                is SignInResult.ServerError -> {
                    _signIn.value = SignInUi(error = SignInError.SERVER, errorText = result.message)
                    return@launch
                }
            }
            _signIn.value = SignInUi(error = error, errorText = error?.text.orEmpty())
            if (error == null) {
                _session.value = Session.Open(demo = false, id = nextId())
                loadCities()
            }
        }
    }

    /** Sign in was opened from Welcome: messages from an earlier try don't come along. */
    fun signInOpened() = _signIn.update { if (it.busy) it else SignInUi() }

    fun openDemo() {
        if (_signIn.value.busy || _session.value != Session.SignedOut) return
        _signIn.value = SignInUi(openingDemo = true)
        entryJob = viewModelScope.launch {
            val reply = backend.demo.cities().first()
            if (reply is Loaded.Success) {
                _signIn.value = SignInUi()
                citiesAt = now()
                _cities.value = CitiesUi(reply.value)
                _session.value = Session.Open(demo = true, id = nextId())
            } else {
                _signIn.value = SignInUi(demoFailed = true)
            }
        }
    }

    fun exitDemo() {
        if ((_session.value as? Session.Open)?.demo == true) leave()
    }

    fun signOut() {
        if ((_session.value as? Session.Open)?.demo != false) return
        leave()
        viewModelScope.launch { backend.signOut() }
    }

    /** A reply said the stored session no longer works. */
    fun sessionEnded() {
        if ((_session.value as? Session.Open)?.demo == false) leave(SignInError.SESSION_ENDED)
    }

    /** Signed out, dropping everything loaded. */
    private fun leave(error: SignInError? = null) {
        entryJob?.cancel()
        citiesJob?.cancel()
        citiesReply = null
        _cities.value = CitiesUi()
        _signIn.value = SignInUi(error = error, errorText = error?.text.orEmpty())
        _session.value = Session.SignedOut
    }

    fun city(id: Long): City? = _cities.value.list?.cities?.find { it.city.id == id }?.city

    /**
     * Loads the list, or joins the load already running. The result is the list's own; the cards' optional lines arrive
     * after it.
     */
    fun loadCities(): Deferred<Loaded<CityList>> {
        citiesReply?.takeIf { it.isActive }?.let { return it }
        val open = _session.value as? Session.Open ?: return CompletableDeferred(Loaded.Failed)
        // An earlier load can still be waiting for its optional lines.
        citiesJob?.cancel()
        val result = CompletableDeferred<Loaded<CityList>>()
        _cities.update { it.copy(loading = true, failed = it.failed && it.list != null) }
        citiesReply = result
        citiesJob = viewModelScope.launch {
            repository.cities().collect { reply ->
                if (_session.value == open) {
                    citiesAt = now()
                    when (reply) {
                        is Loaded.Success -> _cities.update { CitiesUi(reply.value.keeping(it.list)) }
                        is Loaded.SessionEnded -> sessionEnded()
                        is Loaded.Failed, is Loaded.Gone -> _cities.update { it.copy(loading = false, failed = true) }
                    }
                }
                result.complete(reply)
            }
        }.also { job -> job.invokeOnCompletion { result.cancel() } }
        return result
    }

    /** The cards' lines from [earlier] stay until newer ones arrive, and when those fail. */
    private fun CityList.keeping(earlier: CityList?): CityList {
        val before = earlier?.cities?.associate { it.city.id to it.weather } ?: return this
        return copy(
            cities = cities.map { card ->
                val old = before[card.city.id] ?: return@map card
                val new = card.weather
                card.copy(weather = CardWeather(new.air ?: old.air, new.sea ?: old.sea, new.sunshine ?: old.sunshine))
            },
        )
    }

    /** Your cities came on screen. */
    fun citiesShown() {
        if (_cities.value.let { it.list != null || it.failed } && isStale(citiesAt)) loadCities()
    }

    fun isStale(loadedAt: Instant): Boolean = now().isAfter(loadedAt.plus(STALE_AFTER))

    private companion object {
        const val SESSION_ID = "session"
    }
}
