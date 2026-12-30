package io.github.treefinderer.weather.ui

import android.animation.ValueAnimator
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.windowInsetsTopHeight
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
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

private val ButtonPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp)
private const val DISABLED = 0.45f

/** [busy] can't be pressed either, but stays fully readable. */
@Composable
fun FilledAction(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, busy: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    Button(
        onClick = onClick,
        enabled = enabled && !busy,
        colors = ButtonDefaults.buttonColors(colors.primaryContainer, colors.onPrimaryContainer, colors.primaryContainer, colors.onPrimaryContainer),
        contentPadding = ButtonPadding,
        modifier = modifier.alpha(if (enabled) 1f else DISABLED).focusRing(CircleShape).heightIn(min = 48.dp),
    ) { ButtonText(text) }
}

@Composable
fun OutlinedAction(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val primary = MaterialTheme.colorScheme.primary
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        border = BorderStroke(1.dp, primary),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = primary, disabledContentColor = primary),
        contentPadding = ButtonPadding,
        modifier = modifier.alpha(if (enabled) 1f else DISABLED).focusRing(CircleShape).heightIn(min = 48.dp),
    ) { ButtonText(text) }
}

@Composable
fun TextAction(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    TextButton(
        onClick = onClick,
        enabled = enabled,
        colors = ButtonDefaults.textButtonColors(disabledContentColor = MaterialTheme.colorScheme.primary),
        contentPadding = ButtonPadding,
        modifier = modifier.alpha(if (enabled) 1f else DISABLED).focusRing(CircleShape).heightIn(min = 48.dp),
    ) { ButtonText(text) }
}

@Composable
private fun ButtonText(text: String) = Text(text, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)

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

/** What the bar shows: the logo, or Back when [onBack] is set, then Refresh and More when they are set. */
class BarActions(
    val onBack: (() -> Unit)? = null,
    val onRefresh: (() -> Unit)? = null,
    val refreshing: Boolean = false,
    val onAbout: (() -> Unit)? = null,
    val leaveLabel: String = "",
    val onLeave: () -> Unit = {},
)

@Composable
private fun TopBar(actions: BarActions) {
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
                Spacer(Modifier.weight(1f))
            } else {
                Wordmark(Modifier.weight(1f).padding(start = 12.dp))
            }
            if (actions.onRefresh != null) BarIcon(R.drawable.ic_refresh, "Refresh", actions.onRefresh, !actions.refreshing)
            if (actions.onAbout != null) MoreMenu(actions.onAbout, actions.leaveLabel, actions.onLeave)
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        // Keeps its 2dp whether or not it is running, so nothing moves.
        Box(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background).height(2.dp)) {
            if (actions.refreshing) ProgressLine()
        }
    }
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

@Composable
private fun MoreMenu(onAbout: () -> Unit, leaveLabel: String, onLeave: () -> Unit) = Box {
    var open by remember { mutableStateOf(false) }
    BarIcon(R.drawable.ic_more, "More options", { open = true })
    DropdownMenu(open, { open = false }) {
        listOf("About" to onAbout, leaveLabel to onLeave).forEach { (label, action) ->
            DropdownMenuItem(
                text = { Text(label, style = MaterialTheme.typography.bodyLarge) },
                onClick = { open = false; action() },
                modifier = Modifier.focusRing(RectangleShape, inside = true),
            )
        }
    }
}

/** A screen: an optional pinned bar over one vertical scroll with a centred content column. */
@Composable
fun Page(
    bar: BarActions?,
    scroll: ScrollState,
    modifier: Modifier = Modifier,
    maxWidth: Dp = 640.dp,
    content: @Composable ColumnScope.(Fit) -> Unit,
) {
    Column(modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        // Without a bar, the content still stops below the status bar.
        if (bar != null) TopBar(bar) else Spacer(Modifier.windowInsetsTopHeight(WindowInsets.safeDrawing))
        BoxWithConstraints(
            contentAlignment = Alignment.TopCenter,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(scroll)
                // Includes the keyboard, so a focused field scrolls clear of it.
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
                .padding(horizontal = 16.dp),
        ) {
            val column = min(this.maxWidth, maxWidth)
            Column(Modifier.widthIn(max = maxWidth).fillMaxWidth()) {
                content(Fit.of(column, LocalDensity.current.fontScale))
                Spacer(Modifier.height(32.dp))
            }
        }
    }
}

/** The screen's title. Focus goes to it when the screen first opens, but not when it comes back, to keep the scroll position. */
@Composable
fun ScreenTitle(text: String, modifier: Modifier = Modifier) {
    val focus = remember { FocusRequester() }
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

private val animated: Boolean get() = ValueAnimator.areAnimatorsEnabled()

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

@Composable
fun DemoBanner(onExit: () -> Unit) {
    val strip = MaterialTheme.colorScheme.primary
    WxCard(Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .drawWithContent {
                    drawContent()
                    val width = 4.dp.toPx()
                    val left = if (layoutDirection == LayoutDirection.Rtl) size.width - width else 0f
                    drawRect(strip, Offset(left, 0f), Size(width, size.height))
                }
                .fillMaxWidth()
                .padding(16.dp),
        ) {
            Text("You're exploring a demo account. It's read-only.", style = MaterialTheme.typography.titleMedium)
            OutlinedAction("Exit demo", onExit)
        }
    }
}
