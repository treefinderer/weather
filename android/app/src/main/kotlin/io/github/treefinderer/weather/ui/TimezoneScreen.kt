package io.github.treefinderer.weather.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import io.github.treefinderer.weather.R
import io.github.treefinderer.weather.calc.zoneList
import io.github.treefinderer.weather.calc.zoneName

private const val FILTER = "Search timezones"

/** Every time zone the server knows, about 400, so only the rows near the screen are drawn. */
@Composable
fun TimezoneScreen(selected: String, onChoose: (String) -> Unit, onBack: () -> Unit) {
    var filter by rememberSaveable { mutableStateOf("") }
    val zones = remember(filter, selected) { zoneList(selected, filter) }
    val hide = hideKeyboard()
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        TopBar(BarActions(onBack = onBack))
        Box(
            Modifier.weight(1f).fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)),
            Alignment.TopCenter,
        ) {
            LazyColumn(Modifier.widthIn(max = 640.dp).fillMaxWidth().padding(horizontal = 16.dp)) {
                item("title") { ScreenTitle("Timezone", Modifier.padding(top = 16.dp, bottom = 12.dp)) }
                item("filter") {
                    Field(
                        FILTER, filter, { filter = it.take(100) }, Modifier.padding(bottom = 12.dp),
                        keyboard = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Search), actions = KeyboardActions(onSearch = { hide() }),
                        leading = { Icon(painterResource(R.drawable.ic_search), null) },
                    )
                }
                if (zones.isEmpty()) item("none") {
                    StatusText("No timezones found.", Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                }
                items(zones, { it }) { zone -> ZoneRow(zone, zone == selected) { onChoose(zone) } }
            }
        }
    }
}

@Composable
private fun ZoneRow(zone: String, isSelected: Boolean, onClick: () -> Unit) = Row(
    Modifier
        .fillMaxWidth()
        .background(MaterialTheme.colorScheme.surface)
        .focusRing(RectangleShape, inside = true)
        .selectable(isSelected, role = Role.RadioButton, onClick = onClick)
        .heightIn(min = 48.dp)
        .padding(horizontal = 16.dp, vertical = 8.dp),
    Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
) {
    Text(zoneName(zone), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
    if (isSelected) Icon(painterResource(R.drawable.ic_check), null, Modifier.size(20.dp), MaterialTheme.colorScheme.primary)
}
