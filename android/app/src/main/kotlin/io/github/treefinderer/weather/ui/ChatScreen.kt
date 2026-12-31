package io.github.treefinderer.weather.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import io.github.treefinderer.weather.calc.ChatText

/** The website's chat, as a screen of its own. On the card colour, where the assistant's bubbles stand out. */
@Composable
fun ChatScreen(ui: ChatUi, field: TextFieldValue, onType: (TextFieldValue) -> Unit, onSend: () -> Unit, onBack: () -> Unit) =
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
        TopBar(BarActions(onBack = onBack))
        BoxWithConstraints(
            contentAlignment = Alignment.TopCenter,
            modifier = Modifier.weight(1f).fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)),
        ) {
            // With the keyboard up, large text or a turned phone, the small print goes along with the messages.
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
        ui.messages.forEachIndexed { i, message ->
            Bubble(message.by, message.text, isNews = i == size - 1 && i > 0 && message.by != Speaker.USER)
        }
        if (ui.waiting) Bubble(Speaker.ASSISTANT, ChatText.THINKING, isNews = true)
        if (cramped) SmallPrint(ui)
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
    OutlinedTextField(
        value = field,
        onValueChange = onType,
        // Its name for TalkBack too, which reads it together with what is typed.
        label = { Text(ChatText.FIELD) },
        enabled = !ui.locked,
        // Not switched off while waiting, which would put the keyboard away.
        readOnly = ui.waiting,
        maxLines = 3,
        keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences, imeAction = ImeAction.Send),
        keyboardActions = KeyboardActions(onSend = { onSend() }),
        shape = MaterialTheme.shapes.small,
        modifier = Modifier.weight(1f).onPreviewKeyEvent {
            // A real keyboard's Enter would start a new line.
            val isEnter = it.key == Key.Enter || it.key == Key.NumPadEnter
            if (isEnter && it.type == KeyEventType.KeyDown) onSend()
            isEnter
        },
    )
    FilledAction("Send", onSend, enabled = !ui.locked, busy = ui.waiting)
}

@Composable
private fun SmallPrint(ui: ChatUi, modifier: Modifier = Modifier) = Column(modifier) {
    val style = MaterialTheme.typography.bodySmall
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    if (!ui.leftUnknown) Text(ui.left?.let(ChatText::left) ?: "…", Modifier.heightIn(min = 18.dp), style = style, color = muted)
    Text(ChatText.NOTE, style = style, color = muted)
    Text(ChatText.CREDIT, style = style, color = muted)
}
