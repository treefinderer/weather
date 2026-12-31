package io.github.treefinderer.weather.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import io.github.treefinderer.weather.R
import io.github.treefinderer.weather.calc.ChatText

/** The website's chat, as a screen of its own. On the card colour, where the assistant's bubbles stand out. */
@Composable
fun ChatScreen(ui: ChatUi, field: TextFieldValue, onType: (TextFieldValue) -> Unit, onSend: () -> Unit, onBack: () -> Unit) {
    var height by remember { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).onSizeChanged { height = it.height }) {
        // On a turned phone the keyboard leaves room for the field or for the bar.
        val room = with(LocalDensity.current) { (height - WindowInsets.ime.getBottom(this)).toDp() }
        if (height == 0 || room >= 200.dp) TopBar(BarActions(onBack = onBack))
        else Spacer(Modifier.windowInsetsTopHeight(WindowInsets.safeDrawing))
        BoxWithConstraints(
            contentAlignment = Alignment.TopCenter,
            modifier = Modifier.weight(1f).fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)),
        ) {
            // With the keyboard up, large text or a turned phone, the small print scrolls away with the title.
            val cramped = maxHeight / LocalDensity.current.fontScale < 330.dp
            Column(Modifier.widthIn(max = 640.dp).fillMaxSize()) {
                Messages(ui, cramped, Modifier.weight(1f))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    Question(ui, field, onType, onSend)
                    if (!cramped) SmallPrint(ui, Modifier.padding(top = 4.dp))
                }
            }
        }
    }
}

@Composable
private fun Messages(ui: ChatUi, cramped: Boolean, modifier: Modifier) {
    val scroll = rememberScrollState()
    val size = ui.messages.size
    // Stays at the newest one, also when the keyboard takes its room. Coming back finds it there too.
    LaunchedEffect(size, ui.waiting) {
        if (size > 1) snapshotFlow { scroll.maxValue to scroll.viewportSize }.collect { (end) -> scroll.scrollTo(end) }
    }
    Column(modifier.fillMaxWidth().verticalScroll(scroll).padding(horizontal = 16.dp), Arrangement.spacedBy(12.dp)) {
        ScreenTitle(ChatText.TITLE, Modifier.padding(top = 16.dp))
        // Not at the end, where it would take the newest message's place.
        if (cramped) SmallPrint(ui)
        ui.messages.forEachIndexed { i, message ->
            Bubble(message.by, message.text, isNews = i == size - 1 && i > 0 && message.by != Speaker.USER)
        }
        if (ui.waiting) Bubble(Speaker.ASSISTANT, ChatText.THINKING, isNews = true)
        Box(Modifier.padding(bottom = 4.dp))
    }
}

/** Yours on the right, the assistant's on the left. The text is shown as it is, whatever is in it. */
@Composable
private fun Bubble(by: Speaker, text: String, isNews: Boolean) = BoxWithConstraints(Modifier.fillMaxWidth()) {
    val colors = MaterialTheme.colorScheme
    val mine = by == Speaker.USER
    val bar = colors.error
    Text(
        text,
        style = MaterialTheme.typography.bodyLarge,
        color = if (mine) colors.onPrimaryContainer else colors.onSurface,
        modifier = Modifier
            .align(if (mine) Alignment.CenterEnd else Alignment.CenterStart)
            .widthIn(max = maxWidth * 0.85f)
            .clearAndSetSemantics {
                contentDescription = (if (mine) "You: " else "Assistant: ") + text
                if (isNews) liveRegion = LiveRegionMode.Polite
            }
            .clip(MaterialTheme.shapes.medium)
            .background(if (mine) colors.primaryContainer else WxTheme.colors.softFill)
            .drawWithContent {
                drawContent()
                if (by != Speaker.NOTICE) return@drawWithContent
                val width = 3.dp.toPx()
                drawRect(bar, Offset(if (layoutDirection == LayoutDirection.Rtl) size.width - width else 0f, 0f), Size(width, size.height))
            }
            .padding(horizontal = 16.dp, vertical = 10.dp),
    )
}

@Composable
private fun Question(ui: ChatUi, field: TextFieldValue, onType: (TextFieldValue) -> Unit, onSend: () -> Unit) = Row(
    horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
) {
    val colors = MaterialTheme.colorScheme
    var focused by remember { mutableStateOf(false) }
    val large = LocalDensity.current.fontScale > 1.3f
    OutlinedTextField(
        value = field,
        onValueChange = onType,
        // Its name for TalkBack too, which reads it together with what is typed.
        label = { Text(ChatText.FIELD, maxLines = if (focused || field.text.isNotEmpty()) 1 else 2, overflow = TextOverflow.Ellipsis) },
        enabled = !ui.locked,
        maxLines = 3,
        keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences, imeAction = ImeAction.Send),
        keyboardActions = KeyboardActions(onSend = { onSend() }),
        shape = MaterialTheme.shapes.small,
        modifier = Modifier.weight(1f).onFocusChanged { focused = it.isFocused }.onPreviewKeyEvent {
            // A real keyboard's Enter would start a new line.
            val isEnter = it.key == Key.Enter || it.key == Key.NumPadEnter
            if (isEnter && it.type == KeyEventType.KeyDown) onSend()
            isEnter
        },
    )
    if (!large) return@Row FilledAction("Send", onSend, enabled = !ui.locked, busy = ui.waiting)
    // The word would take the field's room.
    FilledIconButton(
        onClick = { if (!ui.waiting) onSend() },
        enabled = !ui.locked,
        colors = IconButtonDefaults.filledIconButtonColors(colors.primaryContainer, colors.onPrimaryContainer, colors.primaryContainer, colors.onPrimaryContainer),
        modifier = Modifier.semantics { if (ui.waiting) disabled() }.alpha(if (ui.locked) DISABLED else 1f).focusRing(CircleShape).size(48.dp),
    ) { Icon(painterResource(R.drawable.ic_send), "Send") }
}

@Composable
private fun SmallPrint(ui: ChatUi, modifier: Modifier = Modifier) = Column(modifier) {
    val style = MaterialTheme.typography.bodySmall
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    if (!ui.leftUnknown) Text(ui.left?.let(ChatText::left) ?: "…", Modifier.heightIn(min = 18.dp), style = style, color = muted)
    Text(ChatText.NOTE, style = style, color = muted)
    Text(ChatText.CREDIT, style = style, color = muted)
}
