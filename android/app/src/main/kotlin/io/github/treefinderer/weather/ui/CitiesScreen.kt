package io.github.treefinderer.weather.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import io.github.treefinderer.weather.R
import io.github.treefinderer.weather.calc.AqiBand
import io.github.treefinderer.weather.calc.CardExtras
import io.github.treefinderer.weather.calc.Headline
import io.github.treefinderer.weather.calc.NONE
import io.github.treefinderer.weather.calc.cardExtras
import io.github.treefinderer.weather.calc.headline
import io.github.treefinderer.weather.calc.todayIn
import io.github.treefinderer.weather.model.CityWithLatest
import io.github.treefinderer.weather.model.Slot
import io.github.treefinderer.weather.model.TemperatureUnit
import java.time.Instant
import java.time.LocalDate

private const val LOAD_FAILED = "Can't load your cities. Check your connection and try again."

@Composable
fun CitiesScreen(
    ui: CitiesUi,
    now: () -> Instant,
    bar: BarActions,
    onExitDemo: (() -> Unit)?,
    onRefresh: () -> Unit,
    onCity: (Long) -> Unit,
    onWebsite: () -> Unit,
) {
    Page(bar, rememberScrollState()) { fit ->
        Spacer(Modifier.height(16.dp))
        if (onExitDemo != null) DemoBanner(fit, onExitDemo)
        val list = ui.list
        if (list != null && ui.failed) RefreshFailedCard(LOAD_FAILED, ui.loading, onRefresh)
        ScreenTitle("Your cities")
        Spacer(Modifier.height(12.dp))
        when {
            list == null && ui.failed -> FailedStatus(LOAD_FAILED, onRefresh)
            list == null -> LoadingStatus("Loading your cities…")
            list.cities.isEmpty() -> NoCities(onWebsite)
            else -> Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                list.cities.forEach {
                    key(it.city.id) { CityCard(it, list.unit, todayIn(it.city.timezone, now()), fit == Fit.STACKED) { onCity(it.city.id) } }
                }
            }
        }
    }
}

@Composable
private fun NoCities(onWebsite: () -> Unit) = Column(
    Modifier.fillMaxWidth().padding(vertical = 24.dp),
    verticalArrangement = Arrangement.spacedBy(16.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
) {
    Image(painterResource(R.drawable.wx_partly_cloudy_day), null, Modifier.size(72.dp))
    StatusText("No cities yet. Add cities on the website.")
    FilledAction("Open the website", onWebsite)
}

/** Two buttons: the card itself, which is one spoken item, and Show details under it. */
@Composable
private fun CityCard(item: CityWithLatest, unit: TemperatureUnit, today: LocalDate, stacked: Boolean, onClick: () -> Unit) {
    val shape = MaterialTheme.shapes.large
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val latest = headline(item.latest, unit)
    val extras = cardExtras(item, latest, unit, today)
    // Survives a rotation and coming back from History.
    var isOpen by rememberSaveable { mutableStateOf(false) }
    WxCard(Modifier.fillMaxWidth(), shape) {
        Column {
            Column(Modifier.focusRing(shape, inside = true).clickable(role = Role.Button, onClick = onClick).fillMaxWidth().padding(16.dp)) {
                Row {
                    Column(Modifier.weight(1f)) {
                        Text(item.city.place, style = MaterialTheme.typography.titleLarge)
                        item.city.timezone?.let {
                            Text(it, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyMedium, color = muted)
                        }
                    }
                    Icon(painterResource(R.drawable.ic_chevron_right), null, Modifier.padding(start = 8.dp, top = 3.dp).size(20.dp), muted)
                }
                Spacer(Modifier.height(12.dp))
                if (latest == null) {
                    Text(
                        "No readings yet. First reading at 12am/12pm local time.",
                        style = MaterialTheme.typography.bodyMedium, color = muted,
                    )
                } else {
                    Latest(latest)
                }
                Extras(extras)
            }
            if (extras.hasDetails) {
                HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
                AnimatedVisibility(isOpen, enter = expandVertically(tween(150)), exit = shrinkVertically(tween(150))) { CardDetails(extras, stacked) }
                DetailsButton(isOpen, item.city.name) { isOpen = !isOpen }
            }
        }
    }
}

@Composable
private fun Latest(latest: Headline) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp), itemVerticalAlignment = Alignment.CenterVertically) {
        val missing = latest.temperature == NONE
        Text(
            latest.temperature,
            if (missing) Modifier.semantics { contentDescription = NO_READING } else Modifier,
            style = MaterialTheme.typography.displaySmall,
            color = if (missing) muted else MaterialTheme.colorScheme.onSurface,
        )
        latest.condition?.let { condition ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                conditionIcon(condition, latest.slot)?.let {
                    Image(painterResource(it), null, Modifier.size(32.dp))
                    Spacer(Modifier.width(8.dp))
                }
                Text(condition, style = MaterialTheme.typography.titleMedium)
            }
        }
    }
    Text(
        latest.caption, Modifier.padding(top = 8.dp), textAlign = TextAlign.Start,
        style = MaterialTheme.typography.bodyMedium, color = muted,
    )
}

/** The card's other lines. Short ones share a line, and none breaks inside while it fits on one. */
@Composable
private fun Extras(extras: CardExtras) {
    val items = listOfNotNull(
        extras.air?.let { air -> Triple("Air quality: ${air.aqi ?: "not recorded yet"}", air.band, extras.airWhen) },
        extras.uv?.let { Triple(it, null, null) },
        extras.pollen?.let { Triple(it, null, null) },
        extras.sunshine?.let { Triple(it, null, null) },
        extras.sea?.let { Triple(it, null, extras.seaWhen) },
    )
    if (items.isEmpty()) return
    FlowRow(Modifier.padding(top = 12.dp), Arrangement.spacedBy(16.dp), Arrangement.spacedBy(4.dp)) {
        items.forEach { (text, band, time) -> Extra(text, band, time) }
    }
}

/** "Sea: 16°C" with a muted label and, where it differs from the card's own, the value's slot and date. */
@Composable
private fun Extra(text: String, band: AqiBand?, time: String?) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val small = MaterialTheme.typography.bodySmall.toSpanStyle().copy(color = muted, fontWeight = FontWeight.Normal)
    val label = text.substringBefore(": ", "")
    val shown = buildAnnotatedString {
        if (label.isNotEmpty()) withStyle(SpanStyle(color = muted, fontWeight = FontWeight.Normal)) { append("$label: ") }
        if (band != null) appendInlineContent(SWATCH, " ")
        append(if (label.isEmpty()) text else text.substringAfter(": "))
        if (time != null) withStyle(small) { append("  $time") }
    }
    Text(
        shown, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium,
        inlineContent = if (band == null) emptyMap() else mapOf(
            SWATCH to InlineTextContent(Placeholder(1.1.em, 0.8.em, PlaceholderVerticalAlign.TextCenter)) { Swatch(band) },
        ),
    )
}

private const val SWATCH = "swatch"

@Composable
private fun DetailsButton(isOpen: Boolean, city: String, onClick: () -> Unit) {
    val name = if (isOpen) "Hide details" else "Show details"
    TextButton(
        onClick,
        Modifier.fillMaxWidth().focusRing(CircleShape, inside = true).heightIn(min = 48.dp).semantics {
            contentDescription = "$name, $city"
            stateDescription = if (isOpen) "Expanded" else "Collapsed"
        },
    ) {
        Text(name, Modifier.clearAndSetSemantics {}, style = MaterialTheme.typography.labelLarge)
        Chevron(isOpen, Modifier.padding(start = 4.dp))
    }
}

/** PM2.5 and every source's latest readings. */
@Composable
private fun CardDetails(extras: CardExtras, stacked: Boolean) = Column(Modifier.fillMaxWidth().padding(16.dp), Arrangement.spacedBy(6.dp)) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val body = MaterialTheme.typography.bodyMedium
    val strong = body.copy(fontWeight = FontWeight.Medium)

    /** A label and its values, right-aligned in equal columns. One spoken item. */
    @Composable
    fun Line(label: String, values: List<String>, spoken: String, labelStyle: TextStyle = body, valueStyle: TextStyle = body, quiet: Boolean = false) {
        val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
        Row(Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = spoken }, Arrangement.spacedBy(4.dp)) {
            val first = if (values.size == 1) Modifier.weight(1f) else Modifier.width(96.dp * scale)
            Text(label, first, style = labelStyle, color = if (labelStyle == strong) MaterialTheme.colorScheme.onSurface else muted)
            values.forEach {
                Text(
                    it, if (values.size == 1) Modifier else Modifier.weight(1f), textAlign = TextAlign.End, style = valueStyle,
                    color = if (quiet || it == NONE) muted else MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }

    extras.pm25?.let { Line("PM2.5", listOf(it), "PM2.5. ${spoken(it)}") }
    extras.readings.forEach { slot ->
        if (stacked) {
            slot.sources.forEach { source ->
                Text(
                    listOfNotNull(slot.slot.label, source.provider.label, source.date).joinToString(", "),
                    Modifier.padding(top = 10.dp).semantics { heading() }, style = strong,
                )
                if (source.date == null) Text(NOT_YET, style = body, color = muted)
                source.values.forEach { (label, value) -> Line(label, listOf(value), "$label. ${source.provider.label} ${spoken(value)}") }
            }
        } else {
            val small = MaterialTheme.typography.bodySmall
            Spacer(Modifier.height(2.dp))
            Line("", slot.sources.map { it.provider.label }, slot.sources.joinToString(" and ") { it.provider.label }, small, small, quiet = true)
            Line(
                slot.slot.label, slot.sources.map { it.date ?: NOT_YET },
                "${slot.slot.label}. " + slot.sources.joinToString(". ") { "${it.provider.label} ${it.date ?: NOT_YET}" }, strong, small, quiet = true,
            )
            val labels = slot.sources.maxBy { it.values.size }.values.map { it.first }
            labels.forEachIndexed { i, label ->
                val values = slot.sources.map { it.values.getOrNull(i)?.second }
                Line(
                    label, values.map { it ?: "" },
                    "$label. " + slot.sources.zip(values).filter { it.second != null }.joinToString(". ") { (source, value) -> "${source.provider.label} ${spoken(value!!)}" },
                )
            }
        }
    }
}

private const val NOT_YET = "No reading yet"

/** The icon for a condition label, as in the website's cities.js. */
private fun conditionIcon(condition: String, slot: Slot): Int? {
    val night = slot == Slot.NIGHT
    return when (condition) {
        "Clear", "Mostly clear" -> if (night) R.drawable.wx_clear_night else R.drawable.wx_clear_day
        "Partly cloudy" -> if (night) R.drawable.wx_partly_cloudy_night else R.drawable.wx_partly_cloudy_day
        "Cloudy" -> R.drawable.wx_cloudy
        "Fog" -> R.drawable.wx_fog
        "Rain", "Drizzle" -> R.drawable.wx_rain
        "Snow", "Sleet" -> R.drawable.wx_snow
        "Thunderstorm" -> R.drawable.wx_thunderstorm
        else -> null
    }
}
