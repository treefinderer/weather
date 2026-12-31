package io.github.treefinderer.weather.ui

import android.text.InputType
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.PlatformTextInputMethodRequest
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.github.treefinderer.weather.calc.ALERT_LIMIT
import io.github.treefinderer.weather.calc.AlertCheck
import io.github.treefinderer.weather.calc.AlertCondition
import io.github.treefinderer.weather.calc.AlertMetric
import io.github.treefinderer.weather.calc.AlertSlot
import io.github.treefinderer.weather.calc.EmailText
import io.github.treefinderer.weather.calc.checkAlert
import io.github.treefinderer.weather.model.AlertRange
import io.github.treefinderer.weather.model.TemperatureUnit

/** The website's form for a new alert. After adding one it is ready for the next, as there. */
@Composable
fun AlertScreen(
    ui: EmailUi, unit: TemperatureUnit, adding: Task?, message: Message?, onAdd: (AlertRange) -> Unit, onCheck: () -> Unit, onReload: () -> Unit, onBack: () -> Unit,
) = Page(BarActions(onBack = onBack), rememberScrollState(), maxWidth = 480.dp) {
    Spacer(Modifier.height(16.dp))
    ScreenTitle(ADD_ALERT)
    EmailStatus(ui, onReload)
    if (ui !is EmailUi.Ready) return@Page
    Spacer(Modifier.height(12.dp))
    val cities = ui.account.cities
    if (cities.isEmpty()) return@Page StatusText(EmailText.NO_CITIES)
    var city by rememberSaveable { mutableStateOf<Long?>(null) }
    var metric by rememberSaveable { mutableStateOf(AlertMetric.TEMPERATURE) }
    var condition by rememberSaveable { mutableStateOf(AlertCondition.OUTSIDE) }
    var slot by rememberSaveable { mutableStateOf(AlertSlot.BOTH) }
    var min by rememberSaveable { mutableStateOf("") }
    var max by rememberSaveable { mutableStateOf("") }
    var minError by rememberSaveable { mutableStateOf<String?>(null) }
    var maxError by rememberSaveable { mutableStateOf<String?>(null) }
    val minFocus = remember { FocusRequester() }
    val maxFocus = remember { FocusRequester() }
    val hide = hideKeyboard()
    val chosen = cities.find { it.id == city } ?: cities.first()
    val busy = adding?.busy == true
    val unresolved = adding?.unresolved == true
    val limited = ui.account.alerts.size >= ALERT_LIMIT
    val open = !busy && !unresolved
    OnNews(message) {
        if (message?.tone != Tone.OK) return@OnNews
        min = ""
        max = ""
    }
    fun submit() {
        if (!open || limited) return
        val check: AlertCheck = checkAlert(metric, min, max, unit)
        minError = check.minError
        maxError = check.maxError
        val range = check.range
        if (range == null) {
            (if (check.minError != null) minFocus else maxFocus).requestFocus()
            return
        }
        hide()
        onAdd(AlertRange(chosen.id, metric.key, condition.key, slot.key, range.first, range.second))
    }
    Choice("City", chosen.name, cities.map { it.name to { city = it.id } }, enabled = open)
    Spacer(Modifier.height(4.dp))
    Choice("Measure", metric.label, AlertMetric.entries.map { it.label to { metric = it } }, enabled = open)
    Spacer(Modifier.height(4.dp))
    Choice("When", condition.label, AlertCondition.entries.map { it.label to { condition = it } }, enabled = open)
    Spacer(Modifier.height(4.dp))
    Choice("Reading", slot.label, AlertSlot.entries.map { it.label to { slot = it } }, enabled = open)
    Spacer(Modifier.height(4.dp))
    val label = metric.unitLabel(unit)
    SignedNumbers {
        Field(
            "Min ($label)", min, { min = it }, Modifier.focusRequester(minFocus), isError = minError != null, locked = !open, hint = minError,
            keyboard = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next), actions = KeyboardActions(onNext = { maxFocus.requestFocus() }),
        )
        Spacer(Modifier.height(4.dp))
        Field(
            "Max ($label)", max, { max = it }, Modifier.focusRequester(maxFocus), isError = maxError != null, locked = !open, hint = maxError,
            keyboard = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done), actions = KeyboardActions(onDone = { submit() }),
        )
    }
    message?.let { Outcome(it, onCheck, Modifier.padding(top = 8.dp)) }
    Spacer(Modifier.height(16.dp))
    // An open outcome is checked first, with its own button.
    if (unresolved) return@Page
    if (!limited) return@Page FilledAction(if (busy) "Adding…" else "Add alert", ::submit, Modifier.fillMaxWidth(), busy = busy)
    if (message?.text != EmailText.LIMIT) Text(EmailText.LIMIT, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
}

/** The decimal keyboard inside it also has a minus, which some keyboards only show when they are asked. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun SignedNumbers(content: @Composable () -> Unit) = InterceptPlatformTextInput({ request, next ->
    next.startInputMethod(
        PlatformTextInputMethodRequest { info -> request.createInputConnection(info).also { info.inputType = info.inputType or InputType.TYPE_NUMBER_FLAG_SIGNED } },
    )
}, content)
