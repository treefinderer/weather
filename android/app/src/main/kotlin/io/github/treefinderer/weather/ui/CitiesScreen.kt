package io.github.treefinderer.weather.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.treefinderer.weather.R
import io.github.treefinderer.weather.calc.NONE
import io.github.treefinderer.weather.calc.headline
import io.github.treefinderer.weather.model.CityWithLatest
import io.github.treefinderer.weather.model.Slot
import io.github.treefinderer.weather.model.TemperatureUnit

private const val LOAD_FAILED = "Can't load your cities. Check your connection and try again."

/** Spoken instead of a dash. */
const val NO_READING = "no reading"

@Composable
fun CitiesScreen(ui: CitiesUi, bar: BarActions, onExitDemo: (() -> Unit)?, onRefresh: () -> Unit, onCity: (Long) -> Unit, onWebsite: () -> Unit) {
    Page(bar, rememberScrollState()) {
        Spacer(Modifier.height(16.dp))
        if (onExitDemo != null) DemoBanner(onExitDemo)
        val list = ui.list
        if (list != null && ui.failed) RefreshFailedCard(LOAD_FAILED, ui.loading, onRefresh)
        ScreenTitle("Your cities")
        Spacer(Modifier.height(12.dp))
        when {
            list == null && ui.failed -> FailedStatus(LOAD_FAILED, onRefresh)
            list == null -> LoadingStatus("Loading your cities…")
            list.cities.isEmpty() -> NoCities(onWebsite)
            else -> Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                list.cities.forEach { CityCard(it, list.unit) { onCity(it.city.id) } }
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

/** The whole card is one button and one spoken item. */
@Composable
private fun CityCard(item: CityWithLatest, unit: TemperatureUnit, onClick: () -> Unit) {
    val shape = MaterialTheme.shapes.large
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    WxCard(Modifier.fillMaxWidth().focusRing(shape), shape) {
        Column(Modifier.clickable(role = Role.Button, onClick = onClick).fillMaxWidth().padding(16.dp)) {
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
            val latest = headline(item.latest, unit)
            if (latest == null) {
                Text(
                    "No readings yet. First reading at 12am/12pm local time.",
                    style = MaterialTheme.typography.bodyMedium, color = muted,
                )
                return@Column
            }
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
    }
}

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
