package io.github.treefinderer.weather.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import io.github.treefinderer.weather.R
import io.github.treefinderer.weather.calc.ChatText

@Composable
fun SignInScreen(
    ui: SignInUi,
    /** "Resend confirmation email", which is offered after an address that isn't confirmed. */
    resending: Task?,
    onSignIn: (email: String, password: String) -> Unit,
    onResend: (email: String) -> Unit,
    onCreate: () -> Unit,
    onForgot: (email: String) -> Unit,
    onChat: () -> Unit,
    onBack: () -> Unit,
) {
    var email by rememberSaveable { mutableStateOf("") }
    // Never saved: a rotation clears it.
    var password by remember { mutableStateOf("") }
    val emailFocus = remember { FocusRequester() }
    val passwordFocus = remember { FocusRequester() }
    val errorInView = remember { BringIntoViewRequester() }

    val mode = LocalInputModeManager.current
    val hide = hideKeyboard()

    LaunchedEffect(ui) {
        // On a small touch screen the keyboard would cover the message.
        if (ui.error != null && ui.error != SignInError.EMPTY) hide()
        when (ui.error) {
            SignInError.WRONG_DETAILS -> {
                password = ""
                if (mode.inputMode == InputMode.Keyboard) passwordFocus.requestFocus()
            }
            SignInError.EMPTY -> (if (email.isBlank()) emailFocus else passwordFocus).requestFocus()
            else -> Unit
        }
        if (ui.error != null) errorInView.bringIntoView()
    }

    Page(BarActions(onBack = onBack), scroll = rememberScrollState(), maxWidth = 480.dp) {
        Column(Modifier.fillMaxWidth().padding(vertical = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Image(painterResource(R.drawable.ic_logo), null, Modifier.size(56.dp))
            Spacer(Modifier.height(16.dp))
            ScreenTitle("Weather Insights", Modifier.align(Alignment.CenterHorizontally))
        }
        val wrong = ui.error == SignInError.WRONG_DETAILS
        val empty = ui.error == SignInError.EMPTY
        Field(
            "Email", email, { email = it }, Modifier.focusRequester(emailFocus),
            isError = wrong || (empty && email.isBlank()),
            type = ContentType.Username + ContentType.EmailAddress,
            keyboard = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
            actions = KeyboardActions(onNext = { passwordFocus.requestFocus() }),
        )
        // The field adds 8dp above its edge for the label.
        Spacer(Modifier.height(4.dp))
        Field(
            "Password", password, { password = it }, Modifier.focusRequester(passwordFocus),
            isError = wrong || (empty && password.isEmpty()),
            type = ContentType.Password,
            keyboard = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
            actions = KeyboardActions(onDone = { onSignIn(email, password) }),
            transformation = PasswordVisualTransformation(),
        )
        // The reply to Resend takes the place of the error it is about.
        val resent = resending?.message
        val inView = Modifier.padding(top = 8.dp).bringIntoViewRequester(errorInView)
        if (resent != null) Outcome(resent, {}, inView) else if (ui.error != null) ErrorText(ui.errorText, inView)
        if (ui.error == SignInError.UNCONFIRMED) {
            val busy = resending?.busy == true
            OutlinedAction(
                if (busy) "Sending…" else "Resend confirmation email", { if (!busy) onResend(email) },
                Modifier.fillMaxWidth().padding(top = 12.dp), enabled = !ui.busy,
            )
        }
        Spacer(Modifier.height(16.dp))
        FilledAction(
            if (ui.signingIn) "Signing in…" else "Sign in",
            { onSignIn(email, password) }, Modifier.fillMaxWidth(), busy = ui.busy,
        )
        HorizontalDivider(Modifier.padding(vertical = 24.dp), color = MaterialTheme.colorScheme.outlineVariant)
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextAction("Create account", onCreate, enabled = !ui.busy)
            TextAction("Forgot password?", { onForgot(email) }, enabled = !ui.busy)
        }
        TextAction(ChatText.TITLE, onChat, Modifier.align(Alignment.CenterHorizontally), enabled = !ui.busy)
    }
}
