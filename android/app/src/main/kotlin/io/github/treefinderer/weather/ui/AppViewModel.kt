package io.github.treefinderer.weather.ui

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import coil3.ImageLoader
import io.github.treefinderer.weather.calc.ExploreMemory
import io.github.treefinderer.weather.calc.SectionId
import io.github.treefinderer.weather.data.Backend
import io.github.treefinderer.weather.data.Change
import io.github.treefinderer.weather.data.Loaded
import io.github.treefinderer.weather.data.PlaceSearch
import io.github.treefinderer.weather.data.PostcardFiles
import io.github.treefinderer.weather.data.SignInResult
import io.github.treefinderer.weather.data.SignUpResult
import io.github.treefinderer.weather.data.WeatherRepository
import io.github.treefinderer.weather.data.WriteResult
import io.github.treefinderer.weather.model.AlertRule
import io.github.treefinderer.weather.model.CardWeather
import io.github.treefinderer.weather.model.City
import io.github.treefinderer.weather.model.CityList
import io.github.treefinderer.weather.model.CityWithLatest
import io.github.treefinderer.weather.model.EmailAccount
import io.github.treefinderer.weather.model.EmailSettings
import io.github.treefinderer.weather.model.Part
import io.github.treefinderer.weather.model.Place
import io.github.treefinderer.weather.model.TemperatureUnit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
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
    /** It can end signed in, so nothing else may open meanwhile. */
    val creatingAccount: Boolean = false,
) {
    val busy: Boolean get() = signingIn || openingDemo || creatingAccount
}

/** [failed] with a [list] is a failed refresh: the list stays on screen. */
data class CitiesUi(val list: CityList? = null, val loading: Boolean = false, val failed: Boolean = false)

/** Data older than this is loaded again when its screen comes back. The pictures' addresses end after an hour, so it is less. */
val STALE_AFTER: Duration = Duration.ofMinutes(50)

/** The session, the sign-in form and the city list, shared by every screen. */
class AppViewModel(
    private val backend: Backend,
    private val saved: SavedStateHandle,
    /** Which of History's sections are open, for every city and period. It outlives the app and the session. */
    private val sections: OpenSections,
    /** The chosen activity and the game's score. They outlive both too. */
    val memory: ExploreMemory,
    postcardFiles: PostcardFiles,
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
    /** When the addresses of the cards' pictures were given. */
    private var signedAt = Instant.MIN
    private var entryJob: Job? = null

    /** The changes made since the running load began. Its reply can be from before them. */
    private val sinceLoad = mutableListOf<Change>()

    /** The demo's unit is only for this visit. */
    private var demoUnit = TemperatureUnit.C

    /** Everything that is sent for the account. */
    val tasks = AccountTasks(viewModelScope, backend.account, ::changed, ::sessionEnded)
    val places: PlaceSearch get() = backend.places

    private val _emailChanges = MutableSharedFlow<Pair<Change.Email, AlertRule?>>(extraBufferCapacity = 64)

    /** What the server has changed for the email screen, with the alert that was added. */
    val emailChanges: SharedFlow<Pair<Change.Email, AlertRule?>> = _emailChanges.asSharedFlow()

    /**
     * What Save sent, until the server has it or the user drops it. The email screen can be left while it is on its way, and
     * finds it here if it fails.
     */
    var unsavedEmail: EmailSettings? = null

    /** One conversation, which every screen and a turned phone keep, and which a new session starts afresh. */
    val chat = Chat(viewModelScope, backend.assistant, now, ::sessionEnded)

    /** The open session's postcards, and their way to a file. */
    val postcards = Postcards(viewModelScope, postcardFiles)

    /** Loads the open session's pictures. Ask once for each session: after it, it loads nothing. */
    val pictureLoader: ImageLoader get() = backend.pictures.loader
    val email: String? get() = backend.email()

    /** The open session's repository. */
    val repository: WeatherRepository
        get() = if ((_session.value as? Session.Open)?.demo == true) backend.demo else backend.account

    init {
        viewModelScope.launch {
            if (backend.restoreSession()) {
                // The same id as before the app was closed, so its screens can be restored.
                _session.value = Session.Open(demo = false, id = saved[SESSION_ID] ?: nextId())
                chat.reset(signedIn = true)
                loadCities()
            } else {
                // What an earlier session left when the app was closed.
                backend.pictures.clear()
                postcards.end()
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
        tasks.dismiss(TaskId.Resend)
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
            if (error == null) openAccount()
        }
    }

    private fun openAccount() {
        _session.value = Session.Open(demo = false, id = nextId())
        loadCities()
        tasks.reset()
        unsavedEmail = null
        chat.reset(signedIn = true)
    }

    /** Doesn't keep the password: it goes from the form into the request. */
    fun signUp(email: String, password: String, confirm: String) {
        if (_signIn.value.busy || _session.value != Session.SignedOut) return
        _signIn.value = SignInUi(creatingAccount = true)
        tasks.submit(TaskId.SignUp) {
            val result = backend.signUp(email, password, confirm)
            _signIn.value = SignInUi()
            when (result) {
                is SignUpResult.Done -> result.result
                SignUpResult.SignedIn -> null.also { openAccount() }
            }
        }
    }

    fun resendConfirmation(email: String) = tasks.submit(TaskId.Resend) { backend.resendConfirmation(email) }

    fun requestReset(email: String) = tasks.submit(TaskId.Reset) { backend.requestReset(email) }

    fun changePassword(current: String, password: String, confirm: String) {
        if (isAccount) tasks.submit(TaskId.ChangePassword) { backend.changePassword(current, password, confirm) }
    }

    private val isAccount get() = (_session.value as? Session.Open)?.demo == false

    fun add(place: Place) = send(Change.Add(place))
    fun remove(city: City) = send(Change.Remove(city))

    /** Saved for an account. The demo's is never sent. */
    fun setUnit(unit: TemperatureUnit) {
        // One that couldn't be read may be another than the one on show.
        if (isAccount) return if (unit != this.unit || _cities.value.list?.unitRead == false) send(Change.SetUnit(unit)) else Unit
        demoUnit = unit
        _cities.update { it.copy(list = it.list?.copy(unit = unit)) }
    }

    private val unit: TemperatureUnit get() = _cities.value.list?.unit ?: TemperatureUnit.C

    fun send(change: Change) {
        if (isAccount) tasks.send(change)
    }

    /** What the email screen shows and edits. */
    suspend fun emailAccount(): Loaded<EmailAccount> = if (isAccount) backend.account.emailAccount() else Loaded.Failed

    /** The server has made [change], so the list gets it too, without another load. */
    private fun changed(change: Change, result: WriteResult.Success) {
        if (change is Change.Email) {
            if (change is Change.SaveEmail) unsavedEmail = null
            _emailChanges.tryEmit(change to result.alert)
            return
        }
        sinceLoad += change
        if (_cities.value.list == null) loadCities()
        _cities.update { it.copy(list = it.list?.with(change)) }
        if (change is Change.Add) loadLatest(change.place.asCity())
    }

    private fun loadLatest(city: City) = tasks.launch {
        backend.account.latest(city).collect { reply ->
            when (reply) {
                is Loaded.Success -> _cities.update { ui ->
                    ui.copy(list = ui.list?.let { list -> list.copy(cities = list.cities.map { if (it.city.id == city.id) reply.value.keeping(it) else it }) })
                }
                is Loaded.SessionEnded -> sessionEnded()
                is Loaded.Failed, is Loaded.Gone -> Unit
            }
        }
    }

    private fun CityList.with(change: Change): CityList = when (change) {
        is Change.Add -> if (cities.any { it.city.id == change.place.id }) this else copy(cities = cities + CityWithLatest(change.place.asCity(), emptyList()))
        is Change.Remove -> copy(cities = cities.filter { it.city.id != change.city.id })
        is Change.SetUnit -> copy(unit = change.unit, unitRead = true)
        is Change.Email -> this
    }

    /** Sign in was opened from Welcome: messages from an earlier try don't come along. */
    fun signInOpened() {
        _signIn.update { if (it.busy) it else SignInUi() }
        tasks.dismiss(TaskId.Resend)
    }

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
                tasks.reset()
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
        // The demo has no chat, so a visitor's conversation goes on after it.
        if (isAccount) chat.reset(signedIn = false)
        unsavedEmail = null
        entryJob?.cancel()
        citiesJob?.cancel()
        citiesReply = null
        tasks.reset()
        sinceLoad.clear()
        demoUnit = TemperatureUnit.C
        _cities.value = CitiesUi()
        _signIn.value = SignInUi(error = error, errorText = error?.text.orEmpty())
        _session.value = Session.SignedOut
        backend.pictures.clear()
        postcards.end()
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
        sinceLoad.clear()
        citiesJob = viewModelScope.launch {
            repository.cities().collect { reply ->
                if (_session.value == open) {
                    citiesAt = now()
                    when (reply) {
                        is Loaded.Success -> {
                            tasks.listLoaded(reply.value)
                            if (reply.value.hasAddresses) signedAt = now()
                            // A unit that couldn't be read stays what it was.
                            val before = _cities.value.list?.takeIf { !reply.value.unitRead }
                            val read = if (before == null) reply.value else reply.value.copy(unit = before.unit, unitRead = before.unitRead)
                            val list = sinceLoad.fold(read) { list, change -> list.with(change) }
                            _cities.update { CitiesUi((if (open.demo) list.copy(unit = demoUnit) else list).keeping(it.list)) }
                        }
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
        val before = earlier?.cities?.associateBy { it.city.id } ?: return this
        return copy(cities = cities.map { card -> before[card.city.id]?.let { card.keeping(it) } ?: card })
    }

    /** A city that was just added can have its readings before the list does. */
    private fun CityWithLatest.keeping(old: CityWithLatest): CityWithLatest = copy(
        latest = latest.ifEmpty { old.latest },
        weather = CardWeather(
            weather.air ?: old.weather.air, weather.sea ?: old.weather.sea, weather.sunshine ?: old.weather.sunshine,
            old.weather.picture.takeIf { it is Part.Ready && (weather.picture is Part.Loading || weather.picture is Part.Failed) } ?: weather.picture,
        ),
    )

    /** Your cities came on screen. */
    fun citiesShown() {
        val cities = _cities.value
        if ((cities.list != null || cities.failed) && isStale(citiesAt)) loadCities()
        // The last load failed, and left pictures whose addresses have ended.
        else if (!cities.loading && cities.list?.hasAddresses == true && isStale(signedAt)) loadCities()
    }

    private val CityList.hasAddresses get() = cities.any { (it.weather.picture as? Part.Ready)?.value?.address != null }

    fun isStale(loadedAt: Instant): Boolean = now().isAfter(loadedAt.plus(STALE_AFTER))

    private companion object {
        const val SESSION_ID = "session"
    }
}
