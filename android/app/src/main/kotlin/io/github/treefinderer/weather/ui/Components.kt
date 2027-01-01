package io.github.treefinderer.weather.ui

import android.animation.ValueAnimator
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import io.github.treefinderer.weather.R
import io.github.treefinderer.weather.calc.AqiBand
import io.github.treefinderer.weather.calc.ChatText
import io.github.treefinderer.weather.calc.NONE
import io.github.treefinderer.weather.model.TemperatureUnit

/** The brief's one rule for small screens and large text: column width in dp ÷ font scale. */
enum class Fit {
    STACKED, REGULAR, WIDE;

    companion object {
        fun of(columnWidth: Dp, fontScale: Float): Fit {
            val fit = columnWidth.value / fontScale
            return when {
                fit < 328f -> STACKED
                fit < 600f -> REGULAR
                else -> WIDE
            }
        }
    }
}

/** A 2dp keyboard-focus ring 2dp outside the control, or just inside it where a card would cut it off. */
@Composable
fun Modifier.focusRing(shape: Shape, inside: Boolean = false): Modifier {
    var focused by remember { mutableStateOf(false) }
    val keyboard = LocalInputModeManager.current.inputMode == InputMode.Keyboard
    val color = MaterialTheme.colorScheme.primary
    return onFocusChanged { focused = it.hasFocus }.drawWithContent {
        drawContent()
        if (focused && keyboard) {
            val offset = (if (inside) -1.dp else 3.dp).toPx()
            val outline = shape.createOutline(Size(size.width + 2 * offset, size.height + 2 * offset), layoutDirection, this)
            translate(-offset, -offset) { drawOutline(outline, color, style = Stroke(2.dp.toPx())) }
        }
    }
}

/** Tells whether this part of the page is within a screen's height of what is visible. */
@Composable
fun Modifier.nearScreen(onChange: (Boolean) -> Unit): Modifier {
    val screen = LocalWindowInfo.current.containerSize.height
    return onGloballyPositioned {
        val top = it.positionInWindow().y
        onChange(top < 2 * screen && top + it.size.height > -screen)
    }
}

/** Points down when closed and up when open. */
@Composable
fun Chevron(isOpen: Boolean, modifier: Modifier = Modifier) =
    Icon(painterResource(R.drawable.ic_expand), null, modifier.size(20.dp).rotate(if (isOpen) 180f else 0f), MaterialTheme.colorScheme.onSurfaceVariant)

/** An air quality band's colour. Its name is always beside it. */
@Composable
fun Swatch(band: AqiBand, modifier: Modifier = Modifier) =
    Box(modifier.size(10.dp).background(WxTheme.colors.band(band), CircleShape).border(1.dp, WxTheme.colors.swatchRing, CircleShape))

/** A value as it is spoken. */
fun spoken(value: String): String = if (value == NONE) NO_READING else value

/** Spoken instead of a dash. */
const val NO_READING = "no reading"

private val ButtonPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp)
internal const val DISABLED = 0.45f

/** [busy] can't be pressed either, but stays fully readable. */
@Composable
fun FilledAction(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, busy: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    Button(
        // Not switched off while busy, which would take the focus away.
        onClick = { if (!busy) onClick() },
        enabled = enabled,
        colors = ButtonDefaults.buttonColors(colors.primaryContainer, colors.onPrimaryContainer, colors.primaryContainer, colors.onPrimaryContainer),
        contentPadding = ButtonPadding,
        modifier = modifier.semantics { if (busy) disabled() }.alpha(if (enabled) 1f else DISABLED).focusRing(CircleShape).heightIn(min = 48.dp),
    ) { ButtonText(text) }
}

@Composable
fun OutlinedAction(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    /** Over the page's content, so it needs a fill and a shadow. */
    pinned: Boolean = false,
    /** On a coloured fill, where its text needs one of its own. */
    filled: Boolean = false,
    /** Can't be pressed either, but looks as usual and keeps the focus. */
    busy: Boolean = false,
    spoken: String = text,
    icon: (@Composable () -> Unit)? = null,
) {
    val primary = MaterialTheme.colorScheme.primary
    OutlinedButton(
        onClick = { if (!busy) onClick() },
        enabled = enabled,
        border = BorderStroke(1.dp, primary),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = if (pinned || filled) MaterialTheme.colorScheme.surface else Color.Transparent, contentColor = primary, disabledContentColor = primary,
        ),
        elevation = if (pinned) ButtonDefaults.buttonElevation(3.dp, 3.dp, 3.dp, 3.dp) else null,
        contentPadding = ButtonPadding,
        modifier = modifier.semantics { if (busy) disabled() }.alpha(if (enabled) 1f else DISABLED).focusRing(CircleShape).heightIn(min = 48.dp),
    ) {
        if (icon != null) {
            icon()
            Spacer(Modifier.width(8.dp))
        }
        ButtonText(text, spoken)
    }
}

@Composable
fun TextAction(
    text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, color: Color = MaterialTheme.colorScheme.primary, spoken: String = text,
) {
    TextButton(
        onClick = onClick,
        enabled = enabled,
        colors = ButtonDefaults.textButtonColors(contentColor = color, disabledContentColor = color),
        contentPadding = ButtonPadding,
        modifier = modifier.alpha(if (enabled) 1f else DISABLED).focusRing(CircleShape).heightIn(min = 48.dp),
    ) { ButtonText(text, spoken = spoken) }
}

@Composable
private fun ButtonText(text: String, spoken: String = text) = Text(
    text, if (spoken == text) Modifier else Modifier.clearAndSetSemantics { contentDescription = spoken },
    style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center,
)

/** A shadow in light, a hairline edge in dark. */
@Composable
fun WxCard(modifier: Modifier = Modifier, shape: Shape = MaterialTheme.shapes.medium, content: @Composable () -> Unit) {
    val dark = WxTheme.colors.dark
    Surface(
        modifier = modifier,
        shape = shape,
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = if (dark) 0.dp else 1.dp,
        border = if (dark) BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant) else null,
        content = content,
    )
}

/** An action in the top bar: an icon with a spoken name. */
@Composable
fun BarIcon(icon: Int, name: String, onClick: () -> Unit, enabled: Boolean = true) {
    IconButton(onClick, Modifier.size(48.dp).alpha(if (enabled) 1f else DISABLED).focusRing(CircleShape, inside = true), enabled) {
        Icon(painterResource(icon), name, tint = MaterialTheme.colorScheme.onSurface)
    }
}

/** What the bar shows: the logo, or Back when [onBack] is set, then each action that is set. */
data class BarActions(
    val onBack: (() -> Unit)? = null,
    val onSignIn: (() -> Unit)? = null,
    val signInEnabled: Boolean = true,
    val onJump: (() -> Unit)? = null,
    val onRefresh: (() -> Unit)? = null,
    val refreshing: Boolean = false,
    val onChat: (() -> Unit)? = null,
    val onSettings: (() -> Unit)? = null,
    val onAbout: (() -> Unit)? = null,
    val leaveLabel: String = "",
    val onLeave: () -> Unit = {},
)

@Composable
fun TopBar(actions: BarActions) {
    Column(Modifier.fillMaxWidth().background(WxTheme.colors.topBar)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                .padding(horizontal = 4.dp)
                .heightIn(min = 64.dp),
        ) {
            if (actions.onBack != null) {
                BarIcon(R.drawable.ic_back, "Back", actions.onBack)
                Box(Modifier.weight(1f), Alignment.CenterEnd) { if (actions.onJump != null) JumpButton(actions.onJump) }
            } else {
                Wordmark(Modifier.weight(1f).padding(start = 12.dp))
            }
            if (actions.onSignIn != null) TextAction("Sign in", actions.onSignIn, enabled = actions.signInEnabled)
            if (actions.onRefresh != null) BarIcon(R.drawable.ic_refresh, "Refresh", actions.onRefresh, !actions.refreshing)
            if (actions.onAbout != null) MoreMenu(actions)
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        // Keeps its 2dp whether or not it is running, so nothing moves.
        Box(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background).height(2.dp)) {
            if (actions.refreshing) ProgressLine()
        }
    }
}

/** How much room [TopBar] takes under the system's bar. */
internal val TopBarHeight = 67.dp

/** The [TopBar] of a screen of this [height], in pixels. On a turned phone the keyboard leaves room for the bar or for what is typed. */
@Composable
fun YieldingTopBar(actions: BarActions, height: Int) {
    val room = with(LocalDensity.current) { (height - WindowInsets.ime.getBottom(this)).toDp() }
    if (height == 0 || room >= 200.dp) TopBar(actions) else Spacer(Modifier.windowInsetsTopHeight(WindowInsets.safeDrawing))
}

/** The logo and the name, or the logo alone where the name doesn't fit on one line. */
@Composable
private fun Wordmark(modifier: Modifier) = BoxWithConstraints(modifier) {
    val style = MaterialTheme.typography.titleMedium
    val measurer = rememberTextMeasurer()
    val needed = with(LocalDensity.current) { measurer.measure("Weather Insights", style, maxLines = 1).size.width.toDp() }
    val fits = needed + 36.dp <= maxWidth
    Row(verticalAlignment = Alignment.CenterVertically) {
        Image(painterResource(R.drawable.ic_logo), if (fits) null else "Weather Insights", Modifier.size(28.dp))
        if (fits) {
            Spacer(Modifier.width(8.dp))
            Text("Weather Insights", style = style, maxLines = 1)
        }
    }
}

/** "Jump to", or a list icon with that name where the text doesn't fit on one line. */
@Composable
private fun JumpButton(onClick: () -> Unit) = BoxWithConstraints(contentAlignment = Alignment.CenterEnd) {
    val measurer = rememberTextMeasurer()
    val needed = with(LocalDensity.current) { measurer.measure(JUMP_TO, MaterialTheme.typography.labelLarge, maxLines = 1).size.width.toDp() }
    // The text, its icon and the button's own sides.
    if (needed + 52.dp > maxWidth) return@BoxWithConstraints BarIcon(R.drawable.ic_list, JUMP_TO, onClick)
    TextButton(
        onClick,
        Modifier.focusRing(CircleShape, inside = true).heightIn(min = 48.dp),
        contentPadding = PaddingValues(start = 16.dp, top = 10.dp, end = 8.dp, bottom = 10.dp),
    ) {
        ButtonText(JUMP_TO)
        Icon(painterResource(R.drawable.ic_arrow_drop_down), null, Modifier.padding(start = 4.dp).size(24.dp))
    }
}

const val JUMP_TO = "Jump to"

@Composable
private fun MoreMenu(actions: BarActions) = Box {
    var open by remember { mutableStateOf(false) }
    BarIcon(R.drawable.ic_more, "More options", { open = true })
    DropdownMenu(open, { open = false }) {
        listOf(ChatText.TITLE to actions.onChat, "Settings" to actions.onSettings, "About" to actions.onAbout, actions.leaveLabel to actions.onLeave).forEach { (label, action) ->
            if (action != null) DropdownMenuItem(
                text = { Text(label, style = MaterialTheme.typography.bodyLarge) },
                onClick = { open = false; action() },
                modifier = Modifier.focusRing(RectangleShape, inside = true),
            )
        }
    }
}

/** Scrolls what gets focus clear of the system's bars and keyboard, and of the lowest [covered] pixels above them, with room for its ring. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun focusAbove(covered: Int): BringIntoViewSpec {
    val density = LocalDensity.current
    val bottom = WindowInsets.safeDrawing.getBottom(density) + covered + with(density) { 4.dp.toPx() }
    return remember(bottom) {
        object : BringIntoViewSpec {
            override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float) =
                super.calculateScrollDistance(offset, size, containerSize - bottom)
        }
    }
}

/** A screen: a pinned bar over one vertical scroll with a centred content column, and what is [pinned] over its bottom edge. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Page(
    bar: BarActions,
    scroll: ScrollState,
    modifier: Modifier = Modifier,
    maxWidth: Dp = 640.dp,
    /** The bar gives its room to a field where the keyboard leaves too little. */
    yields: Boolean = false,
    pinned: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.(Fit) -> Unit,
) {
    var height by remember { mutableIntStateOf(0) }
    Column(modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).onSizeChanged { height = it.height }) {
        if (yields) YieldingTopBar(bar, height) else TopBar(bar)
        Box(Modifier.weight(1f)) {
            // Includes the keyboard, so a focused field scrolls clear of it.
            val inside = Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
            var covered by remember { mutableIntStateOf(0) }
            val under = if (pinned != null) covered else 0
            val usual = LocalBringIntoViewSpec.current
            CompositionLocalProvider(LocalBringIntoViewSpec provides focusAbove(under)) {
                BoxWithConstraints(
                    contentAlignment = Alignment.TopCenter,
                    modifier = Modifier.fillMaxSize().verticalScroll(scroll).then(inside).padding(horizontal = 16.dp),
                ) {
                    val column = min(this.maxWidth, maxWidth)
                    CompositionLocalProvider(LocalBringIntoViewSpec provides usual) {
                        Column(Modifier.widthIn(max = maxWidth).fillMaxWidth()) {
                            content(Fit.of(column, LocalDensity.current.fontScale))
                            Spacer(Modifier.height(32.dp))
                            // The end of the page can still scroll clear of what is pinned.
                            Spacer(Modifier.height(with(LocalDensity.current) { under.toDp() }))
                        }
                    }
                }
            }
            if (pinned != null) {
                Box(Modifier.align(Alignment.BottomCenter).then(inside).onSizeChanged { covered = it.height }.padding(horizontal = 16.dp).padding(bottom = 16.dp)) { pinned() }
            }
        }
    }
}

/** The screen's title. Focus goes to it when the screen first opens, but not when it comes back, to keep the scroll position. */
@Composable
fun ScreenTitle(text: String, modifier: Modifier = Modifier, focus: FocusRequester = remember { FocusRequester() }) {
    var opened by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!opened) focus.requestFocus()
        opened = true
    }
    Text(
        text,
        style = MaterialTheme.typography.headlineMedium,
        color = MaterialTheme.colorScheme.onBackground,
        modifier = modifier.focusRequester(focus).focusable().semantics { heading() },
    )
}

/** A heading inside a screen. */
@Composable
fun CardTitle(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)

@Composable
fun ErrorText(text: String, modifier: Modifier = Modifier) = Text(
    text,
    modifier.semantics { liveRegion = LiveRegionMode.Assertive },
    color = MaterialTheme.colorScheme.error,
    style = MaterialTheme.typography.bodyMedium,
    fontWeight = FontWeight.Medium,
)

/** False when the phone's animations are off. */
val animated: Boolean get() = ValueAnimator.areAnimatorsEnabled()

/** Still when the system's animations are off; the text beside it carries the meaning. */
@Composable
fun ProgressRing(modifier: Modifier = Modifier) {
    val sized = modifier.size(24.dp)
    val color = MaterialTheme.colorScheme.primary
    if (animated) CircularProgressIndicator(sized, color, 3.dp) else CircularProgressIndicator({ 0.75f }, sized, color, 3.dp)
}

@Composable
private fun ProgressLine() {
    val modifier = Modifier.fillMaxWidth().height(2.dp).semantics { contentDescription = "Refreshing" }
    val color = MaterialTheme.colorScheme.primary
    if (animated) LinearProgressIndicator(modifier, color) else LinearProgressIndicator({ 0.75f }, modifier, color)
}

@Composable
fun LoadingStatus(text: String) = Row(
    horizontalArrangement = Arrangement.spacedBy(12.dp),
    verticalAlignment = Alignment.CenterVertically,
    modifier = Modifier.padding(vertical = 24.dp).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
) {
    ProgressRing()
    StatusText(text)
}

@Composable
fun StatusText(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)

/** An error with nothing else to show. */
@Composable
fun FailedStatus(text: String, onTryAgain: () -> Unit) = Column(
    Modifier.padding(vertical = 24.dp),
    verticalArrangement = Arrangement.spacedBy(16.dp),
) {
    Text(
        text,
        Modifier.semantics { liveRegion = LiveRegionMode.Assertive },
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.error,
    )
    OutlinedAction("Try again", onTryAgain)
}

/** A failed refresh, above content that stays. */
@Composable
fun RefreshFailedCard(text: String, busy: Boolean, onTryAgain: () -> Unit) = WxCard(Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ErrorText(text)
        OutlinedAction("Try again", onTryAgain, enabled = !busy)
    }
}

/** Puts the soft keyboard away, so that it doesn't cover what is about to be said. With a real one, the focus stays where it is. */
@Composable
fun hideKeyboard(): () -> Unit {
    val focus = LocalFocusManager.current
    val mode = LocalInputModeManager.current
    return { if (mode.inputMode == InputMode.Touch) focus.clearFocus() }
}

/** Runs [show] once for each [message], and not again when the user comes back to a screen that still has it. */
@Composable
fun OnNews(message: Message?, show: suspend () -> Unit) {
    // The message itself, not its text: the same words can be the answer to another try.
    var shown by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(message) {
        val news = System.identityHashCode(message)
        if (message == null || news == shown) return@LaunchedEffect
        shown = news
        show()
    }
}

/** How one thing that was sent stands. A problem scrolls into view. [onCheck] is "Try again", which asks before anything is sent. */
@Composable
fun Outcome(message: Message, onCheck: () -> Unit, modifier: Modifier = Modifier) {
    val inView = remember { BringIntoViewRequester() }
    OnNews(message) { if (message.tone == Tone.ERROR || message.tone == Tone.CHECK_FAILED) inView.bringIntoView() }
    OutcomeText(message, onCheck, modifier.bringIntoViewRequester(inView))
}

@Composable
private fun OutcomeText(message: Message, onCheck: () -> Unit, modifier: Modifier) = when (message.tone) {
    Tone.OK -> Text(
        message.text, modifier.semantics { liveRegion = LiveRegionMode.Polite },
        style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = WxTheme.colors.ok,
    )
    Tone.ERROR -> ErrorText(message.text, modifier)
    Tone.CHECKING -> Row(
        modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
    ) {
        ProgressRing()
        Text(message.text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Tone.CHECK_FAILED -> Column(modifier, Arrangement.spacedBy(8.dp)) {
        ErrorText(message.text)
        OutlinedAction("Try again", onCheck)
    }
}

/** An [Outcome] on a screen it doesn't belong to, under the page. */
@Composable
fun Notice(message: Message, onCheck: () -> Unit, onClose: () -> Unit, modifier: Modifier = Modifier) = Surface(
    modifier.widthIn(max = 640.dp).fillMaxWidth(),
    shape = MaterialTheme.shapes.medium,
    color = MaterialTheme.colorScheme.surface,
    shadowElevation = 6.dp,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
) {
    Row(Modifier.padding(start = 16.dp, top = 4.dp, end = 4.dp, bottom = 4.dp)) {
        Outcome(message, onCheck, Modifier.weight(1f).padding(vertical = 12.dp))
        BarIcon(R.drawable.ic_close, "Close", onClose)
    }
}

/** One of a few choices, in one row. */
@Composable
fun <T> Segments(name: String, choices: List<Pair<T, String>>, chosen: T?, onChoose: (T) -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier
            .height(IntrinsicSize.Min)
            .background(WxTheme.colors.segTrack, CircleShape)
            .border(1.dp, colors.outline, CircleShape)
            .semantics { contentDescription = name }
            .selectableGroup(),
    ) {
        choices.forEach { (choice, label) ->
            val isChosen = choice == chosen
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .heightIn(min = 48.dp)
                    .focusRing(CircleShape)
                    .clip(CircleShape)
                    .background(if (isChosen) colors.secondaryContainer else Color.Transparent)
                    .selectable(isChosen, enabled, Role.RadioButton) { onChoose(choice) }
                    .padding(horizontal = 8.dp),
            ) {
                Text(
                    label, textAlign = TextAlign.Center, style = MaterialTheme.typography.labelMedium,
                    color = if (isChosen) colors.onSecondaryContainer else colors.onSurface,
                )
            }
        }
    }
}

/** All that can be changed in the demo. */
class DemoControls(val unit: TemperatureUnit, val onUnit: (TemperatureUnit) -> Unit, val onExit: () -> Unit)

/** The controls sit beside the text on a wide page, to leave room for it, and under it otherwise. */
@Composable
fun DemoBanner(fit: Fit, demo: DemoControls) {
    val strip = MaterialTheme.colorScheme.primary
    val text = @Composable { modifier: Modifier ->
        Text("You're exploring a demo account. It's read-only.", modifier, style = MaterialTheme.typography.titleMedium)
    }
    val inside = Modifier
        .drawWithContent {
            drawContent()
            val width = 4.dp.toPx()
            val left = if (layoutDirection == LayoutDirection.Rtl) size.width - width else 0f
            drawRect(strip, Offset(left, 0f), Size(width, size.height))
        }
        .fillMaxWidth()
        .padding(horizontal = 16.dp, vertical = 12.dp)
    WxCard(Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
        val controls = @Composable {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                UnitSegments(demo.unit, demo.onUnit)
                OutlinedAction("Exit demo", demo.onExit)
            }
        }
        if (fit == Fit.WIDE) {
            Row(inside, Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                text(Modifier.weight(1f))
                controls()
            }
        } else {
            Column(inside, Arrangement.spacedBy(12.dp)) {
                text(Modifier)
                controls()
            }
        }
    }
}
