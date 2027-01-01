package io.github.treefinderer.weather.ui

import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.coerceIn
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.core.net.toUri
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.withResumed
import io.github.treefinderer.weather.calc.PostcardColors
import io.github.treefinderer.weather.calc.PostcardText

/** A day's postcard: the card, the user's line on it, and where it goes. */
@Composable
fun PostcardScreen(postcard: PostcardViewModel, onSave: () -> Unit, onBack: () -> Unit) {
    val ui by postcard.ui.collectAsStateWithLifecycle()
    val dark = WxTheme.colors.dark
    LaunchedEffect(postcard, dark) { postcard.paint(if (dark) PostcardColors.DARK else PostcardColors.LIGHT) }
    ShareSheet(ui.shared, postcard::shareSheet)
    val bar = BarActions(onBack = onBack)
    val title = remember { FocusRequester() }
    if (ui.making == Making.GONE) return Page(bar, rememberScrollState()) {
        ScreenTitle(PostcardText.TITLE, Modifier.padding(top = 16.dp))
        StatusText(PostcardText.GONE, Modifier.padding(top = 12.dp, bottom = 16.dp))
        OutlinedAction(PostcardText.BACK, onBack)
    }
    val shape = rememberShape()
    val preview = @Composable { modifier: Modifier -> Preview(ui, shape.preview, title, postcard::tryAgain, modifier) }
    val note = @Composable { ui.note?.let { Note(it) } }
    Page(bar, rememberScrollState(), maxWidth = if (shape.turned) 640.dp else 480.dp, yields = true) {
        if (shape.turned) {
            // The title is first for a screen reader too, though the card is to the left of it.
            Row(Modifier.semantics { isTraversalGroup = true }, Arrangement.spacedBy(24.dp)) {
                preview(Modifier.padding(top = 16.dp).semantics { traversalIndex = -1f })
                Column(Modifier.weight(1f)) {
                    ScreenTitle(PostcardText.TITLE, Modifier.padding(top = 16.dp).semantics { traversalIndex = -2f }, title)
                    note()
                    Controls(ui, postcard, shape.stacked, onSave)
                }
            }
        } else {
            ScreenTitle(PostcardText.TITLE, Modifier.padding(top = 16.dp, bottom = 12.dp), title)
            preview(Modifier.align(Alignment.CenterHorizontally))
            note()
            Controls(ui, postcard, shape.stacked, onSave)
        }
    }
}

/** How the screen is laid out: [turned] has the card beside the rest, and [stacked] the buttons under each other. [preview] is the card's width. */
private class Shape(val turned: Boolean, val stacked: Boolean, val preview: Dp)

/** From the window without the keyboard, so nothing changes when that opens. */
@Composable
private fun rememberShape(): Shape {
    val density = LocalDensity.current
    val window = LocalWindowInfo.current.containerSize
    val bars = WindowInsets.systemBars.union(WindowInsets.displayCutout)
    val sides = LocalLayoutDirection.current.let { bars.getLeft(density, it) + bars.getRight(density, it) }
    return with(density) {
        val column = (window.width - sides).toDp() - 32.dp
        val visible = (window.height - bars.getTop(density) - bars.getBottom(density)).toDp() - TopBarHeight - 32.dp
        val wide = window.width > window.height
        val turned = wide && min(column, 640.dp).value / fontScale >= 480
        val stacked = !turned && (wide || Fit.of(column, fontScale) == Fit.STACKED)
        val one = min(column, 480.dp)
        val width = when {
            turned -> visible.coerceIn(200.dp, 400.dp) * CARD
            stacked -> min(one, visible.coerceAtLeast(200.dp) * CARD)
            else -> min(min(one, 400.dp), window.height.toDp() / 2 * CARD)
        }
        Shape(turned, stacked, width)
    }
}

/** A card's width for its height. */
private const val CARD = PostcardArtist.WIDTH.toFloat() / PostcardArtist.HEIGHT

private val CardShape = RoundedCornerShape(12.dp)

/** The card, or how far it is. The [title] gets the focus when "Try again" goes with it. */
@Composable
private fun Preview(ui: PostcardUi, width: Dp, title: FocusRequester, onTryAgain: () -> Unit, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    val framed = modifier.width(width).heightIn(min = width / CARD).clip(CardShape).background(colors.surface).border(1.dp, colors.outlineVariant, CardShape)
    val card = ui.card
    if (card != null) return Image(
        remember(card) { card.bitmap.asImageBitmap() }, card.spoken,
        modifier.size(width, width / CARD).clip(CardShape).border(1.dp, colors.outlineVariant, CardShape),
    )
    if (ui.making == Making.FAILED) return Column(framed.padding(16.dp), Arrangement.spacedBy(12.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
        var focused by remember { mutableStateOf(false) }
        Text(
            PostcardText.NOT_MADE, Modifier.semantics { liveRegion = LiveRegionMode.Assertive }, colors.error,
            textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium,
        )
        OutlinedAction("Try again", {
            if (focused) title.requestFocus()
            onTryAgain()
        }, Modifier.onFocusChanged { focused = it.isFocused })
    }
    Box(framed.padding(16.dp), Alignment.Center) {
        Column(
            Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
            Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally,
        ) {
            ProgressRing()
            Text(PostcardText.MAKING, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
        }
    }
}

@Composable
private fun Note(text: String) = Text(
    text, Modifier.padding(top = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
)

@Composable
private fun Controls(ui: PostcardUi, postcard: PostcardViewModel, stacked: Boolean, onSave: () -> Unit) {
    val focus = LocalFocusManager.current
    val hide = hideKeyboard()
    val withCounter = remember { BringIntoViewRequester() }
    Column(Modifier.padding(top = 12.dp).bringIntoViewRequester(withCounter)) {
        val line = postcard.field.text
        Text(
            PostcardText.count(line),
            Modifier.fillMaxWidth().padding(bottom = 4.dp).clearAndSetSemantics { contentDescription = PostcardText.spokenCount(line) },
            textAlign = TextAlign.End, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Field(
            PostcardText.FIELD, postcard.field, postcard::type, above = withCounter,
            keyboard = KeyboardOptions(KeyboardCapitalization.Sentences, imeAction = ImeAction.Done), actions = KeyboardActions(onDone = { focus.clearFocus() }),
        )
    }
    // Said once the app is in use again: over Android's file screen it would be lost.
    val inUse = LocalWindowInfo.current.isWindowFocused
    var seen by remember { mutableStateOf<Message?>(null) }
    LaunchedEffect(ui.result, inUse) { if (inUse) seen = ui.result }
    ui.result?.takeIf { it == seen }?.let { Outcome(it, {}, Modifier.padding(top = 12.dp)) }
    Spacer(Modifier.height(16.dp))
    val ready = ui.making == Making.DONE
    val task = ui.task
    val save = @Composable { modifier: Modifier ->
        FilledAction(
            if (task == PostcardTask.SAVING) PostcardText.SAVING else PostcardText.SAVE, { hide(); onSave() }, modifier,
            enabled = ready && task != PostcardTask.SHARING, busy = task != null,
        )
    }
    val share = @Composable { modifier: Modifier ->
        OutlinedAction(PostcardText.SHARE, { hide(); postcard.share() }, modifier, enabled = ready && task != PostcardTask.SAVING, busy = task != null)
    }
    if (stacked) Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        save(Modifier.fillMaxWidth())
        share(Modifier.fillMaxWidth())
    } else FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        save(Modifier)
        share(Modifier)
    }
}

/** Opens Android's share sheet for [shared], once the app is on the screen. */
@Composable
private fun ShareSheet(shared: SharedPostcard?, onOpened: (Boolean) -> Unit) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(shared) {
        if (shared == null) return@LaunchedEffect
        lifecycle.withResumed { onOpened(runCatching { context.share(shared) }.isSuccess) }
    }
}

private fun Context.share(shared: SharedPostcard) {
    val file = shared.address.toUri()
    val send = Intent(Intent.ACTION_SEND).setType("image/png")
        .putExtra(Intent.EXTRA_STREAM, file)
        .putExtra(Intent.EXTRA_SUBJECT, shared.title)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    // Carries the right to read it, for this share only.
    send.clipData = ClipData.newRawUri(null, file)
    startActivity(Intent.createChooser(send, null))
}
