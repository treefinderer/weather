package io.github.treefinderer.weather.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.treefinderer.weather.calc.ALERT_LIMIT
import io.github.treefinderer.weather.calc.EmailForm
import io.github.treefinderer.weather.calc.EmailText
import io.github.treefinderer.weather.calc.WEEKDAYS
import io.github.treefinderer.weather.calc.alertText
import io.github.treefinderer.weather.calc.deleteAlertName
import io.github.treefinderer.weather.calc.hourLabel
import io.github.treefinderer.weather.calc.zoneHint
import io.github.treefinderer.weather.calc.zoneName
import io.github.treefinderer.weather.model.AlertRule
import io.github.treefinderer.weather.model.TemperatureUnit

const val EMAIL = "Email notifications"
const val ADD_ALERT = "Add an alert"

/** What the email screen can do. The tasks' outcomes come with it. */
class EmailActions(
    val edit: (EmailForm.() -> EmailForm) -> Unit,
    val onSave: () -> Unit,
    val onZone: () -> Unit,
    val onDeviceZone: () -> Unit,
    val onAddAlert: () -> Unit,
    val onDelete: (Long) -> Unit,
    val onReload: () -> Unit,
    /** Leaving without saving. */
    val onDiscard: () -> Unit,
    val onCheck: (TaskId) -> Unit,
    val tasks: Map<TaskId, Task>,
    val message: (TaskId) -> Message?,
)

@Composable
fun EmailScreen(ui: EmailUi, unit: TemperatureUnit, actions: EmailActions, onBack: () -> Unit) {
    val saving = actions.tasks[TaskId.SaveEmail]
    var leaving by rememberSaveable { mutableStateOf(false) }
    // Values on their way go on, and are here again if saving them fails.
    val asks = ui is EmailUi.Ready && ui.unsaved && saving?.busy != true
    val back = { if (asks) leaving = true else onBack() }
    BackHandler(enabled = asks) { leaving = true }
    if (leaving) {
        if (asks) ConfirmDialog("Leave without saving?", null, "Stay", "Leave", onCancel = { leaving = false }) { leaving = false; actions.onDiscard(); onBack() }
        else LaunchedEffect(Unit) { leaving = false }
    }
    val scroll = rememberScrollState()
    val view = LocalView.current
    val gap = with(LocalDensity.current) { 8.dp.toPx() }
    val places = remember(scroll, gap, view) { Places(scroll, gap, view, emptyList()) }
    Page(BarActions(onBack = back), scroll) {
        Spacer(Modifier.height(16.dp))
        ScreenTitle(EMAIL)
        EmailStatus(ui, actions.onReload)
        if (ui !is EmailUi.Ready) return@Page
        Spacer(Modifier.height(12.dp))
        val locked = saving?.busy == true || saving?.unresolved == true
        Settings(ui, actions, saving, locked)
        Alerts(ui, unit, actions, places)
    }
}

/** What shows instead of the settings, on every screen that needs them. */
@Composable
fun EmailStatus(ui: EmailUi, onReload: () -> Unit) = when (ui) {
    EmailUi.Loading -> LoadingStatus(EmailText.LOADING)
    EmailUi.Failed -> FailedStatus(EmailText.LOAD_FAILED, onReload)
    EmailUi.NotAllowed -> StatusText(EmailText.NOT_ALLOWED, Modifier.padding(vertical = 24.dp))
    is EmailUi.Ready -> Unit
}

@Composable
private fun Hint(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun Line() = HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)

@Composable
private fun ColumnScope.Settings(ui: EmailUi.Ready, actions: EmailActions, saving: Task?, locked: Boolean) {
    val form = ui.form
    val edit = actions.edit
    val open = form.enabled && !locked
    WxCard(Modifier.fillMaxWidth()) { SwitchRow("Send me email notifications", form.enabled, { edit { copy(enabled = it) } }, enabled = !locked) }
    Spacer(Modifier.height(16.dp))
    Choice("Send time", hourLabel(form.sendHour), (0..23).map { hour -> hourLabel(hour) to { edit { copy(sendHour = hour) } } }, enabled = open)
    Spacer(Modifier.height(12.dp))
    FieldButton("Timezone", zoneName(form.timezone), actions.onZone, enabled = open)
    zoneHint(form.timezone, ui.account.settings?.timezone, ui.device, ui.phone)?.let {
        Hint(it.text, Modifier.padding(top = 8.dp))
        if (it.offersDevice) TextAction("Use this device's timezone", actions.onDeviceZone, enabled = open)
    }
    Hint("The send time applies to both digests.", Modifier.padding(top = 8.dp, bottom = 12.dp))
    WxCard(Modifier.fillMaxWidth()) {
        Column {
            SwitchRow("Daily digest", form.daily, { edit { copy(daily = it) } }, enabled = open)
            Line()
            SwitchRow("Weekly digest", form.weekly, { edit { copy(weekly = it) } }, enabled = open)
            Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
                Choice("Day", WEEKDAYS.getOrElse(form.weeklyDay - 1) { "" }, WEEKDAYS.mapIndexed { i, day -> day to { edit { copy(weeklyDay = i + 1) } } }, enabled = open)
            }
        }
    }
    Heading("Cities in digests")
    if (ui.account.cities.isEmpty()) Hint(EmailText.NO_CITIES) else WxCard(Modifier.fillMaxWidth()) {
        Column {
            ui.account.cities.forEachIndexed { i, city ->
                if (i > 0) Line()
                CheckRow(city.name, city.id in form.cityIds, { edit { copy(cityIds = if (it) cityIds + city.id else cityIds - city.id) } }, enabled = open)
            }
        }
    }
    ui.citiesError?.let { Outcome(it, {}, Modifier.padding(top = 8.dp)) }
    actions.message(TaskId.SaveEmail)?.let { Outcome(it, { actions.onCheck(TaskId.SaveEmail) }, Modifier.padding(top = 12.dp)) }
    Spacer(Modifier.height(16.dp))
    // An open outcome is checked first, with its own button.
    if (saving?.unresolved != true) {
        val busy = saving?.busy == true
        FilledAction(if (busy) "Saving…" else "Save notifications", actions.onSave, Modifier.align(Alignment.Start), busy = busy)
    }
}

@Composable
private fun Heading(text: String) = Text(text, Modifier.padding(top = 20.dp, bottom = 8.dp).semantics { heading() }, style = MaterialTheme.typography.titleMedium)

@Composable
private fun Alerts(ui: EmailUi.Ready, unit: TemperatureUnit, actions: EmailActions, places: Places) {
    CardTitle("Range alerts", Modifier.padding(top = 32.dp, bottom = 8.dp))
    val account = ui.account
    if (account.cities.isEmpty()) return Hint(EmailText.NO_CITIES)
    val alerts = account.alerts
    var asking by rememberSaveable { mutableStateOf<Long?>(null) }
    val ids = alerts.map { it.id }
    var before by remember { mutableStateOf(ids) }
    val limited = alerts.size >= ALERT_LIMIT
    LaunchedEffect(ids) {
        val old = before
        before = ids
        // After a deletion, the next alert's button gets the focus that the deleted one had.
        val gone = old.indexOfFirst { it !in ids }
        if (gone < 0) return@LaunchedEffect
        val next = old.drop(gone).firstOrNull { it in ids } ?: ids.lastOrNull()
        places.focusOn(if (next == null) Place.AddAlert else Place.DeleteAlert(next))
    }
    alerts.find { it.id == asking }.let { alert ->
        if (alert == null) asking = null
        else ConfirmDialog("Delete this alert?", alertText(alert.range, account.cities, unit), "Cancel", "Delete", onCancel = { asking = null }) {
            asking = null
            actions.onDelete(alert.id)
        }
    }
    if (alerts.isNotEmpty()) WxCard(Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
        Column {
            alerts.forEachIndexed { i, alert ->
                if (i > 0) Line()
                // Without its key, a deleted row would turn into the next one under a screen reader, which then says nothing.
                key(alert.id) { AlertRow(alert, ui, unit, actions, places) { asking = alert.id } }
            }
        }
    }
    // Added while another screen was open.
    actions.message(TaskId.AddAlert)?.let { Outcome(it, { actions.onCheck(TaskId.AddAlert) }, Modifier.padding(bottom = 12.dp)) }
    if (limited) Text(EmailText.LIMIT, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
    else OutlinedAction(ADD_ALERT, actions.onAddAlert, Modifier.place(places, Place.AddAlert), enabled = ui.form.enabled)
}

@Composable
private fun AlertRow(alert: AlertRule, ui: EmailUi.Ready, unit: TemperatureUnit, actions: EmailActions, places: Places, onAsk: () -> Unit) {
    val id = TaskId.DeleteAlert(alert.id)
    val task = actions.tasks[id]
    val busy = task?.busy == true
    Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp)) {
        actions.message(id)?.let { Outcome(it, { actions.onCheck(id) }, Modifier.padding(vertical = 8.dp)) }
        val label = if (busy) "Deleting…" else "Delete"
        val button = @Composable {
            // An open outcome is checked first, with its own button.
            if (task?.unresolved != true) TextAction(
                label, { if (!busy) onAsk() }, Modifier.semantics { if (busy) disabled() }.place(places, Place.DeleteAlert(alert.id)),
                enabled = ui.form.enabled, color = MaterialTheme.colorScheme.error,
                spoken = if (busy) "Deleting…, ${alertText(alert.range, ui.account.cities, unit)}" else deleteAlertName(alert.range, ui.account.cities),
            )
        }
        val text = @Composable { modifier: Modifier -> Text(alertText(alert.range, ui.account.cities, unit), modifier, style = MaterialTheme.typography.bodyLarge) }
        if (LocalDensity.current.fontScale > 1.3f) {
            text(Modifier.padding(end = 12.dp))
            button()
        } else Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            text(Modifier.weight(1f))
            button()
        }
    }
}
