package io.github.treefinderer.weather.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.treefinderer.weather.R
import io.github.treefinderer.weather.calc.Activity
import io.github.treefinderer.weather.calc.AnswerMark
import io.github.treefinderer.weather.calc.Explore
import io.github.treefinderer.weather.calc.Format
import io.github.treefinderer.weather.calc.GameAnswer
import io.github.treefinderer.weather.calc.GameReading
import io.github.treefinderer.weather.calc.GameTexts
import io.github.treefinderer.weather.calc.GoodDay
import io.github.treefinderer.weather.calc.GoodDayRule
import io.github.treefinderer.weather.calc.GoodDays
import io.github.treefinderer.weather.calc.PickedDay
import io.github.treefinderer.weather.calc.SectionId
import io.github.treefinderer.weather.calc.StoryWeek
import java.time.LocalDate

/** What an open Explore section shows. [cityId] is the city on show. */
@Composable
fun ExploreContent(id: SectionId, explore: Explore, cityId: Long?, actions: HistoryViewModel, fit: Fit, places: Places, days: DayLinks) = Column(
    Modifier.fillMaxWidth().padding(start = 12.dp, top = 4.dp, end = 12.dp, bottom = 16.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
) {
    when (id) {
        SectionId.STORY -> explore.story?.let { StoryContent(it, actions::showWeek, places) { date -> days.onDay(id, date) } }
        SectionId.GOOD_DAYS -> GoodDaysContent(explore.goodDays, explore.picked, explore.rules, actions, fit, places) { date -> days.onDay(id, date) }
        else -> GameContent(explore.game, actions, fit, places) { city, date -> if (city == cityId) days.onDay(id, date) else days.onOtherCity(city, date) }
    }
}

/** Shows [date] in the table. [text] is "Show Dec 24 in the table". */
@Composable
private fun DayButton(section: SectionId, date: LocalDate, text: String, places: Places, onClick: () -> Unit) =
    CompositionLocalProvider(LocalRippleConfiguration provides NoFocusFill) {
        OutlinedAction(text, onClick, Modifier.place(places, Place.dayButton(section, date)))
    }

private fun showInTable(date: LocalDate) = "Show ${Format.day(date)} in the table"

/** Two steps, back and forth. Keyboard focus goes to the other one when a press uses its own up. */
@Composable
private fun rememberSteps(hasPrevious: Boolean, hasNext: Boolean): Steps {
    val steps = remember { Steps() }
    LaunchedEffect(hasPrevious, hasNext) {
        val pressed = steps.pressed
        steps.pressed = null
        if (pressed == steps.previous && !hasPrevious && hasNext) steps.next.requestFocus()
        if (pressed == steps.next && !hasNext && hasPrevious) steps.previous.requestFocus()
    }
    return steps
}

private class Steps {
    val previous = FocusRequester()
    val next = FocusRequester()
    var pressed: FocusRequester? = null
}

// --- Week in a story ---

@Composable
private fun StoryContent(week: StoryWeek, onWeek: (Int) -> Unit, places: Places, onDay: (LocalDate) -> Unit) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Column(Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }, Arrangement.spacedBy(4.dp)) {
        Text(week.dates, style = MaterialTheme.typography.bodySmall, color = muted)
        Text(
            buildAnnotatedString {
                week.story.sentences.forEachIndexed { i, sentence ->
                    if (i > 0) append(" ")
                    sentence.forEach { part ->
                        if (part.date == null) append(part.text) else withStyle(SpanStyle(fontWeight = FontWeight.Medium)) { append(part.text) }
                    }
                }
            },
            style = MaterialTheme.typography.bodyLarge, color = if (week.story.empty) muted else Color.Unspecified,
        )
    }
    val dates = week.story.facts.mapNotNull { it.date }.distinct()
    if (dates.isNotEmpty()) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            dates.forEach { date -> key(date) { DayButton(SectionId.STORY, date, showInTable(date), places) { onDay(date) } } }
        }
    }
    val steps = rememberSteps(week.hasPrevious, week.hasNext)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedAction("Previous week", { steps.pressed = steps.previous; onWeek(week.week + 1) }, Modifier.focusRequester(steps.previous), week.hasPrevious)
        OutlinedAction("Next week", { steps.pressed = steps.next; onWeek(week.week - 1) }, Modifier.focusRequester(steps.next), week.hasNext)
    }
    week.hint?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = muted) }
}

// --- Good days ---

@Composable
private fun ColumnScope.GoodDaysContent(
    days: GoodDays,
    picked: PickedDay?,
    rules: List<GoodDayRule>,
    actions: HistoryViewModel,
    fit: Fit,
    places: Places,
    onDay: (LocalDate) -> Unit,
) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    ActivityChoice(days.activity, actions::setActivity, fit == Fit.STACKED)
    Text(
        days.message ?: days.sentence.orEmpty(), Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        style = MaterialTheme.typography.bodyLarge, color = if (days.message != null) muted else Color.Unspecified,
    )
    if (days.message == null) {
        FlowRow(Modifier.clearAndSetSemantics {}, Arrangement.spacedBy(16.dp), Arrangement.spacedBy(4.dp)) {
            listOf(GoodDay.GOOD to "Good", GoodDay.NOT_GOOD to "Not good", GoodDay.NO_READING to "No reading").forEach { (mark, name) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val colors = markColors()
                    Canvas(Modifier.size(12.dp)) { mark(mark, Offset.Zero, size.width, colors) }
                    Spacer(Modifier.width(6.dp))
                    Text(name, style = MaterialTheme.typography.bodySmall, color = muted)
                }
            }
        }
        Column(Modifier.clearAndSetSemantics {}) {
            Strip(days, picked, actions::pickGoodDay)
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), Arrangement.SpaceBetween) {
                setOfNotNull(days.firstLabel, days.lastLabel).forEach { Text(it, style = MaterialTheme.typography.bodySmall, color = muted) }
            }
        }
        if (picked != null) {
            DayArrows(days, picked, actions::pickGoodDay)
            DayButton(SectionId.GOOD_DAYS, picked.date, "Show ${picked.label} in the table", places) { onDay(picked.date) }
        }
    }
    Rules(rules)
}

@Composable
private fun ActivityChoice(chosen: Activity, onChoose: (Activity) -> Unit, stacked: Boolean) = Column {
    Text("Activity", Modifier.padding(bottom = 8.dp), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    if (stacked) {
        Column(Modifier.selectableGroup()) {
            Activity.entries.forEach {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRing(RectangleShape, inside = true)
                        .selectable(it == chosen, role = Role.RadioButton) { onChoose(it) }
                        .heightIn(min = 48.dp)
                        .padding(vertical = 8.dp),
                ) {
                    RadioButton(it == chosen, null)
                    Text(it.label, style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
    } else {
        val colors = MaterialTheme.colorScheme
        FlowRow(Modifier.selectableGroup(), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp)) {
            Activity.entries.forEach {
                val on = it == chosen
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .focusRing(CircleShape)
                        .clip(CircleShape)
                        .background(if (on) colors.secondaryContainer else Color.Transparent)
                        .border(1.dp, if (on) colors.secondaryContainer else colors.outline, CircleShape)
                        .selectable(on, role = Role.RadioButton) { onChoose(it) }
                        .heightIn(min = 48.dp)
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                ) {
                    Text(it.label, style = MaterialTheme.typography.labelMedium, color = if (on) colors.onSecondaryContainer else colors.onSurface)
                }
            }
        }
    }
}

private class MarkColors(val good: Color, val outline: Color, val ring: Color)

@Composable
private fun markColors() = MarkColors(WxTheme.colors.chartDay, MaterialTheme.colorScheme.outline, MaterialTheme.colorScheme.onSurface)

/** A filled square, a hollow one, or a dot: they differ without colour too. */
private fun DrawScope.mark(mark: GoodDay, at: Offset, side: Float, colors: MarkColors) {
    val line = 2.dp.toPx()
    when (mark) {
        GoodDay.GOOD -> drawRect(colors.good, at, Size(side, side))
        GoodDay.NOT_GOOD -> drawRect(colors.outline, at + Offset(line / 2, line / 2), Size(side - line, side - line), style = Stroke(line))
        GoodDay.NO_READING -> drawCircle(colors.outline, 1.5.dp.toPx(), at + Offset(side / 2, side / 2))
    }
}

/** Every date, oldest first, in rows. A tap or a sideways drag picks the nearest good day. */
@Composable
private fun Strip(days: GoodDays, picked: PickedDay?, onPick: (PickedDay?) -> Unit) = BoxWithConstraints(Modifier.fillMaxWidth()) {
    val (cell, gap) = if (days.days.size <= 45) 20.dp to 4.dp else 10.dp to 2.dp
    val density = LocalDensity.current
    val step = with(density) { (cell + gap).toPx() }
    val across = with(density) { ((constraints.maxWidth + gap.toPx()) / step).toInt() }.coerceAtLeast(1)
    val rows = (days.days.size + across - 1) / across
    val colors = markColors()
    val pick by rememberUpdatedState(onPick)
    fun dayAt(at: Offset): PickedDay? {
        val row = (at.y / step).toInt().coerceIn(0, rows - 1)
        val column = (at.x / step).toInt().coerceIn(0, across - 1)
        return days.nearest((row * across + column).coerceAtMost(days.days.lastIndex))
    }
    Canvas(
        Modifier
            .fillMaxWidth()
            .height((cell + gap) * rows)
            .pointerInput(days, across) { detectTapGestures { pick(dayAt(it)) } }
            // Only sideways drags, so a vertical one still scrolls the page.
            .pointerInput(days, across) {
                detectHorizontalDragGestures { change, _ ->
                    change.consume()
                    pick(dayAt(change.position))
                }
            },
    ) {
        val side = cell.toPx()
        days.days.forEachIndexed { i, day ->
            val at = Offset(i % across * step, i / across * step)
            mark(day.mark, at, side, colors)
            if (day.date == picked?.date) {
                val line = 2.dp.toPx()
                drawRect(colors.ring, at - Offset(line / 2, line / 2), Size(side + line, side + line), style = Stroke(line))
            }
        }
    }
}

/** Steps through the good days. On either arrow, Left, Right, Home and End work too. */
@Composable
private fun DayArrows(days: GoodDays, picked: PickedDay, onPick: (PickedDay?) -> Unit) {
    val steps = rememberSteps(picked.hasPrevious, picked.hasNext)
    fun previous() { steps.pressed = steps.previous; onPick(days.previous(picked)) }
    fun next() { steps.pressed = steps.next; onPick(days.next(picked)) }
    Row(
        Modifier.fillMaxWidth().onKeyEvent {
            val action = when (it.key) {
                Key.DirectionLeft -> ::previous
                Key.DirectionRight -> ::next
                Key.MoveHome -> { { steps.pressed = steps.previous; onPick(days.pick(days.good.first().date)) } }
                Key.MoveEnd -> { { steps.pressed = steps.next; onPick(days.pick(days.good.last().date)) } }
                else -> return@onKeyEvent false
            }
            if (it.type == KeyEventType.KeyDown) action()
            true
        },
        Arrangement.SpaceBetween, Alignment.CenterVertically,
    ) {
        Arrow("Previous good day", ::previous, picked.hasPrevious, Modifier.focusRequester(steps.previous).rotate(180f))
        Text(
            picked.text, Modifier.weight(1f).padding(horizontal = 8.dp).clearAndSetSemantics {
                contentDescription = picked.spoken
                liveRegion = LiveRegionMode.Polite
            },
            textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium,
        )
        Arrow("Next good day", ::next, picked.hasNext, Modifier.focusRequester(steps.next))
    }
}

@Composable
private fun Arrow(name: String, onClick: () -> Unit, enabled: Boolean, modifier: Modifier) =
    IconButton(onClick, modifier.size(48.dp).alpha(if (enabled) 1f else DISABLED).focusRing(CircleShape, inside = true).border(1.dp, MaterialTheme.colorScheme.primary, CircleShape), enabled) {
        Icon(painterResource(R.drawable.ic_chevron_right), name, tint = MaterialTheme.colorScheme.primary)
    }

@Composable
private fun Rules(rules: List<GoodDayRule>) = Column {
    var open by rememberSaveable { mutableStateOf(false) }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .focusRing(RectangleShape, inside = true)
            .clickable(onClickLabel = if (open) "collapse" else "expand", role = Role.Button) { open = !open }
            .semantics { stateDescription = if (open) "Expanded" else "Collapsed" }
            .heightIn(min = 48.dp),
    ) {
        Text("How we count", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
        Chevron(open, Modifier.padding(start = 8.dp))
    }
    AnimatedVisibility(open, enter = expandVertically(tween(150)), exit = shrinkVertically(tween(150))) {
        Column(Modifier.padding(top = 4.dp), Arrangement.spacedBy(8.dp)) {
            rules.forEach { rule ->
                Text(
                    buildAnnotatedString {
                        withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(rule.name) }
                        append(": ${rule.text}")
                    },
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}

// --- Which city was it? ---

@Composable
private fun GameContent(game: GameTexts, actions: HistoryViewModel, fit: Fit, places: Places, onDay: (Long, LocalDate) -> Unit) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    // After a press, focus follows to what it brought. After Play that can take a while: not when the page was scrolled since.
    var following by remember { mutableStateOf(false) }
    var playedAt by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(game) {
        val place = if (game.result != null || game.problem != null) Place.GameResult else Place.GameCard
        if (!following || game.reading == null && place == Place.GameCard) return@LaunchedEffect
        following = false
        if (playedAt == null || playedAt == places.scrolled) places.follow(place)
    }
    fun follow(from: Int? = null, action: () -> Unit) {
        following = true
        playedAt = from
        action()
    }

    val loading = game.showPlay && !game.playEnabled
    game.intro?.let {
        if (loading) LoadingStatus(it) else Text(it, style = MaterialTheme.typography.bodyMedium, color = muted)
    }
    game.problem?.let { Text(it, Modifier.place(places, Place.GameResult).focusRing(RectangleShape).focusable(), style = MaterialTheme.typography.bodyMedium, color = muted) }
    if (game.showPlay) OutlinedAction("Play", { follow(places.scrolled, actions::play) }, enabled = game.playEnabled)
    game.reading?.let { ReadingCard(it, fit == Fit.STACKED, Modifier.place(places, Place.GameCard)) }
    if (game.answers.isNotEmpty()) Answers(game.answers, if (fit != Fit.STACKED && game.answers.size > 5) 2 else 1) { follow { actions.answer(it) } }
    game.result?.let { Text(it, Modifier.place(places, Place.GameResult).focusRing(RectangleShape).focusable(), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium) }
    game.link?.let { link -> key(link) { DayButton(SectionId.GAME, link.date, link.text, places) { onDay(link.cityId, link.date) } } }
    game.next?.let { OutlinedAction(it, { follow(action = actions::nextCard) }) }
    game.score?.let { Text(it, Modifier.semantics { contentDescription = it.replace(" · ", ", ") }, style = MaterialTheme.typography.bodyMedium) }
    game.leftOut?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = muted) }
}

/** The reading to guess, spoken as one. */
@Composable
private fun ReadingCard(reading: GameReading, stacked: Boolean, modifier: Modifier) = Column(
    modifier
        .fillMaxWidth()
        .focusRing(RoundedCornerShape(14.dp))
        .background(WxTheme.colors.softFill, RoundedCornerShape(14.dp))
        .focusable()
        .clearAndSetSemantics {
            contentDescription = (listOf(reading.time.replace(" · ", ", ")) + reading.values.map { (name, value) -> "$name ${spoken(value)}" }).joinToString(". ")
        }
        .padding(16.dp),
    Arrangement.spacedBy(12.dp),
) {
    Text(reading.time, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
    reading.values.chunked(if (stacked) 1 else 2).forEach { row ->
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            row.forEach { (name, value) ->
                Column(Modifier.weight(1f)) {
                    Text(name, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(value, style = MaterialTheme.typography.titleMedium)
                }
            }
        }
    }
}

@Composable
private fun Answers(answers: List<GameAnswer>, across: Int, onAnswer: (Long) -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    answers.chunked(across).forEach { row ->
        Row(Modifier.height(IntrinsicSize.Min), Arrangement.spacedBy(8.dp)) {
            row.forEach { Answer(it, Modifier.weight(1f).fillMaxHeight()) { onAnswer(it.city.id) } }
            if (row.size < across) Spacer(Modifier.weight(1f))
        }
    }
}

/** A city to choose, and then whether it was right or picked, by its edge, its icon and in words. */
@Composable
private fun Answer(answer: GameAnswer, modifier: Modifier, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val (edge: Color, width: Dp) = when (answer.mark) {
        AnswerMark.NONE -> colors.primary to 1.dp
        AnswerMark.RIGHT -> WxTheme.colors.ok to 2.dp
        AnswerMark.WRONG -> colors.error to 2.dp
        AnswerMark.OTHER -> colors.outlineVariant to 1.dp
    }
    val shape = RoundedCornerShape(24.dp)
    val open = answer.mark == AnswerMark.NONE
    Row(
        modifier
            .focusRing(shape)
            .clip(shape)
            .border(width, edge, shape)
            .then(if (open) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier.semantics(mergeDescendants = true) {})
            .heightIn(min = 48.dp)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        Arrangement.Center, Alignment.CenterVertically,
    ) {
        when (answer.mark) {
            AnswerMark.RIGHT -> R.drawable.ic_check
            AnswerMark.WRONG -> R.drawable.ic_close
            else -> null
        }?.let { Icon(painterResource(it), null, Modifier.padding(end = 8.dp).size(20.dp), edge) }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            val color = when (answer.mark) {
                AnswerMark.NONE -> colors.primary
                AnswerMark.OTHER -> colors.onSurfaceVariant
                else -> colors.onSurface
            }
            Text(answer.city.name, style = MaterialTheme.typography.labelLarge, color = color, textAlign = TextAlign.Center)
            answer.mark.note?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, textAlign = TextAlign.Center) }
        }
    }
}
