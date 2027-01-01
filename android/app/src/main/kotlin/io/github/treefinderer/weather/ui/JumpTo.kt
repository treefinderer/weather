package io.github.treefinderer.weather.ui

import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager
import android.view.accessibility.AccessibilityNodeInfo
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.treefinderer.weather.calc.NONE
import io.github.treefinderer.weather.calc.Section
import io.github.treefinderer.weather.calc.SectionId
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.LocalDate
import kotlin.math.roundToInt

/** Every key and touch of the user, wherever it goes. */
val LocalUserActs = staticCompositionLocalOf<Flow<Unit>> { MutableSharedFlow() }

/** Runs [body], but no further than to the user's next key or touch. */
suspend fun Flow<Unit>.endThat(body: suspend CoroutineScope.() -> Unit) = coroutineScope {
    val going = launch(block = body)
    val watching = launch {
        first()
        going.cancel()
    }
    going.join()
    watching.cancel()
}

/** Somewhere in History that can be gone to. */
sealed interface Place {
    data object Period : Place
    data class OfSection(val id: SectionId) : Place
    data object Readings : Place

    /** The table row that a button opened. */
    data object MarkedRow : Place

    /** A button in [section] that shows [date] in the table. */
    data class DayButton(val section: SectionId, val date: LocalDate) : Place

    /** That button in Good days, whichever day is picked. */
    data object GoodDayButton : Place

    /** The button in [date]'s table row that shows its picture. */
    data class PictureButton(val date: LocalDate) : Place

    /** The button that makes a postcard of the viewer's step. */
    data object PostcardButton : Place

    /** The game's card, and what it says after an answer or instead of a card. */
    data object GameCard : Place
    data object GameResult : Place

    /** A card in Your cities, and that screen's button for adding one. */
    data class CityCard(val id: Long) : Place
    data object AddCity : Place

    /** A range alert's Delete button, and the button for a new alert. */
    data class DeleteAlert(val id: Long) : Place
    data object AddAlert : Place

    companion object {
        /** Where Jump to goes, down the page. */
        val ALL = listOf(Period) + SectionId.entries.map(::OfSection) + Readings

        /** The button in [section] that shows [date], or that did. */
        fun dayButton(section: SectionId, date: LocalDate): Place = if (section == SectionId.GOOD_DAYS) GoodDayButton else DayButton(section, date)
    }
}

/** Where each [Place] is on the page, so it can be scrolled to and focused. [gap] stays above it. */
class Places(private val scroll: ScrollState, private val gap: Float, private val view: View, private var saved: List<Int>) {
    /** The start of the page's content. */
    var top: LayoutCoordinates? = null
    private val coordinates = mutableMapOf<Place, LayoutCoordinates>()
    private val focus = mutableMapOf<Place, FocusRequester>()
    private var width by mutableIntStateOf(0)

    fun put(place: Place, at: LayoutCoordinates) {
        coordinates[place] = at
        if (place == Place.Period) width = at.size.width
    }

    fun focus(place: Place) = focus.getOrPut(place) { FocusRequester() }

    /** The scroll that puts [place] this far under the bar. Null when it isn't on the page. */
    private fun scrollFor(place: Place, above: Float = gap): Int? {
        val start = top?.takeIf { it.isAttached } ?: return null
        val at = coordinates[place]?.takeIf { it.isAttached } ?: return null
        return (start.localPositionOf(at, Offset.Zero).y - above).roundToInt()
    }

    /** How far [place] is under the bar now. */
    fun above(place: Place): Float = scrollFor(place, 0f)?.let { (it - scroll.value).toFloat() } ?: gap

    /** How far the page is scrolled. */
    val scrolled: Int get() = scroll.value

    /** [above], or as near to it as keeps all of [place] on the screen, which can have been turned since. */
    private fun onScreen(place: Place, above: Float): Float =
        above.coerceAtMost((scroll.viewportSize - (coordinates[place]?.size?.height ?: 0)).toFloat()).coerceAtLeast(minOf(above, gap))

    /**
     * What is at the top of the screen: the last place above it, as its number in [Place.ALL], how far the page is past
     * it, and the page's width. Empty at the start of the page. Kept for turning the phone; an app that Android has
     * closed starts without it. Asked for when the page is already gone, it is what [keep] saw last.
     */
    fun save(): List<Int> {
        val now = laidOutWidth()
        if (now != null && (saved.isEmpty() || saved[2] == now)) look(now)
        return saved
    }

    private fun look(width: Int) {
        saved = Place.ALL.indices
            .mapNotNull { i -> scrollFor(Place.ALL[i])?.let { listOf(i, scroll.value - it, width) } }
            .filter { (_, past) -> past >= 0 }
            .minByOrNull { (_, past) -> past }.orEmpty()
    }

    private fun laidOutWidth(): Int? = coordinates[Place.Period]?.takeIf { it.isAttached && top?.isAttached == true }?.size?.width

    /**
     * Follows the page as it scrolls or gets another height, because [save] is also called too late to look. When a
     * turned phone gives it another width, and everything above another height, what was at the top is put back there.
     */
    suspend fun keep() = snapshotFlow { Triple(scroll.value, scroll.maxValue, width) }.collect {
        val now = laidOutWidth() ?: return@collect
        saved.takeIf { it.isNotEmpty() && it[2] != now }?.let { (place, past) ->
            scrollFor(Place.ALL[place])?.let { scroll.dispatchRawDelta((it + past - scroll.value).toFloat()) }
        }
        look(now)
    }

    /**
     * Scrolls [place] to [above] under the bar, then focuses it, for the eye and for the reader. In one step with a reader:
     * TalkBack answers a moving page with a scroll of its own, which would end this one before anything has focus.
     * Where [place] is gone, it goes to [orElse].
     */
    suspend fun goTo(place: Place, above: Float = gap, orElse: Place? = null) {
        settle()
        if (orElse != null && coordinates[place]?.isAttached != true) return goTo(orElse)
        scroll.animateScrollTo(scrollFor(place, onScreen(place, above)) ?: return, if (animated && !view.context.hasScreenReader) tween(250) else snap())
        // What opened or was drawn on the way can have moved it.
        scrollFor(place, onScreen(place, above))?.let { scroll.scrollTo(it) }
        focusNow(place)
    }

    /** Focuses [place], which was just added or changed, and scrolls only as far as it takes to have it on the screen. */
    suspend fun follow(place: Place) {
        settle()
        goTo(place, above(place).coerceAtLeast(gap))
    }

    /** Focuses [place], which was just added, where it is. */
    suspend fun focusOn(place: Place) {
        settle()
        focusNow(place)
    }

    /** What was just opened or added gets its room first. */
    private suspend fun settle() = repeat(2) { withFrameNanos {} }

    private suspend fun focusNow(place: Place) {
        runCatching { focus(place).requestFocus() }
        // The reader can only go to what the scrolled page has on the screen.
        withFrameNanos {}
        moveReaderTo(place)
    }

    /**
     * Moves a screen reader, when there is one. Keyboard focus isn't enough: after a window closes, TalkBack goes back
     * to the last element it was on, unless one already has the reader's own focus.
     */
    private suspend fun moveReaderTo(place: Place) {
        val node = nodes().find { it.config.getOrNull(PlaceKey) == place } ?: return
        fun there() = view.accessibilityNodeProvider?.createAccessibilityNodeInfo(node.id)
        fun move() = view.accessibilityNodeProvider?.performAction(node.id, AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null)
        if (!view.context.hasScreenReader) {
            move()
            return
        }
        // Nothing on this screen is there for the reader while the one that was on top of it still fades out.
        val latest = withFrameNanos { it } + UNCOVERED
        while (there() == null && withFrameNanos { it } < latest) { }
        move()
        // It can still be answering the scroll, by going to the first thing on the screen.
        val end = withFrameNanos { it } + ANSWERED
        while (withFrameNanos { it } < end) {
            if (there()?.isAccessibilityFocused == false) move()
        }
    }

    /** All that is on the page, from the top level down. */
    private fun nodes(): Sequence<SemanticsNode> {
        val root = (view as? RootForTest)?.semanticsOwner?.unmergedRootSemanticsNode ?: return emptySequence()
        return generateSequence(listOf(root)) { level -> level.flatMap { it.children }.ifEmpty { null } }.flatten()
    }

    /**
     * Waits until a screen reader's user presses something or moves on. Neither is a key or a touch for the app. The reader
     * also moves by itself, when a screen opens or what it was on goes. So only leaving something that is still there counts.
     */
    suspend fun readerActs() {
        val parent = view.parent as? ViewGroup ?: awaitCancellation()
        val acted = CompletableDeferred<Unit>()
        var on: Int? = null
        parent.setAccessibilityDelegate(object : View.AccessibilityDelegate() {
            override fun onRequestSendAccessibilityEvent(host: ViewGroup, child: View, event: AccessibilityEvent): Boolean {
                if (event.eventType == AccessibilityEvent.TYPE_VIEW_CLICKED) acted.complete(Unit)
                if (event.eventType == AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUSED) {
                    val now = nodes().find { view.accessibilityNodeProvider?.createAccessibilityNodeInfo(it.id)?.isAccessibilityFocused == true }?.id
                    if (on != now && nodes().any { it.id == on }) acted.complete(Unit)
                    on = now
                }
                return super.onRequestSendAccessibilityEvent(host, child, event)
            }
        })
        try {
            acted.await()
        } finally {
            parent.setAccessibilityDelegate(null)
        }
    }
}

/** How long a screen reader's answer to a scroll can take, in nanoseconds. Android hears of a scroll up to 100ms late. */
private const val ANSWERED = 300_000_000L

/** How long to wait at most for the screen that was on top to be gone, in nanoseconds. Its fade takes 700ms. */
private const val UNCOVERED = 2_000_000_000L

private val Context.accessibility get() = getSystemService(AccessibilityManager::class.java)

/** Whether a screen reader such as TalkBack is on. */
private val Context.hasScreenReader get() = accessibility.isTouchExplorationEnabled

@Composable
fun rememberScreenReader(): Boolean {
    val context = LocalContext.current
    var on by remember { mutableStateOf(context.hasScreenReader) }
    DisposableEffect(context) {
        val listener = AccessibilityManager.TouchExplorationStateChangeListener { on = it }
        context.accessibility.addTouchExplorationStateChangeListener(listener)
        onDispose { context.accessibility.removeTouchExplorationStateChangeListener(listener) }
    }
    return on
}

/** Finds a [Place] again among what a screen reader can be on. */
private val PlaceKey = SemanticsPropertyKey<Place>("Place")

/** Marks a control as [place]. Goes on the element that speaks. It takes focus after a jump, also when the phone is used by touch. */
fun Modifier.place(places: Places, place: Place): Modifier = this
    .onGloballyPositioned { places.put(place, it) }
    .focusRequester(places.focus(place))
    .focusProperties { canFocus = true }
    .semantics { set(PlaceKey, place) }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun JumpSheet(sections: List<Section>, onClose: () -> Unit, onPick: (Place) -> Unit) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    fun pick(place: Place) {
        scope.launch { state.hide() }.invokeOnCompletion {
            onClose()
            onPick(place)
        }
    }
    ModalBottomSheet(onClose, sheetState = state, containerColor = MaterialTheme.colorScheme.surface) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
            CardTitle(JUMP_TO, Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp))
            JumpRow("Period and source") { pick(Place.Period) }
            sections.groupBy { it.id.group }.forEach { (group, inside) ->
                Text(
                    group.title, Modifier.padding(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 4.dp).semantics { heading() },
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                inside.forEach { JumpRow(it.title, it) { pick(Place.OfSection(it.id)) } }
            }
            JumpRow("Daily readings") { pick(Place.Readings) }
        }
    }
}

@Composable
private fun JumpRow(name: String, section: Section? = null, onClick: () -> Unit) {
    val key = section?.key
    val description = listOfNotNull(name, key?.takeIf { it != NONE }).joinToString(". ")
    FlowRow(
        horizontalArrangement = Arrangement.SpaceBetween,
        itemVerticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .focusRing(RectangleShape, inside = true)
            .clickable(role = Role.Button, onClick = onClick)
            .clearAndSetSemantics {
                contentDescription = description
                role = Role.Button
                onClick { onClick(); true }
            }
            .heightIn(min = 48.dp)
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Text(name, Modifier.padding(end = 12.dp), style = MaterialTheme.typography.bodyLarge)
        if (key != null) KeyNumber(key, section.band, MaterialTheme.typography.bodyLarge)
    }
}
