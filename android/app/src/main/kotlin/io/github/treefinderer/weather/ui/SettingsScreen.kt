package io.github.treefinderer.weather.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.treefinderer.weather.R
import io.github.treefinderer.weather.data.Change
import io.github.treefinderer.weather.model.TemperatureUnit

@Composable
fun SettingsScreen(
    email: String?,
    /** Null until the account's own is loaded. */
    unit: TemperatureUnit?,
    saving: Task?,
    message: Message?,
    onUnit: (TemperatureUnit) -> Unit,
    onCheck: () -> Unit,
    onEmail: () -> Unit,
    onPassword: () -> Unit,
    onBack: () -> Unit,
) = Page(BarActions(onBack = onBack), rememberScrollState()) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Spacer(Modifier.height(16.dp))
    ScreenTitle("Settings")
    if (email != null) {
        Column(Modifier.padding(top = 12.dp).semantics(mergeDescendants = true) {}) {
            Text("Signed in as", style = MaterialTheme.typography.bodyMedium, color = muted)
            Text(email, style = MaterialTheme.typography.bodyLarge)
        }
    }
    Text(UNIT, Modifier.padding(top = 24.dp, bottom = 8.dp).semantics { heading() }, style = MaterialTheme.typography.titleMedium)
    // The choice shows at once. When it can't be saved, the old one comes back.
    val open = (saving?.change as? Change.SetUnit)?.unit?.takeIf { saving.busy }
    // Not switched off meanwhile, which would take the focus away. A press sends nothing while one is on its way or still open.
    UnitSegments(open ?: unit, onUnit, enabled = unit != null)
    if (saving?.busy == true && message == null) {
        Text("Saving…", Modifier.padding(top = 8.dp).semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.bodyMedium, color = muted)
    }
    message?.let { Outcome(it, onCheck, Modifier.padding(top = 8.dp)) }
    WxCard(Modifier.fillMaxWidth().padding(top = 24.dp)) {
        Column {
            OpenRow(EMAIL, onEmail)
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            OpenRow(CHANGE_PASSWORD, onPassword)
        }
    }
}

/** A row that opens a screen of its own. */
@Composable
private fun OpenRow(text: String, onClick: () -> Unit) = Row(
    verticalAlignment = Alignment.CenterVertically,
    modifier = Modifier
        .fillMaxWidth()
        .focusRing(RectangleShape, inside = true)
        .clickable(role = Role.Button, onClick = onClick)
        .heightIn(min = 56.dp)
        .padding(horizontal = 16.dp, vertical = 8.dp),
) {
    Text(text, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
    Icon(painterResource(R.drawable.ic_chevron_right), null, Modifier.size(20.dp), MaterialTheme.colorScheme.onSurfaceVariant)
}

const val CHANGE_PASSWORD = "Change password"
private const val UNIT = "Temperature unit"

/** °C and °F, in Settings and in the demo's banner. */
@Composable
fun UnitSegments(unit: TemperatureUnit?, onUnit: (TemperatureUnit) -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) = Segments(
    UNIT, TemperatureUnit.entries.map { it to "°${it.name}" }, unit, onUnit,
    modifier.width(144.dp * LocalDensity.current.fontScale.coerceIn(1f, 1.5f)), enabled,
)
