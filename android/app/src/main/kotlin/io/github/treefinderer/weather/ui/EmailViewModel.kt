package io.github.treefinderer.weather.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.treefinderer.weather.calc.EmailForm
import io.github.treefinderer.weather.calc.EmailText
import io.github.treefinderer.weather.calc.UTC
import io.github.treefinderer.weather.calc.isZone
import io.github.treefinderer.weather.calc.offeredZone
import io.github.treefinderer.weather.calc.toSettings
import io.github.treefinderer.weather.data.Change
import io.github.treefinderer.weather.data.Loaded
import io.github.treefinderer.weather.model.AlertRange
import io.github.treefinderer.weather.model.AlertRule
import io.github.treefinderer.weather.model.EmailAccount
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.TimeZone

sealed interface EmailUi {
    data object Loading : EmailUi
    data object Failed : EmailUi

    /** The account isn't one that emails can go to yet. */
    data object NotAllowed : EmailUi

    data class Ready(
        /** As the server has it. */
        val account: EmailAccount,
        val form: EmailForm,
        /** The form as it was filled in or last saved. */
        val saved: EmailForm,
        /** This phone's own time zone, and its name in the timezone list, or null when it has none there. */
        val phone: String,
        val device: String?,
        /** A stored time zone that this phone doesn't know, until another is saved or the phone's own chosen. */
        val unknownZone: String? = null,
        /** Under the cities, when Save sent nothing. New for every press. */
        val citiesError: Message? = null,
    ) : EmailUi {
        val unsaved: Boolean get() = form != saved
    }
}

/**
 * The email screen with its form, and the screens on top of it, until it is left. What is typed is only in here: it survives
 * a turned phone, but not closing the app.
 */
class EmailViewModel(private val app: AppViewModel, private val zone: () -> String = { TimeZone.getDefault().id }) : ViewModel() {
    private val _ui = MutableStateFlow<EmailUi>(EmailUi.Loading)
    val ui: StateFlow<EmailUi> = _ui.asStateFlow()
    private var loading: Job? = null

    /** What the server has changed since the running load began. Its reply can be from before. */
    private val sinceLoad = mutableListOf<Pair<Change.Email, AlertRule?>>()

    init {
        viewModelScope.launch {
            app.emailChanges.collect { (change, alert) ->
                if (loading?.isActive == true) sinceLoad += change to alert
                _ui.update { if (it is EmailUi.Ready) it.with(change, alert) else it }
            }
        }
        load()
    }

    fun load() {
        if (loading?.isActive == true) return
        _ui.value = EmailUi.Loading
        sinceLoad.clear()
        loading = viewModelScope.launch {
            when (val reply = app.emailAccount()) {
                is Loaded.Success -> {
                    app.tasks.emailLoaded(reply.value)
                    _ui.value = if (reply.value.allowed) sinceLoad.fold(filled(reply.value)) { ui, (change, alert) -> ui.with(change, alert) } else EmailUi.NotAllowed
                }
                is Loaded.SessionEnded -> app.sessionEnded()
                is Loaded.Failed, is Loaded.Gone -> _ui.value = EmailUi.Failed
            }
        }
    }

    private fun filled(account: EmailAccount): EmailUi.Ready {
        val own = zone()
        val device = offeredZone(own)
        val saved = EmailForm.of(account.settings, account.cities, device ?: UTC)
        val unsaved = app.unsavedEmail.takeIf { it != account.settings }
        app.unsavedEmail = unsaved
        val form = unsaved?.let { EmailForm.of(it, account.cities, device ?: UTC) } ?: saved
        return EmailUi.Ready(account, form, saved, own, device, account.settings?.timezone?.takeIf { unsaved == null && !isZone(it) })
    }

    private fun EmailUi.Ready.with(change: Change.Email, alert: AlertRule?): EmailUi.Ready = when (change) {
        is Change.SaveEmail -> filled(account.copy(settings = change.settings)).let { if (unsaved && form != it.form) it.copy(form = form) else it }
        is Change.AddAlert -> if (alert == null || account.alerts.any { it.id == alert.id }) this else copy(account = account.copy(alerts = account.alerts + alert))
        is Change.DeleteAlert -> copy(account = account.copy(alerts = account.alerts.filter { it.id != change.id }))
    }

    /** Nothing changes while the last values are on their way, or may have arrived. */
    private val isLocked get() = app.tasks.all.value[TaskId.SaveEmail].let { it?.busy == true || it?.unresolved == true }

    fun edit(change: EmailForm.() -> EmailForm) {
        if (!isLocked) _ui.update { if (it is EmailUi.Ready) it.copy(form = it.form.change()) else it }
    }

    fun useDeviceZone() {
        if (!isLocked) _ui.update { if (it is EmailUi.Ready && it.device != null) it.copy(form = it.form.copy(timezone = it.device), unknownZone = null) else it }
    }

    fun save() {
        val now = _ui.value as? EmailUi.Ready ?: return
        if (isLocked) return
        val settings = now.form.toSettings(now.account.settings, now.account.cities)
        _ui.value = now.copy(citiesError = if (settings == null) Message(EmailText.CHOOSE_CITY, Tone.ERROR) else null)
        // Old news about the last one would stand beside the message.
        if (settings == null) return app.tasks.dismiss(TaskId.SaveEmail)
        app.unsavedEmail = settings
        app.send(Change.SaveEmail(settings))
    }

    /** The user leaves without saving. */
    fun discard() {
        app.unsavedEmail = null
    }

    /** Changed back by hand after a failed save. */
    override fun onCleared() {
        if ((_ui.value as? EmailUi.Ready)?.unsaved == false) app.unsavedEmail = null
    }

    fun add(alert: AlertRange) {
        val now = _ui.value as? EmailUi.Ready ?: return
        app.send(Change.AddAlert(alert, now.account.alerts.map { it.id }.toSet()))
    }

    fun delete(id: Long) = app.send(Change.DeleteAlert(id))
}
