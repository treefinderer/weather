package io.github.treefinderer.weather.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import io.github.treefinderer.weather.calc.AQI
import io.github.treefinderer.weather.calc.AqiBand
import io.github.treefinderer.weather.calc.Cells
import io.github.treefinderer.weather.calc.NONE
import io.github.treefinderer.weather.calc.TableRow
import io.github.treefinderer.weather.model.Slot
import java.time.LocalDate

/** Dates that open to show their other fields. [marked] and [selected] stand out. [stacked] puts labels and values on lines of their own. */
@Composable
fun ReadingsTable(
    rows: List<TableRow>,
    open: Set<LocalDate>,
    marked: LocalDate?,
    /** The date whose picture the viewer shows. */
    selected: LocalDate?,
    onToggle: (LocalDate) -> Unit,
    onPicture: (LocalDate) -> Unit,
    stacked: Boolean,
    places: Places,
    /** Goes under the marked row's date. */
    wayBack: (@Composable () -> Unit)? = null,
) = Column {
    if (!stacked) {
        val header = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium)
        // Each row says its slots itself.
        Columns("", Slot.DAY.label, Slot.NIGHT.label, header, header, Modifier.padding(top = 8.dp, bottom = 4.dp).clearAndSetSemantics {}, muted = true)
    }
    rows.forEachIndexed { i, row ->
        if (i > 0) HorizontalDivider(Modifier.padding(horizontal = 12.dp), color = WxTheme.colors.chartGrid)
        val isOpen = row.date in open && !row.isEmpty
        val picture: (@Composable () -> Unit)? = if (!row.hasPicture) null else ({
            CompositionLocalProvider(LocalRippleConfiguration provides NoFocusFill) {
                OutlinedAction("Show picture", { onPicture(row.date) }, Modifier.place(places, Place.PictureButton(row.date)), filled = true, spoken = "Show picture, ${row.label}")
            }
        })
        if (row.date == marked) {
            CompositionLocalProvider(LocalRippleConfiguration provides NoFocusFill) {
                DateRow(row, isOpen, { onToggle(row.date) }, stacked, Modifier.place(places, Place.MarkedRow), isMarked = true, row.date == selected, picture, wayBack)
            }
        } else {
            DateRow(row, isOpen, { onToggle(row.date) }, stacked, isSelected = row.date == selected, picture = picture)
        }
    }
}

@Composable
private fun DateRow(
    row: TableRow, isOpen: Boolean, onToggle: () -> Unit, stacked: Boolean, modifier: Modifier = Modifier, isMarked: Boolean = false, isSelected: Boolean = false,
    picture: (@Composable () -> Unit)? = null, wayBack: (@Composable () -> Unit)? = null,
) = Column(
    Modifier.fillMaxWidth().mark(
        if (isMarked) WxTheme.colors.softFill else if (isSelected) WxTheme.colors.pickFill else Color.Transparent,
        listOfNotNull(
            if (isMarked) WxTheme.colors.chartGap to 4.dp else null,
            if (isSelected) MaterialTheme.colorScheme.onSurface to 3.dp else null,
        ),
    ),
) {
    val date = MaterialTheme.typography.bodyMedium.copy(fontWeight = if (isMarked) FontWeight.Bold else FontWeight.Medium)
    val button = if (row.isEmpty) Modifier else Modifier
        .focusRing(RectangleShape, inside = true)
        .clickable(onClickLabel = if (isOpen) "collapse" else "expand", role = Role.Button, onClick = onToggle)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .then(button)
            .semantics(mergeDescendants = true) {
                contentDescription = rowDescription(row)
                // In the state's words: Android would read `selected` as "checked", and not at all next to a state.
                val states = listOfNotNull(if (row.isEmpty) null else if (isOpen) "Expanded" else "Collapsed", if (isSelected) "Selected" else null)
                if (states.isNotEmpty()) stateDescription = states.joinToString()
            }
            .heightIn(min = 48.dp),
    ) {
        val silent = Modifier.clearAndSetSemantics {}
        if (stacked) {
            Column(silent.weight(1f).padding(start = 12.dp, top = 8.dp, end = 12.dp, bottom = 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(row.label, Modifier.weight(1f), style = date)
                    if (!row.isEmpty) Chevron(isOpen)
                }
                LabelValue(Slot.DAY.label, row.day.temperature)
                LabelValue(Slot.NIGHT.label, row.night.temperature)
            }
        } else {
            Columns(row.label, row.day.temperature, row.night.temperature, date, MaterialTheme.typography.bodyMedium, modifier = silent) {
                if (!row.isEmpty) Chevron(isOpen)
            }
        }
    }
    if (wayBack != null) Box(Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) { wayBack() }
    AnimatedVisibility(isOpen, enter = expandVertically(tween(150)), exit = shrinkVertically(tween(150))) {
        if (stacked) {
            Column(Modifier.padding(start = 24.dp, end = 12.dp, bottom = 12.dp)) {
                SlotDetails(Slot.DAY, row.day)
                SlotDetails(Slot.NIGHT, row.night)
                if (picture != null) Box(Modifier.padding(top = 12.dp)) { picture() }
            }
        } else {
            Column(Modifier.padding(bottom = 8.dp)) {
                row.day.details.zip(row.night.details) { (label, day), (_, night) ->
                    val value = MaterialTheme.typography.bodyMedium
                    Columns(
                        label, day, night, value, value, mutedLabel = true,
                        bands = if (label == AQI) listOf(row.day.air?.band, row.night.air?.band) else null,
                        modifier = Modifier.padding(vertical = 4.dp).clearAndSetSemantics {
                            contentDescription = "$label. Day ${spoken(day)}. Night ${spoken(night)}"
                        },
                    )
                }
                if (picture != null) Box(Modifier.padding(start = 12.dp, top = 4.dp, end = 12.dp, bottom = 4.dp)) { picture() }
            }
        }
    }
}

/** A fill, and [bars] side by side from the left edge, each with its width. */
private fun Modifier.mark(fill: Color, bars: List<Pair<Color, Dp>>) = drawBehind {
    drawRect(fill)
    var from = 0f
    bars.forEach { (color, across) ->
        val width = across.toPx()
        drawRect(color, Offset(if (layoutDirection == LayoutDirection.Rtl) size.width - from - width else from, 0f), Size(width, size.height))
        from += width
    }
}

/** Label 88dp and chevron 20dp, both growing with the text, and the rest shared by Day and Night. */
@Composable
private fun Columns(
    label: String,
    day: String,
    night: String,
    labelStyle: TextStyle,
    valueStyle: TextStyle,
    modifier: Modifier = Modifier,
    muted: Boolean = false,
    mutedLabel: Boolean = muted,
    bands: List<AqiBand?>? = null,
    chevron: @Composable () -> Unit = {},
) = Row(modifier.fillMaxWidth().padding(horizontal = 12.dp), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
    val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    val soft = MaterialTheme.colorScheme.onSurfaceVariant
    val strong = MaterialTheme.colorScheme.onSurface
    Text(label, Modifier.width(88.dp * scale), style = labelStyle, color = if (mutedLabel) soft else strong)
    listOf(day, night).forEachIndexed { i, it ->
        val band = bands?.get(i)
        if (band != null) AqiValue(it, band, valueStyle, Modifier.weight(1f)) else Text(it, Modifier.weight(1f), textAlign = TextAlign.End, style = valueStyle, color = if (muted || it == NONE) soft else strong)
    }
    // 16dp and the gap before it make the 20dp the chevron needs.
    Row(Modifier.width(16.dp).wrapContentWidth(Alignment.End, unbounded = true)) { chevron() }
}

/** A swatch, the index and its band, which goes under the index when they don't fit on one line. */
@Composable
private fun AqiValue(value: String, band: AqiBand, style: TextStyle, modifier: Modifier = Modifier) =
    FlowRow(modifier, Arrangement.spacedBy(4.dp, Alignment.End), itemVerticalAlignment = Alignment.CenterVertically) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Swatch(band, Modifier.padding(end = 6.dp))
            Text(value.removeSuffix(" ${band.label}"), style = style)
        }
        Text(band.label, textAlign = TextAlign.End, style = style)
    }

/** One slot's fields under each other, each one spoken with its slot. */
@Composable
private fun SlotDetails(slot: Slot, cells: Cells) {
    Text(slot.label, Modifier.padding(top = 8.dp).clearAndSetSemantics {}, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
    cells.details.forEach { (label, value) ->
        LabelValue(label, value, band = if (label == AQI) cells.air?.band else null, modifier = Modifier.clearAndSetSemantics { contentDescription = "$label. ${slot.label} ${spoken(value)}" })
    }
}

/** A label and its value on one line, or the value on the next line when they don't fit. The value is always on the right. */
@Composable
private fun LabelValue(label: String, value: String, modifier: Modifier = Modifier, band: AqiBand? = null) {
    val soft = MaterialTheme.colorScheme.onSurfaceVariant
    val style = MaterialTheme.typography.bodyMedium
    Layout(
        content = {
            Text(label, style = style, color = soft)
            if (band != null) AqiValue(value, band, style) else Text(value, textAlign = TextAlign.End, style = style, color = if (value == NONE) soft else MaterialTheme.colorScheme.onSurface)
        },
        modifier = modifier.fillMaxWidth().padding(top = 4.dp),
    ) { texts, constraints ->
        val (name, shown) = texts.map { it.measure(constraints.copy(minWidth = 0, minHeight = 0)) }
        val oneLine = name.width + 12.dp.roundToPx() + shown.width <= constraints.maxWidth
        layout(constraints.maxWidth, if (oneLine) maxOf(name.height, shown.height) else name.height + shown.height) {
            name.placeRelative(0, 0)
            shown.placeRelative(constraints.maxWidth - shown.width, if (oneLine) 0 else name.height)
        }
    }
}
