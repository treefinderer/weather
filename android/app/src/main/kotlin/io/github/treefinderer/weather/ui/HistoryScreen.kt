package io.github.treefinderer.weather.ui

import android.app.DatePickerDialog
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.treefinderer.weather.calc.Difference
import io.github.treefinderer.weather.calc.Format
import io.github.treefinderer.weather.calc.HistoryContent
import io.github.treefinderer.weather.calc.NONE
import io.github.treefinderer.weather.calc.SectionId
import io.github.treefinderer.weather.calc.SeriesStyle
import io.github.treefinderer.weather.calc.TableRow
import io.github.treefinderer.weather.calc.Tile
import io.github.treefinderer.weather.model.Period
import io.github.treefinderer.weather.model.Slot
import io.github.treefinderer.weather.model.SourceChoice
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId

private const val LOAD_FAILED = "Couldn't load the history. Check your connection and try again."

@Composable
fun HistoryScreen(ui: HistoryUi, actions: HistoryViewModel, bar: BarActions, onExitDemo: (() -> Unit)?, onOtherCity: (Long, LocalDate) -> Unit) {
    val scroll = rememberScrollState()
    val gap = with(LocalDensity.current) { 8.dp.toPx() }
    val view = LocalView.current
    val saver = Saver<Places, List<Int>>({ it.save() }) { Places(scroll, gap, view, it) }
    val places = rememberSaveable(scroll, gap, view, saver = saver) { Places(scroll, gap, view, emptyList()) }
    LaunchedEffect(places) { places.keep() }
    val scope = rememberCoroutineScope()
    // Back from another city's table, the button that opened it has focus again.
    var openedDay by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        val date = openedDay?.let(LocalDate::parse) ?: return@LaunchedEffect
        openedDay = null
        places.focusOn(Place.DayButton(SectionId.GAME, date))
    }
    LaunchedEffect(ui.goToMarked) {
        if (!ui.goToMarked) return@LaunchedEffect
        places.goTo(Place.MarkedRow)
        actions.wentToMarked()
    }
    var choosing by remember { mutableStateOf(false) }
    val loaded = ui.content?.takeIf { it.table.isNotEmpty() }
    if (loaded == null) choosing = false
    if (choosing && loaded != null) {
        JumpSheet(ui.sections, onClose = { choosing = false }) { place ->
            actions.endWayBack()
            if (place is Place.OfSection) actions.setSectionOpen(place.id, true)
            scope.launch { places.goTo(place) }
        }
    }
    val back = ui.wayBack
    fun goBack() {
        if (back == null) return
        actions.endWayBack()
        actions.setSectionOpen(back.section, true)
        scope.launch { places.goTo(Place.DayButton(back.section, back.date), back.above, orElse = Place.OfSection(back.section)) }
    }
    BackHandler(enabled = back != null, onBack = ::goBack)
    // Pinned, it is the last stop of a screen reader. So there it goes under its row's date, as the next stop.
    val inRow = rememberScreenReader()
    val wayBack: (@Composable () -> Unit)? = if (back == null) null else ({ OutlinedAction("Back to ${back.section.title}", ::goBack, pinned = !inRow) })
    Page(bar.copy(onJump = if (loaded != null) ({ choosing = true }) else null), scroll, pinned = wayBack.takeIf { !inRow }) { fit ->
        Spacer(Modifier.onGloballyPositioned { places.top = it })
        Spacer(Modifier.height(16.dp))
        if (onExitDemo != null) DemoBanner(fit, onExitDemo)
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
        Choice(
            "Period", ui.periodLabel,
            Period.entries.map { it.label to { actions.setPeriod(it) } } + (CUSTOM_RANGE to actions::openCustomRange),
            Modifier.place(places, Place.Period),
        )
        ui.form?.let { RangeFields(it, actions, fit) }
        Spacer(Modifier.height(12.dp))
        if (fit == Fit.STACKED) SourceRadios(ui.source, actions::setSource) else SourceSegments(ui.source, actions::setSource)
        if (ui.choices.isNotEmpty()) {
            // The field has 8dp over its edge for its label.
            Spacer(Modifier.height(4.dp))
            Choice(
                "Compare with", ui.choices.find { it.id == ui.comparisonId }?.place ?: "None",
                listOf("None" to { actions.setComparison(null) }) + ui.choices.map { it.place to { actions.setComparison(it.id) } },
            )
        }
        ui.comparisonMessage?.let {
            Text(
                it, Modifier.padding(start = 16.dp, top = 4.dp, end = 16.dp).semantics { liveRegion = LiveRegionMode.Polite },
                style = MaterialTheme.typography.bodySmall,
                color = if (ui.comparisonFailed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(16.dp))

        val content = ui.content
        when {
            ui.status == HistoryStatus.FAILED -> FailedStatus(LOAD_FAILED, actions::tryAgain)
            content == null || content.waiting -> LoadingStatus("Loading history…")
            content.table.isEmpty() ->
                StatusText("No readings in this period. Readings are recorded at 12am and 12pm local time.", Modifier.padding(vertical = 24.dp))
            else -> {
                Tiles(content.tiles, content.difference, fit)
                val days = DayLinks(
                    onDay = { section, date ->
                        // Where the button is now, before the row opens.
                        actions.showDay(section, date, places.above(Place.DayButton(section, date)))
                        scope.launch { places.goTo(Place.MarkedRow) }
                    },
                    onOtherCity = { city, date ->
                        openedDay = date.toString()
                        onOtherCity(city, date)
                    },
                )
                Sections(content, ui, actions, fit, places, days)
                Spacer(Modifier.height(20.dp))
                Readings(content, ui, actions, fit, places, wayBack.takeIf { inRow })
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Choice(label: String, value: String, options: List<Pair<String, () -> Unit>>, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    val surface = MaterialTheme.colorScheme.surface
    ExposedDropdownMenuBox(open, { open = it }) {
        OutlinedTextField(
            value = value,
            onValueChange = {},
            readOnly = true,
            label = { Text(label) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(open) },
            shape = MaterialTheme.shapes.small,
            colors = OutlinedTextFieldDefaults.colors(focusedContainerColor = surface, unfocusedContainerColor = surface),
            modifier = modifier.fillMaxWidth().focusRing(MaterialTheme.shapes.small).menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable),
        )
        ExposedDropdownMenu(open, { open = false }) {
            options.forEach { (name, choose) ->
                DropdownMenuItem(
                    text = { Text(name, style = MaterialTheme.typography.bodyLarge) },
                    onClick = { open = false; choose() },
                    modifier = Modifier.focusRing(RectangleShape, inside = true),
                )
            }
        }
    }
}

/** The custom range's two dates. Nothing changes until Apply. */
@Composable
private fun RangeFields(form: RangeForm, actions: HistoryViewModel, fit: Fit) = Column(
    Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
) {
    Text("Custom range (local dates)", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    val from = @Composable { modifier: Modifier -> DateField("From", form.from, actions::today, actions::setFrom, modifier) }
    val to = @Composable { modifier: Modifier -> DateField("To", form.to, actions::today, actions::setTo, modifier) }
    if (fit == Fit.STACKED) {
        from(Modifier)
        to(Modifier)
    } else {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            from(Modifier.weight(1f))
            to(Modifier.weight(1f))
        }
    }
    form.problem?.let { ErrorText(it) }
    OutlinedAction("Apply", actions::applyRange)
}

/** A date that opens the system's date picker. */
@Composable
private fun DateField(label: String, date: LocalDate?, today: () -> LocalDate, onDate: (LocalDate) -> Unit, modifier: Modifier) {
    var picking by rememberSaveable { mutableStateOf(false) }
    if (picking) DatePicker(date, today(), onDate) { picking = false }
    val colors = MaterialTheme.colorScheme
    val text = date?.let(Format::fullDay)
    Box(
        modifier
            .fillMaxWidth()
            .focusRing(MaterialTheme.shapes.small)
            .clickable(onClickLabel = "choose a date", role = Role.Button) { picking = true }
            .semantics { contentDescription = listOfNotNull(label, text).joinToString(", ") },
    ) {
        // Only its look: the box is what is pressed and spoken.
        OutlinedTextField(
            value = text.orEmpty(),
            onValueChange = {},
            enabled = false,
            label = { Text(label) },
            shape = MaterialTheme.shapes.small,
            colors = OutlinedTextFieldDefaults.colors(
                disabledTextColor = colors.onSurface, disabledContainerColor = colors.surface, disabledBorderColor = colors.outline, disabledLabelColor = colors.onSurfaceVariant,
            ),
            modifier = Modifier.fillMaxWidth().clearAndSetSemantics {},
        )
    }
}

/** The system's own date picker, without the days after [today]. */
@Composable
private fun DatePicker(date: LocalDate?, today: LocalDate, onDate: (LocalDate) -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    val picked by rememberUpdatedState(onDate)
    val closed by rememberUpdatedState(onClose)
    DisposableEffect(context) {
        val start = date ?: today
        val dialog = DatePickerDialog(context, { _, year, month, day -> picked(LocalDate.of(year, month + 1, day)) }, start.year, start.monthValue - 1, start.dayOfMonth)
        // It counts in the phone's own time zone.
        dialog.datePicker.maxDate = today.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        dialog.setOnDismissListener { closed() }
        dialog.show()
        onDispose {
            // The phone was turned: the next screen shows it again.
            dialog.setOnDismissListener(null)
            dialog.dismiss()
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
private fun Tiles(tiles: List<Tile>, difference: Difference?, fit: Fit) {
    val across = when (fit) {
        Fit.STACKED -> 1
        Fit.REGULAR -> 2
        Fit.WIDE -> 4
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        tiles.chunked(across).forEach { row ->
            Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach {
                    TileCard(it.label, it.value, it.caption, Modifier.weight(1f).fillMaxHeight()) {
                        SeriesSample(if (it.slot == Slot.DAY) SeriesStyle.DAY else SeriesStyle.NIGHT, width = 16.dp, withMarker = false)
                    }
                }
            }
        }
        if (difference != null) {
            TileCard(difference.label, difference.value, difference.caption, Modifier.fillMaxWidth()) {
                SeriesSample(SeriesStyle.DAY, compared = true, width = 16.dp, withMarker = false)
            }
        }
    }
}

@Composable
private fun TileCard(label: String, value: String, caption: String?, modifier: Modifier, sample: @Composable () -> Unit) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    WxCard(modifier.clearAndSetSemantics { contentDescription = listOfNotNull(label, spoken(value), caption).joinToString(", ") }) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                sample()
                Spacer(Modifier.width(8.dp))
                Text(label, style = MaterialTheme.typography.labelMedium, color = muted)
            }
            Text(
                value, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.headlineSmall,
                color = if (value == NONE) muted else MaterialTheme.colorScheme.onSurface,
            )
            caption?.let { Text(it, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodySmall, color = muted) }
        }
    }
}

/** "Dec 29. Day (12pm) -2°C. Night (12am) -6°C". */
internal fun rowDescription(row: TableRow) =
    "${row.label}. ${Slot.DAY.label} ${spoken(row.day.temperature)}. ${Slot.NIGHT.label} ${spoken(row.night.temperature)}"

@Composable
private fun Readings(content: HistoryContent, ui: HistoryUi, actions: HistoryViewModel, fit: Fit, places: Places, wayBack: (@Composable () -> Unit)?) {
    val scope = rememberCoroutineScope()
    // A new page starts at its heading, for the eye and for the reader.
    fun turnTo(page: Int) {
        actions.setPage(page)
        scope.launch { places.goTo(Place.Readings) }
    }

    WxCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(vertical = 12.dp)) {
            CardTitle("Daily readings", Modifier.padding(horizontal = 12.dp).place(places, Place.Readings).focusable())
            ReadingsTable(content.page(ui.page), ui.openDates, ui.marked, actions::toggleDate, stacked = fit == Fit.STACKED, places, wayBack)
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
