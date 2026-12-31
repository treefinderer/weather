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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.ripple.RippleAlpha
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RippleConfiguration
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.treefinderer.weather.calc.AqiBand
import io.github.treefinderer.weather.calc.Chart
import io.github.treefinderer.weather.calc.Fact
import io.github.treefinderer.weather.calc.HistoryContent
import io.github.treefinderer.weather.calc.Moment
import io.github.treefinderer.weather.calc.NONE
import io.github.treefinderer.weather.calc.PostcardText
import io.github.treefinderer.weather.calc.Section
import io.github.treefinderer.weather.calc.SectionGroup
import io.github.treefinderer.weather.calc.SectionId
import io.github.treefinderer.weather.calc.SourceAgreement
import io.github.treefinderer.weather.model.Slot
import java.time.LocalDate
import kotlinx.coroutines.launch

/** A jump focuses a header also by touch, where a fill would stay behind. The keyboard has the focus ring. */
internal val NoFocusFill = RippleConfiguration(rippleAlpha = RippleAlpha(draggedAlpha = 0.16f, focusedAlpha = 0f, hoveredAlpha = 0.08f, pressedAlpha = 0.1f))

/** What shows a day in the table: this city's, for a button in a section, or another city's. */
class DayLinks(val onDay: (SectionId, LocalDate) -> Unit, val onOtherCity: (Long, LocalDate) -> Unit)

/** History's sections: one card for each group, with a row for each section that opens to show its chart. */
@Composable
fun Sections(
    content: HistoryContent, ui: HistoryUi, actions: HistoryViewModel, fit: Fit, places: Places, days: DayLinks,
    /** The way back to the table row that opened the picture viewer, for a screen reader. */
    wayBack: (@Composable () -> Unit)?,
    onPostcard: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    ui.sections.groupBy { it.id.group }.forEach { (group, inside) ->
        Text(
            group.title, Modifier.padding(top = 20.dp, bottom = 8.dp).semantics { heading() },
            style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        WxCard(Modifier.fillMaxWidth()) {
            Column {
                inside.forEachIndexed { i, section ->
                    if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    val isOpen = section.id in ui.openSections
                    CompositionLocalProvider(LocalRippleConfiguration provides NoFocusFill) {
                        SectionHeader(section, isOpen, fit == Fit.STACKED, Modifier.place(places, Place.OfSection(section.id))) {
                            actions.setSectionOpen(section.id, !isOpen)
                        }
                    }
                    AnimatedVisibility(isOpen, enter = expandVertically(tween(150)), exit = shrinkVertically(tween(150))) {
                        val chart = section.chart
                        val explore = ui.explore
                        val viewer = ui.viewer
                        val points = if (section.id != SectionId.TEMPERATURE || viewer == null) null else PointPick(viewer.step, content.steps) { actions.selectStep(it, StepFrom.CHART) }
                        if (explore != null && group == SectionGroup.EXPLORE) ExploreContent(section.id, explore, ui.city?.id, actions, fit, places, days)
                        else if (section.id == SectionId.PICTURES) viewer?.let {
                            PictureViewer(it, ui.city, fit == Fit.STACKED, speaks = ui.stepFrom == StepFrom.VIEWER, wayBack, { modifier ->
                                OutlinedAction(PostcardText.MAKE, onPostcard, modifier.place(places, Place.PostcardButton), enabled = ui.postcardReady)
                            }) { step -> actions.selectStep(step, StepFrom.VIEWER) }
                        }
                        else SectionContent(section, chart?.let { ui.chartDate(section.id, it) }, { actions.selectChartDate(section.id, it) }, fit, points, speaks = points == null || ui.stepFrom == StepFrom.CHART) {
                            if (points != null && SectionId.PICTURES in ui.openSections) {
                                TextAction(SectionId.PICTURES.title, { scope.launch { places.goTo(Place.OfSection(SectionId.PICTURES)) } })
                            }
                            if (section.id == SectionId.AGREEMENT) content.agreement?.let { GapDays(it, ui.allGapDays, actions::showAllGapDays, places) { date -> days.onDay(SectionId.AGREEMENT, date) } }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionHeader(section: Section, isOpen: Boolean, stacked: Boolean, modifier: Modifier, onToggle: () -> Unit) = Row(
    verticalAlignment = Alignment.CenterVertically,
    modifier = modifier
        .fillMaxWidth()
        .focusRing(RectangleShape, inside = true)
        .clickable(onClickLabel = if (isOpen) "collapse" else "expand", role = Role.Button, onClick = onToggle)
        .semantics(mergeDescendants = true) {
            heading()
            contentDescription = sectionDescription(section)
            stateDescription = if (isOpen) "Expanded" else "Collapsed"
        }
        .heightIn(min = 64.dp)
        .padding(horizontal = 12.dp, vertical = 10.dp),
) {
    Column(Modifier.weight(1f).clearAndSetSemantics {}) {
        val title = MaterialTheme.typography.titleMedium
        SideBySide(stacked, end = false, { Text(section.title, style = title) }) {
            if (section.key != null) KeyNumber(section.key, section.band, title)
        }
        section.captions.forEach {
            Text(
                it, Modifier.padding(top = 2.dp), style = MaterialTheme.typography.bodySmall,
                color = if (section.failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        section.compared?.let {
            Text(it, Modifier.padding(top = 2.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    Chevron(isOpen, Modifier.padding(start = 8.dp))
}

/** "Air quality. 42 Fair. Peak, Dec 14, Night (12am)", and then a second city's total. */
internal fun sectionDescription(section: Section): String =
    (listOfNotNull(section.title, section.key?.takeIf { it != NONE }) + section.captions + listOfNotNull(section.compared)).map { it.removeSuffix(".").replace(" · ", ", ") }
        .joinToString(" ") { if (it.endsWith("?")) it else "$it." }.removeSuffix(".")

/** A section's most important number, with its swatch for air quality. */
@Composable
fun KeyNumber(key: String, band: AqiBand?, style: TextStyle) = Row(verticalAlignment = Alignment.CenterVertically) {
    if (band != null) Swatch(band, Modifier.padding(end = 6.dp))
    Text(key, style = style, color = if (key == NONE) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
}

/**
 * [left] and [right] on one line, or [right] under [left] when they don't fit or when [stacked]. Under it, [right] goes
 * to the right edge with [end], or else to the left.
 */
@Composable
private fun SideBySide(stacked: Boolean, end: Boolean, left: @Composable () -> Unit, right: @Composable () -> Unit) = Layout(
    content = {
        Box { left() }
        Box { right() }
    },
    modifier = Modifier.fillMaxWidth(),
) { parts, constraints ->
    val (first, second) = parts.map { it.measure(constraints.copy(minWidth = 0, minHeight = 0)) }
    val width = constraints.maxWidth
    val oneLine = second.width == 0 || !stacked && first.width + 12.dp.roundToPx() + second.width <= width
    layout(width, if (oneLine) maxOf(first.height, second.height) else first.height + second.height) {
        first.placeRelative(0, 0)
        second.placeRelative(if (oneLine || end) width - second.width else 0, if (oneLine) 0 else first.height)
    }
}

@Composable
private fun SectionContent(
    section: Section,
    picked: LocalDate?,
    onPick: (LocalDate?) -> Unit,
    fit: Fit,
    points: PointPick?,
    speaks: Boolean,
    end: @Composable () -> Unit,
) = Column(
    Modifier.fillMaxWidth().padding(start = 12.dp, top = 4.dp, end = 12.dp, bottom = 16.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val body = MaterialTheme.typography.bodyMedium
    section.notes.forEach { Text(it, style = body, color = muted) }
    if (section.facts.isNotEmpty()) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { section.facts.forEach { FactRow(it, fit == Fit.STACKED) } }
    }
    section.message?.let { Text(it, style = body, color = if (section.failed) MaterialTheme.colorScheme.error else muted) }
    val chart = section.chart
    if (chart != null) {
        val height = plotHeight(chart, if (section.id == SectionId.TEMPERATURE) 240.dp else 180.dp)
        Legend(chart)
        WeatherChart(chart, picked, onPick, height, points = points)
        ChartReadout(chart, points?.step?.date ?: picked, points?.step, speaks)
    } else if (section.loading) {
        Spacer(Modifier.height(180.dp))
    }
    end()
}

/** A button for each day when the sources were far apart: the newest, or [all] of them. */
@Composable
private fun GapDays(agreement: SourceAgreement, all: Boolean, onAll: () -> Unit, places: Places, onDay: (LocalDate) -> Unit) {
    val heading = agreement.heading ?: return
    val scope = rememberCoroutineScope()
    Text(heading, Modifier.semantics { heading() }, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
    agreement.noDays?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    if (agreement.days.isEmpty()) return
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        (if (all) agreement.days else agreement.newest).forEach { day ->
            key(day.date) {
                CompositionLocalProvider(LocalRippleConfiguration provides NoFocusFill) {
                    OutlinedAction(
                        day.text, { onDay(day.date) },
                        Modifier.place(places, Place.DayButton(SectionId.AGREEMENT, day.date)).semantics { onClick("show this day in the table", null) },
                        spoken = day.text.replace(" · ", ", "),
                        icon = { GapSample() },
                    )
                }
            }
        }
        val more = agreement.showAll
        if (more != null && !all) {
            OutlinedAction(more, {
                onAll()
                // Where the button was, the next day is now.
                scope.launch { places.focusOn(Place.DayButton(SectionId.AGREEMENT, agreement.days[agreement.newest.size].date)) }
            })
        }
    }
}

/** One spoken item. */
@Composable
private fun FactRow(fact: Fact, stacked: Boolean) = Box(
    Modifier.clearAndSetSemantics { contentDescription = listOfNotNull(fact.label, fact.value.takeIf { it != NONE }, fact.note).joinToString(". ") },
) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    SideBySide(stacked, end = !stacked, { Text(fact.label, style = MaterialTheme.typography.bodyMedium, color = muted) }) {
        Column(horizontalAlignment = if (stacked) Alignment.Start else Alignment.End) {
            Text(fact.value, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, color = if (fact.value == NONE) muted else MaterialTheme.colorScheme.onSurface)
            fact.note?.let { Text(it, textAlign = if (stacked) TextAlign.Start else TextAlign.End, style = MaterialTheme.typography.bodySmall, color = muted) }
        }
    }
}

@Composable
private fun Legend(chart: Chart) = FlowRow(
    Modifier.clearAndSetSemantics {}, horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp),
) {
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    chart.series.forEach { series -> SampleText(series.name, color = color) { SeriesSample(series.style, series.compared) } }
    chart.marks.distinctBy { it.name }.forEach { mark -> SampleText(mark.name, color = color) { MarkSample(mark) } }
}

/** A sample and its text, which wrap together. */
@Composable
private fun SampleText(text: String, color: Color, band: AqiBand? = null, strong: Boolean = false, sample: @Composable () -> Unit) =
    Row(verticalAlignment = Alignment.CenterVertically) {
        sample()
        Spacer(Modifier.width(6.dp))
        if (band != null) Swatch(band, Modifier.padding(end = 6.dp))
        Text(text, style = MaterialTheme.typography.bodySmall, fontWeight = if (strong) FontWeight.Bold else null, color = color)
    }

/**
 * The picked date's values, or those around a picked [point]. The longest texts hold its space, so the page doesn't move
 * when another is picked. It [speaks] each new one unless that was picked elsewhere.
 */
@Composable
private fun ChartReadout(chart: Chart, picked: LocalDate?, point: Moment?, speaks: Boolean) = Box {
    val longest = remember(chart) { chart.series.map { series -> series.texts.filterNotNull().maxByOrNull { it.length } } }
    ReadoutLine(chart, chart.labels?.maxByOrNull { it.length } ?: "Dec 28", longest, chart.series.map { if (it.bands != null) AqiBand.GOOD else null }, chart.marks.firstOrNull()?.index, point?.slot, Modifier.alpha(0f).clearAndSetSemantics {})
    val index = chart.dates.indexOf(picked)
    if (index < 0) {
        Text(
            "Tap the chart to see a date.", Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    } else {
        ReadoutLine(
            chart, chart.label(index), chart.series.map { it.texts[index] }, chart.series.map { it.bands?.get(index) }, index, point?.slot,
            Modifier.clearAndSetSemantics {
                contentDescription = readoutDescription(chart, index, point)
                if (speaks) liveRegion = LiveRegionMode.Polite
            },
        )
    }
}

/** "Dec 29. Day (12pm) -2°C. Night (12am) no reading". With a picked [point], that comes first: "Night (12am), Dec 29". */
internal fun readoutDescription(chart: Chart, index: Int, point: Moment? = null): String = (
    listOf(point?.label ?: chart.label(index)) + chart.series.mapNotNull { series -> series.texts[index]?.let { "${series.name} ${spoken(it)}" } } +
        chart.marksAt(index).map { it.name }
    ).joinToString(". ")

/** The named days on a date. A large gap isn't named: like the website's tooltip, the lines already say how large it is. */
private fun Chart.marksAt(index: Int?) = marks.filter { it.index == index && it.value == null }

@Composable
private fun ReadoutLine(chart: Chart, date: String, texts: List<String?>, bands: List<AqiBand?>, index: Int?, slot: Slot?, modifier: Modifier) = FlowRow(
    modifier, horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp),
) {
    val color = MaterialTheme.colorScheme.onSurface
    Text(date, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = color)
    chart.series.forEachIndexed { i, series ->
        texts[i]?.let { SampleText("${series.name} $it", color, bands[i], strong = slot != null && series.slot == slot) { SeriesSample(series.style, series.compared) } }
    }
    chart.marksAt(index).forEach { SampleText(it.name, color) { MarkSample(it) } }
}
