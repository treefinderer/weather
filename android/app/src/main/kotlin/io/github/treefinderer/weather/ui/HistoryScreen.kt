package io.github.treefinderer.weather.ui

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.treefinderer.weather.calc.HistoryContent
import io.github.treefinderer.weather.calc.NONE
import io.github.treefinderer.weather.calc.TableRow
import io.github.treefinderer.weather.calc.Tile
import io.github.treefinderer.weather.model.Period
import io.github.treefinderer.weather.model.Slot
import io.github.treefinderer.weather.model.SourceChoice
import kotlinx.coroutines.launch

private const val LOAD_FAILED = "Couldn't load the history. Check your connection and try again."

/** A value as it is spoken. */
fun spoken(value: String): String = if (value == NONE) NO_READING else value

@Composable
fun HistoryScreen(ui: HistoryUi, actions: HistoryViewModel, bar: BarActions, onExitDemo: (() -> Unit)?) {
    val scroll = rememberScrollState()
    Page(bar, scroll) { fit ->
        Spacer(Modifier.height(16.dp))
        if (onExitDemo != null) DemoBanner(onExitDemo)
        if (ui.refreshFailed) RefreshFailedCard(LOAD_FAILED, ui.refreshing, actions::tryAgain)
        // The name comes with the city list, which can still be loading after a restart.
        ScreenTitle(ui.city?.place ?: "History")
        ui.city?.timezone?.let {
            Text(
                it, Modifier.padding(top = 4.dp),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (ui.status == HistoryStatus.GONE) {
            StatusText("This city is no longer in your list.", Modifier.padding(vertical = 24.dp).semantics { liveRegion = LiveRegionMode.Polite })
            return@Page
        }
        Spacer(Modifier.height(16.dp))
        PeriodMenu(ui.period, actions::setPeriod)
        Spacer(Modifier.height(12.dp))
        if (fit == Fit.STACKED) SourceRadios(ui.source, actions::setSource) else SourceSegments(ui.source, actions::setSource)
        Spacer(Modifier.height(16.dp))

        val content = ui.content
        when {
            ui.status == HistoryStatus.FAILED -> FailedStatus(LOAD_FAILED, actions::tryAgain)
            content == null -> LoadingStatus("Loading history…")
            content.table.isEmpty() ->
                StatusText("No readings in this period. Readings are recorded at 12am and 12pm local time.", Modifier.padding(vertical = 24.dp))
            else -> {
                Tiles(content.tiles, fit)
                Spacer(Modifier.height(12.dp))
                ChartCard(content, ui, actions)
                Spacer(Modifier.height(12.dp))
                Readings(content, ui, actions, fit, scroll)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PeriodMenu(period: Period, onPeriod: (Period) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val surface = MaterialTheme.colorScheme.surface
    ExposedDropdownMenuBox(open, { open = it }) {
        OutlinedTextField(
            value = period.label,
            onValueChange = {},
            readOnly = true,
            label = { Text("Period") },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(open) },
            shape = MaterialTheme.shapes.small,
            colors = OutlinedTextFieldDefaults.colors(focusedContainerColor = surface, unfocusedContainerColor = surface),
            modifier = Modifier.fillMaxWidth().focusRing(MaterialTheme.shapes.small).menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable),
        )
        ExposedDropdownMenu(open, { open = false }) {
            Period.entries.forEach {
                DropdownMenuItem(
                    text = { Text(it.label, style = MaterialTheme.typography.bodyLarge) },
                    onClick = { open = false; onPeriod(it) },
                    modifier = Modifier.focusRing(RectangleShape, inside = true),
                )
            }
        }
    }
}

@Composable
private fun SourceSegments(source: SourceChoice, onSource: (SourceChoice) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .background(WxTheme.colors.segTrack, CircleShape)
            .border(1.dp, colors.outline, CircleShape)
            .semantics { contentDescription = "Source" }
            .selectableGroup(),
    ) {
        SourceChoice.entries.forEach {
            val chosen = it == source
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .heightIn(min = 48.dp)
                    .focusRing(CircleShape)
                    .clip(CircleShape)
                    .background(if (chosen) colors.secondaryContainer else Color.Transparent)
                    .selectable(chosen, role = Role.RadioButton) { onSource(it) }
                    .padding(horizontal = 8.dp),
            ) {
                Text(
                    it.label, textAlign = TextAlign.Center, style = MaterialTheme.typography.labelMedium,
                    color = if (chosen) colors.onSecondaryContainer else colors.onSurface,
                )
            }
        }
    }
}

@Composable
private fun SourceRadios(source: SourceChoice, onSource: (SourceChoice) -> Unit) {
    Text("Source", Modifier.padding(bottom = 8.dp), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    WxCard(Modifier.fillMaxWidth()) {
        Column(Modifier.selectableGroup().padding(vertical = 4.dp)) {
            SourceChoice.entries.forEach {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRing(RectangleShape, inside = true)
                        .selectable(it == source, role = Role.RadioButton) { onSource(it) }
                        .heightIn(min = 48.dp)
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                ) {
                    RadioButton(it == source, null)
                    Text(it.label, style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
    }
}

@Composable
private fun Tiles(tiles: List<Tile>, fit: Fit) {
    val across = when (fit) {
        Fit.STACKED -> 1
        Fit.REGULAR -> 2
        Fit.WIDE -> 4
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        tiles.chunked(across).forEach { row ->
            Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { TileCard(it, Modifier.weight(1f).fillMaxHeight()) }
            }
        }
    }
}

@Composable
private fun TileCard(tile: Tile, modifier: Modifier) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    WxCard(modifier.clearAndSetSemantics { contentDescription = listOfNotNull(tile.label, spoken(tile.value), tile.caption).joinToString(", ") }) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                LineSample(tile.slot, width = 16.dp, withMarker = false)
                Spacer(Modifier.width(8.dp))
                Text(tile.label, style = MaterialTheme.typography.labelMedium, color = muted)
            }
            Text(
                tile.value, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.headlineSmall,
                color = if (tile.value == NONE) muted else MaterialTheme.colorScheme.onSurface,
            )
            tile.caption?.let { Text(it, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodySmall, color = muted) }
        }
    }
}

@Composable
private fun ChartCard(content: HistoryContent, ui: HistoryUi, actions: HistoryViewModel) = WxCard(Modifier.fillMaxWidth()) {
    Column(Modifier.padding(12.dp)) {
        CardTitle("Day and night temperature")
        FlowRow(
            Modifier.padding(top = 8.dp, bottom = 8.dp).clearAndSetSemantics {},
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Slot.entries.forEach { SampleText(it, it.label, MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        val short = LocalWindowInfo.current.containerDpSize.height < 480.dp
        TemperatureChart(content.chart, ui.chartDate, actions::selectChartDate, if (short) 200.dp else 240.dp)
        Box(Modifier.padding(top = 12.dp)) {
            // The widest readout holds the space, so the page doesn't move when a date is picked.
            Readout("Dec 28", "-88°C", "-88°C", Modifier.alpha(0f).clearAndSetSemantics {})
            val row = content.table.find { it.date == ui.chartDate }
            if (row == null) {
                Text(
                    "Tap the chart to see a date.", Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Readout(
                    row.label, row.day.temperature, row.night.temperature,
                    Modifier.clearAndSetSemantics {
                        contentDescription = rowDescription(row)
                        liveRegion = LiveRegionMode.Polite
                    },
                )
            }
        }
    }
}

/** A line sample and its text, which wrap together. */
@Composable
private fun SampleText(slot: Slot, text: String, color: Color) = Row(verticalAlignment = Alignment.CenterVertically) {
    LineSample(slot)
    Spacer(Modifier.width(6.dp))
    Text(text, style = MaterialTheme.typography.bodySmall, color = color)
}

@Composable
private fun Readout(date: String, day: String, night: String, modifier: Modifier) = FlowRow(
    modifier, horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp),
) {
    val color = MaterialTheme.colorScheme.onSurface
    Text(date, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = color)
    SampleText(Slot.DAY, "${Slot.DAY.label} $day", color)
    SampleText(Slot.NIGHT, "${Slot.NIGHT.label} $night", color)
}

/** "Dec 29. Day (12pm) -2°C. Night (12am) -6°C". */
internal fun rowDescription(row: TableRow) =
    "${row.label}. ${Slot.DAY.label} ${spoken(row.day.temperature)}. ${Slot.NIGHT.label} ${spoken(row.night.temperature)}"

@Composable
private fun Readings(content: HistoryContent, ui: HistoryUi, actions: HistoryViewModel, fit: Fit, scroll: ScrollState) {
    val scope = rememberCoroutineScope()
    val heading = remember { FocusRequester() }
    var top by remember { mutableIntStateOf(0) }
    // A new page starts at its heading, for the eye and for the reader.
    fun turnTo(page: Int) {
        actions.setPage(page)
        scope.launch {
            heading.requestFocus()
            scroll.animateScrollTo(top)
        }
    }

    WxCard(Modifier.fillMaxWidth().onGloballyPositioned { top = it.positionInParent().y.toInt() }) {
        Column(Modifier.padding(vertical = 12.dp)) {
            CardTitle("Daily readings", Modifier.padding(horizontal = 12.dp).focusRequester(heading).focusable())
            ReadingsTable(content.page(ui.page), ui.openDates, actions::toggleDate, stacked = fit == Fit.STACKED)
        }
    }
    Text(
        "Precipitation is the short-term amount at the reading time, not a daily total.",
        Modifier.padding(vertical = 12.dp),
        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    val count = @Composable { modifier: Modifier ->
        Text(
            content.pageLabel(ui.page), modifier.semantics { liveRegion = LiveRegionMode.Polite }, textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    if (fit == Fit.STACKED) count(Modifier.fillMaxWidth().padding(bottom = 12.dp))
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        OutlinedAction("Newer", { turnTo(ui.page - 1) }, enabled = ui.page > 0)
        if (fit != Fit.STACKED) count(Modifier.weight(1f).padding(horizontal = 8.dp))
        OutlinedAction("Older", { turnTo(ui.page + 1) }, enabled = ui.page < content.pages - 1)
    }
}
