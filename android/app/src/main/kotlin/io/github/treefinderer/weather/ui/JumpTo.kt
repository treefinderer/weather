package io.github.treefinderer.weather.ui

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
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.treefinderer.weather.calc.NONE
import io.github.treefinderer.weather.calc.Section
import io.github.treefinderer.weather.calc.SectionId
import kotlinx.coroutines.launch

/** Somewhere in History that Jump to can go. */
sealed interface Place {
    data object Period : Place
    data class OfSection(val id: SectionId) : Place
    data object Readings : Place
}

/** Where each [Place] is on the page, so it can be scrolled to and focused. [gap] stays above it. */
class Places(private val scroll: ScrollState, private val gap: Float) {
    /** The start of the page's content. */
    var top: LayoutCoordinates? = null
    private val coordinates = mutableMapOf<Place, LayoutCoordinates>()
    private val focus = mutableMapOf<Place, FocusRequester>()

    fun put(place: Place, at: LayoutCoordinates) {
        coordinates[place] = at
    }

    fun focus(place: Place) = focus.getOrPut(place) { FocusRequester() }

    /** Scrolls [place] to [gap] under the bar, then focuses it, for the eye and for the reader. */
    suspend fun goTo(place: Place) {
        // A section that was just opened gets its room first.
        repeat(2) { withFrameNanos {} }
        fun target(): Int? {
            val start = top?.takeIf { it.isAttached } ?: return null
            val at = coordinates[place]?.takeIf { it.isAttached } ?: return null
            return (start.localPositionOf(at, Offset.Zero).y - gap).toInt().coerceAtLeast(0)
        }
        scroll.animateScrollTo(target() ?: return, if (animated) tween(250) else snap())
        // What opened or was drawn on the way can have moved it.
        target()?.let { scroll.scrollTo(it) }
        runCatching { focus(place).requestFocus() }
    }
}

/** Marks a control as [place]. It takes focus after a jump, also when the phone is used by touch. */
fun Modifier.place(places: Places, place: Place): Modifier = this
    .onGloballyPositioned { places.put(place, it) }
    .focusRequester(places.focus(place))
    .focusProperties { canFocus = true }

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
                inside.forEach { JumpRow(it.id.title, it) { pick(Place.OfSection(it.id)) } }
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
