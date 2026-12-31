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
import androidx.compose.runtime.remember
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
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.treefinderer.weather.calc.AqiBand
import io.github.treefinderer.weather.calc.Chart
import io.github.treefinderer.weather.calc.Fact
import io.github.treefinderer.weather.calc.Format
import io.github.treefinderer.weather.calc.NONE
import io.github.treefinderer.weather.calc.Section
import io.github.treefinderer.weather.calc.SectionId
import java.time.LocalDate

/** A jump focuses a header also by touch, where a fill would stay behind. The keyboard has the focus ring. */
private val NoFocusFill = RippleConfiguration(rippleAlpha = RippleAlpha(draggedAlpha = 0.16f, focusedAlpha = 0f, hoveredAlpha = 0.08f, pressedAlpha = 0.1f))

/** History's sections: one card for each group, with a row for each section that opens to show its chart. */
@Composable
fun Sections(sections: List<Section>, ui: HistoryUi, actions: HistoryViewModel, fit: Fit, places: Places) =
    sections.groupBy { it.id.group }.forEach { (group, inside) ->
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
                        SectionContent(section, chart?.let { ui.chartDate(section.id, it) }, { actions.selectChartDate(section.id, it) }, fit)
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
        SideBySide(stacked, end = false, { Text(section.id.title, style = title) }) {
            if (section.key != null) KeyNumber(section.key, section.band, title)
        }
        section.captions.forEach {
            Text(
                it, Modifier.padding(top = 2.dp), style = MaterialTheme.typography.bodySmall,
                color = if (section.failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    Chevron(isOpen, Modifier.padding(start = 8.dp))
}

/** "Air quality. 42 Fair. Peak, Dec 14, Night (12am)". */
internal fun sectionDescription(section: Section): String =
    (listOfNotNull(section.id.title, section.key?.takeIf { it != NONE }) + section.captions).joinToString(". ") { it.removeSuffix(".").replace(" · ", ", ") }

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
private fun SectionContent(section: Section, picked: LocalDate?, onPick: (LocalDate?) -> Unit, fit: Fit) = Column(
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
        WeatherChart(chart, picked, onPick, height)
        ChartReadout(chart, picked)
    } else if (section.loading) {
        Spacer(Modifier.height(180.dp))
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
    chart.series.forEach { series -> SampleText(series.name, color = color) { SeriesSample(series.style) } }
    chart.marks.forEach { mark -> SampleText(mark.name, color = color) { MarkSample(mark.highest) } }
}

/** A sample and its text, which wrap together. */
@Composable
private fun SampleText(text: String, color: Color, band: AqiBand? = null, sample: @Composable () -> Unit) =
    Row(verticalAlignment = Alignment.CenterVertically) {
        sample()
        Spacer(Modifier.width(6.dp))
        if (band != null) Swatch(band, Modifier.padding(end = 6.dp))
        Text(text, style = MaterialTheme.typography.bodySmall, color = color)
    }

/** The picked date's values. The longest texts hold its space, so the page doesn't move when a date is picked. */
@Composable
private fun ChartReadout(chart: Chart, picked: LocalDate?) = Box {
    val longest = remember(chart) { chart.series.map { series -> series.texts.filterNotNull().maxByOrNull { it.length } } }
    ReadoutLine(chart, "Dec 28", longest, chart.series.map { if (it.bands != null) AqiBand.GOOD else null }, chart.marks.firstOrNull()?.index, Modifier.alpha(0f).clearAndSetSemantics {})
    val index = chart.dates.indexOf(picked)
    if (index < 0) {
        Text(
            "Tap the chart to see a date.", Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    } else {
        ReadoutLine(
            chart, Format.day(chart.dates[index]), chart.series.map { it.texts[index] }, chart.series.map { it.bands?.get(index) }, index,
            Modifier.clearAndSetSemantics {
                contentDescription = readoutDescription(chart, index)
                liveRegion = LiveRegionMode.Polite
            },
        )
    }
}

/** "Dec 29. Day (12pm) -2°C. Night (12am) no reading". */
internal fun readoutDescription(chart: Chart, index: Int): String = (
    listOf(Format.day(chart.dates[index])) + chart.series.mapNotNull { series -> series.texts[index]?.let { "${series.name} ${spoken(it)}" } } +
        chart.marks.filter { it.index == index }.map { it.name }
    ).joinToString(". ")

@Composable
private fun ReadoutLine(chart: Chart, date: String, texts: List<String?>, bands: List<AqiBand?>, index: Int?, modifier: Modifier) = FlowRow(
    modifier, horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp),
) {
    val color = MaterialTheme.colorScheme.onSurface
    Text(date, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = color)
    chart.series.forEachIndexed { i, series -> texts[i]?.let { SampleText("${series.name} $it", color, bands[i]) { SeriesSample(series.style) } } }
    chart.marks.filter { it.index == index }.forEach { SampleText(it.name, color) { MarkSample(it.highest) } }
}
