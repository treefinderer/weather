package io.github.treefinderer.weather.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.treefinderer.weather.R
import io.github.treefinderer.weather.calc.CITY_LIMIT
import io.github.treefinderer.weather.calc.CityText
import io.github.treefinderer.weather.calc.Suggestion
import io.github.treefinderer.weather.calc.suggestions
import io.github.treefinderer.weather.data.Change
import io.github.treefinderer.weather.data.CitySearch
import io.github.treefinderer.weather.data.SearchState
import io.github.treefinderer.weather.model.CityList
import io.github.treefinderer.weather.model.Place
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** The search as long as its screen is open. It survives a rotation. */
class SearchViewModel(app: AppViewModel) : ViewModel() {
    private val search = CitySearch(viewModelScope, app.places)
    val state = search.state

    /** The field's text. */
    var text by mutableStateOf("")
        private set

    init {
        viewModelScope.launch {
            // After adding, the field clears for the next city.
            app.tasks.all.map { it[TaskId.Add]?.message }.distinctUntilChanged().drop(1).collect { if (it?.tone == Tone.OK) type("") }
        }
    }

    fun type(new: String) {
        // The website's field takes no more.
        val cut = new.take(100)
        if (cut == text) return
        text = cut
        search.type(cut)
    }

    fun submit() = search.submit()
}

@Composable
fun SearchScreen(
    text: String,
    ui: SearchState,
    list: CityList?,
    adding: Task?,
    message: Message?,
    onType: (String) -> Unit,
    onSubmit: () -> Unit,
    onAdd: (Place) -> Unit,
    onCheck: () -> Unit,
    onBack: () -> Unit,
) = Page(BarActions(onBack = onBack, refreshing = ui.searching), rememberScrollState()) { fit ->
    val hide = hideKeyboard()
    val field = remember { FocusRequester() }
    var opened by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!opened) runCatching { field.requestFocus() }
        opened = true
    }
    Spacer(Modifier.height(16.dp))
    val full = list != null && list.cities.size >= CITY_LIMIT
    val below = Modifier.padding(top = 8.dp)
    if (full) {
        LimitText()
        message?.let { Outcome(it, onCheck, below) }
        return@Page
    }
    LaunchedEffect(message) { if (message?.tone == Tone.OK) field.requestFocus() }
    Field(
        SEARCH, text, onType, Modifier.focusRequester(field), locked = adding?.busy == true,
        keyboard = KeyboardOptions(KeyboardCapitalization.Words, autoCorrectEnabled = false, imeAction = ImeAction.Search),
        actions = KeyboardActions(onSearch = { onSubmit() }),
        leading = { Icon(painterResource(R.drawable.ic_search), null) },
    )
    if (ui.message.isNotEmpty()) ErrorText(ui.message, below)
    message?.let { Outcome(it, onCheck, below) }
    if (ui.places.isEmpty()) return@Page
    Text(
        ui.announcement, below.semantics { liveRegion = LiveRegionMode.Polite },
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    val busyWith = (adding?.change as? Change.Add)?.place?.id?.takeIf { adding.busy }
    val rows = suggestions(ui.places, list?.cities?.map { it.city.id }?.toSet(), busyWith)
    WxCard(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Column {
            rows.forEachIndexed { i, row ->
                if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                PlaceRow(row, enabled = row.canAdd && adding?.unresolved != true, stacked = fit == Fit.STACKED) {
                    hide()
                    onAdd(row.place)
                }
            }
        }
    }
}

const val SEARCH = "Search for a city"

@Composable
fun LimitText(modifier: Modifier = Modifier) =
    Text(CityText.LIMIT, modifier, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)

@Composable
private fun PlaceRow(row: Suggestion, enabled: Boolean, stacked: Boolean, onClick: () -> Unit) = Row(
    verticalAlignment = Alignment.CenterVertically,
    modifier = Modifier
        .fillMaxWidth()
        .focusRing(RectangleShape, inside = true)
        // Not switched off, so that the pressed one keeps the focus while it is added.
        .clickable(role = Role.Button) { if (enabled) onClick() }
        .semantics { contentDescription = row.spoken; if (!enabled) disabled() }
        .heightIn(min = 56.dp)
        .padding(horizontal = 16.dp, vertical = 8.dp),
) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val status: (@Composable (Modifier) -> Unit)? = if (row.status.label.isEmpty()) null else ({ modifier ->
        Text(row.status.label, modifier.clearAndSetSemantics {}, style = MaterialTheme.typography.bodyMedium, color = muted)
    })
    Column(Modifier.weight(1f).clearAndSetSemantics {}) {
        Text(row.place.name, style = MaterialTheme.typography.titleMedium, color = if (enabled) MaterialTheme.colorScheme.onSurface else muted)
        if (row.place.region.isNotEmpty()) Text(row.place.region, style = MaterialTheme.typography.bodyMedium, color = muted)
        if (stacked) status?.invoke(Modifier.padding(top = 2.dp))
    }
    if (!stacked) status?.invoke(Modifier.padding(start = 12.dp))
}
