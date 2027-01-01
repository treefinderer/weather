package io.github.treefinderer.weather.ui

import android.view.WindowManager
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.FlowRowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.toSize
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import io.github.treefinderer.weather.R
import io.github.treefinderer.weather.calc.AccountText

// The website's forms (`auth.js`). What is typed is checked and sent by the data layer. A password lives only in its field:
// it is never saved, so a rotation empties it.

private const val HINT = "At least 10 characters, with upper case, lower case and a digit."

@Composable
fun SignUpScreen(task: Task?, onSubmit: (email: String, password: String, confirm: String) -> Unit, onSignIn: () -> Unit, onBack: () -> Unit) {
    var email by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    LaunchedEffect(task?.message) {
        if (task?.message?.tone != Tone.OK) return@LaunchedEffect
        password = ""
        confirm = ""
    }
    Form("Create an account", task, "Create account", "Creating account…", { onSubmit(email, password, confirm) }, onBack, links = {
        Text("Already have an account?", Modifier.align(Alignment.CenterVertically), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        TextAction("Sign in", onSignIn)
    }) { locked, submit, focus ->
        EmailField(email, { email = it }, locked, ContentType.NewUsername + ContentType.EmailAddress, focus)
        Spacer(Modifier.height(4.dp))
        NewPasswords("Password", "Confirm password", password, { password = it }, confirm, { confirm = it }, locked, focus, submit)
    }
}

/** [typed] is the address from Sign in, if there was one. */
@Composable
fun ForgotScreen(typed: String, task: Task?, onSubmit: (email: String) -> Unit, onSignIn: () -> Unit, onBack: () -> Unit) {
    var email by rememberSaveable { mutableStateOf(typed) }
    Form(
        "Forgot password", task, "Send reset link", "Sending…", { onSubmit(email) }, onBack, afterwards = AccountText.RESET_LINK,
        links = { TextAction("Back to sign in", onSignIn) },
    ) { locked, submit, focus -> EmailField(email, { email = it }, locked, ContentType.Username + ContentType.EmailAddress, focus, submit) }
}

@Composable
fun ChangePasswordScreen(task: Task?, onSubmit: (current: String, password: String, confirm: String) -> Unit, onBack: () -> Unit) {
    var current by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    val currentFocus = remember { FocusRequester() }
    val mode = LocalInputModeManager.current
    val message = task?.message
    LaunchedEffect(message) {
        if (message?.tone == Tone.OK) {
            current = ""
            password = ""
            confirm = ""
        }
        if (message?.text != AccountText.WRONG_CURRENT) return@LaunchedEffect
        current = ""
        // On a touch screen the keyboard would cover the message.
        if (mode.inputMode == InputMode.Keyboard) currentFocus.requestFocus()
    }
    Form(CHANGE_PASSWORD, task, CHANGE_PASSWORD, "Changing password…", { onSubmit(current, password, confirm) }, onBack) { locked, submit, focus ->
        Field(
            "Current password", current, { current = it }, Modifier.focusRequester(currentFocus),
            isError = message?.text == AccountText.WRONG_CURRENT && current.isEmpty(), type = ContentType.Password, locked = locked,
            keyboard = passwordKeyboard(ImeAction.Next), actions = next(focus), transformation = PasswordVisualTransformation(),
        )
        Spacer(Modifier.height(4.dp))
        NewPasswords("New password", "Confirm new password", password, { password = it }, confirm, { confirm = it }, locked, focus, submit)
    }
}

/** Fields, the message right above the button, and links under it. Good news takes the place of all but the links. */
@Composable
private fun Form(
    title: String,
    task: Task?,
    action: String,
    busyAction: String,
    onSubmit: () -> Unit,
    onBack: () -> Unit,
    afterwards: String? = null,
    links: (@Composable FlowRowScope.() -> Unit)? = null,
    fields: @Composable ColumnScope.(locked: Boolean, submit: () -> Unit, focus: FocusManager) -> Unit,
) {
    val busy = task?.busy == true
    val message = task?.message
    val inView = remember { BringIntoViewRequester() }
    val done = remember { FocusRequester() }
    val hide = hideKeyboard()
    val submit = { hide(); onSubmit() }
    LaunchedEffect(message) {
        // The fields and the button are gone then.
        if (message?.tone == Tone.OK) done.requestFocus() else if (message != null) inView.bringIntoView()
    }
    Page(BarActions(onBack = onBack), rememberScrollState(), maxWidth = 480.dp) {
        Spacer(Modifier.height(16.dp))
        ScreenTitle(title)
        Spacer(Modifier.height(12.dp))
        val shown = Modifier.padding(top = 8.dp).bringIntoViewRequester(inView)
        if (message?.tone == Tone.OK) {
            Outcome(message, {}, shown.focusRequester(done).focusable())
            if (afterwards != null) Text(afterwards, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyMedium)
        } else {
            fields(busy, submit, LocalFocusManager.current)
            if (message != null) Outcome(message, {}, shown)
            Spacer(Modifier.height(16.dp))
            FilledAction(if (busy) busyAction else action, submit, Modifier.fillMaxWidth(), busy = busy)
        }
        if (links != null) FlowRow(Modifier.padding(top = 12.dp)) { links() }
    }
}

private fun next(focus: FocusManager) = KeyboardActions(onNext = { focus.moveFocus(FocusDirection.Down) })
private fun passwordKeyboard(action: ImeAction) = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Password, imeAction = action)

@Composable
private fun EmailField(value: String, onChange: (String) -> Unit, locked: Boolean, type: ContentType, focus: FocusManager, onDone: (() -> Unit)? = null) = Field(
    "Email", value, onChange, type = type, locked = locked,
    keyboard = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Email, imeAction = if (onDone == null) ImeAction.Next else ImeAction.Done),
    actions = if (onDone == null) next(focus) else KeyboardActions(onDone = { onDone() }),
)

@Composable
private fun NewPasswords(
    label: String, confirmLabel: String, password: String, onPassword: (String) -> Unit, confirm: String, onConfirm: (String) -> Unit,
    locked: Boolean, focus: FocusManager, onDone: () -> Unit,
) {
    // They start hidden, also after a rotation.
    var shown by remember { mutableStateOf(emptySet<String>()) }
    fun onShow(name: String) { shown = if (name in shown) shown - name else shown + name }
    // Recent apps show the screen itself, not a picture of it, when they open over it. So a password is hidden as soon as
    // the window isn't the one in use. The keyboard doesn't take that away, and what was typed stays.
    val isResumed = LocalLifecycleOwner.current.lifecycle.currentStateAsState().value.isAtLeast(Lifecycle.State.RESUMED)
    val inUse = LocalWindowInfo.current.isWindowFocused && isResumed
    // Until the window is in use again it stays private: the hidden password may not be drawn yet.
    var stayPrivate by remember { mutableStateOf(false) }
    LaunchedEffect(inUse) {
        stayPrivate = !inUse && shown.isNotEmpty()
        if (!inUse) shown = emptySet()
    }
    if (shown.isNotEmpty() || stayPrivate) PrivateScreen()
    PasswordField(label, password, onPassword, inUse && label in shown, { onShow(label) }, locked, HINT, ImeAction.Next, next(focus))
    // At a large text size the raised label takes two lines.
    Spacer(Modifier.height(with(LocalDensity.current) { 12.sp.toDp() }))
    PasswordField(confirmLabel, confirm, onConfirm, inUse && confirmLabel in shown, { onShow(confirmLabel) }, locked, null, ImeAction.Done, KeyboardActions(onDone = { onDone() }))
}

/** While this is on the screen, Android keeps it out of recent apps, screenshots and recordings. */
@Composable
private fun PrivateScreen() {
    val window = LocalActivity.current?.window ?: return
    DisposableEffect(window) {
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose { window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
    }
}

/** A new password, which can be shown. */
@Composable
private fun PasswordField(
    label: String, value: String, onChange: (String) -> Unit, shown: Boolean, onShow: () -> Unit, locked: Boolean, hint: String?, action: ImeAction, actions: KeyboardActions,
) {
    Field(
        label, value, onChange, type = ContentType.NewPassword, locked = locked, hint = hint,
        keyboard = passwordKeyboard(action), actions = actions,
        transformation = if (shown) VisualTransformation.None else PasswordVisualTransformation(),
        trailing = {
            val icon = if (shown) R.drawable.ic_visibility_off else R.drawable.ic_visibility
            BarIcon(icon, if (shown) "Hide password" else "Show password", onShow)
        },
    )
}

@Composable
internal fun Field(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    isError: Boolean = false,
    type: ContentType? = null,
    /** Readable, but not to be changed while it is being sent. */
    locked: Boolean = false,
    hint: String? = null,
    keyboard: KeyboardOptions,
    actions: KeyboardActions,
    transformation: VisualTransformation = VisualTransformation.None,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) = FieldFrame { inView, colors ->
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        leadingIcon = leading,
        trailingIcon = trailing,
        supportingText = hint?.let { { Text(it, style = MaterialTheme.typography.bodySmall) } },
        singleLine = true,
        readOnly = locked,
        isError = isError,
        visualTransformation = transformation,
        keyboardOptions = keyboard,
        keyboardActions = actions,
        shape = MaterialTheme.shapes.small,
        colors = colors,
        modifier = modifier.fillMaxWidth().then(inView).semantics {
            if (type != null) contentType = type
            // Instead of "Invalid input". The text under a field can be out of sight.
            if (isError && hint != null) error(hint)
        },
    )
}

/** A [Field] that knows its cursor. With the keyboard open, [above] shows too where there is room for it. */
@Composable
internal fun Field(
    label: String,
    value: TextFieldValue,
    onChange: (TextFieldValue) -> Unit,
    modifier: Modifier = Modifier,
    keyboard: KeyboardOptions,
    actions: KeyboardActions,
    above: BringIntoViewRequester,
) = FieldFrame(above) { inView, colors ->
    OutlinedTextField(
        value, onChange, modifier.fillMaxWidth().then(inView), label = { Text(label) }, singleLine = true,
        keyboardOptions = keyboard, keyboardActions = actions, shape = MaterialTheme.shapes.small, colors = colors,
    )
}

/** Keeps a text field clear of the keyboard, by the modifier it gives to [field]. */
@Composable
private fun FieldFrame(above: BringIntoViewRequester? = null, field: @Composable (Modifier, TextFieldColors) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val inView = remember { BringIntoViewRequester() }
    var focused by remember { mutableStateOf(false) }
    // The keyboard can open over a field that already has the focus.
    val covered = WindowInsets.ime.getBottom(LocalDensity.current)
    var size by remember { mutableStateOf(Size.Zero) }
    val line = with(LocalDensity.current) { 44.dp.toPx() }
    LaunchedEffect(focused, covered) {
        if (!focused || covered == 0) return@LaunchedEffect
        // A short page can scroll only once it has made room for the keyboard.
        repeat(2) { withFrameNanos {} }
        above?.bringIntoView()
        inView.bringIntoView()
        // On a turned phone not all of it can fit. Then its text matters more than its label.
        inView.bringIntoView(Rect(0f, size.height - line, size.width, size.height))
    }
    field(
        Modifier.bringIntoViewRequester(inView).onSizeChanged { size = it.toSize() }.onFocusChanged { focused = it.isFocused },
        OutlinedTextFieldDefaults.colors(
            focusedContainerColor = colors.surface, unfocusedContainerColor = colors.surface, errorContainerColor = colors.surface,
        ),
    )
}
