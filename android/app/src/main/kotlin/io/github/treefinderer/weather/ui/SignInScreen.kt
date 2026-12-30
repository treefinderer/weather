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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.treefinderer.weather.R

@Composable
fun SignInScreen(
    ui: SignInUi,
    onSignIn: (email: String, password: String) -> Unit,
    onDemo: () -> Unit,
    onWebsite: () -> Unit,
    onAbout: () -> Unit,
) {
    var email by rememberSaveable { mutableStateOf("") }
    // Never saved: a rotation clears it.
    var password by remember { mutableStateOf("") }
    val emailFocus = remember { FocusRequester() }
    val passwordFocus = remember { FocusRequester() }
    val errorInView = remember { BringIntoViewRequester() }

    LaunchedEffect(ui) {
        when (ui.error) {
            SignInError.WRONG_DETAILS -> {
                password = ""
                passwordFocus.requestFocus()
            }
            SignInError.EMPTY -> (if (email.isBlank()) emailFocus else passwordFocus).requestFocus()
            else -> Unit
        }
        if (ui.error != null) errorInView.bringIntoView()
    }

    Page(bar = null, scroll = rememberScrollState(), maxWidth = 480.dp) {
        Column(Modifier.fillMaxWidth().padding(top = 48.dp, bottom = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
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
        if (ui.error != null) ErrorText(ui.errorText, Modifier.padding(top = 8.dp).bringIntoViewRequester(errorInView))
        Spacer(Modifier.height(16.dp))
        FilledAction(
            if (ui.signingIn) "Signing in…" else "Sign in",
            { onSignIn(email, password) }, Modifier.fillMaxWidth(), enabled = !ui.openingDemo, busy = ui.signingIn,
        )
        Spacer(Modifier.height(12.dp))
        OutlinedAction(if (ui.openingDemo) "Loading the demo…" else "Explore a demo account", onDemo, Modifier.fillMaxWidth(), enabled = !ui.busy)
        if (ui.demoFailed) ErrorText("The demo isn't available right now. Please try again later.", Modifier.padding(top = 8.dp))

        HorizontalDivider(Modifier.padding(vertical = 24.dp), color = MaterialTheme.colorScheme.outlineVariant)
        Text(
            "Opens the website. To create an account, choose Get started. To reset your password, choose Sign in, then Forgot password?",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            TextAction("Create account", onWebsite, enabled = !ui.busy)
            TextAction("Forgot password?", onWebsite, enabled = !ui.busy)
        }
        TextAction("About", onAbout, Modifier.align(Alignment.CenterHorizontally), enabled = !ui.busy)
    }
}

@Composable
private fun Field(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    modifier: Modifier,
    isError: Boolean,
    type: ContentType,
    keyboard: KeyboardOptions,
    actions: KeyboardActions,
    transformation: VisualTransformation = VisualTransformation.None,
) {
    val colors = MaterialTheme.colorScheme
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label, textAlign = TextAlign.Start) },
        singleLine = true,
        isError = isError,
        visualTransformation = transformation,
        keyboardOptions = keyboard,
        keyboardActions = actions,
        shape = MaterialTheme.shapes.small,
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = colors.surface, unfocusedContainerColor = colors.surface, errorContainerColor = colors.surface,
        ),
        modifier = modifier.fillMaxWidth().semantics { contentType = type },
    )
}
